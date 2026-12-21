package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.agent.AgentVisualState
import com.example.agent.OmniRuntimeStatus
import com.example.agent.RoutineStep
import com.example.agent.UserMood
import com.example.data.HardwareTelemetry
import com.example.data.HologramAvatarDisplayMode
import com.example.data.HologramStyle
import com.example.data.HologramVisualMode
import com.example.data.OmniColorTheme
import com.example.data.OmniPermissionId
import com.example.data.OmniPermissionStatus
import com.example.data.OmniVoiceProfile
import com.example.data.VoiceGender
import com.example.data.local.GeofenceLocationEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.RoutineEntity
import com.example.data.local.ScheduledAlarmEntity
import com.example.ui.theme.DeepSpaceSurface
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.HudPanelElevated
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.StatusAlert
import com.example.ui.theme.StatusGranted
import com.example.ui.theme.StatusGrantedBg
import com.example.ui.theme.StatusPending
import com.example.ui.theme.StatusPendingBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SetupDashboardScreen(
    uiState: SetupDashboardUiState,
    runtimeStatus: OmniRuntimeStatus,
    telemetry: HardwareTelemetry,
    memories: List<MemoryEntity>,
    activeAlarms: List<ScheduledAlarmEntity>,
    routines: List<RoutineEntity>,
    geofenceLocations: List<GeofenceLocationEntity>,
    onGrantPermission: (OmniPermissionId) -> Unit,
    onApiKeyChanged: (String) -> Unit,
    onModelNameChanged: (String) -> Unit,
    onVoiceLocaleChanged: (String) -> Unit,
    onVoiceProfileSelected: (OmniVoiceProfile) -> Unit,
    onColorThemeSelected: (OmniColorTheme) -> Unit,
    onHologramModeSelected: (HologramVisualMode) -> Unit,
    onAvatarDisplayModeSelected: (HologramAvatarDisplayMode) -> Unit,
    onHologramStyleSelected: (HologramStyle) -> Unit,
    onAutoMorphToggled: (Boolean) -> Unit,
    onProactiveAlertsToggled: (Boolean) -> Unit,
    onSmartNotificationReaderToggled: (Boolean) -> Unit,
    onJarvisSoundFxToggled: (Boolean) -> Unit,
    onSoundFxVolumeChanged: (Float) -> Unit = {},
    onWeatherSentinelToggled: (Boolean) -> Unit,
    onWeatherCityChanged: (String) -> Unit,
    onCheckWeatherNow: () -> Unit,
    onPreviewSoundFx: () -> Unit,
    onGrantNotificationListener: () -> Unit,
    onSaveCurrentLocation: (String, String, Float) -> Unit,
    onToggleLocationEnabled: (GeofenceLocationEntity, Boolean) -> Unit,
    onSimulateLocationTransition: (GeofenceLocationEntity, Boolean) -> Unit,
    onDeleteLocation: (Long) -> Unit,
    onRunRoutine: (RoutineEntity) -> Unit,
    onAddCustomRoutine: (String, String, List<RoutineStep>) -> Unit,
    onDeleteCustomRoutine: (Long) -> Unit,
    onAddMemory: (String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onCancelAlarm: (Long) -> Unit,
    onSaveConfig: () -> Unit,
    onLaunchOmni: () -> Unit,
    onWakeOmni: () -> Unit,
    onSleepOmni: () -> Unit,
    onStopOmni: () -> Unit,
    onDismissBanner: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val effectiveAccentColor = (runtimeStatus.moodColorOverride ?: uiState.colorTheme).primary
    val themeAccent by animateColorAsState(targetValue = effectiveAccentColor, label = "screen_accent")

    LaunchedEffect(uiState.statusBannerMessage) {
        val msg = uiState.statusBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            onDismissBanner()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid),
    ) {
        SciFiHudBackground(colorTheme = uiState.colorTheme)

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding(),
                )
            },
            bottomBar = {
                LaunchOmniDock(
                    isRunning = runtimeStatus.isServiceRunning,
                    allGranted = uiState.allGranted,
                    accentColor = themeAccent,
                    onLaunchOmni = onLaunchOmni,
                    onStopOmni = onStopOmni,
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 640.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        OmniHudHeader(
                            grantedCount = uiState.grantedCount,
                            totalCount = uiState.totalCount,
                            allGranted = uiState.allGranted,
                            colorTheme = uiState.colorTheme,
                            runtimeStatus = runtimeStatus,
                            onWakeOmni = onWakeOmni,
                            onSleepOmni = onSleepOmni,
                        )
                    }

                    // Live 3D Particle Hologram + 20 Sci-Fi Styles Carousel + 4 Hardware Telemetry Meters
                    item {
                        HologramTelemetryHeroCard(
                            runtimeStatus = runtimeStatus,
                            telemetry = telemetry,
                            voiceGender = uiState.voiceProfile.gender,
                            avatarDisplayMode = uiState.avatarDisplayMode,
                            colorTheme = uiState.colorTheme,
                            hologramMode = uiState.hologramMode,
                            hologramStyle = uiState.hologramStyle,
                            autoMorphEnabled = uiState.autoAnimationMorph,
                            onColorThemeSelected = onColorThemeSelected,
                            onHologramModeSelected = onHologramModeSelected,
                            onAvatarDisplayModeSelected = onAvatarDisplayModeSelected,
                            onHologramStyleSelected = onHologramStyleSelected,
                            onAutoMorphToggled = onAutoMorphToggled,
                        )
                    }

                    // Hide System Permissions checklist completely once all 7 permissions are granted
                    if (!uiState.allGranted) {
                        item {
                            SectionHeader(
                                label = "01 // SYSTEM PERMISSIONS & SETUP",
                                trailing = "${uiState.grantedCount}/${uiState.totalCount} READY",
                                accentColor = themeAccent,
                            )
                        }

                        items(uiState.permissions, key = { it.id.name }) { permission ->
                            PermissionChecklistCard(
                                permission = permission,
                                accentColor = themeAccent,
                                onGrantClick = { onGrantPermission(permission.id) },
                            )
                        }
                    }

                    item {
                        SectionHeader(
                            label = "NEURAL CORE & VOICE PERSONA",
                            trailing = if (uiState.apiKeyInput.isNotBlank()) "KEY READY" else "KEY NEEDED",
                            accentColor = themeAccent,
                        )
                    }

                    item {
                        NeuralCoreConfigCard(
                            apiKey = uiState.apiKeyInput,
                            modelName = uiState.modelNameInput,
                            voiceLocale = uiState.voiceLocaleInput,
                            voiceProfile = uiState.voiceProfile,
                            colorTheme = uiState.colorTheme,
                            isSavedRecently = uiState.isSavedRecently,
                            onApiKeyChanged = onApiKeyChanged,
                            onModelNameChanged = onModelNameChanged,
                            onVoiceLocaleChanged = onVoiceLocaleChanged,
                            onVoiceProfileSelected = onVoiceProfileSelected,
                            onSaveConfig = onSaveConfig,
                        )
                    }

                    item {
                        DeviceGuardianCard(
                            proactiveAlertsEnabled = uiState.proactiveAlertsEnabled,
                            smartNotificationReaderEnabled = uiState.smartNotificationReaderEnabled,
                            jarvisSoundFxEnabled = uiState.jarvisSoundFxEnabled,
                            soundFxVolume = uiState.soundFxVolume,
                            weatherSentinelEnabled = uiState.weatherSentinelEnabled,
                            weatherCity = uiState.weatherCityInput,
                            isCheckingWeather = uiState.isCheckingWeather,
                            isNotificationListenerGranted = uiState.isNotificationListenerGranted,
                            accentColor = themeAccent,
                            onProactiveAlertsToggled = onProactiveAlertsToggled,
                            onSmartNotificationReaderToggled = onSmartNotificationReaderToggled,
                            onJarvisSoundFxToggled = onJarvisSoundFxToggled,
                            onSoundFxVolumeChanged = onSoundFxVolumeChanged,
                            onWeatherSentinelToggled = onWeatherSentinelToggled,
                            onWeatherCityChanged = onWeatherCityChanged,
                            onCheckWeatherNow = onCheckWeatherNow,
                            onPreviewSoundFx = onPreviewSoundFx,
                            onGrantNotificationListener = onGrantNotificationListener,
                        )
                    }

                    item {
                        LocationTriggersCard(
                            locations = geofenceLocations,
                            isLocationPermissionGranted = uiState.isLocationPermissionGranted,
                            isAcquiringGps = uiState.isAcquiringGps,
                            accentColor = themeAccent,
                            onGrantLocationPermission = { onGrantPermission(OmniPermissionId.LOCATION) },
                            onSaveCurrentLocation = onSaveCurrentLocation,
                            onToggleLocationEnabled = onToggleLocationEnabled,
                            onSimulateArrivalOrExit = onSimulateLocationTransition,
                            onDeleteLocation = onDeleteLocation,
                        )
                    }

                    item {
                        RoutinesCard(
                            routines = routines,
                            accentColor = themeAccent,
                            onRunRoutine = onRunRoutine,
                            onAddCustomRoutine = onAddCustomRoutine,
                            onDeleteCustomRoutine = onDeleteCustomRoutine,
                        )
                    }

                    item {
                        ActiveAlarmsCard(
                            alarms = activeAlarms,
                            accentColor = themeAccent,
                            onCancelAlarm = onCancelAlarm,
                        )
                    }

                    item {
                        MemoryCoreCard(
                            memories = memories,
                            accentColor = themeAccent,
                            onAddMemory = onAddMemory,
                            onDeleteMemory = onDeleteMemory,
                        )
                    }

                    item {
                        VoiceCommandsCheatSheetCard(accentColor = themeAccent)
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SciFiHudBackground(colorTheme: OmniColorTheme) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colorTheme.primary.copy(alpha = 0.12f),
                    colorTheme.secondary.copy(alpha = 0.04f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.5f, h * 0.06f),
                radius = w * 0.85f,
            ),
            radius = w * 0.85f,
            center = Offset(w * 0.5f, h * 0.06f),
        )

        val step = 64.dp.toPx()
        var x = step
        while (x < w) {
            drawLine(
                color = HudPanelBorder.copy(alpha = 0.22f),
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = 1f,
            )
            x += step
        }
        var y = step
        while (y < h) {
            drawLine(
                color = HudPanelBorder.copy(alpha = 0.16f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
            )
            y += step
        }
    }
}

@Composable
private fun OmniHudHeader(
    grantedCount: Int,
    totalCount: Int,
    allGranted: Boolean,
    colorTheme: OmniColorTheme,
    runtimeStatus: OmniRuntimeStatus,
    onWakeOmni: () -> Unit,
    onSleepOmni: () -> Unit,
) {
    val progress by animateFloatAsState(
        targetValue = if (totalCount == 0) 0f else grantedCount.toFloat() / totalCount.toFloat(),
        animationSpec = tween(400),
        label = "perm_progress",
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = DeepSpaceSurface.copy(alpha = 0.92f),
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(
                colors = listOf(colorTheme.primary.copy(alpha = 0.55f), HudPanelBorder),
            ),
        ),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedMiniCore(
                    isActive = runtimeStatus.isServiceRunning,
                    colorTheme = colorTheme,
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OMNI",
                        style = MaterialTheme.typography.displaySmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "AUTONOMOUS JARVIS HUD",
                        style = MaterialTheme.typography.labelMedium,
                        color = colorTheme.primary,
                    )
                }
                RuntimeStateBadge(runtimeStatus = runtimeStatus, colorTheme = colorTheme)
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (allGranted) "ALL CORE PERMISSIONS" else "SYSTEM READINESS",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
                Text(
                    text = if (allGranted) "$grantedCount / $totalCount ONLINE" else "$grantedCount OF $totalCount MODULES",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (allGranted) StatusGranted else colorTheme.primary,
                )
            }

            if (runtimeStatus.detectedMood != UserMood.NEUTRAL) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "EMOTIONAL TELEMETRY • ${runtimeStatus.detectedMood.displayLabel.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = (runtimeStatus.moodColorOverride ?: colorTheme).primary,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = if (allGranted) StatusGranted else colorTheme.primary,
                trackColor = HudPanelBorder,
                strokeCap = StrokeCap.Round,
            )

            AnimatedVisibility(visible = runtimeStatus.isServiceRunning) {
                Column {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianVoid.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, HudPanelBorder),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = runtimeStatus.currentStatusNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorTheme.highlight,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (runtimeStatus.lastHeardText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Heard: \"${runtimeStatus.lastHeardText}\"",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = onWakeOmni,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("wake_core_button"),
                                    border = BorderStroke(1.dp, colorTheme.primary.copy(alpha = 0.6f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = "Wake Omni",
                                        tint = colorTheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Wake", color = colorTheme.primary)
                                }
                                OutlinedButton(
                                    onClick = onSleepOmni,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("sleep_core_button"),
                                    border = BorderStroke(1.dp, HudPanelBorder),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bedtime,
                                        contentDescription = "Shut Off Omni",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Shut Off", color = TextSecondary)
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
private fun AnimatedMiniCore(
    isActive: Boolean,
    colorTheme: OmniColorTheme,
) {
    val transition = rememberInfiniteTransition(label = "mini_core")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 3200 else 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_angle",
    )

    Box(
        modifier = Modifier.size(54.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension * 0.44f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colorTheme.primary.copy(alpha = if (isActive) 0.35f else 0.16f),
                        Color.Transparent,
                    ),
                    center = c,
                    radius = r * 1.25f,
                ),
                radius = r * 1.25f,
                center = c,
            )
            drawArc(
                color = colorTheme.primary,
                startAngle = angle,
                sweepAngle = 110f,
                useCenter = false,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = colorTheme.secondary,
                startAngle = angle + 180f,
                sweepAngle = 110f,
                useCenter = false,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
            )
            drawCircle(
                color = if (isActive) colorTheme.primary else colorTheme.highlight.copy(alpha = 0.7f),
                radius = r * 0.32f,
                center = c,
            )
        }
    }
}

@Composable
private fun RuntimeStateBadge(
    runtimeStatus: OmniRuntimeStatus,
    colorTheme: OmniColorTheme,
) {
    val (label, color) = when {
        !runtimeStatus.isServiceRunning -> "OFFLINE" to TextMuted
        runtimeStatus.visualState == AgentVisualState.SLEEP -> "STANDBY" to colorTheme.primary
        else -> runtimeStatus.visualState.name to StatusGranted
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}

@Composable
private fun SectionHeader(
    label: String,
    trailing: String,
    accentColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
        )
        Text(
            text = trailing,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
        )
    }
}

@Composable
private fun PermissionChecklistCard(
    permission: OmniPermissionStatus,
    accentColor: Color,
    onGrantClick: () -> Unit,
) {
    val borderColor by animateColorAsState(
        targetValue = if (permission.isGranted) StatusGranted.copy(alpha = 0.35f) else HudPanelBorder,
        label = "card_border",
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = HudPanelElevated.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (permission.isGranted) StatusGrantedBg else accentColor.copy(alpha = 0.1f),
                    )
                    .border(
                        1.dp,
                        if (permission.isGranted) StatusGranted.copy(alpha = 0.4f) else accentColor.copy(alpha = 0.25f),
                        RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = permissionIconFor(permission.id),
                    contentDescription = permission.title,
                    tint = if (permission.isGranted) StatusGranted else accentColor,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = permission.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = permission.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusPill(isGranted = permission.isGranted)
                    if (!permission.detailBadge.isNullOrBlank()) {
                        Text(
                            text = permission.detailBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (permission.isGranted) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = StatusGrantedBg,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "${permission.title} Granted",
                            tint = StatusGranted,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            } else {
                Button(
                    onClick = onGrantClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("grant_${permission.id.name.lowercase()}"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = ObsidianVoid,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "Grant",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusPill(isGranted: Boolean) {
    val bg = if (isGranted) StatusGrantedBg else StatusPendingBg
    val fg = if (isGranted) StatusGranted else StatusPending
    val label = if (isGranted) "GRANTED" else "PENDING"
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
        )
    }
}

@Composable
private fun NeuralCoreConfigCard(
    apiKey: String,
    modelName: String,
    voiceLocale: String,
    voiceProfile: OmniVoiceProfile,
    colorTheme: OmniColorTheme,
    isSavedRecently: Boolean,
    onApiKeyChanged: (String) -> Unit,
    onModelNameChanged: (String) -> Unit,
    onVoiceLocaleChanged: (String) -> Unit,
    onVoiceProfileSelected: (OmniVoiceProfile) -> Unit,
    onSaveConfig: () -> Unit,
) {
    var showApiKey by remember { mutableStateOf(false) }
    val accent = colorTheme.primary

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        unfocusedBorderColor = HudPanelBorder,
        focusedLabelColor = accent,
        unfocusedLabelColor = TextSecondary,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        cursorColor = accent,
        focusedContainerColor = ObsidianVoid.copy(alpha = 0.6f),
        unfocusedContainerColor = ObsidianVoid.copy(alpha = 0.45f),
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = HudPanelElevated.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, HudPanelBorder),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gemini_api_key_input"),
                label = { Text("Gemini API Key (Encrypted)") },
                placeholder = { Text("AIza...") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFamily),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = "API Key",
                        tint = accent,
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { showApiKey = !showApiKey },
                        modifier = Modifier.testTag("toggle_api_key_visibility"),
                    ) {
                        Icon(
                            imageVector = if (showApiKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (showApiKey) "Hide API Key" else "Show API Key",
                            tint = TextSecondary,
                        )
                    }
                },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = textFieldColors,
                shape = RoundedCornerShape(12.dp),
            )

            OutlinedTextField(
                value = modelName,
                onValueChange = onModelNameChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gemini_model_input"),
                label = { Text("Gemini Model Name") },
                placeholder = { Text("gemini-2.5-flash") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFamily),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Memory,
                        contentDescription = "Model Name",
                        tint = accent,
                    )
                },
                colors = textFieldColors,
                shape = RoundedCornerShape(12.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RecordVoiceOver,
                        contentDescription = "Voice Persona",
                        tint = accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "VOICE GENDER, AVATAR & EMOTION",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OmniVoiceProfile.entries.forEach { profile ->
                        VoiceProfileOptionCard(
                            profile = profile,
                            selected = voiceProfile == profile,
                            colorTheme = colorTheme,
                            onClick = { onVoiceProfileSelected(profile) },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "SPEECH RECOGNITION LOCALE",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val locales = listOf(
                        "bn-BD" to "Mixed / BN",
                        "en-US" to "English",
                        "bn-IN" to "Bengali IN",
                    )
                    locales.forEach { (code, label) ->
                        val selected = voiceLocale == code
                        FilterChip(
                            selected = selected,
                            onClick = { onVoiceLocaleChanged(code) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("locale_chip_${code.lowercase()}"),
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent.copy(alpha = 0.2f),
                                selectedLabelColor = accent,
                                containerColor = ObsidianVoid.copy(alpha = 0.5f),
                                labelColor = TextSecondary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = HudPanelBorder,
                                selectedBorderColor = accent,
                            ),
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onSaveConfig,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("save_config_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (isSavedRecently) StatusGranted else accent.copy(alpha = 0.7f),
                ),
            ) {
                Icon(
                    imageVector = if (isSavedRecently) Icons.Outlined.CheckCircle else Icons.Outlined.Save,
                    contentDescription = "Save Configuration",
                    tint = if (isSavedRecently) StatusGranted else accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSavedRecently) "Configuration Saved" else "Save Configuration",
                    color = if (isSavedRecently) StatusGranted else accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun VoiceProfileOptionCard(
    profile: OmniVoiceProfile,
    selected: Boolean,
    colorTheme: OmniColorTheme,
    onClick: () -> Unit,
) {
    val accent = if (profile.gender == VoiceGender.MALE) colorTheme.primary else colorTheme.secondary
    val borderColor = if (selected) accent else HudPanelBorder
    val bgColor = if (selected) accent.copy(alpha = 0.13f) else ObsidianVoid.copy(alpha = 0.45f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("voice_profile_${profile.id.lowercase()}"),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.GraphicEq,
                contentDescription = profile.title,
                tint = if (selected) accent else TextMuted,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) TextPrimary else TextSecondary,
                )
                Text(
                    text = profile.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) colorTheme.highlight.copy(alpha = 0.85f) else TextMuted,
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent.copy(alpha = 0.22f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "ACTIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceCommandsCheatSheetCard(accentColor: Color) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = DeepSpaceSurface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, HudPanelBorder),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Voice triggers",
                    tint = accentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "AUTONOMOUS VOICE CAPABILITIES",
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                )
            }
            Text(
                text = "• Zero-Drain Manual Launch: Mic & overlay run only when launched or when an alarm wakes you",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Text(
                text = "• Multi-Day & Recurring Alarms: \"Agami 5 din sokal 7tay amake dakba\" / \"Protidin sokal 7tay\"",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Text(
                text = "• Complete Shutoff: Say \"Stop\", \"Bondho how\", or \"Thamo\" to close mic, Gemini & overlay (0% drain)",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
    }
}

@Composable
private fun LaunchOmniDock(
    isRunning: Boolean,
    allGranted: Boolean,
    accentColor: Color,
    onLaunchOmni: () -> Unit,
    onStopOmni: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = ObsidianVoid.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, HudPanelBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (!isRunning) {
                Button(
                    onClick = onLaunchOmni,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .heightIn(min = 56.dp)
                        .testTag("launch_omni_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = ObsidianVoid,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Launch Omni",
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (allGranted) "Launch Omni" else "Launch Omni Core",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }
            } else {
                Button(
                    onClick = onStopOmni,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp)
                        .heightIn(min = 56.dp)
                        .testTag("shutdown_omni_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StatusAlert.copy(alpha = 0.18f),
                        contentColor = StatusAlert,
                    ),
                    border = BorderStroke(1.dp, StatusAlert.copy(alpha = 0.6f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PowerSettingsNew,
                        contentDescription = "Shutdown Omni",
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Shutdown Omni",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}

private fun permissionIconFor(id: OmniPermissionId): ImageVector = when (id) {
    OmniPermissionId.ACCESSIBILITY -> Icons.Outlined.AccessibilityNew
    OmniPermissionId.OVERLAY -> Icons.Outlined.Layers
    OmniPermissionId.MICROPHONE -> Icons.Outlined.Mic
    OmniPermissionId.CAMERA -> Icons.Outlined.CameraAlt
    OmniPermissionId.CONTACTS -> Icons.Outlined.Contacts
    OmniPermissionId.NOTIFICATIONS -> Icons.Outlined.Notifications
    OmniPermissionId.PHONE_CALLS -> Icons.Outlined.Call
    OmniPermissionId.SYSTEM_SETTINGS_DND -> Icons.Outlined.Tune
    OmniPermissionId.ALL_APPS_VISIBILITY -> Icons.Outlined.Apps
    OmniPermissionId.BATTERY_OPTIMIZATION -> Icons.Outlined.BatterySaver
    OmniPermissionId.LOCATION -> Icons.Outlined.LocationOn
}
