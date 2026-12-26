package com.airdive.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airdive.android.model.SandboxState
import com.airdive.android.ui.theme.SkyAmber
import com.airdive.android.ui.theme.SkyBorder
import com.airdive.android.ui.theme.SkyCyan
import com.airdive.android.ui.theme.SkyEmerald
import com.airdive.android.ui.theme.SkySurface
import com.airdive.android.ui.theme.SkySurfaceElevated
import com.airdive.android.ui.theme.SkyTextSecondary

@Composable
fun SandboxScreen(
    state: SandboxState,
    onUpdate: ((SandboxState) -> SandboxState) -> Unit,
    onRunDemoPrompt: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Interactive Skydive Sandbox",
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = "Test click-through ink annotations, voice/text taps, chart Q&A, typing, and Safety Guard pauses right here without leaving the app.",
            style = MaterialTheme.typography.bodySmall
        )

        // Quick try buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onRunDemoPrompt("draw parachute") },
                modifier = Modifier.weight(1f)
            ) {
                Text("Test Ink")
            }
            OutlinedButton(
                onClick = { onRunDemoPrompt("highlight buttons") },
                modifier = Modifier.weight(1f)
            ) {
                Text("Highlight UI")
            }
            OutlinedButton(
                onClick = { onRunDemoPrompt("tap Start Timer") },
                modifier = Modifier.weight(1f)
            ) {
                Text("Auto Tap")
            }
        }

        // Media card
        Card(
            colors = CardDefaults.cardColors(containerColor = SkySurface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SkyBorder, RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(SkyCyan.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = SkyCyan)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(state.trackTitle, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (state.isPlayingTrack) "Playing • 01:24 / 03:45" else "Paused • Tap or ask AirDive to Play",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Button(
                    onClick = { onUpdate { it.copy(isPlayingTrack = !it.isPlayingTrack) } },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isPlayingTrack) SkyAmber else SkyCyan
                    )
                ) {
                    Icon(
                        imageVector = if (state.isPlayingTrack) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlayingTrack) "Pause Music" else "Play Music"
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (state.isPlayingTrack) "Pause Music" else "Play Music")
                }
            }
        }

        // Timer card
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Timer, contentDescription = null, tint = SkyEmerald)
                    Spacer(Modifier.width(8.dp))
                    Text("Flight Timer", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${state.timerMinutes}:00",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (state.timerRunning) SkyEmerald else Color.White
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = {
                            onUpdate { it.copy(timerMinutes = (it.timerMinutes - 1).coerceAtLeast(1)) }
                        }
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease Minutes")
                    }
                    IconButton(
                        onClick = {
                            onUpdate { it.copy(timerMinutes = (it.timerMinutes + 1).coerceAtMost(60)) }
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase Minutes")
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { onUpdate { it.copy(timerRunning = !it.timerRunning) } }
                    ) {
                        Text(if (state.timerRunning) "Stop Timer" else "Start Timer")
                    }
                }
            }
        }

        // Chart Q&A card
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Telemetry Chart", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Weekly", "Monthly", "Live").forEach { series ->
                            FilterChip(
                                selected = state.selectedChartSeries == series,
                                onClick = { onUpdate { it.copy(selectedChartSeries = series) } },
                                label = { Text(series) }
                            )
                        }
                    }
                }
                val points = when (state.selectedChartSeries) {
                    "Monthly" -> listOf(0.25f, 0.55f, 0.42f, 0.85f, 0.65f, 0.92f)
                    "Live" -> listOf(0.45f, 0.72f, 0.68f, 0.48f, 0.88f, 0.78f)
                    else -> listOf(0.2f, 0.38f, 0.95f, 0.54f, 0.62f, 0.74f)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SkySurfaceElevated)
                        .padding(12.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val path = Path()
                        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
                        points.forEachIndexed { idx, value ->
                            val px = idx * stepX
                            val py = size.height * (1f - value)
                            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                            drawCircle(
                                color = if (value > 0.9f) SkyAmber else SkyCyan,
                                radius = if (value > 0.9f) 7.dp.toPx() else 4.dp.toPx(),
                                center = Offset(px, py)
                            )
                        }
                        drawPath(
                            path = path,
                            color = SkyCyan,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                Text(
                    "Ask AirDive: \"Circle the peak in the chart\" or \"Switch chart to Monthly\".",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Settings switches card
        Card(
            colors = CardDefaults.cardColors(containerColor = SkySurface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, SkyBorder, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Control Toggles", style = MaterialTheme.typography.titleMedium)
                SandboxSwitchRow("Dark Mode Preview", state.darkPreviewCard) { v ->
                    onUpdate { it.copy(darkPreviewCard = v) }
                }
                SandboxSwitchRow("Airplane Sync", state.airplaneSync) { v ->
                    onUpdate { it.copy(airplaneSync = v) }
                }
                SandboxSwitchRow("Auto-Throttle Speed", state.autoThrottle) { v ->
                    onUpdate { it.copy(autoThrottle = v) }
                }
            }
        }

        // Typing & Safety Guard test card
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
                Text("Safety Review & Typing Test", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.quickNote,
                    onValueChange = { txt -> onUpdate { it.copy(quickNote = txt) } },
                    label = { Text("Quick Note") },
                    placeholder = { Text("Ask AirDive to type here…") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Tapping 'Send Note' triggers SafetyGuard review",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onUpdate { it.copy(clickCount = it.clickCount + 1, quickNote = "") }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SkyAmber)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send Note", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send Note (${state.clickCount})", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SandboxSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = SkyTextSecondary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}
