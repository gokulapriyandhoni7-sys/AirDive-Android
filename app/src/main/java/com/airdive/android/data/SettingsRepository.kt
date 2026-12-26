package com.airdive.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.airdive.android.model.ActionSpeed
import com.airdive.android.model.AirDiveSettings
import com.airdive.android.model.ApiKeysState
import com.airdive.android.model.InkThemePreset
import com.airdive.android.model.InteractionMode
import com.airdive.android.model.ProviderKind
import com.airdive.android.model.VoiceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "airdive_settings")

class SettingsRepository(private val context: Context) {

    private val secureKeyStore = SecureKeyStore(context)
    private val _apiKeys = MutableStateFlow(secureKeyStore.loadAllKeys())
    val apiKeys: StateFlow<ApiKeysState> = _apiKeys.asStateFlow()

    val settingsFlow: Flow<AirDiveSettings> = context.dataStore.data.map { prefs ->
        AirDiveSettings(
            selectedProvider = enumOrDefault(prefs[KEY_PROVIDER], ProviderKind.DEMO),
            openAiModel = prefs[KEY_OPENAI_MODEL] ?: "gpt-5.4",
            openAiRealtimeModel = prefs[KEY_OPENAI_REALTIME_MODEL] ?: "gpt-realtime-2.1",
            openAiBaseUrl = prefs[KEY_OPENAI_BASE_URL] ?: "https://api.openai.com/v1",
            geminiModel = prefs[KEY_GEMINI_MODEL] ?: "gemini-2.5-flash",
            geminiLiveModel = prefs[KEY_GEMINI_LIVE_MODEL] ?: "gemini-2.5-flash-native-audio-preview-12-2025",
            claudeModel = prefs[KEY_CLAUDE_MODEL] ?: "claude-sonnet-4-5",
            interactionMode = enumOrDefault(prefs[KEY_INTERACTION_MODE], InteractionMode.ACT),
            actionSpeed = enumOrDefault(prefs[KEY_ACTION_SPEED], ActionSpeed.BALANCED),
            voiceMode = enumOrDefault(prefs[KEY_VOICE_MODE], VoiceMode.SPEECH_TURN),
            inkTheme = enumOrDefault(prefs[KEY_INK_THEME], InkThemePreset.SKY_CYAN),
            autoSpeakReplies = prefs[KEY_AUTO_SPEAK] ?: true,
            safetyConfirmationEnabled = prefs[KEY_SAFETY_CONFIRM] ?: true,
            pauseOnUserTouch = prefs[KEY_PAUSE_USER_TOUCH] ?: true,
            captureIntervalMs = prefs[KEY_CAPTURE_INTERVAL] ?: 1200L,
            maxAgentStepsPerGoal = prefs[KEY_MAX_STEPS] ?: 12,
            customInstructions = prefs[KEY_CUSTOM_INSTRUCTIONS] ?: "",
            hudPillX = prefs[KEY_HUD_PILL_X] ?: -1,
            hudPillY = prefs[KEY_HUD_PILL_Y] ?: 160
        )
    }

    suspend fun currentSettings(): AirDiveSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (AirDiveSettings) -> AirDiveSettings) {
        val current = currentSettings()
        val updated = transform(current)
        context.dataStore.edit { prefs ->
            prefs[KEY_PROVIDER] = updated.selectedProvider.name
            prefs[KEY_OPENAI_MODEL] = updated.openAiModel.trim().ifEmpty { "gpt-5.4" }
            prefs[KEY_OPENAI_REALTIME_MODEL] = updated.openAiRealtimeModel.trim().ifEmpty { "gpt-realtime-2.1" }
            prefs[KEY_OPENAI_BASE_URL] = updated.openAiBaseUrl.trim().ifEmpty { "https://api.openai.com/v1" }
            prefs[KEY_GEMINI_MODEL] = updated.geminiModel.trim().ifEmpty { "gemini-2.5-flash" }
            prefs[KEY_GEMINI_LIVE_MODEL] = updated.geminiLiveModel.trim().ifEmpty { "gemini-2.5-flash-native-audio-preview-12-2025" }
            prefs[KEY_CLAUDE_MODEL] = updated.claudeModel.trim().ifEmpty { "claude-sonnet-4-5" }
            prefs[KEY_INTERACTION_MODE] = updated.interactionMode.name
            prefs[KEY_ACTION_SPEED] = updated.actionSpeed.name
            prefs[KEY_VOICE_MODE] = updated.voiceMode.name
            prefs[KEY_INK_THEME] = updated.inkTheme.name
            prefs[KEY_AUTO_SPEAK] = updated.autoSpeakReplies
            prefs[KEY_SAFETY_CONFIRM] = updated.safetyConfirmationEnabled
            prefs[KEY_PAUSE_USER_TOUCH] = updated.pauseOnUserTouch
            prefs[KEY_CAPTURE_INTERVAL] = updated.captureIntervalMs.coerceIn(400L, 5000L)
            prefs[KEY_MAX_STEPS] = updated.maxAgentStepsPerGoal.coerceIn(1, 30)
            prefs[KEY_CUSTOM_INSTRUCTIONS] = updated.customInstructions
            prefs[KEY_HUD_PILL_X] = updated.hudPillX
            prefs[KEY_HUD_PILL_Y] = updated.hudPillY
        }
    }

    fun saveApiKey(provider: ProviderKind, apiKey: String) {
        secureKeyStore.saveKey(provider, apiKey)
        _apiKeys.value = secureKeyStore.loadAllKeys()
    }

    fun getApiKey(provider: ProviderKind): String = secureKeyStore.getKey(provider)

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }

    companion object {
        private val KEY_PROVIDER = stringPreferencesKey("provider")
        private val KEY_OPENAI_MODEL = stringPreferencesKey("openai_model")
        private val KEY_OPENAI_REALTIME_MODEL = stringPreferencesKey("openai_realtime_model")
        private val KEY_OPENAI_BASE_URL = stringPreferencesKey("openai_base_url")
        private val KEY_GEMINI_MODEL = stringPreferencesKey("gemini_model")
        private val KEY_GEMINI_LIVE_MODEL = stringPreferencesKey("gemini_live_model")
        private val KEY_CLAUDE_MODEL = stringPreferencesKey("claude_model")
        private val KEY_INTERACTION_MODE = stringPreferencesKey("interaction_mode")
        private val KEY_ACTION_SPEED = stringPreferencesKey("action_speed")
        private val KEY_VOICE_MODE = stringPreferencesKey("voice_mode")
        private val KEY_INK_THEME = stringPreferencesKey("ink_theme")
        private val KEY_AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        private val KEY_SAFETY_CONFIRM = booleanPreferencesKey("safety_confirm")
        private val KEY_PAUSE_USER_TOUCH = booleanPreferencesKey("pause_user_touch")
        private val KEY_CAPTURE_INTERVAL = longPreferencesKey("capture_interval_ms")
        private val KEY_MAX_STEPS = intPreferencesKey("max_steps")
        private val KEY_CUSTOM_INSTRUCTIONS = stringPreferencesKey("custom_instructions")
        private val KEY_HUD_PILL_X = intPreferencesKey("hud_pill_x")
        private val KEY_HUD_PILL_Y = intPreferencesKey("hud_pill_y")
    }
}
