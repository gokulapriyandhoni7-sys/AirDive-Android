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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airdive.android.model.AirDiveSettings
import com.airdive.android.model.ApiKeysState
import com.airdive.android.model.ProviderKind
import com.airdive.android.model.SessionPhase
import com.airdive.android.ui.theme.SkyAmber
import com.airdive.android.ui.theme.SkyBorder
import com.airdive.android.ui.theme.SkyCoral
import com.airdive.android.ui.theme.SkyCyan
import com.airdive.android.ui.theme.SkyEmerald
import com.airdive.android.ui.theme.SkySurface
import com.airdive.android.ui.theme.SkySurfaceElevated
import com.airdive.android.ui.theme.SkyTextSecondary

data class PermissionStatus(
    val overlayGranted: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val micGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val mediaProjectionActive: Boolean = false
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    settings: AirDiveSettings,
    apiKeys: ApiKeysState,
    permissions: PermissionStatus,
    isHudRunning: Boolean,
    sessionPhase: SessionPhase,
    lastReply: String,
    onLaunchHud: () -> Unit,
    onStopHud: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestMediaProjection: () -> Unit,
    onSubmitPrompt: (String) -> Unit,
    onOpenSandbox: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var quickPrompt by remember { mutableStateOf("") }
    val providerReady = apiKeys.hasKeyFor(settings.selectedProvider)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Skydive Launchpad Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = SkySurface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SkyCyan.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0C223D),
                                SkySurface
                            )
                        )
                    )
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isHudRunning) SkyEmerald else SkyTextSecondary
                                )
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isHudRunning) "HUD Active • ${sessionPhase.label}" else "AirDive Copilot Ready",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isHudRunning) SkyEmerald else SkyCyan
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(SkySurfaceElevated)
                            .clickable { onOpenSettings() }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = settings.selectedProvider.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (providerReady) SkyCyan else SkyAmber
                        )
                    }
                }

                Text(
                    text = "See, draw ink, talk & act across Android.",
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = "Float a draggable capsule pill over any app, get live click-through arrows & callouts, or let AirDive tap and type for you with built-in safety reviews.",
                    style = MaterialTheme.typography.bodySmall
                )

                if (!providerReady && settings.selectedProvider != ProviderKind.DEMO) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SkyAmber.copy(alpha = 0.14f))
                            .border(1.dp, SkyAmber.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .clickable { onOpenSettings() }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, tint = SkyAmber, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Add your ${settings.selectedProvider.displayName} API key in Settings, or switch to Offline Demo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFDE68A)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = if (isHudRunning) onStopHud else onLaunchHud,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isHudRunning) SkyCoral else SkyCyan,
                            contentColor = if (isHudRunning) Color.White else Color(0xFF041C2C)
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isHudRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isHudRunning) "Stop Floating HUD" else "Launch Floating HUD",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(onClick = onOpenSandbox) {
                        Text("Sandbox")
                    }
                }

                if (lastReply.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SkySurfaceElevated)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "Last reply: $lastReply",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE2E8F0)
                        )
                    }
                }
            }
        }

        // Quick command card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = SkySurface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SkyBorder, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = SkyCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ask or Command AirDive", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedTextField(
                    value = quickPrompt,
                    onValueChange = { quickPrompt = it },
                    placeholder = { Text("e.g. Highlight buttons, Open Clock, Draw parachute…") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (quickPrompt.isNotBlank()) {
                                    onSubmitPrompt(quickPrompt)
                                    quickPrompt = ""
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send prompt", tint = SkyCyan)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "Draw parachute",
                        "Highlight buttons",
                        "Tap Sandbox",
                        "Open Settings"
                    ).forEach { chip ->
                        AssistChip(
                            onClick = { onSubmitPrompt(chip) },
                            label = { Text(chip) }
                        )
                    }
                }
            }
        }

        // Android Setup & Permissions Checklist
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = SkySurface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SkyBorder, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Device Permissions", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Grant Overlay + Accessibility for full cross-app vision, click-through ink, and gestures.",
                    style = MaterialTheme.typography.bodySmall
                )

                PermissionRow(
                    icon = Icons.Rounded.Layers,
                    title = "Display Over Other Apps",
                    subtitle = "Draws the floating HUD pill and click-through ink overlay",
                    granted = permissions.overlayGranted,
                    actionLabel = "Grant",
                    onClick = onOpenOverlaySettings
                )
                PermissionRow(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Accessibility Service",
                    subtitle = "Reads UI layout, captures screen frames, and taps/types safely",
                    granted = permissions.accessibilityEnabled,
                    actionLabel = "Enable",
                    onClick = onOpenAccessibilitySettings
                )
                PermissionRow(
                    icon = Icons.Rounded.Mic,
                    title = "Microphone",
                    subtitle = "Hands-free voice commands and full-duplex live audio",
                    granted = permissions.micGranted,
                    actionLabel = "Allow",
                    onClick = onRequestMicPermission
                )
                PermissionRow(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications",
                    subtitle = "Keeps the foreground HUD service alive with a quick Stop button",
                    granted = permissions.notificationsGranted,
                    actionLabel = "Allow",
                    onClick = onRequestNotificationPermission
                )
                PermissionRow(
                    icon = Icons.Rounded.Cast,
                    title = "Continuous Screen Stream (Optional)",
                    subtitle = if (permissions.mediaProjectionActive) {
                        "Live MediaProjection stream active"
                    } else {
                        "Accessibility screenshots work automatically; enable for faster video frames"
                    },
                    granted = permissions.mediaProjectionActive,
                    actionLabel = if (permissions.mediaProjectionActive) "Active" else "Start",
                    onClick = onRequestMediaProjection
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SkySurfaceElevated)
            .clickable { onClick() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) SkyEmerald else SkyCyan,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(8.dp))
        if (granted) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Granted",
                tint = SkyEmerald,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(SkyCyan.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = SkyCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = SkyCyan
                    )
                }
            }
        }
    }
}
