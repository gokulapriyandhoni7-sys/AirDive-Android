package com.airdive.android.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.airdive.android.model.LogKind
import com.airdive.android.model.SessionLogEntry
import com.airdive.android.ui.theme.SkyAmber
import com.airdive.android.ui.theme.SkyBorder
import com.airdive.android.ui.theme.SkyCoral
import com.airdive.android.ui.theme.SkyCyan
import com.airdive.android.ui.theme.SkyEmerald
import com.airdive.android.ui.theme.SkySurface
import com.airdive.android.ui.theme.SkyTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ActivityLogScreen(
    entries: List<SessionLogEntry>,
    onClear: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Live Activity & Transcript", style = MaterialTheme.typography.titleLarge)
                Text("Real-time actions, ink markings, and safety checks", style = MaterialTheme.typography.bodySmall)
            }
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Text("Clear")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (entries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No activity yet.\nLaunch the floating HUD or test a prompt in Sandbox.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SkyTextSecondary
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(entries, key = { it.id }) { item ->
                    LogEntryCard(item)
                }
            }
        }
    }
}

@Composable
private fun LogEntryCard(entry: SessionLogEntry) {
    val badgeColor = when (entry.kind) {
        LogKind.USER -> SkyCyan
        LogKind.AGENT -> Color(0xFFA78BFA)
        LogKind.ACTION -> SkyEmerald
        LogKind.INK -> Color(0xFF38BDF8)
        LogKind.SAFETY -> SkyAmber
        LogKind.ERROR -> SkyCoral
        LogKind.SYSTEM -> SkyTextSecondary
    }
    val formatter = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    Card(
        colors = CardDefaults.cardColors(containerColor = SkySurface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SkyBorder, RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeColor.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = entry.kind.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = badgeColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                val meta = buildString {
                    if (entry.latencyMs != null) append("${entry.latencyMs}ms • ")
                    append(formatter.format(Date(entry.timestampMs)))
                }
                Text(meta, style = MaterialTheme.typography.bodySmall)
            }
            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFCBD5E1)
                )
            }
        }
    }
}
