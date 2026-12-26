package com.airdive.android.model

import kotlinx.serialization.Serializable

@Serializable
enum class ProviderKind(val displayName: String, val tagline: String) {
    DEMO("Offline Demo", "Works instantly on-device with no API key"),
    OPENAI("OpenAI", "GPT Vision, Responses API & Realtime Voice"),
    GEMINI("Google Gemini", "Gemini Vision & Multimodal Live WebSocket"),
    CLAUDE("Anthropic Claude", "Claude Vision & Tool Use")
}

@Serializable
enum class InteractionMode(val displayName: String, val description: String) {
    ACT("Act & Guide", "Draws ink hints and performs taps, swipes & typing"),
    GUIDE_ONLY("Guide Only", "Draws click-through arrows & callouts without touching apps")
}

@Serializable
enum class ActionSpeed(
    val displayName: String,
    val stepDelayMs: Long,
    val swipeDurationMs: Long,
    val tapHoldMs: Long
) {
    DELIBERATE("Deliberate", 650L, 520L, 120L),
    BALANCED("Balanced", 280L, 340L, 70L),
    FAST("Fast", 80L, 200L, 40L)
}

@Serializable
enum class VoiceMode(val displayName: String, val description: String) {
    SPEECH_TURN("Universal Voice (STT + TTS)", "Works with OpenAI, Gemini, Claude & Offline Demo"),
    REALTIME_DUPLEX("Full-Duplex Live Audio", "Direct WebSocket audio+vision for OpenAI Realtime & Gemini Live")
}

@Serializable
enum class InkThemePreset(val displayName: String, val primaryHex: String, val accentHex: String) {
    SKY_CYAN("Skydive Cyan", "#38BDF8", "#F59E0B"),
    AMBER_FLIGHT("Amber Beacon", "#F59E0B", "#38BDF8"),
    EMERALD_GUIDE("Emerald Path", "#34D399", "#A7F3D0"),
    CORAL_LASER("Coral Pointer", "#FB7185", "#FDE047")
}

@Serializable
data class AirDiveSettings(
    val selectedProvider: ProviderKind = ProviderKind.DEMO,
    val openAiModel: String = "gpt-5.4",
    val openAiRealtimeModel: String = "gpt-realtime-2.1",
    val openAiBaseUrl: String = "https://api.openai.com/v1",
    val geminiModel: String = "gemini-2.5-flash",
    val geminiLiveModel: String = "gemini-2.5-flash-native-audio-preview-12-2025",
    val claudeModel: String = "claude-sonnet-4-5",
    val interactionMode: InteractionMode = InteractionMode.ACT,
    val actionSpeed: ActionSpeed = ActionSpeed.BALANCED,
    val voiceMode: VoiceMode = VoiceMode.SPEECH_TURN,
    val inkTheme: InkThemePreset = InkThemePreset.SKY_CYAN,
    val autoSpeakReplies: Boolean = true,
    val safetyConfirmationEnabled: Boolean = true,
    val pauseOnUserTouch: Boolean = true,
    val captureIntervalMs: Long = 1200L,
    val maxAgentStepsPerGoal: Int = 12,
    val customInstructions: String = "",
    val hudPillX: Int = -1,
    val hudPillY: Int = 160
)

data class ApiKeysState(
    val openAiApiKey: String = "",
    val geminiApiKey: String = "",
    val claudeApiKey: String = ""
) {
    fun keyFor(provider: ProviderKind): String = when (provider) {
        ProviderKind.OPENAI -> openAiApiKey
        ProviderKind.GEMINI -> geminiApiKey
        ProviderKind.CLAUDE -> claudeApiKey
        ProviderKind.DEMO -> ""
    }

    fun hasKeyFor(provider: ProviderKind): Boolean =
        provider == ProviderKind.DEMO || keyFor(provider).isNotBlank()
}
