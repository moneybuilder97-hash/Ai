package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.AgentVisualState
import com.example.agent.OmniRuntimeStatus
import com.example.data.HardwareTelemetry
import com.example.data.HologramAvatarDisplayMode
import com.example.data.HologramStyle
import com.example.data.HologramVisualMode
import com.example.data.OmniColorTheme
import com.example.data.VoiceGender
import com.example.data.local.MemoryEntity
import com.example.data.local.ScheduledAlarmEntity
import com.example.overlay.ParticleGlobeCanvas
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.HudPanelElevated
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CenterpiecePitchBlack = Color(0xFF030407)
private val CenterpieceHoloCyan = Color(0xFF00E5FF)

@Suppress("UNUSED_PARAMETER")
@Composable
fun HologramTelemetryHeroCard(
    runtimeStatus: OmniRuntimeStatus,
    telemetry: HardwareTelemetry,
    voiceGender: VoiceGender,
    avatarDisplayMode: HologramAvatarDisplayMode,
    colorTheme: OmniColorTheme,
    hologramMode: HologramVisualMode,
    hologramStyle: HologramStyle,
    autoMorphEnabled: Boolean,
    onColorThemeSelected: (OmniColorTheme) -> Unit,
    onHologramModeSelected: (HologramVisualMode) -> Unit,
    onAvatarDisplayModeSelected: (HologramAvatarDisplayMode) -> Unit,
    onHologramStyleSelected: (HologramStyle) -> Unit,
    onAutoMorphToggled: (Boolean) -> Unit,
) {
    val previewState = if (runtimeStatus.isServiceRunning) {
        runtimeStatus.visualState
    } else {
        AgentVisualState.WAKE
    }

    val activeModeCaption = when (hologramMode) {
        HologramVisualMode.ORB -> "CONSCIOUSNESS ORB"
        HologramVisualMode.FEMALE_AI -> "ARIA • FEMALE AI"
        HologramVisualMode.MALE_AI -> "ARCHER • MALE AI"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = CenterpiecePitchBlack,
        border = BorderStroke(1.dp, CenterpieceHoloCyan.copy(alpha = 0.28f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "HOLOGRAPHIC CORE",
                    style = MaterialTheme.typography.labelMedium,
                    color = CenterpieceHoloCyan,
                )
                Text(
                    text = activeModeCaption,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
            }

            // Clean Pitch-Black Holographic Viewport (zero telemetry gauges, zero clutter)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(CenterpiecePitchBlack)
                    .border(1.dp, CenterpieceHoloCyan.copy(alpha = 0.20f), RoundedCornerShape(18.dp)),
            ) {
                ParticleGlobeCanvas(
                    visualState = previewState,
                    audioLevel = runtimeStatus.audioLevel,
                    voiceGender = voiceGender,
                    avatarDisplayMode = avatarDisplayMode,
                    colorTheme = colorTheme,
                    hologramMode = hologramMode,
                    hologramStyle = hologramStyle,
                    autoMorphEnabled = false,
                    isServiceRunning = runtimeStatus.isServiceRunning,
                    centerYFraction = 0.50f,
                    scaleFraction = 0.34f,
                    showCornerBrackets = true,
                    isCleanViewportBg = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Single Clean 3-Button Switcher Pill: [ ORB ] | [ FEMALE AI ] | [ MALE AI ]
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(999.dp),
                color = CenterpiecePitchBlack,
                border = BorderStroke(1.dp, CenterpieceHoloCyan.copy(alpha = 0.36f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HologramVisualMode.entries.forEachIndexed { index, mode ->
                        if (index > 0) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(22.dp)
                                    .background(CenterpieceHoloCyan.copy(alpha = 0.22f)),
                            )
                        }

                        val selected = hologramMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (selected) {
                                        CenterpieceHoloCyan.copy(alpha = 0.16f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            width = 1.dp,
                                            color = CenterpieceHoloCyan.copy(alpha = 0.72f),
                                            shape = RoundedCornerShape(999.dp),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable { onHologramModeSelected(mode) }
                                .testTag("holo_mode_${mode.id.lowercase()}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    letterSpacing = 0.8.sp,
                                ),
                                color = if (selected) CenterpieceHoloCyan else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveAlarmsCard(
    alarms: List<ScheduledAlarmEntity>,
    accentColor: Color,
    onCancelAlarm: (Long) -> Unit,
) {
    val dateFmt = remember { SimpleDateFormat("EEE, dd MMM • hh:mm a", Locale.getDefault()) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = HudPanelElevated.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = "Active Alarms",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "ACTIVE ALARMS (${alarms.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                    )
                }
                Text(
                    text = "AUTO-WAKE",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }

            if (alarms.isEmpty()) {
                Text(
                    text = "No active alarms scheduled. Say \"Agami 5 din sokal 7tay amake dakba\" or \"Protidin sokal 7tay\" while Omni is active.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    alarms.forEach { alarm ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ObsidianVoid.copy(alpha = 0.6f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.32f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = alarm.reason,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = dateFmt.format(Date(alarm.triggerAtMillis)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accentColor,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(accentColor.copy(alpha = 0.14f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = alarm.scheduleSummary().uppercase(),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 9.sp,
                                            color = accentColor,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onCancelAlarm(alarm.id) },
                                    modifier = Modifier.testTag("cancel_alarm_${alarm.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete Alarm",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryCoreCard(
    memories: List<MemoryEntity>,
    accentColor: Color,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
) {
    var draftMemory by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = HudPanelElevated.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, HudPanelBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Psychology,
                        contentDescription = "Memory Core",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "MEMORY CORE (${memories.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                    )
                }
                Text(
                    text = "PERMANENT",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }

            Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = draftMemory,
                        onValueChange = { draftMemory = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_memory_input"),
                        placeholder = { Text("Save a permanent fact or note...") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentColor,
                            unfocusedBorderColor = HudPanelBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = accentColor,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Surface(
                        modifier = Modifier.size(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = accentColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                    ) {
                        IconButton(
                            onClick = {
                                if (draftMemory.isNotBlank()) {
                                    onAddMemory(draftMemory)
                                    draftMemory = ""
                                }
                            },
                            modifier = Modifier.testTag("add_memory_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = "Save to Memory Core",
                                tint = accentColor,
                            )
                        }
                    }
                }

                if (memories.isEmpty()) {
                    Text(
                        text = "Omni automatically remembers names, preferences, numbers, and notes you share by voice.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        memories.take(15).forEach { mem ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianVoid.copy(alpha = 0.58f),
                                border = BorderStroke(1.dp, HudPanelBorder),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = mem.content,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary,
                                        )
                                        Text(
                                            text = "${mem.category.uppercase()} • ${dateFmt.format(Date(mem.createdAt))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteMemory(mem.id) },
                                        modifier = Modifier.testTag("delete_memory_${mem.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete Memory",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                }
            }
        }
    }
}
