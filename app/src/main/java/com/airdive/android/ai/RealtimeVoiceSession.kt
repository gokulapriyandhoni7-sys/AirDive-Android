package com.airdive.android.ai

import android.util.Base64
import com.airdive.android.model.AgentStepResponse
import com.airdive.android.model.AirDiveSettings
import com.airdive.android.model.ProviderKind
import com.airdive.android.model.ScreenSnapshot
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

sealed class LiveSessionEvent {
    data class Connected(val provider: ProviderKind) : LiveSessionEvent()
    data class AudioOutChunk(val pcm16Bytes: ByteArray, val sampleRateHz: Int) : LiveSessionEvent()
    data class TranscriptDelta(val text: String, val isFinal: Boolean = false) : LiveSessionEvent()
    data class UserSpeechTranscript(val text: String) : LiveSessionEvent()
    data class StepCommand(val step: AgentStepResponse) : LiveSessionEvent()
    data object SpeechInterrupted : LiveSessionEvent()
    data class Error(val message: String) : LiveSessionEvent()
    data object Closed : LiveSessionEvent()
}

/**
 * Full-duplex WebSocket session supporting:
 * - OpenAI Realtime API (wss://api.openai.com/v1/realtime)
 * - Google Gemini Multimodal Live API (BidiGenerateContent WebSocket)
 *
 * Streams PCM16 microphone audio + compressed screen snapshots + tool execution!
 */
class RealtimeVoiceSession(
    private val httpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _events = MutableSharedFlow<LiveSessionEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<LiveSessionEvent> = _events.asSharedFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private var webSocket: WebSocket? = null
    private var activeProvider: ProviderKind = ProviderKind.OPENAI
    private var activeSettings: AirDiveSettings = AirDiveSettings()

    fun connect(settings: AirDiveSettings, apiKey: String) {
        disconnect()
        activeProvider = settings.selectedProvider
        activeSettings = settings

        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            _events.tryEmit(LiveSessionEvent.Error("Missing API key for live audio session"))
            return
        }

        val req = when (activeProvider) {
            ProviderKind.OPENAI -> {
                val model = settings.openAiRealtimeModel.trim().ifEmpty { "gpt-realtime-2.1" }
                val baseWs = settings.openAiBaseUrl
                    .trimEnd('/')
                    .replace("https://", "wss://")
                    .replace("http://", "ws://")
                Request.Builder()
                    .url("$baseWs/realtime?model=$model")
                    .header("Authorization", "Bearer $trimmedKey")
                    .build()
            }

            ProviderKind.GEMINI -> {
                val url = "wss://generativelanguage.googleapis.com/ws/" +
                    "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent" +
                    "?key=$trimmedKey"
                Request.Builder().url(url).build()
            }

            else -> {
                _events.tryEmit(LiveSessionEvent.Error("Full-duplex WebSocket is supported on OpenAI & Gemini"))
                return
            }
        }

        webSocket = httpClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _isConnected.value = true
                when (activeProvider) {
                    ProviderKind.OPENAI -> sendOpenAiSessionInit(webSocket, activeSettings)
                    ProviderKind.GEMINI -> sendGeminiLiveSetup(webSocket, activeSettings)
                    else -> Unit
                }
                _events.tryEmit(LiveSessionEvent.Connected(activeProvider))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingMessage(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _isConnected.value = false
                _events.tryEmit(
                    LiveSessionEvent.Error(t.message ?: "Live WebSocket connection failed (${response?.code ?: -1})")
                )
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _isConnected.value = false
                _events.tryEmit(LiveSessionEvent.Closed)
            }
        })
    }

    fun sendPcmAudioChunk(pcm16LittleEndian: ByteArray) {
        val ws = webSocket ?: return
        if (!_isConnected.value || pcm16LittleEndian.isEmpty()) return
        val b64 = Base64.encodeToString(pcm16LittleEndian, Base64.NO_WRAP)
        when (activeProvider) {
            ProviderKind.OPENAI -> {
                val payload = buildJsonObject {
                    put("type", "input_audio_buffer.append")
                    put("audio", b64)
                }
                ws.send(payload.toString())
            }
            ProviderKind.GEMINI -> {
                val payload = buildJsonObject {
                    put("realtimeInput", buildJsonObject {
                        put("mediaChunks", buildJsonArray {
                            add(buildJsonObject {
                                put("mimeType", "audio/pcm;rate=16000")
                                put("data", b64)
                            })
                        })
                    })
                }
                ws.send(payload.toString())
            }
            else -> Unit
        }
    }

    fun sendScreenSnapshot(snapshot: ScreenSnapshot, promptText: String? = null) {
        val ws = webSocket ?: return
        if (!_isConnected.value) return
        when (activeProvider) {
            ProviderKind.OPENAI -> {
                val itemPayload = buildJsonObject {
                    put("type", "conversation.item.create")
                    put("item", buildJsonObject {
                        put("type", "message")
                        put("role", "user")
                        put("content", buildJsonArray {
                            if (!promptText.isNullOrBlank()) {
                                add(buildJsonObject {
                                    put("type", "input_text")
                                    put("text", promptText)
                                })
                            }
                            if (!snapshot.jpegBase64.isNullOrBlank()) {
                                add(buildJsonObject {
                                    put("type", "input_image")
                                    put("image_url", "data:image/jpeg;base64,${snapshot.jpegBase64}")
                                })
                            }
                        })
                    })
                }
                ws.send(itemPayload.toString())
                if (!promptText.isNullOrBlank()) {
                    ws.send(buildJsonObject { put("type", "response.create") }.toString())
                }
            }

            ProviderKind.GEMINI -> {
                if (!snapshot.jpegBase64.isNullOrBlank()) {
                    val mediaPayload = buildJsonObject {
                        put("realtimeInput", buildJsonObject {
                            put("mediaChunks", buildJsonArray {
                                add(buildJsonObject {
                                    put("mimeType", "image/jpeg")
                                    put("data", snapshot.jpegBase64)
                                })
                            })
                        })
                    }
                    ws.send(mediaPayload.toString())
                }
                if (!promptText.isNullOrBlank()) {
                    val turnPayload = buildJsonObject {
                        put("clientContent", buildJsonObject {
                            put("turns", buildJsonArray {
                                add(buildJsonObject {
                                    put("role", "user")
                                    put("parts", buildJsonArray {
                                        add(buildJsonObject { put("text", promptText) })
                                    })
                                })
                            })
                            put("turnComplete", true)
                        })
                    }
                    ws.send(turnPayload.toString())
                }
            }
            else -> Unit
        }
    }

    fun sendToolResult(callId: String, toolName: String, resultSummary: String) {
        val ws = webSocket ?: return
        if (!_isConnected.value) return
        when (activeProvider) {
            ProviderKind.OPENAI -> {
                ws.send(buildJsonObject {
                    put("type", "conversation.item.create")
                    put("item", buildJsonObject {
                        put("type", "function_call_output")
                        put("call_id", callId)
                        put("output", resultSummary)
                    })
                }.toString())
                ws.send(buildJsonObject { put("type", "response.create") }.toString())
            }
            ProviderKind.GEMINI -> {
                ws.send(buildJsonObject {
                    put("toolResponse", buildJsonObject {
                        put("functionResponses", buildJsonArray {
                            add(buildJsonObject {
                                put("id", callId)
                                put("name", toolName)
                                put("response", buildJsonObject {
                                    put("result", resultSummary)
                                })
                            })
                        })
                    })
                }.toString())
            }
            else -> Unit
        }
    }

    fun disconnect() {
        _isConnected.value = false
        runCatching { webSocket?.close(1000, "Session stopped") }
        webSocket = null
    }

    private fun sendOpenAiSessionInit(ws: WebSocket, settings: AirDiveSettings) {
        val instructions = AgentPromptBuilder.buildSystemPrompt(settings)
        val payload = buildJsonObject {
            put("type", "session.update")
            put("session", buildJsonObject {
                put("type", "realtime")
                put("instructions", instructions)
                put("audio", buildJsonObject {
                    put("input", buildJsonObject {
                        put("turn_detection", buildJsonObject {
                            put("type", "server_vad")
                        })
                    })
                    put("output", buildJsonObject {
                        put("voice", "marin")
                    })
                })
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("type", "function")
                        put("name", "screen_step")
                        put("description", "Draw click-through ink annotations and/or perform taps, swipes, or text entry on the Android screen using 0..1000 normalized coordinates.")
                        put("parameters", buildJsonObject {
                            put("type", "object")
                            put("properties", buildJsonObject {
                                put("reply_text", buildJsonObject { put("type", "string") })
                                put("clear_previous_ink", buildJsonObject { put("type", "boolean") })
                                put("annotations", buildJsonObject { put("type", "array") })
                                put("actions", buildJsonObject { put("type", "array") })
                            })
                            put("required", buildJsonArray {
                                add(JsonPrimitive("annotations"))
                                add(JsonPrimitive("actions"))
                            })
                        })
                    })
                })
            })
        }
        ws.send(payload.toString())
    }

    private fun sendGeminiLiveSetup(ws: WebSocket, settings: AirDiveSettings) {
        val model = settings.geminiLiveModel.trim().ifEmpty { "gemini-2.5-flash-native-audio-preview-12-2025" }
        val setup = buildJsonObject {
            put("setup", buildJsonObject {
                put("model", "models/$model")
                put("generationConfig", buildJsonObject {
                    put("responseModalities", buildJsonArray {
                        add(JsonPrimitive("AUDIO"))
                    })
                })
                put("systemInstruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", AgentPromptBuilder.buildSystemPrompt(settings))
                        })
                    })
                })
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("functionDeclarations", buildJsonArray {
                            add(buildJsonObject {
                                put("name", "screen_step")
                                put("description", "Draw click-through ink annotations and execute Android UI actions.")
                                put("parameters", buildJsonObject {
                                    put("type", "OBJECT")
                                    put("properties", buildJsonObject {
                                        put("reply_text", buildJsonObject { put("type", "STRING") })
                                        put("annotations", buildJsonObject { put("type", "ARRAY") })
                                        put("actions", buildJsonObject { put("type", "ARRAY") })
                                    })
                                })
                            })
                        })
                    })
                })
            })
        }
        ws.send(setup.toString())
    }

    private fun handleIncomingMessage(raw: String) {
        runCatching {
            val root = json.parseToJsonElement(raw).jsonObject
            when (activeProvider) {
                ProviderKind.OPENAI -> handleOpenAiEvent(root)
                ProviderKind.GEMINI -> handleGeminiEvent(root)
                else -> Unit
            }
        }
    }

    private fun handleOpenAiEvent(root: JsonObject) {
        val type = root["type"]?.jsonPrimitive?.content ?: return
        when (type) {
            "input_audio_buffer.speech_started" -> {
                _events.tryEmit(LiveSessionEvent.SpeechInterrupted)
            }
            "conversation.item.input_audio_transcription.completed" -> {
                val transcript = root["transcript"]?.jsonPrimitive?.content.orEmpty()
                if (transcript.isNotBlank()) {
                    _events.tryEmit(LiveSessionEvent.UserSpeechTranscript(transcript))
                }
            }
            "response.output_audio.delta", "response.audio.delta" -> {
                val b64 = root["delta"]?.jsonPrimitive?.content ?: return
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                _events.tryEmit(LiveSessionEvent.AudioOutChunk(bytes, 24000))
            }
            "response.output_audio_transcript.delta", "response.audio_transcript.delta", "response.output_text.delta" -> {
                val delta = root["delta"]?.jsonPrimitive?.content.orEmpty()
                if (delta.isNotEmpty()) {
                    _events.tryEmit(LiveSessionEvent.TranscriptDelta(delta, isFinal = false))
                }
            }
            "response.output_audio_transcript.done", "response.output_text.done" -> {
                val text = root["transcript"]?.jsonPrimitive?.content
                    ?: root["text"]?.jsonPrimitive?.content.orEmpty()
                if (text.isNotBlank()) {
                    _events.tryEmit(LiveSessionEvent.TranscriptDelta(text, isFinal = true))
                }
            }
            "response.function_call_arguments.done" -> {
                val callId = root["call_id"]?.jsonPrimitive?.content.orEmpty()
                val argsRaw = root["arguments"]?.jsonPrimitive?.content.orEmpty()
                AgentResponseParser.parse(argsRaw).onSuccess { step ->
                    _events.tryEmit(LiveSessionEvent.StepCommand(step))
                    sendToolResult(callId, "screen_step", "Executed step: ${step.replyText}")
                }
            }
            "error" -> {
                val msg = root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "Realtime error"
                _events.tryEmit(LiveSessionEvent.Error(msg))
            }
        }
    }

    private fun handleGeminiEvent(root: JsonObject) {
        val serverContent = root["serverContent"]?.jsonObject
        if (serverContent != null) {
            if (serverContent["interrupted"]?.jsonPrimitive?.content == "true") {
                _events.tryEmit(LiveSessionEvent.SpeechInterrupted)
            }
            val modelTurn = serverContent["modelTurn"]?.jsonObject
            val parts = modelTurn?.get("parts")?.jsonArray
            if (parts != null) {
                for (part in parts) {
                    val p = part.jsonObject
                    val inlineData = p["inlineData"]?.jsonObject
                    if (inlineData != null) {
                        val mime = inlineData["mimeType"]?.jsonPrimitive?.content.orEmpty()
                        val data = inlineData["data"]?.jsonPrimitive?.content.orEmpty()
                        if (mime.startsWith("audio/pcm") && data.isNotEmpty()) {
                            val bytes = Base64.decode(data, Base64.DEFAULT)
                            _events.tryEmit(LiveSessionEvent.AudioOutChunk(bytes, 24000))
                        }
                    }
                    val txt = p["text"]?.jsonPrimitive?.content
                    if (!txt.isNullOrBlank()) {
                        _events.tryEmit(LiveSessionEvent.TranscriptDelta(txt, isFinal = false))
                    }
                }
            }
        }

        val toolCall = root["toolCall"]?.jsonObject
        if (toolCall != null) {
            val fnCalls = toolCall["functionCalls"]?.jsonArray ?: return
            for (fc in fnCalls) {
                val obj = fc.jsonObject
                val id = obj["id"]?.jsonPrimitive?.content.orEmpty()
                val name = obj["name"]?.jsonPrimitive?.content.orEmpty()
                val argsObj = obj["args"]?.jsonObject ?: continue
                val step = AgentResponseParser.parseFromObject(argsObj)
                _events.tryEmit(LiveSessionEvent.StepCommand(step))
                sendToolResult(id, name, "Applied ${step.annotations.size} annotations and ${step.actions.size} actions")
            }
        }
    }
}
