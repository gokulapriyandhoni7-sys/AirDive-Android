package com.airdive.android.ai

import com.airdive.android.model.AgentStepResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class GeminiAgentClient(
    private val httpClient: OkHttpClient
) : AiAgentClient {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun nextStep(request: AgentStepRequest): Result<AgentStepResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val apiKey = request.apiKey.trim()
                require(apiKey.isNotEmpty()) {
                    "Gemini API key is missing. Add it in Settings or switch to Offline Demo."
                }

                val model = request.settings.geminiModel.trim()
                val endpoint =
                    "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

                val bodyObj = buildGenerateContentRequestJson(
                    systemPrompt = AgentPromptBuilder.buildSystemPrompt(request.settings),
                    userPrompt = AgentPromptBuilder.buildUserPrompt(
                        goal = request.goal,
                        snapshot = request.snapshot,
                        history = request.history,
                        stepIndex = request.stepIndex
                    ),
                    jpegBase64 = request.snapshot.jpegBase64
                )

                val httpReq = Request.Builder()
                    .url(endpoint)
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .post(bodyObj.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                httpClient.newCall(httpReq).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("Gemini HTTP ${resp.code}: ${extractGeminiError(raw)}")
                    }
                    val root = json.parseToJsonElement(raw).jsonObject
                    val text = extractTextFromGeminiResponse(root)
                    AgentResponseParser.parse(text).getOrThrow()
                }
            }
        }

    internal fun buildGenerateContentRequestJson(
        systemPrompt: String,
        userPrompt: String,
        jpegBase64: String?
    ): JsonObject = buildJsonObject {
        put("systemInstruction", buildJsonObject {
            put("parts", buildJsonArray {
                add(buildJsonObject {
                    put("text", systemPrompt)
                })
            })
        })
        put("contents", buildJsonArray {
            add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    add(buildJsonObject {
                        put("text", userPrompt)
                    })
                    if (!jpegBase64.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("inlineData", buildJsonObject {
                                put("mimeType", "image/jpeg")
                                put("data", jpegBase64)
                            })
                        })
                    }
                })
            })
        })
        put("generationConfig", buildJsonObject {
            put("responseMimeType", "application/json")
            put("temperature", 0.2)
        })
    }

    internal fun extractTextFromGeminiResponse(root: JsonObject): String {
        val candidates = root["candidates"]?.jsonArray ?: error("Missing candidates in Gemini response")
        val first = candidates.firstOrNull()?.jsonObject ?: error("Empty candidates array")
        val content = first["content"]?.jsonObject ?: error("Missing content in Gemini candidate")
        val parts = content["parts"]?.jsonArray ?: error("Missing parts in Gemini response")
        val text = parts.mapNotNull { part ->
            part.jsonObject["text"]?.jsonPrimitive?.content
        }.joinToString("\n").trim()
        require(text.isNotEmpty()) { "Empty text in Gemini response" }
        return text
    }

    private fun extractGeminiError(raw: String): String {
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: raw.take(240)
        }.getOrDefault(raw.take(240))
    }
}
