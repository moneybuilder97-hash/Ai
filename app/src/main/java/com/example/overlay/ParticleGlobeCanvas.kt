package com.example.overlay

import android.graphics.BlurMaskFilter
import android.graphics.Paint as NativePaint
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.agent.AgentVisualState
import com.example.data.HologramAvatarDisplayMode
import com.example.data.HologramStyle
import com.example.data.HologramVisualMode
import com.example.data.OmniColorTheme
import com.example.data.VoiceGender
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

internal const val ORB_PARTICLE_COUNT = 640
private const val MIST_PARTICLE_COUNT = 48

private val PitchBlackBg = Color(0xFF020506)
private val OrbGridBg = Color(0xFF040A0C)
private val OrbGridLine = Color(0xFF0D2E35)
private val OrbRingCyan = Color(0xFF1A8C9C)
private val HoloCyan = Color(0xFF00F0FF)
private val HoloAqua = Color(0xFF38BDF8)
private val HoloGold = Color(0xFFF59E0B)
private val HoloMagenta = Color(0xFFF43F5E)
private val HoloEmerald = Color(0xFF10B981)

internal val HOLO_ORB_PALETTE = listOf(
    HoloCyan,
    HoloGold,
    HoloMagenta,
    HoloEmerald,
    HoloAqua,
)

enum class MorphOrbShape {
    SPHERE,
    SPIRAL_GALAXY,
    DNA_HELIX,
    PULSING_TORUS,
    SOUNDWAVE_BLOSSOM,
}

internal data class OrbParticle(
    val index: Int,
    val normIndex: Float,
    val theta: Float,
    val phi: Float,
    val shellScale: Float,
    val speed: Float,
    val phase: Float,
    val sizePx: Float,
    val primaryColor: Color,
    val secondaryColor: Color,
    val isHaloDot: Boolean,
)

internal data class Vec3(
    val x: Float,
    val y: Float,
    val z: Float,
)

private data class MistMote(
    val xFrac: Float,
    val yFrac: Float,
    val speed: Float,
    val phase: Float,
    val radiusPx: Float,
)

private class OrbPaintCache {
    val fillPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        style = NativePaint.Style.FILL
    }
    val glowPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        style = NativePaint.Style.FILL
    }
    private var lastBlurR = -1f
    private var blurFilter: BlurMaskFilter? = null

    fun glowBlur(radius: Float): BlurMaskFilter {
        val r = radius.coerceAtLeast(1.5f)
        if (blurFilter == null || abs(r - lastBlurR) > 0.6f) {
            lastBlurR = r
            blurFilter = BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL)
        }
        return blurFilter!!
    }
}

@Composable
fun ParticleGlobeCanvas(
    visualState: AgentVisualState,
    audioLevel: Float,
    voiceGender: VoiceGender = VoiceGender.MALE,
    avatarDisplayMode: HologramAvatarDisplayMode = HologramAvatarDisplayMode.MALE_ONLY,
    colorTheme: OmniColorTheme = OmniColorTheme.JARVIS_CYAN,
    hologramMode: HologramVisualMode = HologramVisualMode.ORB,
    hologramStyle: HologramStyle = HologramStyle.ARC_REACTOR,
    autoMorphEnabled: Boolean = false,
    isServiceRunning: Boolean = true,
    centerYFraction: Float = 0.74f,
    scaleFraction: Float = 0.21f,
    showCornerBrackets: Boolean = false,
    isCleanViewportBg: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val orbParticles = remember { buildOrbParticles(ORB_PARTICLE_COUNT) }
    val mistMotes = remember { buildMistMotes(MIST_PARTICLE_COUNT) }
    val orbCache = remember { OrbPaintCache() }
    val projectedDepth = remember(orbParticles.size) { FloatArray(orbParticles.size) }
    val projectedX = remember(orbParticles.size) { FloatArray(orbParticles.size) }
    val projectedY = remember(orbParticles.size) { FloatArray(orbParticles.size) }
    val projectedColor = remember(orbParticles.size) { IntArray(orbParticles.size) }
    val projectedRadius = remember(orbParticles.size) { FloatArray(orbParticles.size) }
    val drawOrder = remember(orbParticles.size) { IntArray(orbParticles.size) { it } }

    val shaderController = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PortraitFacialShaderController()
        } else {
            null
        }
    }

    val latestVisualState by rememberUpdatedState(visualState)
    val latestAudioLevel by rememberUpdatedState(audioLevel)

    var frameTimeSec by remember { mutableFloatStateOf(0f) }
    var wakeProgress by remember { mutableFloatStateOf(if (visualState == AgentVisualState.SLEEP) 0f else 1f) }
    var smoothedAudio by remember { mutableFloatStateOf(0f) }
    var mouthOpen by remember { mutableFloatStateOf(0f) }
    var jawOpen by remember { mutableFloatStateOf(0f) }
    var lipSpread by remember { mutableFloatStateOf(0f) }
    var speakGlow by remember { mutableFloatStateOf(0f) }
    var blinkAmount by remember { mutableFloatStateOf(0f) }
    var lastFrameNanos by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        val blinkRng = Random(7331)
        var nextBlinkCountdown = 2.2f + blinkRng.nextFloat() * 2.4f
        var blinkElapsed = -1f

        while (true) {
            withFrameNanos { now ->
                val dt = if (lastFrameNanos == 0L) {
                    0.016f
                } else {
                    ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                }
                lastFrameNanos = now
                frameTimeSec += dt

                val curState = latestVisualState
                val curAudio = latestAudioLevel

                val targetWake = if (curState == AgentVisualState.SLEEP) 0f else 1f
                val wakeSpeed = if (targetWake > wakeProgress) 4.2f else 4.8f
                wakeProgress += (targetWake - wakeProgress) * (wakeSpeed * dt).coerceAtMost(1f)

                val targetAudio = when (curState) {
                    AgentVisualState.SLEEP -> 0f
                    AgentVisualState.WAKE -> 0.08f
                    AgentVisualState.THINKING -> 0.32f + 0.14f * sin(frameTimeSec * 5.2f)
                    AgentVisualState.EXECUTING -> 0.48f + 0.20f * sin(frameTimeSec * 7.2f)
                    AgentVisualState.LISTENING, AgentVisualState.SPEAKING -> curAudio.coerceIn(0.10f, 1f)
                }
                val audioSmooth = if (targetAudio > smoothedAudio) 14f else 6.5f
                smoothedAudio += (targetAudio - smoothedAudio) * (audioSmooth * dt).coerceAtMost(1f)

                // Strictly speech-only Lip-Sync & Jaw/Cheek Articulation (100% still & closed when silent/idle)
                val isSpeaking = curState == AgentVisualState.SPEAKING || (curAudio > 0.12f && smoothedAudio > 0.10f)
                if (isSpeaking) {
                    val speechEnergy = ((curAudio - 0.09f) / 0.68f).coerceIn(0f, 1f)
                    val shapedEnergy = sqrt(speechEnergy)
                    val syllableWave = 0.78f + 0.22f * sin(frameTimeSec * 14.5f) * cos(frameTimeSec * 8.7f)
                    val targetMouth = (shapedEnergy * syllableWave).coerceIn(0f, 0.94f)
                    val targetJaw = (shapedEnergy * (0.72f + 0.18f * sin(frameTimeSec * 9.8f))).coerceIn(0f, 0.88f)
                    val targetSpread = (0.28f * sin(frameTimeSec * 11.2f) * shapedEnergy).coerceIn(-0.30f, 0.30f)
                    val targetSpeakGlow = (0.20f + 0.76f * shapedEnergy).coerceIn(0f, 1f)

                    val mouthSmooth = if (targetMouth > mouthOpen) 24f else 16f
                    mouthOpen += (targetMouth - mouthOpen) * (mouthSmooth * dt).coerceAtMost(1f)
                    val jawSmooth = if (targetJaw > jawOpen) 16f else 11f
                    jawOpen += (targetJaw - jawOpen) * (jawSmooth * dt).coerceAtMost(1f)
                    lipSpread += (targetSpread - lipSpread) * (14f * dt).coerceAtMost(1f)
                    val glowSmooth = if (targetSpeakGlow > speakGlow) 16f else 10f
                    speakGlow += (targetSpeakGlow - speakGlow) * (glowSmooth * dt).coerceAtMost(1f)
                } else {
                    mouthOpen = if (mouthOpen < 0.004f) 0f else mouthOpen + (0f - mouthOpen) * (22f * dt).coerceAtMost(1f)
                    jawOpen = if (jawOpen < 0.004f) 0f else jawOpen + (0f - jawOpen) * (18f * dt).coerceAtMost(1f)
                    lipSpread = if (abs(lipSpread) < 0.004f) 0f else lipSpread + (0f - lipSpread) * (20f * dt).coerceAtMost(1f)
                    speakGlow = if (speakGlow < 0.004f) 0f else speakGlow + (0f - speakGlow) * (14f * dt).coerceAtMost(1f)
                }

                // Lively Natural Human Eye Blinking once every 1.5 to 2.0 seconds (110ms crisp blink)
                if (curState == AgentVisualState.SLEEP) {
                    blinkElapsed = -1f
                    blinkAmount = 0f
                } else if (blinkElapsed < 0f) {
                    nextBlinkCountdown -= dt
                    if (nextBlinkCountdown <= 0f) {
                        blinkElapsed = 0f
                        nextBlinkCountdown = 2.2f + blinkRng.nextFloat() * 2.4f
                    }
                    blinkAmount = 0f
                } else {
                    blinkElapsed += dt
                    val blinkDuration = 0.170f
                    if (blinkElapsed >= blinkDuration) {
                        blinkElapsed = -1f
                        blinkAmount = 0f
                    } else {
                        val p = (blinkElapsed / blinkDuration).coerceIn(0f, 1f)
                        blinkAmount = when {
                            p < 0.40f -> sin((p / 0.40f) * (PI.toFloat() * 0.5f))
                            p < 0.52f -> 1f
                            else -> cos(((p - 0.52f) / 0.48f) * (PI.toFloat() * 0.5f))
                        }.coerceIn(0f, 1f)
                    }
                }
            }
        }
    }

    val isSpeakingOrListening = visualState == AgentVisualState.SPEAKING ||
        visualState == AgentVisualState.LISTENING ||
        smoothedAudio > 0.15f

    val orbBgColor = if (hologramMode == HologramVisualMode.ORB) OrbGridBg else PitchBlackBg
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (isCleanViewportBg) Modifier.background(orbBgColor) else Modifier,
            ),
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val minDimPx = minOf(widthPx, heightPx)

        val activeWake = wakeProgress.coerceIn(0f, 1f)
        val audioBoost = smoothedAudio.coerceIn(0f, 1f)

        when (hologramMode) {
            HologramVisualMode.ORB -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerX = size.width * 0.5f
                    val centerY = size.height * centerYFraction
                    val minDim = minOf(size.width, size.height)
                    // Sized so both concentric horizontal orbital rings (1.50x sphere radius) fit cleanly inside the circle
                    val orbRadius = if (isCleanViewportBg) {
                        minDim * minOf(scaleFraction, 0.295f)
                    } else {
                        minDim * minOf(scaleFraction, 0.29f)
                    }

                    if (isCleanViewportBg) {
                        drawOrbTechGridBackdrop()
                    }

                    drawMorphingParticleOrb(
                        centerX = centerX,
                        centerY = centerY,
                        orbRadius = orbRadius,
                        sleepLineY = size.height - (size.height * 0.025f).coerceIn(16f, 40f),
                        timeSec = frameTimeSec,
                        wake = activeWake,
                        audio = audioBoost,
                        visualState = visualState,
                        isVoiceActive = isSpeakingOrListening,
                        particles = orbParticles,
                        cache = orbCache,
                        projectedX = projectedX,
                        projectedY = projectedY,
                        projectedDepth = projectedDepth,
                        projectedColor = projectedColor,
                        projectedRadius = projectedRadius,
                        drawOrder = drawOrder,
                    )

                    if (showCornerBrackets) {
                        drawHoloCornerBrackets(
                            alpha = 0.65f + 0.25f * audioBoost,
                            color = HoloCyan,
                        )
                    }
                }
            }

            HologramVisualMode.FEMALE_AI, HologramVisualMode.MALE_AI -> {
                val isFemale = hologramMode == HologramVisualMode.FEMALE_AI
                val drawableRes = if (isFemale) {
                    R.drawable.img_aria_hologram_exact_1797591988252
                } else {
                    R.drawable.img_archer_hologram_exact_1797591985320
                }
                val facialRig = if (isFemale) AriaFacialRig else ArcherFacialRig
                val contentDesc = stringResource(
                    if (isFemale) R.string.cd_aria_hologram_portrait else R.string.cd_archer_hologram_portrait,
                )

                val breathPhase = frameTimeSec * 1.52f
                val breathWave = (0.85f * sin(breathPhase) + 0.15f * sin(breathPhase * 2f - 0.6f)).coerceIn(-1f, 1f)
                val pulseGlowAlpha = (0.14f + 0.10f * ((breathWave + 1f) * 0.5f) + 0.34f * audioBoost) * activeWake

                if (isCleanViewportBg) {
                    var fullImageSize by remember { mutableStateOf(IntSize.Zero) }

                    // Clean Full-Viewport Photorealistic Bust Presentation (HUD & Wake Screen)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PitchBlackBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Subtle breathing cyan aura behind portrait
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = minOf(size.width, size.height) * (0.52f + 0.10f * audioBoost)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        HoloCyan.copy(alpha = (pulseGlowAlpha * 0.85f).coerceIn(0f, 1f)),
                                        HoloAqua.copy(alpha = (pulseGlowAlpha * 0.42f).coerceIn(0f, 1f)),
                                        Color.Transparent,
                                    ),
                                    center = Offset(size.width * 0.5f, size.height * 0.48f),
                                    radius = r,
                                ),
                                radius = r,
                                center = Offset(size.width * 0.5f, size.height * 0.48f),
                            )
                        }

                        // Exact 1:1 Hologram Bust with AGSL Lip-Sync, Fast Eye Blinking, Hair Breeze & Chest Breathing
                        Image(
                            painter = painterResource(id = drawableRes),
                            contentDescription = contentDesc,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { fullImageSize = it }
                                .graphicsLayer {
                                    alpha = (0.35f + 0.65f * activeWake).coerceIn(0f, 1f)
                                    // Barely-there living sway + breathing drift (Female & Male alike)
                                    rotationZ = (sin(frameTimeSec * 0.45f) * 0.006f + sin(frameTimeSec * 0.23f + 1.7f) * 0.004f) * 57.29578f * activeWake
                                    translationY = breathWave * 1.6f * activeWake
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderController != null) {
                                        val w = fullImageSize.width.toFloat()
                                        val h = fullImageSize.height.toFloat()
                                        val side = maxOf(w, h)
                                        val originX = (w - side) * 0.5f
                                        val originY = (h - side) * 0.5f
                                        renderEffect = shaderController.buildRenderEffect(
                                            nodeWidthPx = w,
                                            nodeHeightPx = h,
                                            imageOriginX = originX,
                                            imageOriginY = originY,
                                            imageWidthPx = side,
                                            imageHeightPx = side,
                                            timeSec = frameTimeSec,
                                            mouthOpen = mouthOpen,
                                            jawOpen = jawOpen,
                                            lipSpread = lipSpread,
                                            speakGlow = speakGlow,
                                            blinkAmount = blinkAmount,
                                            breathAmount = breathWave,
                                            rig = facialRig,
                                        )
                                    }
                                },
                        )

                        // Audio-reactive ethereal cyan shimmer + seamless edge blend into #020506 + corner brackets
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            if (isSpeakingOrListening) {
                                val shimmerR = minOf(size.width, size.height) * 0.45f
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            HoloCyan.copy(alpha = (0.14f * audioBoost).coerceIn(0f, 1f)),
                                            Color.Transparent,
                                        ),
                                        center = Offset(size.width * 0.5f, size.height * 0.46f),
                                        radius = shimmerR,
                                    ),
                                    radius = shimmerR,
                                    center = Offset(size.width * 0.5f, size.height * 0.46f),
                                    blendMode = BlendMode.Screen,
                                )
                            }

                            drawAmbientMistMotes(
                                motes = mistMotes,
                                centerX = size.width * 0.5f,
                                centerY = size.height * 0.5f,
                                spreadX = size.width * 0.36f,
                                spreadY = size.height * 0.40f,
                                timeSec = frameTimeSec,
                                alpha = (0.28f + 0.36f * audioBoost) * activeWake,
                            )

                            // Smooth edge vignette blending into pitch-black #020506
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0.66f to Color.Transparent,
                                    0.92f to PitchBlackBg.copy(alpha = 0.68f),
                                    1.0f to PitchBlackBg,
                                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                                    radius = maxOf(size.width, size.height) * 0.58f,
                                ),
                                radius = maxOf(size.width, size.height) * 0.58f,
                                center = Offset(size.width * 0.5f, size.height * 0.5f),
                            )

                            if (showCornerBrackets) {
                                drawHoloCornerBrackets(
                                    alpha = 0.68f + 0.28f * audioBoost,
                                    color = HoloCyan,
                                )
                            }
                        }
                    }
                } else {
                    // Compact Floating Medallion Portrait when overlaid over other apps (non-blocking)
                    if (activeWake > 0.08f) {
                        val medallionSizePx = (minDimPx * scaleFraction * 2.25f).coerceAtLeast(120f)
                        val medallionSizeDp = with(density) { medallionSizePx.toDp() }
                        val anchorX = (widthPx * 0.5f - medallionSizePx * 0.5f).roundToInt()
                        val anchorY = (heightPx * centerYFraction - medallionSizePx * 0.5f).roundToInt()

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(anchorX, anchorY) }
                                .size(medallionSizeDp)
                                .alpha(activeWake),
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val r = size.minDimension * (0.58f + 0.14f * audioBoost)
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            HoloCyan.copy(alpha = (pulseGlowAlpha * 0.9f).coerceIn(0f, 1f)),
                                            Color.Transparent,
                                        ),
                                        center = center,
                                        radius = r,
                                    ),
                                    radius = r,
                                    center = center,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize(0.86f)
                                    .clip(CircleShape)
                                    .background(PitchBlackBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                var medallionImageSize by remember { mutableStateOf(IntSize.Zero) }

                                Image(
                                    painter = painterResource(id = drawableRes),
                                    contentDescription = contentDesc,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .onSizeChanged { medallionImageSize = it }
                                        .graphicsLayer {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shaderController != null) {
                                                val w = medallionImageSize.width.toFloat()
                                                val h = medallionImageSize.height.toFloat()
                                                val side = maxOf(w, h)
                                                val originX = (w - side) * 0.5f
                                                val originY = (h - side) * 0.5f
                                                renderEffect = shaderController.buildRenderEffect(
                                                    nodeWidthPx = w,
                                                    nodeHeightPx = h,
                                                    imageOriginX = originX,
                                                    imageOriginY = originY,
                                                    imageWidthPx = side,
                                                    imageHeightPx = side,
                                                    timeSec = frameTimeSec,
                                                    mouthOpen = mouthOpen,
                                                    jawOpen = jawOpen,
                                                    lipSpread = lipSpread,
                                                    speakGlow = speakGlow,
                                                    blinkAmount = blinkAmount,
                                                    breathAmount = breathWave,
                                                    rig = facialRig,
                                                )
                                            }
                                        },
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            0.68f to Color.Transparent,
                                            0.96f to PitchBlackBg.copy(alpha = 0.85f),
                                            1.0f to PitchBlackBg,
                                        ),
                                    )
                                }
                            }

                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(
                                    color = HoloCyan.copy(alpha = (0.45f + 0.40f * audioBoost).coerceIn(0f, 1f)),
                                    radius = size.minDimension * 0.43f,
                                    style = Stroke(width = 1.6.dp.toPx()),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Subtle dark-teal/cyan tech grid backdrop matching the exact reference Orb visual.
 */
private fun DrawScope.drawOrbTechGridBackdrop() {
    drawRect(color = OrbGridBg)
    val cellPx = (size.minDimension / 7.5f).coerceAtLeast(18.dp.toPx())
    val strokeW = 0.85.dp.toPx()
    val lineColor = OrbGridLine.copy(alpha = 0.62f)

    // Center-aligned grid so vertical/horizontal crosshairs bisect the sphere symmetrically
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f

    var x = cx % cellPx
    while (x < size.width) {
        drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = strokeW)
        x += cellPx
    }
    var y = cy % cellPx
    while (y < size.height) {
        drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = strokeW)
        y += cellPx
    }
}

/**
 * Draws either the back half (top arc behind the sphere) or front half (bottom arc in front of the sphere)
 * of the two ultra-thin concentric translucent dark-cyan elliptical orbital rings.
 */
private fun DrawScope.drawOrbitalRingsHalf(
    center: Offset,
    baseRadius: Float,
    wake: Float,
    audio: Float,
    tiltDegrees: Float,
    isFrontHalf: Boolean,
) {
    val startAngle = if (isFrontHalf) 0f else 180f
    val innerRx = baseRadius * (1.23f + 0.03f * audio)
    val innerRy = innerRx * 0.34f
    val outerRx = baseRadius * (1.49f + 0.04f * audio)
    val outerRy = outerRx * 0.34f
    val strokeW = (0.95.dp.toPx() + 0.25.dp.toPx() * audio).coerceAtLeast(1f)

    val innerAlpha = ((if (isFrontHalf) 0.34f else 0.22f) + 0.16f * audio) * wake
    val outerAlpha = ((if (isFrontHalf) 0.44f else 0.28f) + 0.18f * audio) * wake

    withTransform({
        rotate(degrees = tiltDegrees, pivot = center)
    }) {
        drawArc(
            color = OrbRingCyan.copy(alpha = innerAlpha.coerceIn(0f, 0.85f)),
            startAngle = startAngle,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(center.x - innerRx, center.y - innerRy),
            size = Size(innerRx * 2f, innerRy * 2f),
            style = Stroke(width = strokeW),
        )
        drawArc(
            color = OrbRingCyan.copy(alpha = outerAlpha.coerceIn(0f, 0.90f)),
            startAngle = startAngle,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(center.x - outerRx, center.y - outerRy),
            size = Size(outerRx * 2f, outerRy * 2f),
            style = Stroke(width = strokeW),
        )
    }
}

/**
 * Exact 1:1 3D Multi-Color Particle Constellation Orb (640 crisp glowing micro-dots):
 * - Pure hollow-shell sphere with crisp rim clustering & realistic front/back depth shading.
 * - Surrounded by two concentric ultra-thin dark-cyan horizontal elliptical orbital rings with 3D front/back layering.
 * - Rotates smoothly on idle, and pulses/expands/morphs dynamically when listening or speaking.
 */
private fun DrawScope.drawMorphingParticleOrb(
    centerX: Float,
    centerY: Float,
    orbRadius: Float,
    sleepLineY: Float,
    timeSec: Float,
    wake: Float,
    audio: Float,
    visualState: AgentVisualState,
    isVoiceActive: Boolean,
    particles: List<OrbParticle>,
    cache: OrbPaintCache,
    projectedX: FloatArray,
    projectedY: FloatArray,
    projectedDepth: FloatArray,
    projectedColor: IntArray,
    projectedRadius: FloatArray,
    drawOrder: IntArray,
) {
    val cy = sleepLineY + (centerY - sleepLineY) * wake
    val breathe = sin(timeSec * 1.45f)
    val baseRadius = orbRadius * (0.42f + 0.58f * wake) * (1f + 0.018f * breathe + 0.075f * audio)
    val center = Offset(centerX, cy)
    val ringTiltDeg = sin(timeSec * 0.34f) * 1.8f

    // Ultra-subtle dark-cyan glow behind sphere only when voice is active (keeps idle background 100% crisp like reference)
    if (audio > 0.14f) {
        val haloR = baseRadius * (1.28f + 0.14f * audio)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    HoloCyan.copy(alpha = ((audio - 0.14f) * 0.14f * wake).coerceIn(0f, 0.12f)),
                    Color.Transparent,
                ),
                center = center,
                radius = haloR,
            ),
            radius = haloR,
            center = center,
        )
    }

    // 1. Draw BACK half of both concentric horizontal orbital rings behind the particle sphere
    drawOrbitalRingsHalf(
        center = center,
        baseRadius = baseRadius,
        wake = wake,
        audio = audio,
        tiltDegrees = ringTiltDeg,
        isFrontHalf = false,
    )

    // 2. Compute 3D dot coordinates: exact hollow SPHERE on idle, smooth dynamic morph when listening/speaking
    val voiceMorphWeight = if (isVoiceActive) {
        ((audio - 0.16f) / 0.55f).coerceIn(0f, 0.85f)
    } else {
        0f
    }
    val shapes = MorphOrbShape.entries
    val morphCycle = timeSec * 0.28f
    val secondaryShapeIdx = 1 + (floor(morphCycle).toInt().mod(shapes.size - 1))
    val secondaryShape = shapes[secondaryShapeIdx]

    val spinRate = if (isVoiceActive) 1.55f else 1.0f
    val rotY = timeSec * 0.28f * spinRate
    val rotX = 0.08f + 0.06f * sin(timeSec * 0.32f)
    val cosY = cos(rotY)
    val sinY = sin(rotY)
    val cosX = cos(rotX)
    val sinX = sin(rotX)

    val minDotRad = (0.72.dp.toPx()).coerceAtLeast(1.05f)
    val maxDotRad = (1.38.dp.toPx()).coerceAtLeast(2.1f)
    val count = particles.size
    for (i in 0 until count) {
        val p = particles[i]
        val spherePt = computeMorphTargetPoint(MorphOrbShape.SPHERE, p, timeSec, audio)

        var x = spherePt.x
        var y = spherePt.y
        var z = spherePt.z

        if (voiceMorphWeight > 0.01f) {
            val targetPt = computeMorphTargetPoint(secondaryShape, p, timeSec, audio)
            x += (targetPt.x - x) * voiceMorphWeight
            y += (targetPt.y - y) * voiceMorphWeight
            z += (targetPt.z - z) * voiceMorphWeight
        }

        // Subtle voice-reactive outward pulse across every speck
        if (audio > 0.06f) {
            val ripple = 1f + audio * (0.04f + 0.08f * sin(timeSec * 6.2f + p.phase))
            x *= ripple
            y *= ripple
            z *= ripple
        }

        // 3D rotation around Y then X
        val rx = x * cosY + z * sinY
        val rz1 = -x * sinY + z * cosY
        val ry = y * cosX - rz1 * sinX
        val rz = y * sinX + rz1 * cosX

        val perspective = (1f / (1f - rz * 0.14f)).coerceIn(0.82f, 1.22f)
        val sx = centerX + rx * baseRadius * perspective
        val sy = cy + ry * baseRadius * perspective

        // Sharp front-vs-back hemisphere shading matching reference image
        val zNorm = ((rz + 1.02f) / 2.04f).coerceIn(0f, 1f)
        val twinkle = 0.86f + 0.14f * sin(timeSec * 1.9f + p.phase)
        val alpha = ((0.22f + 0.76f * zNorm * zNorm) * twinkle * (0.90f + 0.10f * audio) * wake).coerceIn(0f, 1f)
        val ia = (alpha * 255f).toInt().coerceIn(0, 255)
        // Preserve each dot's crisp pure palette color without muddy cross-blending
        val rgb = p.primaryColor.toArgb()

        val sizeWeight = p.sizePx // normalized [0..1] micro-variation
        val dotRad = (minDotRad + (maxDotRad - minDotRad) * (0.35f * sizeWeight + 0.65f * zNorm)) *
            perspective *
            (1f + 0.20f * audio)

        projectedX[i] = sx
        projectedY[i] = sy
        projectedDepth[i] = rz
        projectedColor[i] = (rgb and 0x00FFFFFF) or (ia shl 24)
        projectedRadius[i] = dotRad
        drawOrder[i] = i
    }

    // Back-to-front painter's sort (zero heap allocation)
    for (i in 1 until count) {
        val key = drawOrder[i]
        val keyZ = projectedDepth[key]
        var j = i - 1
        while (j >= 0 && projectedDepth[drawOrder[j]] > keyZ) {
            drawOrder[j + 1] = drawOrder[j]
            j--
        }
        drawOrder[j + 1] = key
    }

    // 3. Draw 640 crisp tiny multi-colored glowing specks
    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas
        val fp = cache.fillPaint
        val gp = cache.glowPaint
        gp.maskFilter = cache.glowBlur((2.2.dp.toPx()).coerceIn(2.0f, 5.5f))

        for (idx in 0 until count) {
            val k = drawOrder[idx]
            val p = particles[k]
            val sx = projectedX[k]
            val sy = projectedY[k]
            val rad = projectedRadius[k]
            val argb = projectedColor[k]

            if (p.isHaloDot || projectedDepth[k] > 0.48f) {
                val haloAlpha = (((argb ushr 24) and 0xFF) * (if (isVoiceActive) 0.40f else 0.26f))
                    .toInt()
                    .coerceIn(0, 255)
                gp.color = (argb and 0x00FFFFFF) or (haloAlpha shl 24)
                nc.drawCircle(sx, sy, rad * 1.95f, gp)
            }

            fp.color = argb
            nc.drawCircle(sx, sy, rad, fp)
        }
    }

    // 4. Draw FRONT half of both concentric horizontal orbital rings in front of the sphere dots
    drawOrbitalRingsHalf(
        center = center,
        baseRadius = baseRadius,
        wake = wake,
        audio = audio,
        tiltDegrees = ringTiltDeg,
        isFrontHalf = true,
    )
}

internal fun computeMorphTargetPoint(
    shape: MorphOrbShape,
    p: OrbParticle,
    timeSec: Float,
    audio: Float,
): Vec3 {
    val u = p.normIndex
    return when (shape) {
        MorphOrbShape.SPHERE -> {
            // Crisp hollow-shell sphere matching the exact 1:1 reference image
            val microWave = if (audio > 0.06f) 1f + 0.04f * audio * sin(timeSec * 3.0f + p.phase) else 1f
            val r = p.shellScale * microWave
            val cosPhi = cos(p.phi)
            Vec3(
                x = cos(p.theta) * cosPhi * r,
                y = sin(p.phi) * r,
                z = sin(p.theta) * cosPhi * r,
            )
        }

        MorphOrbShape.SPIRAL_GALAXY -> {
            val arm = p.index % 3
            val armAngle = arm * (2f * PI.toFloat() / 3f)
            val radius = (0.16f + 0.92f * sqrt(u)) * (0.90f + 0.18f * (p.shellScale - 0.85f))
            val spiralTheta = armAngle + radius * 4.8f - timeSec * 0.85f + sin(p.phase) * 0.16f
            val discThickness = (sin(p.phase * 2.3f) * 0.14f) * (1.15f - radius * 0.72f)
            Vec3(
                x = cos(spiralTheta) * radius,
                y = discThickness + 0.08f * sin(radius * 5f - timeSec * 3f),
                z = sin(spiralTheta) * radius,
            )
        }

        MorphOrbShape.DNA_HELIX -> {
            val isRung = p.index % 7 == 0
            val t = (u * 2f - 1f) * 0.95f
            val twist = t * 5.2f + timeSec * 0.95f
            val strandSign = if (p.index % 2 == 0) 1f else -1f
            val helixR = 0.56f + 0.06f * sin(p.phase)
            if (isRung) {
                val rungSpan = (sin(p.phase * 3f)) * helixR
                Vec3(
                    x = cos(twist) * rungSpan,
                    y = t,
                    z = sin(twist) * rungSpan,
                )
            } else {
                Vec3(
                    x = cos(twist) * helixR * strandSign,
                    y = t,
                    z = sin(twist) * helixR * strandSign,
                )
            }
        }

        MorphOrbShape.PULSING_TORUS -> {
            val majorR = 0.68f + 0.08f * audio
            val minorR = 0.28f + 0.06f * sin(timeSec * 3.2f + p.theta * 3f)
            val uAngle = p.theta * 0.65f + timeSec * 0.45f
            val vAngle = p.phase * 2f + timeSec * 1.1f
            val ringR = majorR + minorR * cos(vAngle)
            Vec3(
                x = ringR * cos(uAngle),
                y = minorR * sin(vAngle),
                z = ringR * sin(uAngle),
            )
        }

        MorphOrbShape.SOUNDWAVE_BLOSSOM -> {
            val petals = 6f
            val a = p.theta + timeSec * 0.30f
            val petalMod = 0.62f + 0.38f * cos(petals * a + sin(timeSec * 2.2f))
            val r = (0.28f + 0.72f * sqrt(u)) * (0.72f + 0.42f * petalMod) * (1f + 0.16f * audio)
            val cupHeight = (0.36f * sin(r * 4.2f - timeSec * 3.6f) + 0.22f * cos(p.phi))
            Vec3(
                x = cos(a) * r,
                y = cupHeight,
                z = sin(a) * r,
            )
        }
    }
}

private fun DrawScope.drawAmbientMistMotes(
    motes: List<MistMote>,
    centerX: Float,
    centerY: Float,
    spreadX: Float,
    spreadY: Float,
    timeSec: Float,
    alpha: Float,
) {
    val clampedA = alpha.coerceIn(0f, 1f)
    if (clampedA <= 0.02f) return

    for (m in motes) {
        val driftX = sin(timeSec * m.speed + m.phase) * spreadX * 0.12f
        val driftY = -((timeSec * 0.06f * m.speed + m.phase) % 1f) * spreadY * 0.22f
        val px = centerX + m.xFrac * spreadX + driftX
        val py = centerY + m.yFrac * spreadY + driftY
        val twinkle = 0.45f + 0.55f * abs(sin(timeSec * 1.4f + m.phase))
        drawCircle(
            color = HoloCyan.copy(alpha = (clampedA * twinkle).coerceIn(0f, 1f)),
            radius = m.radiusPx,
            center = Offset(px, py),
        )
    }
}

/**
 * Sleek Futuristic Corner Brackets (⌜ ⌝ ⌞ ⌟) framing the clean holographic viewport.
 */
private fun DrawScope.drawHoloCornerBrackets(
    alpha: Float,
    color: Color,
) {
    val inset = 14.dp.toPx()
    val arm = 22.dp.toPx()
    val strokeW = 2.dp.toPx()
    val c = color.copy(alpha = alpha.coerceIn(0f, 1f))
    val w = size.width
    val h = size.height

    // Top-Left ⌜
    drawLine(c, Offset(inset, inset), Offset(inset + arm, inset), strokeWidth = strokeW, cap = StrokeCap.Round)
    drawLine(c, Offset(inset, inset), Offset(inset, inset + arm), strokeWidth = strokeW, cap = StrokeCap.Round)

    // Top-Right ⌝
    drawLine(c, Offset(w - inset - arm, inset), Offset(w - inset, inset), strokeWidth = strokeW, cap = StrokeCap.Round)
    drawLine(c, Offset(w - inset, inset), Offset(w - inset, inset + arm), strokeWidth = strokeW, cap = StrokeCap.Round)

    // Bottom-Left ⌞
    drawLine(c, Offset(inset, h - inset - arm), Offset(inset, h - inset), strokeWidth = strokeW, cap = StrokeCap.Round)
    drawLine(c, Offset(inset, h - inset), Offset(inset + arm, h - inset), strokeWidth = strokeW, cap = StrokeCap.Round)

    // Bottom-Right ⌟
    drawLine(c, Offset(w - inset, h - inset - arm), Offset(w - inset, h - inset), strokeWidth = strokeW, cap = StrokeCap.Round)
    drawLine(c, Offset(w - inset - arm, h - inset), Offset(w - inset, h - inset), strokeWidth = strokeW, cap = StrokeCap.Round)
}

internal fun buildOrbParticles(count: Int): List<OrbParticle> {
    val rng = Random(9102)
    val goldenAngle = PI.toFloat() * (3f - sqrt(5f))
    val denom = (count - 1).coerceAtLeast(1).toFloat()
    // Match the exact color balance of the reference: rich cyber-cyan + ice-blue + warm gold + coral-red + emerald
    val weightedColors = listOf(
        HoloCyan,
        HoloGold,
        HoloAqua,
        HoloMagenta,
        HoloEmerald,
        HoloCyan,
        HoloAqua,
        HoloGold,
    )
    return List(count) { i ->
        val normIndex = i.toFloat() / denom
        val y = 1f - normIndex * 2f
        val phiJitter = (rng.nextFloat() - 0.5f) * 0.11f
        val thetaJitter = (rng.nextFloat() - 0.5f) * 0.18f
        val phi = (kotlin.math.asin(y.coerceIn(-0.992f, 0.992f)) + phiJitter).coerceIn(-1.54f, 1.54f)
        val c1 = weightedColors[(i + rng.nextInt(weightedColors.size)) % weightedColors.size]
        val c2 = HOLO_ORB_PALETTE[(i + 2) % HOLO_ORB_PALETTE.size]
        OrbParticle(
            index = i,
            normIndex = normIndex,
            theta = goldenAngle * i + thetaJitter,
            phi = phi,
            // Tightly clustered hollow spherical shell so the limb rim is razor-sharp like the reference image
            shellScale = 0.95f + rng.nextFloat() * 0.06f,
            speed = (if (i % 2 == 0) 1f else -1f) * (0.35f + rng.nextFloat() * 0.45f),
            phase = rng.nextFloat() * PI.toFloat() * 2f,
            // Normalized [0..1] micro-size variation used with dp-scaled dot radii
            sizePx = rng.nextFloat(),
            primaryColor = c1,
            secondaryColor = c2,
            isHaloDot = i % 4 == 0,
        )
    }
}

private fun buildMistMotes(count: Int): List<MistMote> {
    val rng = Random(4401)
    return List(count) {
        MistMote(
            xFrac = (rng.nextFloat() * 2f - 1f),
            yFrac = (rng.nextFloat() * 2f - 1f),
            speed = 0.35f + rng.nextFloat() * 0.55f,
            phase = rng.nextFloat() * PI.toFloat() * 2f,
            radiusPx = 1.0f + rng.nextFloat() * 1.6f,
        )
    }
}
