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

class ClaudeAgentClient(
    private val httpClient: OkHttpClient
) : AiAgentClient {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun nextStep(request: AgentStepRequest): Result<AgentStepResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val apiKey = request.apiKey.trim()
                require(apiKey.isNotEmpty()) {
                    "Anthropic API key is missing. Add it in Settings or switch to Offline Demo."
                }

                val bodyObj = buildMessagesRequestJson(
                    model = request.settings.claudeModel.trim(),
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
                    .url(ANTHROPIC_ENDPOINT)
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .header("Content-Type", "application/json")
                    .post(bodyObj.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                httpClient.newCall(httpReq).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("Claude HTTP ${resp.code}: ${extractClaudeError(raw)}")
                    }
                    val root = json.parseToJsonElement(raw).jsonObject
                    extractStepFromClaudeResponse(root)
                }
            }
        }

    internal fun buildMessagesRequestJson(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        jpegBase64: String?
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("max_tokens", 1400)
        put("system", systemPrompt)
        put("tools", buildJsonArray {
            add(buildJsonObject {
                put("name", TOOL_NAME)
                put("description", "Emit the next AirDive screen guidance overlay annotations and UI actions.")
                put("input_schema", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("thought", buildJsonObject { put("type", "string") })
                        put("reply_text", buildJsonObject { put("type", "string") })
                        put("clear_previous_ink", buildJsonObject { put("type", "boolean") })
                        put("requires_confirmation", buildJsonObject { put("type", "boolean") })
                        put("confirmation_reason", buildJsonObject { put("type", "string") })
                        put("is_complete", buildJsonObject { put("type", "boolean") })
                        put("annotations", buildJsonObject {
                            put("type", "array")
                            put("items", buildJsonObject { put("type", "object") })
                        })
                        put("actions", buildJsonObject {
                            put("type", "array")
                            put("items", buildJsonObject { put("type", "object") })
                        })
                    })
                    put("required", buildJsonArray {
                        add(kotlinx.serialization.json.JsonPrimitive("reply_text"))
                        add(kotlinx.serialization.json.JsonPrimitive("annotations"))
                        add(kotlinx.serialization.json.JsonPrimitive("actions"))
                    })
                })
            })
        })
        put("tool_choice", buildJsonObject {
            put("type", "tool")
            put("name", TOOL_NAME)
        })
        put("messages", buildJsonArray {
            add(buildJsonObject {
                put("role", "user")
                put("content", buildJsonArray {
                    if (!jpegBase64.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("type", "image")
                            put("source", buildJsonObject {
                                put("type", "base64")
                                put("media_type", "image/jpeg")
                                put("data", jpegBase64)
                            })
                        })
                    }
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", userPrompt)
                    })
                })
            })
        })
    }

    internal fun extractStepFromClaudeResponse(root: JsonObject): AgentStepResponse {
        val content = root["content"]?.jsonArray ?: error("Missing content in Claude response")
        for (block in content) {
            val obj = block as? JsonObject ?: continue
            val type = obj["type"]?.jsonPrimitive?.content
            if (type == "tool_use" && obj["name"]?.jsonPrimitive?.content == TOOL_NAME) {
                val inputObj = obj["input"]?.jsonObject ?: error("Missing tool input")
                return AgentResponseParser.parseFromObject(inputObj)
            }
        }
        val fallbackText = content.mapNotNull { block ->
            val obj = block as? JsonObject ?: return@mapNotNull null
            if (obj["type"]?.jsonPrimitive?.content == "text") {
                obj["text"]?.jsonPrimitive?.content
            } else null
        }.joinToString("\n")
        return AgentResponseParser.parse(fallbackText).getOrThrow()
    }

    private fun extractClaudeError(raw: String): String {
        return runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: raw.take(240)
        }.getOrDefault(raw.take(240))
    }

    companion object {
        private const val ANTHROPIC_ENDPOINT = "https://api.anthropic.com/v1/messages"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private const val TOOL_NAME = "emit_screen_step"
    }
}
