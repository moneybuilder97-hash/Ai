package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.AgentVisualState
import com.example.agent.OmniRuntimeStatus
import com.example.data.HardwareTelemetry
import com.example.data.HeadlineFeedState
import com.example.data.HologramVisualMode
import com.example.data.OmniAppMode
import com.example.data.local.AgentCheckpointEntity
import com.example.data.local.DailyTaskEntity
import com.example.overlay.ParticleGlobeCanvas
import com.example.ui.theme.ArcherGridCyan
import com.example.ui.theme.ArcherPanelSurface
import com.example.ui.theme.ArcherVoidBg
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NodeCyan
import com.example.ui.theme.NodeGreen
import com.example.ui.theme.NodeOrange
import com.example.ui.theme.NodeSilver
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.StatusAlert
import com.example.ui.theme.StatusGranted
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

enum class ArcherSheetType {
    NONE,
    LOG,
    MEMORY,
    CHAT,
    SOUL,
    SETTING,
    HEADLINES,
    TASKS,
    LIVE_CAMERA,
}

@Composable
fun ArcherDashboardScreen(
    uiState: SetupDashboardUiState,
    runtimeStatus: OmniRuntimeStatus,
    telemetry: HardwareTelemetry,
    headlineFeed: HeadlineFeedState,
    todayTasks: List<DailyTaskEntity>,
    activeCheckpoint: AgentCheckpointEntity?,
    activeSheet: ArcherSheetType,
    isAnalyzingVision: Boolean,
    onOpenSheet: (ArcherSheetType) -> Unit,
    onRestartSession: () -> Unit,
    onShareScreenVision: () -> Unit,
    onAppModeSelected: (OmniAppMode) -> Unit,
    onResumeAgentCheckpoint: (AgentCheckpointEntity) -> Unit,
    onDiscardAgentCheckpoint: () -> Unit,
    onHologramModeSelected: (HologramVisualMode) -> Unit,
    onStartOrStopAi: () -> Unit,
    onToggleMic: () -> Unit,
    onFloatMode: () -> Unit,
    onDismissBanner: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val effectiveAccent = (runtimeStatus.moodColorOverride ?: uiState.colorTheme).primary
    val themeAccent by animateColorAsState(targetValue = effectiveAccent, label = "archer_accent")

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
            .background(ArcherVoidBg),
    ) {
        ArcherTechGridBackground(accentColor = themeAccent)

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
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 620.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // ROW 1 — Top Status Header
                    ArcherTopStatusHeader(
                        batteryPercent = telemetry.batteryPercent,
                        isRunning = runtimeStatus.isServiceRunning,
                        accentColor = themeAccent,
                        onRestartSessionClick = onRestartSession,
                        onLogClick = { onOpenSheet(ArcherSheetType.LOG) },
                    )

                    // TOP MODE SWITCHER ([ ASSISTANT ] | [ AGENT ] | [ TEACHER ])
                    OmniTopModeSwitcher(
                        activeMode = uiState.appMode,
                        accentColor = themeAccent,
                        onModeSelected = onAppModeSelected,
                    )

                    // MODE-SPECIFIC HUD PANEL (4-Agent Squad / Human Tutor)
                    when (uiState.appMode) {
                        OmniAppMode.AGENT -> AgentSquadHudCard(
                            squadStates = runtimeStatus.agentSquadStates,
                            activeCheckpoint = activeCheckpoint,
                            accentColor = themeAccent,
                            onResumeCheckpoint = onResumeAgentCheckpoint,
                            onDiscardCheckpoint = onDiscardAgentCheckpoint,
                        )
                        OmniAppMode.TEACHER -> TeacherModeBannerCard(
                            accentColor = themeAccent,
                            onScanHomeworkClick = { onOpenSheet(ArcherSheetType.LIVE_CAMERA) },
                            onAskTutorClick = { onOpenSheet(ArcherSheetType.CHAT) },
                        )
                        OmniAppMode.ASSISTANT -> Unit
                    }

                    // ROW 2 — Vision Action Bar
                    ArcherVisionActionBar(
                        isAnalyzingVision = isAnalyzingVision,
                        accentColor = themeAccent,
                        onLiveCameraClick = { onOpenSheet(ArcherSheetType.LIVE_CAMERA) },
                        onShareScreenClick = onShareScreenVision,
                    )

                    // ROW 3 — Live Transcript Box (ARCHER | YOU)
                    ArcherTranscriptCard(
                        archerText = runtimeStatus.lastSpokenReply,
                        youText = runtimeStatus.lastHeardText,
                        statusNote = runtimeStatus.currentStatusNote,
                        accentColor = themeAccent,
                        onClick = { onOpenSheet(ArcherSheetType.CHAT) },
                    )

                    // ROW 4 — Centerpiece Circuit-Linked Hologram Hub
                    ArcherCircuitHologramHub(
                        uiState = uiState,
                        runtimeStatus = runtimeStatus,
                        accentColor = themeAccent,
                        activeSheet = activeSheet,
                        onOpenSheet = onOpenSheet,
                        onHologramModeSelected = onHologramModeSelected,
                        onStartOrStopAi = onStartOrStopAi,
                        onToggleMic = onToggleMic,
                        onFloatMode = onFloatMode,
                    )

                    // ROW 5 — Bottom Twin Intelligence Cards
                    ArcherBottomTwinCards(
                        headlineFeed = headlineFeed,
                        todayTasks = todayTasks,
                        accentColor = themeAccent,
                        onHeadlinesClick = { onOpenSheet(ArcherSheetType.HEADLINES) },
                        onTasksClick = { onOpenSheet(ArcherSheetType.TASKS) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ArcherTechGridBackground(accentColor: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.11f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.65f, h * 0.56f),
                radius = w * 0.72f,
            ),
            radius = w * 0.72f,
            center = Offset(w * 0.65f, h * 0.56f),
        )

        val step = 28.dp.toPx()
        val gridTop = h * 0.16f
        val gridBottom = h * 0.88f

        var x = step
        while (x < w) {
            drawLine(
                color = ArcherGridCyan.copy(alpha = 0.42f),
                start = Offset(x, gridTop),
                end = Offset(x, gridBottom),
                strokeWidth = 0.8.dp.toPx(),
            )
            x += step
        }

        var y = gridTop
        while (y <= gridBottom) {
            drawLine(
                color = ArcherGridCyan.copy(alpha = 0.34f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 0.8.dp.toPx(),
            )
            y += step
        }
    }
}

@Composable
private fun ArcherTopStatusHeader(
    batteryPercent: Int,
    isRunning: Boolean,
    accentColor: Color,
    onRestartSessionClick: () -> Unit,
    onLogClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Green Circular Restart / Session Reset Icon Button
        Surface(
            onClick = onRestartSessionClick,
            modifier = Modifier
                .size(48.dp)
                .testTag("top_restart_session_button"),
            shape = CircleShape,
            color = StatusGranted.copy(alpha = 0.14f),
            border = BorderStroke(1.2.dp, StatusGranted.copy(alpha = 0.78f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = "Restart Session",
                    tint = StatusGranted,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        // Center Glowing Logo + OMNI AI Title
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ArcherHeaderEmblem(isActive = isRunning, accentColor = accentColor)
            Text(
                text = "OMNI AI",
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                letterSpacing = 2.sp,
                color = TextPrimary,
                maxLines = 1,
            )
        }

        // Right Battery Pill + Green LOG Button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = ArcherPanelSurface,
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = "Battery Level",
                        tint = accentColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "${batteryPercent}%",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = TextPrimary,
                    )
                }
            }

            Surface(
                onClick = onLogClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("top_log_button"),
                shape = RoundedCornerShape(12.dp),
                color = StatusGranted.copy(alpha = 0.16f),
                border = BorderStroke(1.2.dp, StatusGranted.copy(alpha = 0.85f)),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "LOG",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = StatusGranted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArcherHeaderEmblem(isActive: Boolean, accentColor: Color) {
    val transition = rememberInfiniteTransition(label = "archer_emblem")
    val rot by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 2800 else 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "emblem_rot",
    )
    Canvas(modifier = Modifier.size(26.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.44f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accentColor.copy(alpha = 0.45f), Color.Transparent),
                center = c,
                radius = r * 1.4f,
            ),
            radius = r * 1.4f,
            center = c,
        )
        drawArc(
            color = accentColor,
            startAngle = rot,
            sweepAngle = 125f,
            useCenter = false,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
        drawArc(
            color = NodeGreen,
            startAngle = rot + 180f,
            sweepAngle = 125f,
            useCenter = false,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
        drawCircle(
            color = accentColor,
            radius = r * 0.34f,
            center = c,
        )
    }
}

@Composable
private fun ArcherVisionActionBar(
    isAnalyzingVision: Boolean,
    accentColor: Color,
    onLiveCameraClick: () -> Unit,
    onShareScreenClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        VisionBarButton(
            label = "LIVE CAMERA",
            icon = Icons.Outlined.CameraAlt,
            accentColor = accentColor,
            testTag = "live_camera_button",
            modifier = Modifier.weight(1f),
            onClick = onLiveCameraClick,
        )
        VisionBarButton(
            label = if (isAnalyzingVision) "SCANNING..." else "SHARE SCREEN",
            icon = Icons.Outlined.ScreenShare,
            accentColor = NodeGreen,
            testTag = "share_screen_button",
            modifier = Modifier.weight(1f),
            onClick = onShareScreenClick,
        )
    }
}

@Composable
private fun VisionBarButton(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 48.dp)
            .testTag(testTag),
        shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 4.dp, bottomStart = 4.dp),
        color = ArcherPanelSurface.copy(alpha = 0.94f),
        border = BorderStroke(1.1.dp, accentColor.copy(alpha = 0.65f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArcherTranscriptCard(
    archerText: String,
    youText: String,
    statusNote: String,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transcript_card"),
        shape = RoundedCornerShape(14.dp),
        color = ArcherPanelSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, HudPanelBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TRANSCRIPT",
                    fontFamily = OrbitronFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    color = accentColor,
                )
                Text(
                    text = statusNote.uppercase(),
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OMNI",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = accentColor,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = archerText.ifBlank { "Ready for Mubarak Sir..." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (archerText.isBlank()) TextMuted else TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(52.dp)
                        .background(HudPanelBorder),
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "YOU",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = NodeOrange,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = youText.ifBlank { "Tap Mic or START AI..." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (youText.isBlank()) TextMuted else TextPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArcherCircuitHologramHub(
    uiState: SetupDashboardUiState,
    runtimeStatus: OmniRuntimeStatus,
    accentColor: Color,
    activeSheet: ArcherSheetType,
    onOpenSheet: (ArcherSheetType) -> Unit,
    onHologramModeSelected: (HologramVisualMode) -> Unit,
    onStartOrStopAi: () -> Unit,
    onToggleMic: () -> Unit,
    onFloatMode: () -> Unit,
) {
    val nodeColors = listOf(NodeCyan, NodeOrange, NodeGreen, NodeSilver)
    val nodeRightAnchors = remember { mutableStateListOf(Offset.Zero, Offset.Zero, Offset.Zero, Offset.Zero) }
    var hubOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var circleCenter by remember { mutableStateOf(Offset.Zero) }
    var circleRadius by remember { mutableStateOf(0f) }

    val pulseTransition = rememberInfiniteTransition(label = "circuit_pulse")
    val pulseProgress by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_pos",
    )

    val previewState = if (runtimeStatus.isServiceRunning) runtimeStatus.visualState else AgentVisualState.WAKE

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .onGloballyPositioned { coords ->
                hubOriginInRoot = coords.positionInRoot()
            },
    ) {
        // Animated Circuit Traces Canvas connecting the 4 left nodes directly to the circular Hologram Viewport
        Canvas(modifier = Modifier.matchParentSize()) {
            if (circleRadius > 0f) {
                val strokeW = 1.6.dp.toPx()
                val glowW = 4.2.dp.toPx()
                val anchorAnglesDeg = listOf(-145f, -162f, 162f, 145f)

                for (i in 0 until 4) {
                    val start = nodeRightAnchors[i]
                    if (start == Offset.Zero) continue

                    val rad = Math.toRadians(anchorAnglesDeg[i].toDouble())
                    val end = Offset(
                        x = circleCenter.x + (kotlin.math.cos(rad) * circleRadius).toFloat(),
                        y = circleCenter.y + (kotlin.math.sin(rad) * circleRadius).toFloat(),
                    )
                    val dx = (end.x - start.x).coerceAtLeast(12f)
                    val mid1 = Offset(start.x + dx * 0.34f, start.y)
                    val mid2 = Offset(start.x + dx * 0.66f, end.y)

                    val path = Path().apply {
                        moveTo(start.x, start.y)
                        lineTo(mid1.x, mid1.y)
                        lineTo(mid2.x, mid2.y)
                        lineTo(end.x, end.y)
                    }

                    val col = nodeColors[i]
                    drawPath(
                        path = path,
                        color = col.copy(alpha = 0.22f),
                        style = Stroke(width = glowW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    drawPath(
                        path = path,
                        color = col.copy(alpha = 0.82f),
                        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )

                    // Traveling energy pulse along each trace
                    val t = ((pulseProgress + i * 0.25f) % 1f)
                    val pulsePt = samplePolylinePoint(listOf(start, mid1, mid2, end), t)
                    drawCircle(
                        color = col,
                        radius = 3.2.dp.toPx(),
                        center = pulsePt,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Left Column: 4 Stacked Chamfered Tech Nodes
            Column(
                modifier = Modifier.weight(0.37f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TechHubNodeButton(
                    label = "MEMORY",
                    color = NodeCyan,
                    selected = activeSheet == ArcherSheetType.MEMORY,
                    testTag = "node_memory",
                    hubOriginInRoot = hubOriginInRoot,
                    onAnchored = { nodeRightAnchors[0] = it },
                    onClick = { onOpenSheet(ArcherSheetType.MEMORY) },
                )
                TechHubNodeButton(
                    label = "CHAT",
                    color = NodeOrange,
                    selected = activeSheet == ArcherSheetType.CHAT,
                    testTag = "node_chat",
                    hubOriginInRoot = hubOriginInRoot,
                    onAnchored = { nodeRightAnchors[1] = it },
                    onClick = { onOpenSheet(ArcherSheetType.CHAT) },
                )
                TechHubNodeButton(
                    label = "SOUL",
                    color = NodeGreen,
                    selected = activeSheet == ArcherSheetType.SOUL,
                    testTag = "node_soul",
                    hubOriginInRoot = hubOriginInRoot,
                    onAnchored = { nodeRightAnchors[2] = it },
                    onClick = { onOpenSheet(ArcherSheetType.SOUL) },
                )
                TechHubNodeButton(
                    label = "SETTING",
                    color = NodeSilver,
                    selected = activeSheet == ArcherSheetType.SETTING,
                    testTag = "node_setting",
                    hubOriginInRoot = hubOriginInRoot,
                    onAnchored = { nodeRightAnchors[3] = it },
                    onClick = { onOpenSheet(ArcherSheetType.SETTING) },
                )
            }

            // Right Column: [ Orb | Female | Male ] Switcher + Circular Hologram Core + Controls
            Column(
                modifier = Modifier.weight(0.63f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Top 3-way Pill Switcher
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp),
                    color = ArcherPanelSurface,
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.42f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val pills = listOf(
                            HologramVisualMode.ORB to "Orb",
                            HologramVisualMode.FEMALE_AI to "Female",
                            HologramVisualMode.MALE_AI to "Male",
                        )
                        pills.forEach { (mode, title) ->
                            val selected = uiState.hologramMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) accentColor.copy(alpha = 0.22f) else Color.Transparent)
                                    .then(
                                        if (selected) {
                                            Modifier.border(1.dp, accentColor, RoundedCornerShape(999.dp))
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { onHologramModeSelected(mode) }
                                    .testTag("holo_mode_${mode.id.lowercase()}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = title,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.sp,
                                    color = if (selected) accentColor else TextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Circular Dark-Framed Hologram Viewport
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .aspectRatio(1f)
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInRoot()
                            val w = coords.size.width.toFloat()
                            val h = coords.size.height.toFloat()
                            circleCenter = Offset(
                                x = pos.x + w * 0.5f - hubOriginInRoot.x,
                                y = pos.y + h * 0.5f - hubOriginInRoot.y,
                            )
                            circleRadius = w * 0.5f
                        }
                        .clip(CircleShape)
                        .background(Color(0xFF030407))
                        .border(2.dp, accentColor.copy(alpha = 0.78f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    ParticleGlobeCanvas(
                        visualState = previewState,
                        audioLevel = runtimeStatus.audioLevel,
                        voiceGender = uiState.voiceProfile.gender,
                        avatarDisplayMode = uiState.avatarDisplayMode,
                        colorTheme = uiState.colorTheme,
                        hologramMode = uiState.hologramMode,
                        hologramStyle = uiState.hologramStyle,
                        autoMorphEnabled = false,
                        isServiceRunning = runtimeStatus.isServiceRunning,
                        centerYFraction = 0.50f,
                        scaleFraction = 0.36f,
                        showCornerBrackets = false,
                        isCleanViewportBg = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Bottom Controls directly under the circle: [ • START AI ] + Mic + [ FLOAT HUD ]
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val running = runtimeStatus.isServiceRunning
                        val btnBorder = if (running) StatusAlert.copy(alpha = 0.8f) else StatusGranted.copy(alpha = 0.85f)
                        val dotColor = if (running) StatusAlert else StatusGranted

                        Surface(
                            onClick = onStartOrStopAi,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("start_ai_button"),
                            shape = RoundedCornerShape(999.dp),
                            color = dotColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.2.dp, btnBorder),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (running) "STOP AI" else "START AI",
                                    fontFamily = OrbitronFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    letterSpacing = 0.8.sp,
                                    color = TextPrimary,
                                    maxLines = 1,
                                )
                            }
                        }

                        // Circular Mic Button
                        val micActive = !runtimeStatus.isMicMuted && (
                            runtimeStatus.visualState == AgentVisualState.LISTENING ||
                                runtimeStatus.visualState == AgentVisualState.WAKE
                            )
                        Surface(
                            onClick = onToggleMic,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("mic_toggle_button"),
                            shape = CircleShape,
                            color = if (micActive && running) accentColor.copy(alpha = 0.22f) else ArcherPanelSurface,
                            border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.8f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (runtimeStatus.isMicMuted || (running && !micActive)) {
                                        Icons.Rounded.MicOff
                                    } else {
                                        Icons.Rounded.Mic
                                    },
                                    contentDescription = "Toggle Voice Listening",
                                    tint = accentColor,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }
                    }

                    // Dedicated FLOAT HUD Pill Button
                    Surface(
                        onClick = onFloatMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("float_mode_button"),
                        shape = RoundedCornerShape(999.dp),
                        color = NodeCyan.copy(alpha = if (runtimeStatus.isFloatHudVisible) 0.22f else 0.12f),
                        border = BorderStroke(1.1.dp, NodeCyan.copy(alpha = 0.78f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Layers,
                                contentDescription = "Launch Float HUD",
                                tint = NodeCyan,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (runtimeStatus.isFloatHudVisible) "FLOAT HUD ACTIVE" else "FLOAT HUD",
                                fontFamily = OrbitronFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.9.sp,
                                color = NodeCyan,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TechHubNodeButton(
    label: String,
    color: Color,
    selected: Boolean,
    testTag: String,
    hubOriginInRoot: Offset,
    onAnchored: (Offset) -> Unit,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                val rightX = pos.x + coords.size.width - hubOriginInRoot.x
                val midY = pos.y + coords.size.height * 0.5f - hubOriginInRoot.y
                onAnchored(Offset(rightX, midY))
            }
            .testTag(testTag),
        shape = CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp, topEnd = 4.dp, bottomStart = 4.dp),
        color = if (selected) color.copy(alpha = 0.18f) else ArcherPanelSurface.copy(alpha = 0.95f),
        border = BorderStroke(1.2.dp, color.copy(alpha = if (selected) 1f else 0.72f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = label,
                fontFamily = OrbitronFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.9.sp,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArcherBottomTwinCards(
    headlineFeed: HeadlineFeedState,
    todayTasks: List<DailyTaskEntity>,
    accentColor: Color,
    onHeadlinesClick: () -> Unit,
    onTasksClick: () -> Unit,
) {
    val pendingTasks = remember(todayTasks) { todayTasks.filter { !it.isCompleted } }
    val pendingCount = pendingTasks.size

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Left Card: TODAY HEADLINES >
        Surface(
            onClick = onHeadlinesClick,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 108.dp)
                .testTag("today_headlines_card"),
            shape = RoundedCornerShape(14.dp),
            color = ArcherPanelSurface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "TODAY HEADLINES",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open Today Headlines",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }

                when {
                    headlineFeed.isLoading && headlineFeed.headlines.isEmpty() -> {
                        Text(
                            text = "Syncing live AI & tech feed...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 2,
                        )
                    }
                    headlineFeed.headlines.isNotEmpty() -> {
                        headlineFeed.headlines.take(2).forEach { item ->
                            Text(
                                text = "• ${item.title}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = headlineFeed.errorMessage ?: "Tap to load live tech news",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Right Card: TODAY TASKS X left 🔥 >
        Surface(
            onClick = onTasksClick,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 108.dp)
                .testTag("today_tasks_card"),
            shape = RoundedCornerShape(14.dp),
            color = ArcherPanelSurface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, NodeOrange.copy(alpha = 0.50f)),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "TODAY TASKS $pendingCount left 🔥",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        letterSpacing = 0.4.sp,
                        color = NodeOrange,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open Today Tasks",
                        tint = NodeOrange,
                        modifier = Modifier.size(18.dp),
                    )
                }

                if (todayTasks.isEmpty()) {
                    Text(
                        text = "No tasks today yet. Tap to add or ask ARCHER.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    val previewList = if (pendingTasks.isNotEmpty()) pendingTasks else todayTasks
                    previewList.take(2).forEach { task ->
                        Text(
                            text = if (task.isCompleted) "✓ ${task.title}" else "○ ${task.title}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = if (task.isCompleted) TextMuted else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun samplePolylinePoint(points: List<Offset>, progress: Float): Offset {
    if (points.size < 2) return points.firstOrNull() ?: Offset.Zero
    val lengths = FloatArray(points.size - 1)
    var total = 0f
    for (i in 0 until points.size - 1) {
        val dx = points[i + 1].x - points[i].x
        val dy = points[i + 1].y - points[i].y
        val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        lengths[i] = len
        total += len
    }
    if (total <= 0.001f) return points.first()
    var remaining = progress.coerceIn(0f, 1f) * total
    for (i in lengths.indices) {
        val seg = lengths[i]
        if (remaining <= seg || i == lengths.lastIndex) {
            val frac = if (seg <= 0.001f) 0f else (remaining / seg).coerceIn(0f, 1f)
            return Offset(
                x = points[i].x + (points[i + 1].x - points[i].x) * frac,
                y = points[i].y + (points[i + 1].y - points[i].y) * frac,
            )
        }
        remaining -= seg
    }
    return points.last()
}
