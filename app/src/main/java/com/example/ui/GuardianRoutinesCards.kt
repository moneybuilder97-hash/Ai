package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Umbrella
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import com.example.agent.RoutineManager
import com.example.agent.RoutineStep
import com.example.agent.RoutineStepType
import com.example.data.local.RoutineEntity
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.HudPanelElevated
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StatusGranted
import com.example.ui.theme.StatusGrantedBg
import com.example.ui.theme.StatusPending
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun DeviceGuardianCard(
    proactiveAlertsEnabled: Boolean,
    smartNotificationReaderEnabled: Boolean,
    jarvisSoundFxEnabled: Boolean,
    soundFxVolume: Float,
    weatherSentinelEnabled: Boolean,
    weatherCity: String,
    isCheckingWeather: Boolean,
    isNotificationListenerGranted: Boolean,
    accentColor: Color,
    onProactiveAlertsToggled: (Boolean) -> Unit,
    onSmartNotificationReaderToggled: (Boolean) -> Unit,
    onJarvisSoundFxToggled: (Boolean) -> Unit,
    onSoundFxVolumeChanged: (Float) -> Unit,
    onWeatherSentinelToggled: (Boolean) -> Unit,
    onWeatherCityChanged: (String) -> Unit,
    onCheckWeatherNow: () -> Unit,
    onPreviewSoundFx: () -> Unit,
    onGrantNotificationListener: () -> Unit,
) {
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
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = "Device Guardian",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "AUTONOMOUS DEVICE GUARDIAN",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                    )
                }
                Text(
                    text = "EVENT-DRIVEN",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }

            // Proactive System Alerts Toggle
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianVoid.copy(alpha = 0.6f),
                border = BorderStroke(
                    1.dp,
                    if (proactiveAlertsEnabled) accentColor.copy(alpha = 0.4f) else HudPanelBorder,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                    ) {
                        Text(
                            text = "Proactive Battery & Thermal Alerts",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Jarvis speaks automatically at <=15% battery, >42°C overheat, or 100% full charge",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                    Switch(
                        checked = proactiveAlertsEnabled,
                        onCheckedChange = onProactiveAlertsToggled,
                        modifier = Modifier.testTag("proactive_alerts_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianVoid,
                            checkedTrackColor = accentColor,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = HudPanelBorder,
                        ),
                    )
                }
            }

            // Smart Notification Reader Toggle
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianVoid.copy(alpha = 0.6f),
                border = BorderStroke(
                    1.dp,
                    if (smartNotificationReaderEnabled && isNotificationListenerGranted) {
                        accentColor.copy(alpha = 0.4f)
                    } else {
                        HudPanelBorder
                    },
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = "Smart Notification Reader",
                            tint = if (smartNotificationReaderEnabled) accentColor else TextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                        ) {
                            Text(
                                text = "Smart Notification Reader",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Announces incoming calls & priority messages when Omni is active",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                        Switch(
                            checked = smartNotificationReaderEnabled,
                            onCheckedChange = onSmartNotificationReaderToggled,
                            modifier = Modifier.testTag("smart_notif_reader_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianVoid,
                                checkedTrackColor = accentColor,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = HudPanelBorder,
                            ),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isNotificationListenerGranted) StatusGrantedBg else StatusPendingBg)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = if (isNotificationListenerGranted) {
                                    "NOTIFICATION ACCESS GRANTED"
                                } else {
                                    "NOTIFICATION ACCESS NEEDED"
                                },
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.sp,
                                color = if (isNotificationListenerGranted) StatusGranted else StatusPending,
                            )
                        }

                        if (!isNotificationListenerGranted) {
                            OutlinedButton(
                                onClick = onGrantNotificationListener,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("grant_notification_listener"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "Grant Access",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accentColor,
                                )
                            }
                        }
                    }
                }
            }

            // Sci-Fi Sound FX & Task Music Toggle + Volume Slider
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianVoid.copy(alpha = 0.6f),
                border = BorderStroke(
                    1.dp,
                    if (jarvisSoundFxEnabled) accentColor.copy(alpha = 0.4f) else HudPanelBorder,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = "Sci-Fi Sound FX and Music",
                            tint = if (jarvisSoundFxEnabled) accentColor else TextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                        ) {
                            Text(
                                text = "Sci-Fi Sound FX & Music",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Task-reactive synth music & telemetry FX (auto-ducks under voice)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                        Switch(
                            checked = jarvisSoundFxEnabled,
                            onCheckedChange = onJarvisSoundFxToggled,
                            modifier = Modifier.testTag("jarvis_sound_fx_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianVoid,
                                checkedTrackColor = accentColor,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = HudPanelBorder,
                            ),
                        )
                    }

                    if (jarvisSoundFxEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "SFX & MUSIC VOLUME",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 10.sp,
                                    color = TextSecondary,
                                )
                                Text(
                                    text = "${(soundFxVolume.coerceIn(0f, 1f) * 100).toInt()}%",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                )
                            }
                            Slider(
                                value = soundFxVolume.coerceIn(0f, 1f),
                                onValueChange = onSoundFxVolumeChanged,
                                valueRange = 0f..1f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("scifi_audio_volume_slider"),
                                colors = SliderDefaults.colors(
                                    thumbColor = accentColor,
                                    activeTrackColor = accentColor,
                                    inactiveTrackColor = HudPanelBorder,
                                ),
                            )
                        }

                        OutlinedButton(
                            onClick = onPreviewSoundFx,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("preview_sound_fx_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                        ) {
                            Text(
                                text = "Preview Sci-Fi Audio & Music",
                                style = MaterialTheme.typography.labelMedium,
                                color = accentColor,
                            )
                        }
                    }
                }
            }

            // Autonomous Rain & Weather Sentinel
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianVoid.copy(alpha = 0.6f),
                border = BorderStroke(
                    1.dp,
                    if (weatherSentinelEnabled) accentColor.copy(alpha = 0.4f) else HudPanelBorder,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Umbrella,
                            contentDescription = "Rain and Weather Sentinel",
                            tint = if (weatherSentinelEnabled) accentColor else TextMuted,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                        ) {
                            Text(
                                text = "Autonomous Rain & Weather Sentinel",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Monitors live forecasts in background and warns Mubarak Sir when rain exceeds 60%",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                        Switch(
                            checked = weatherSentinelEnabled,
                            onCheckedChange = onWeatherSentinelToggled,
                            modifier = Modifier.testTag("weather_sentinel_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianVoid,
                                checkedTrackColor = accentColor,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = HudPanelBorder,
                            ),
                        )
                    }

                    OutlinedTextField(
                        value = weatherCity,
                        onValueChange = onWeatherCityChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("weather_city_input"),
                        label = { Text("Weather City (Optional — uses GPS if blank)") },
                        placeholder = { Text("e.g. Dhaka, Chittagong, London") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentColor,
                            unfocusedBorderColor = HudPanelBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = accentColor,
                        ),
                        shape = RoundedCornerShape(10.dp),
                    )

                    OutlinedButton(
                        onClick = onCheckWeatherNow,
                        enabled = !isCheckingWeather,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("check_weather_now_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                    ) {
                        Text(
                            text = if (isCheckingWeather) "Checking Live Forecast..." else "Check Rain Forecast Now",
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutinesCard(
    routines: List<RoutineEntity>,
    accentColor: Color,
    onRunRoutine: (RoutineEntity) -> Unit,
    onAddCustomRoutine: (name: String, triggerPhrase: String, steps: List<RoutineStep>) -> Unit,
    onDeleteCustomRoutine: (Long) -> Unit,
) {
    var showComposer by remember { mutableStateOf(false) }
    var routineName by remember { mutableStateOf("") }
    var triggerPhrase by remember { mutableStateOf("") }
    var openAppInput by remember { mutableStateOf("") }

    var stepWifiOff by remember { mutableStateOf(false) }
    var stepWifiOn by remember { mutableStateOf(false) }
    var stepSilent by remember { mutableStateOf(true) }
    var stepDndOn by remember { mutableStateOf(false) }
    var stepBrightnessMax by remember { mutableStateOf(false) }
    var stepBrightnessDim by remember { mutableStateOf(false) }
    var stepVolumeMax by remember { mutableStateOf(false) }
    var stepClearRam by remember { mutableStateOf(false) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accentColor,
        unfocusedBorderColor = HudPanelBorder,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = accentColor,
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = HudPanelElevated.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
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
                        imageVector = Icons.Outlined.Bolt,
                        contentDescription = "Workflow Routines",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "ROUTINES (${routines.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                    )
                }

                OutlinedButton(
                    onClick = { showComposer = !showComposer },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("toggle_new_routine_composer"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "New Routine",
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (showComposer) "Close" else "New Routine",
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                    )
                }
            }

            AnimatedVisibility(visible = showComposer) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianVoid.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "CREATE ONE-COMMAND MACRO",
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                        )

                        OutlinedTextField(
                            value = routineName,
                            onValueChange = { routineName = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("routine_name_input"),
                            label = { Text("Routine Name") },
                            placeholder = { Text("e.g. Office Mode") },
                            singleLine = true,
                            colors = textFieldColors,
                            shape = RoundedCornerShape(12.dp),
                        )

                        OutlinedTextField(
                            value = triggerPhrase,
                            onValueChange = { triggerPhrase = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("routine_trigger_input"),
                            label = { Text("Voice Trigger Phrase") },
                            placeholder = { Text("e.g. office mode") },
                            singleLine = true,
                            colors = textFieldColors,
                            shape = RoundedCornerShape(12.dp),
                        )

                        Text(
                            text = "SELECT CHAINED ACTIONS",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            RoutineActionToggleChip("Wi-Fi OFF", stepWifiOff, accentColor) {
                                stepWifiOff = !stepWifiOff
                                if (stepWifiOff) stepWifiOn = false
                            }
                            RoutineActionToggleChip("Wi-Fi ON", stepWifiOn, accentColor) {
                                stepWifiOn = !stepWifiOn
                                if (stepWifiOn) stepWifiOff = false
                            }
                            RoutineActionToggleChip("Phone Silent", stepSilent, accentColor) {
                                stepSilent = !stepSilent
                            }
                            RoutineActionToggleChip("DND ON", stepDndOn, accentColor) {
                                stepDndOn = !stepDndOn
                            }
                            RoutineActionToggleChip("Brightness 100%", stepBrightnessMax, accentColor) {
                                stepBrightnessMax = !stepBrightnessMax
                                if (stepBrightnessMax) stepBrightnessDim = false
                            }
                            RoutineActionToggleChip("Brightness 10%", stepBrightnessDim, accentColor) {
                                stepBrightnessDim = !stepBrightnessDim
                                if (stepBrightnessDim) stepBrightnessMax = false
                            }
                            RoutineActionToggleChip("Volume Max", stepVolumeMax, accentColor) {
                                stepVolumeMax = !stepVolumeMax
                            }
                            RoutineActionToggleChip("Clear RAM", stepClearRam, accentColor) {
                                stepClearRam = !stepClearRam
                            }
                        }

                        OutlinedTextField(
                            value = openAppInput,
                            onValueChange = { openAppInput = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("routine_open_app_input"),
                            label = { Text("Open App (Optional)") },
                            placeholder = { Text("e.g. WhatsApp, Slack, YouTube") },
                            singleLine = true,
                            colors = textFieldColors,
                            shape = RoundedCornerShape(12.dp),
                        )

                        Button(
                            onClick = {
                                val steps = buildList {
                                    if (stepWifiOff) add(RoutineStep(RoutineStepType.WIFI, mapOf("enabled" to "false")))
                                    if (stepWifiOn) add(RoutineStep(RoutineStepType.WIFI, mapOf("enabled" to "true")))
                                    if (stepSilent) add(RoutineStep(RoutineStepType.SILENT_MODE, mapOf("silent" to "true")))
                                    if (stepDndOn) add(RoutineStep(RoutineStepType.DND, mapOf("enabled" to "true")))
                                    if (stepBrightnessMax) add(RoutineStep(RoutineStepType.BRIGHTNESS, mapOf("percent" to "100")))
                                    if (stepBrightnessDim) add(RoutineStep(RoutineStepType.BRIGHTNESS, mapOf("percent" to "10")))
                                    if (stepVolumeMax) add(RoutineStep(RoutineStepType.VOLUME_BOOST, mapOf("percent" to "100")))
                                    if (stepClearRam) add(RoutineStep(RoutineStepType.CLEAR_MEMORY))
                                    if (openAppInput.isNotBlank()) {
                                        add(RoutineStep(RoutineStepType.OPEN_APP, mapOf("app" to openAppInput.trim())))
                                    }
                                }
                                val finalName = routineName.trim().ifBlank { "Custom Macro" }
                                val finalTrigger = triggerPhrase.trim().ifBlank { finalName.lowercase() }
                                if (steps.isNotEmpty()) {
                                    onAddCustomRoutine(finalName, finalTrigger, steps)
                                    routineName = ""
                                    triggerPhrase = ""
                                    openAppInput = ""
                                    showComposer = false
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("save_routine_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = ObsidianVoid,
                            ),
                        ) {
                            Text("Save Custom Routine", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                routines.forEach { routine ->
                    val stepChips = remember(routine.stepsJson) {
                        RoutineManager.parseSteps(routine.stepsJson)
                            .filter { it.type != RoutineStepType.SPEAK_BRIEFING }
                            .map { it.toDisplayChip() }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianVoid.copy(alpha = 0.6f),
                        border = BorderStroke(
                            1.dp,
                            if (routine.isBuiltIn) HudPanelBorder else accentColor.copy(alpha = 0.4f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = routine.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(
                                                    if (routine.isBuiltIn) accentColor.copy(alpha = 0.14f)
                                                    else StatusGrantedBg,
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = if (routine.isBuiltIn) "SMART" else "CUSTOM",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 8.sp,
                                                color = if (routine.isBuiltIn) accentColor else StatusGranted,
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Say: \"${routine.triggerPhrases.split(',').firstOrNull().orEmpty()}\"",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                IconButton(
                                    onClick = { onRunRoutine(routine) },
                                    modifier = Modifier.testTag("run_routine_${routine.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PlayArrow,
                                        contentDescription = "Run ${routine.name}",
                                        tint = accentColor,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }

                                if (!routine.isBuiltIn) {
                                    IconButton(
                                        onClick = { onDeleteCustomRoutine(routine.id) },
                                        modifier = Modifier.testTag("delete_routine_${routine.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete ${routine.name}",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }

                            if (stepChips.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    stepChips.forEach { label ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(HudPanelElevated.copy(alpha = 0.85f))
                                                .padding(horizontal = 7.dp, vertical = 3.dp),
                                        ) {
                                            Text(
                                                text = label,
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 9.sp,
                                                color = TextSecondary,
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
    }
}

@Composable
private fun RoutineActionToggleChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = accentColor.copy(alpha = 0.22f),
            selectedLabelColor = accentColor,
            containerColor = HudPanelElevated.copy(alpha = 0.6f),
            labelColor = TextSecondary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = HudPanelBorder,
            selectedBorderColor = accentColor,
        ),
    )
}
