package com.example.overlay

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.agent.AgentVisualState
import com.example.agent.OmniRuntimeState
import com.example.data.OmniColorTheme
import com.example.data.SecureConfigStore
import com.example.service.OmniVoiceService
import com.example.ui.theme.ArcherPanelSurface
import com.example.ui.theme.ArcherVoidBg
import com.example.ui.theme.HudPanelBorder
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.OrbitronFamily
import com.example.ui.theme.StatusAlert
import com.example.ui.theme.StatusGranted
import com.example.ui.theme.StatusPending
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

class OverlayService(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val configStore = SecureConfigStore(context)
    private var composeView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var windowLayoutParams: WindowManager.LayoutParams? = null
    private var isMinimized by mutableStateOf(false)

    fun show() {
        if (composeView != null) {
            isMinimized = false
            OmniRuntimeState.updateFloatHudVisible(true)
            return
        }
        if (!Settings.canDrawOverlays(context)) return

        isMinimized = false
        val owner = OverlayLifecycleOwner().apply { onCreate() }
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 28
            y = 160
        }

        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val status by OmniRuntimeState.status.collectAsState()
                val config by configStore.config.collectAsState()
                val effectiveTheme = status.moodColorOverride ?: config.colorTheme
                val isLoopActive = status.isServiceRunning && status.visualState != AgentVisualState.SLEEP

                FloatingVoiceHudContent(
                    isMinimized = isMinimized,
                    visualState = status.visualState,
                    audioLevel = status.audioLevel,
                    isLoopActive = isLoopActive,
                    isMicMuted = status.isMicMuted,
                    statusText = when {
                        status.isMicMuted -> "Muted"
                        status.currentStatusNote.isNotBlank() -> status.currentStatusNote
                        isLoopActive -> "Listening..."
                        else -> "Standby"
                    },
                    colorTheme = effectiveTheme,
                    liveActivityText = status.liveActivityText.ifBlank { status.currentStatusNote },
                    onDragBy = { dx, dy ->
                        val p = windowLayoutParams ?: return@FloatingVoiceHudContent
                        p.x += dx.roundToInt()
                        p.y += dy.roundToInt()
                        runCatching { windowManager.updateViewLayout(this, p) }
                    },
                    onToggleAiLoop = { dispatchServiceAction(OmniVoiceService.ACTION_TOGGLE_AI_LOOP) },
                    onToggleMute = { dispatchServiceAction(OmniVoiceService.ACTION_TOGGLE_MUTE) },
                    onMinimize = { isMinimized = true },
                    onRestoreFromBubble = { isMinimized = false },
                    onTerminate = { dispatchServiceAction(OmniVoiceService.ACTION_STOP_SERVICE) },
                    hologramContent = {
                        ParticleGlobeCanvas(
                            visualState = status.visualState,
                            audioLevel = status.audioLevel,
                            voiceGender = config.voiceProfile.gender,
                            avatarDisplayMode = config.avatarDisplayMode,
                            colorTheme = effectiveTheme,
                            hologramMode = config.hologramMode,
                            hologramStyle = config.hologramStyle,
                            autoMorphEnabled = config.autoAnimationMorph,
                            isServiceRunning = status.isServiceRunning,
                            centerYFraction = 0.50f,
                            scaleFraction = 0.38f,
                            isCleanViewportBg = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                )
            }
        }

        runCatching {
            windowManager.addView(view, params)
            composeView = view
            lifecycleOwner = owner
            windowLayoutParams = params
            OmniRuntimeState.updateFloatHudVisible(true)
        }.onFailure {
            owner.onDestroy()
        }
    }

    fun hide() {
        val view = composeView
        if (view != null) {
            runCatching { windowManager.removeView(view) }
        }
        composeView = null
        windowLayoutParams = null
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        isMinimized = false
        OmniRuntimeState.updateFloatHudVisible(false)
    }

    private fun dispatchServiceAction(action: String) {
        val intent = Intent(context, OmniVoiceService::class.java).setAction(action)
        runCatching { context.startService(intent) }
    }
}

@Composable
private fun FloatingVoiceHudContent(
    isMinimized: Boolean,
    visualState: AgentVisualState,
    audioLevel: Float,
    isLoopActive: Boolean,
    isMicMuted: Boolean,
    statusText: String,
    colorTheme: OmniColorTheme,
    liveActivityText: String = "",
    onDragBy: (Float, Float) -> Unit,
    onToggleAiLoop: () -> Unit,
    onToggleMute: () -> Unit,
    onMinimize: () -> Unit,
    onRestoreFromBubble: () -> Unit,
    onTerminate: () -> Unit,
    hologramContent: @Composable () -> Unit,
) {
    val accent = colorTheme.primary
    if (isMinimized) {
        Surface(
            modifier = Modifier
                .size(68.dp)
                .testTag("float_hud_bubble")
                .semantics { contentDescription = "Restore OMNI Floating Voice HUD" }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onDragBy(dragAmount.x, dragAmount.y)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { onRestoreFromBubble() }
                },
            shape = CircleShape,
            color = ArcherVoidBg.copy(alpha = 0.94f),
            border = BorderStroke(2.dp, if (isMicMuted) StatusPending else accent),
            shadowElevation = 10.dp,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                hologramContent()
            }
        }
        return
    }

    Surface(
        modifier = Modifier
            .width(236.dp)
            .testTag("float_hud_card")
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDragBy(dragAmount.x, dragAmount.y)
                }
            },
        shape = RoundedCornerShape(20.dp),
        color = ArcherVoidBg.copy(alpha = 0.95f),
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.78f)),
        shadowElevation = 14.dp,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                color = when {
                                    isMicMuted -> StatusPending
                                    isLoopActive -> StatusGranted
                                    else -> TextSecondary
                                },
                                shape = CircleShape,
                            ),
                    )
                    Text(
                        text = "OMNI HUD",
                        fontFamily = OrbitronFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                        color = accent,
                    )
                }
                Text(
                    text = "DRAG",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    color = TextSecondary,
                )
            }

            Box(
                modifier = Modifier
                    .size(116.dp)
                    .clip(CircleShape)
                    .background(ArcherPanelSurface),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(1.5.dp, accent.copy(alpha = if (audioLevel > 0.1f) 0.95f else 0.5f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        hologramContent()
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = ArcherPanelSurface,
                border = BorderStroke(1.dp, HudPanelBorder),
            ) {
                Text(
                    text = statusText,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    color = if (isMicMuted) StatusPending else colorTheme.highlight,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Live mini-window feed: what OMNI is doing in the app underneath
            // (current step/action/package + Sir's queued mid-task work).
            if (liveActivityText.isNotBlank()) {
                Text(
                    text = "▶ $liveActivityText",
                    modifier = Modifier.fillMaxWidth(),
                    color = colorTheme.highlight,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FloatHudActionButton(
                    label = if (isLoopActive) "Stop AI" else "Start AI",
                    icon = if (isLoopActive) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                    tint = if (isLoopActive) StatusGranted else accent,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("float_hud_start_ai_button"),
                    onClick = onToggleAiLoop,
                )
                FloatHudActionButton(
                    label = if (isMicMuted) "Unmute" else "Mute",
                    icon = if (isMicMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                    tint = if (isMicMuted) StatusPending else accent,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("float_hud_mute_button"),
                    onClick = onToggleMute,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FloatHudActionButton(
                    label = "Minimize",
                    icon = Icons.Outlined.CloseFullscreen,
                    tint = TextPrimary,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("float_hud_minimize_button"),
                    onClick = onMinimize,
                )
                FloatHudActionButton(
                    label = "Terminate",
                    icon = Icons.Outlined.PowerSettingsNew,
                    tint = StatusAlert,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("float_hud_terminate_button"),
                    onClick = onTerminate,
                )
            }
        }
    }
}

@Composable
private fun FloatHudActionButton(
    label: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.7f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = ArcherPanelSurface.copy(alpha = 0.9f),
            contentColor = tint,
        ),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(15.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
