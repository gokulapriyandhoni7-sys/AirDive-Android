package com.airdive.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.airdive.android.model.ActionSpeed
import com.airdive.android.model.AirDiveSettings
import com.airdive.android.model.ApiKeysState
import com.airdive.android.model.InkThemePreset
import com.airdive.android.model.InteractionMode
import com.airdive.android.model.ProviderKind
import com.airdive.android.model.VoiceMode
import com.airdive.android.ui.theme.SkyBorder
import com.airdive.android.ui.theme.SkyCyan
import com.airdive.android.ui.theme.SkyEmerald
import com.airdive.android.ui.theme.SkySurface
import com.airdive.android.ui.theme.SkySurfaceElevated
import com.airdive.android.ui.theme.SkyTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AirDiveSettings,
    apiKeys: ApiKeysState,
    onUpdateSettings: ((AirDiveSettings) -> AirDiveSettings) -> Unit,
    onSaveApiKey: (ProviderKind, String) -> Unit
) {
    val activeProvider = settings.selectedProvider
    var keyDraft by remember(activeProvider, apiKeys) {
        mutableStateOf(apiKeys.keyFor(activeProvider))
    }
    var showKey by remember { mutableStateOf(false) }
    var keySavedFeedback by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Provider & Agent Settings", style = MaterialTheme.typography.titleLarge)

        // Provider cards
        SectionCard("AI Backend Provider") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderKind.entries.forEach { provider ->
                    val selected = settings.selectedProvider == provider
                    val hasKey = apiKeys.hasKeyFor(provider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) SkyCyan.copy(alpha = 0.14f) else SkySurfaceElevated)
                            .border(
                                1.dp,
                                if (selected) SkyCyan else SkyBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                keySavedFeedback = false
                                onUpdateSettings { it.copy(selectedProvider = provider) }
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = provider.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (selected) SkyCyan else Color.White
                            )
                            Text(provider.tagline, style = MaterialTheme.typography.bodySmall)
                        }
                        if (provider != ProviderKind.DEMO) {
                            Text(
                                text = if (hasKey) "Key saved" else "No key",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (hasKey) SkyEmerald else SkyTextSecondary
                            )
                        }
                        if (selected) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = SkyCyan)
                        }
                    }
                }
            }
        }

        // API Key + Model configuration for non-Demo providers
        if (activeProvider != ProviderKind.DEMO) {
            SectionCard("${activeProvider.displayName} Credentials & Model") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = SkyEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Stored locally using Android Keystore AES-GCM encryption.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = {
                            keyDraft = it
                            keySavedFeedback = false
                        },
                        label = { Text("${activeProvider.displayName} API Key") },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle key visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onSaveApiKey(activeProvider, keyDraft)
                                keySavedFeedback = true
                            }
                        ) {
                            Text(if (keySavedFeedback) "Saved ✓" else "Save Key")
                        }
                        if (apiKeys.keyFor(activeProvider).isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    keyDraft = ""
                                    onSaveApiKey(activeProvider, "")
                                    keySavedFeedback = false
                                }
                            ) {
                                Text("Clear Key")
                            }
                        }
                    }

                    when (activeProvider) {
                        ProviderKind.OPENAI -> {
                            OutlinedTextField(
                                value = settings.openAiModel,
                                onValueChange = { m -> onUpdateSettings { it.copy(openAiModel = m) } },
                                label = { Text("Vision / Responses Model") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("gpt-5.4", "gpt-6.1-terra", "gpt-4o").forEach { preset ->
                                    FilterChip(
                                        selected = settings.openAiModel == preset,
                                        onClick = { onUpdateSettings { it.copy(openAiModel = preset) } },
                                        label = { Text(preset) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = settings.openAiRealtimeModel,
                                onValueChange = { m -> onUpdateSettings { it.copy(openAiRealtimeModel = m) } },
                                label = { Text("Realtime Voice WebSocket Model") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = settings.openAiBaseUrl,
                                onValueChange = { u -> onUpdateSettings { it.copy(openAiBaseUrl = u) } },
                                label = { Text("Base URL (OpenAI or OpenAI-compatible)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        ProviderKind.GEMINI -> {
                            OutlinedTextField(
                                value = settings.geminiModel,
                                onValueChange = { m -> onUpdateSettings { it.copy(geminiModel = m) } },
                                label = { Text("Gemini Vision Model") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash").forEach { preset ->
                                    FilterChip(
                                        selected = settings.geminiModel == preset,
                                        onClick = { onUpdateSettings { it.copy(geminiModel = preset) } },
                                        label = { Text(preset) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = settings.geminiLiveModel,
                                onValueChange = { m -> onUpdateSettings { it.copy(geminiLiveModel = m) } },
                                label = { Text("Gemini Live Audio WebSocket Model") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        ProviderKind.CLAUDE -> {
                            OutlinedTextField(
                                value = settings.claudeModel,
                                onValueChange = { m -> onUpdateSettings { it.copy(claudeModel = m) } },
                                label = { Text("Anthropic Model") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("claude-sonnet-4-5", "claude-opus-4-1", "claude-haiku-4-5").forEach { preset ->
                                    FilterChip(
                                        selected = settings.claudeModel == preset,
                                        onClick = { onUpdateSettings { it.copy(claudeModel = preset) } },
                                        label = { Text(preset) }
                                    )
                                }
                            }
                        }

                        ProviderKind.DEMO -> Unit
                    }
                }
            }
        }

        // Behavior & Interaction
        SectionCard("Interaction & Speed") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Control Mode", style = MaterialTheme.typography.labelMedium, color = SkyTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InteractionMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.interactionMode == mode,
                            onClick = { onUpdateSettings { it.copy(interactionMode = mode) } },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                Text(settings.interactionMode.description, style = MaterialTheme.typography.bodySmall)

                Text("Action Speed", style = MaterialTheme.typography.labelMedium, color = SkyTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionSpeed.entries.forEach { speed ->
                        FilterChip(
                            selected = settings.actionSpeed == speed,
                            onClick = { onUpdateSettings { it.copy(actionSpeed = speed) } },
                            label = { Text(speed.displayName) }
                        )
                    }
                }

                Text("Voice Pipeline", style = MaterialTheme.typography.labelMedium, color = SkyTextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceMode.entries.forEach { vm ->
                        FilterChip(
                            selected = settings.voiceMode == vm,
                            onClick = { onUpdateSettings { it.copy(voiceMode = vm) } },
                            label = { Text(vm.displayName) }
                        )
                    }
                }
                Text(settings.voiceMode.description, style = MaterialTheme.typography.bodySmall)

                SwitchSettingRow(
                    title = "Auto-speak AirDive replies",
                    subtitle = "Reads HUD replies aloud via TTS when not in full-duplex mode",
                    checked = settings.autoSpeakReplies,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(autoSpeakReplies = v) } }
                )
            }
        }

        // Ink theme
        SectionCard("Click-Through Ink Style") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InkThemePreset.entries.forEach { preset ->
                    val swatch = Color(android.graphics.Color.parseColor(preset.primaryHex))
                    FilterChip(
                        selected = settings.inkTheme == preset,
                        onClick = { onUpdateSettings { it.copy(inkTheme = preset) } },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                            )
                        },
                        label = { Text(preset.displayName) }
                    )
                }
            }
        }

        // Safety & Guardrails
        SectionCard("Safety & Control Guardrails") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwitchSettingRow(
                    title = "Review sensitive actions",
                    subtitle = "Pauses before Send, Purchase/Pay, Delete, Permissions, or Passwords",
                    checked = settings.safetyConfirmationEnabled,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(safetyConfirmationEnabled = v) } }
                )
                SwitchSettingRow(
                    title = "Yield when I touch the screen",
                    subtitle = "Auto-pauses AirDive if you tap or scroll manually",
                    checked = settings.pauseOnUserTouch,
                    onCheckedChange = { v -> onUpdateSettings { it.copy(pauseOnUserTouch = v) } }
                )
                Text(
                    "Max autonomous steps per request: ${settings.maxAgentStepsPerGoal}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.maxAgentStepsPerGoal.toFloat(),
                    onValueChange = { v ->
                        onUpdateSettings { it.copy(maxAgentStepsPerGoal = v.toInt().coerceIn(1, 30)) }
                    },
                    valueRange = 2f..25f
                )
            }
        }

        // Custom Instructions
        SectionCard("Custom Instructions") {
            OutlinedTextField(
                value = settings.customInstructions,
                onValueChange = { txt -> onUpdateSettings { it.copy(customInstructions = txt) } },
                label = { Text("Personal preferences for AirDive") },
                placeholder = { Text("e.g. Prefer Firefox for links, keep voice answers short…") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SkySurface),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SkyBorder, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
