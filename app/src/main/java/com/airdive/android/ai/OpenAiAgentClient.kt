package com.airdive.android.ai

import com.airdive.android.model.AgentStepResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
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

class OpenAiAgentClient(
    private val httpClient: OkHttpClient
) : AiAgentClient {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun nextStep(request: AgentStepRequest): Result<AgentStepResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val apiKey = request.apiKey.trim()
                require(apiKey.isNotEmpty()) {
                    "OpenAI API key is missing. Add it in Settings or switch to Offline Demo."
                }

                val baseUrl = request.settings.openAiBaseUrl.trimEnd('/')
                val useResponsesApi = baseUrl.contains("api.openai.com", ignoreCase = true)
                val systemPrompt = AgentPromptBuilder.buildSystemPrompt(request.settings)
                val userPrompt = AgentPromptBuilder.buildUserPrompt(
                    goal = request.goal,
                    snapshot = request.snapshot,
                    history = request.history,
                    stepIndex = request.stepIndex
                )

                val endpoint = if (useResponsesApi) {
                    "$baseUrl/responses"
                } else {
                    "$baseUrl/chat/completions"
                }

                val bodyObj = if (useResponsesApi) {
                    buildResponsesRequestJson(
                        model = request.settings.openAiModel,
                        systemPrompt = systemPrompt,
                        userPrompt = userPrompt,
                        jpegBase64 = request.snapshot.jpegBase64
                    )
                } else {
                    buildChatCompletionsRequestJson(
                        model = request.settings.openAiModel,
                        systemPrompt = systemPrompt,
                        userPrompt = userPrompt,
                        jpegBase64 = request.snapshot.jpegBase64
                    )
                }

                val httpReq = Request.Builder()
                    .url(endpoint)
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .post(bodyObj.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                httpClient.newCall(httpReq).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("OpenAI HTTP ${resp.code}: ${extractOpenAiError(raw)}")
                    }
                    val parsedJson = json.parseToJsonElement(raw).jsonObject
                    val modelText = if (useResponsesApi) {
                        extractTextFromResponsesApi(parsedJson)
                    } else {
                        extractTextFromChatCompletions(parsedJson)
                    }
                    AgentResponseParser.parse(modelText).getOrThrow()
                }
            }
        }

    internal fun buildResponsesRequestJson(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        jpegBase64: String?
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("instructions", systemPrompt)
        put("input", buildJsonArray {
            add(buildJsonObject {
                put("role", "user")
                put("content", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "input_text")
                        put("text", userPrompt)
                    })
                    if (!jpegBase64.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("type", "input_image")
                            put("image_url", "data:image/jpeg;base64,$jpegBase64")
                            put("detail", "high")
                        })
                    }
                })
            })
        })
        put("text", buildJsonObject {
            put("format", buildJsonObject {
                put("type", "json_object")
            })
        })
    }

    internal fun buildChatCompletionsRequestJson(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        jpegBase64: String?
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("response_format", buildJsonObject {
            put("type", "json_object")
        })
        put("messages", buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", systemPrompt)
            })
            add(buildJsonObject {
                put("role", "user")
                put("content", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", userPrompt)
                    })
                    if (!jpegBase64.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject {
                                put("url", "data:image/jpeg;base64,$jpegBase64")
                                put("detail", "high")
                            })
                        })
                    }
                })
            })
        })
    }

    internal fun extractTextFromResponsesApi(root: JsonObject): String {
        val outputText = root["output_text"]?.jsonPrimitive?.content
        if (!outputText.isNullOrBlank()) return outputText

        val outputs = root["output"] as? JsonArray ?: error("Missing output array in Responses API")
        val sb = StringBuilder()
        for (item in outputs) {
            val obj = item as? JsonObject ?: continue
            val content = obj["content"] as? JsonArray ?: continue
            for (part in content) {
                val pObj = part as? JsonObject ?: continue
                val type = pObj["type"]?.jsonPrimitive?.content
                if (type == "output_text" || type == "text") {
                    val txt = pObj["text"]?.jsonPrimitive?.content
                    if (!txt.isNullOrBlank()) sb.append(txt)
                }
            }
        }
        val text = sb.toString().trim()
        require(text.isNotEmpty()) { "Empty text in OpenAI Responses API output" }
        return text
    }

    internal fun extractTextFromChatCompletions(root: JsonObject): String {
        val choices = root["choices"]?.jsonArray ?: error("Missing choices in Chat Completions")
        val first = choices.firstOrNull()?.jsonObject ?: error("Empty choices array")
        val message = first["message"]?.jsonObject ?: error("Missing message object")
        return message["content"]?.jsonPrimitive?.content
            ?: error("Empty message content")
    }

    private fun extractOpenAiError(raw: String): String {
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: raw.take(240)
        }.getOrDefault(raw.take(240))
    }
}
