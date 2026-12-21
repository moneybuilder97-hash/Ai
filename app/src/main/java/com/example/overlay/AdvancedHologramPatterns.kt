package com.example.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.data.HologramStyle
import com.example.data.OmniColorTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal object AdvancedHologramPatterns {

    private const val TWO_PI = (2.0 * PI).toFloat()

    private val DYSON_VERTS: Array<FloatArray> by lazy {
        val phi = ((1.0 + sqrt(5.0)) / 2.0).toFloat()
        val raw = arrayOf(
            floatArrayOf(-1f, phi, 0f), floatArrayOf(1f, phi, 0f),
            floatArrayOf(-1f, -phi, 0f), floatArrayOf(1f, -phi, 0f),
            floatArrayOf(0f, -1f, phi), floatArrayOf(0f, 1f, phi),
            floatArrayOf(0f, -1f, -phi), floatArrayOf(0f, 1f, -phi),
            floatArrayOf(phi, 0f, -1f), floatArrayOf(phi, 0f, 1f),
            floatArrayOf(-phi, 0f, -1f), floatArrayOf(-phi, 0f, 1f),
        )
        raw.forEach { v ->
            val len = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            v[0] /= len; v[1] /= len; v[2] /= len
        }
        raw
    }

    private val DYSON_EDGES: Array<IntArray> by lazy {
        val edges = ArrayList<IntArray>(30)
        for (i in 0 until 12) {
            for (j in i + 1 until 12) {
                val dx = DYSON_VERTS[i][0] - DYSON_VERTS[j][0]
                val dy = DYSON_VERTS[i][1] - DYSON_VERTS[j][1]
                val dz = DYSON_VERTS[i][2] - DYSON_VERTS[j][2]
                if (sqrt(dx * dx + dy * dy + dz * dz) < 1.15f) {
                    edges.add(intArrayOf(i, j))
                }
            }
        }
        edges.toTypedArray()
    }

    fun isAdvancedStyle(style: HologramStyle): Boolean = when (style) {
        HologramStyle.MOBIUS_INFINITY_LOOP,
        HologramStyle.DYSON_SPHERE_CAGE,
        HologramStyle.CYBER_OCTOPUS_NEBULA,
        HologramStyle.QUANTUM_STRING_VIBRATION,
        HologramStyle.HOLOGRAPHIC_DNA_TORUS,
        HologramStyle.CELESTIAL_ASTROLABE_CLOCK,
        HologramStyle.PLASMA_LIGHTNING_STORM,
        HologramStyle.ORIGAMI_CYBER_FALCON,
        HologramStyle.HYPER_GRID_WAVE_TERRAIN,
        HologramStyle.CHRONOS_HOURGLASS_VORTEX,
        -> true
        else -> false
    }

    fun computeParticlePoint(
        style: HologramStyle,
        index: Int,
        total: Int,
        gx: Float,
        gy: Float,
        gz: Float,
        phase: Float,
        timeSec: Float,
        audioBoost: Float,
        out: MutableHoloPoint,
    ) {
        val ratio = index.toFloat() / (total - 1).coerceAtLeast(1)

        when (style) {
            HologramStyle.MOBIUS_INFINITY_LOOP -> {
                val flow = timeSec * (1.15f + audioBoost * 1.45f)
                val u = ratio * TWO_PI + flow
                val lane = ((index % 7) / 6f) * 2f - 1f
                val v = lane * (0.34f + audioBoost * 0.08f)
                val majorR = 0.78f + audioBoost * 0.10f
                val halfTwist = u * 0.5f
                val ringTerm = majorR + v * cos(halfTwist)
                val rawX = ringTerm * cos(u)
                val rawZ = ringTerm * sin(u)
                val rawY = v * sin(halfTwist) * 1.35f + sin(u * 2f + timeSec) * 0.12f
                // Slight pitch tilt for dramatic infinity silhouette
                val tilt = 0.42f
                out.x = rawX
                out.y = rawY * cos(tilt) - rawZ * sin(tilt)
                out.z = rawY * sin(tilt) + rawZ * cos(tilt)
                out.boost = if (abs(lane) > 0.75f) 1.38f else 0.96f
                out.isHighlight = abs(lane) > 0.75f
            }

            HologramStyle.DYSON_SPHERE_CAGE -> {
                when {
                    ratio < 0.24f -> {
                        val coreR = 0.30f + audioBoost * 0.12f + 0.03f * sin(timeSec * 7f)
                        out.x = gx * coreR
                        out.y = gy * coreR
                        out.z = gz * coreR
                        out.boost = 1.5f
                        out.isHighlight = true
                    }
                    ratio < 0.86f -> {
                        val edgeIdx = index % DYSON_EDGES.size
                        val edge = DYSON_EDGES[edgeIdx]
                        val along = ((index / DYSON_EDGES.size).toFloat() /
                            (total / DYSON_EDGES.size).coerceAtLeast(1) + timeSec * 0.35f) % 1f
                        val cageR = 0.98f + audioBoost * 0.10f
                        val va = DYSON_VERTS[edge[0]]
                        val vb = DYSON_VERTS[edge[1]]
                        out.x = (va[0] + (vb[0] - va[0]) * along) * cageR
                        out.y = (va[1] + (vb[1] - va[1]) * along) * cageR
                        out.z = (va[2] + (vb[2] - va[2]) * along) * cageR
                        out.boost = if (along < 0.12f || along > 0.88f) 1.45f else 0.95f
                        out.isHighlight = along < 0.12f || along > 0.88f
                    }
                    else -> {
                        // Focused energy beams harvested from star core to cage nodes
                        val node = DYSON_VERTS[index % DYSON_VERTS.size]
                        val beamT = ((ratio - 0.86f) / 0.14f + timeSec * (1.4f + audioBoost * 1.8f)) % 1f
                        val rad = 0.30f + beamT * 0.68f
                        out.x = node[0] * rad
                        out.y = node[1] * rad
                        out.z = node[2] * rad
                        out.boost = 1.35f
                        out.isHighlight = true
                    }
                }
            }

            HologramStyle.CYBER_OCTOPUS_NEBULA -> {
                if (ratio < 0.24f) {
                    // Luminous mantle / dome head
                    val u = ratio / 0.24f
                    val phi = u * PI.toFloat() * 0.72f
                    val theta = index * 2.39996f
                    val pulse = 1f + sin(timeSec * 3.5f) * 0.06f + audioBoost * 0.12f
                    out.x = sin(phi) * cos(theta) * 0.42f * pulse
                    out.y = -0.34f - cos(phi) * 0.36f * pulse
                    out.z = sin(phi) * sin(theta) * 0.42f * pulse
                    out.boost = if (u < 0.14f) 1.45f else 1.05f
                    out.isHighlight = abs(out.z) > 0.32f && abs(out.y + 0.34f) < 0.12f
                } else {
                    // 8 undulating cosmic tentacles waving smoothly in 3D space
                    val arm = index % 8
                    val armU = ((ratio - 0.24f) / 0.76f)
                    val baseAngle = arm * TWO_PI / 8f + timeSec * 0.28f
                    val wavePhase = armU * 5.2f - timeSec * (2.6f + audioBoost * 2.2f) + arm * 0.8f
                    val swayR = 0.28f + armU * 0.74f + sin(wavePhase) * (0.14f + armU * 0.16f)
                    val curlAngle = baseAngle + cos(wavePhase * 0.8f) * 0.28f * armU
                    out.x = cos(curlAngle) * swayR
                    out.z = sin(curlAngle) * swayR
                    out.y = -0.08f + armU * 1.06f + sin(wavePhase + arm) * 0.09f
                    out.boost = 1.25f - armU * 0.35f
                    out.isHighlight = armU > 0.80f || (index % 16) < 2
                }
            }

            HologramStyle.QUANTUM_STRING_VIBRATION -> {
                // Calabi-Yau intersecting resonance loops + high-frequency voice-pitch harmonic strings
                val loopIdx = index % 6
                val loopT = ratio * TWO_PI * 2f + timeSec * (0.9f + loopIdx * 0.22f)
                val majorR = 0.66f
                val minorR = 0.30f
                val vibFreq = 7f + loopIdx * 2f
                val vibAmp = (0.08f + audioBoost * 0.34f) * sin(loopT * vibFreq + timeSec * (11f + audioBoost * 10f))
                val knotR = majorR + (minorR + vibAmp) * cos(loopT * 2.5f + loopIdx)
                val px = knotR * cos(loopT + loopIdx * 1.047f)
                val pz = knotR * sin(loopT + loopIdx * 1.047f)
                val py = (minorR + vibAmp * 1.25f) * sin(loopT * 2.5f + loopIdx)
                // Cross-plane rotation per Calabi-Yau sheet
                val tilt = loopIdx * 0.52f
                out.x = px
                out.y = py * cos(tilt) - pz * sin(tilt)
                out.z = py * sin(tilt) + pz * cos(tilt)
                out.boost = 1.0f + abs(vibAmp) * 2.0f
                out.isHighlight = abs(vibAmp) > 0.14f
            }

            HologramStyle.HOLOGRAPHIC_DNA_TORUS -> {
                // 3D Torus where spiral DNA streams flow continuously inside-out through the donut hole
                val strand = index % 2
                val isBridge = index % 7 == 0
                val majorR = 0.68f + audioBoost * 0.08f
                val tubeR = 0.34f + audioBoost * 0.07f
                val theta = ratio * TWO_PI + timeSec * 0.55f
                val insideOutFlow = timeSec * (2.2f + audioBoost * 2.0f)
                val phiBase = theta * 6f - insideOutFlow + strand * PI.toFloat()
                if (isBridge) {
                    val bridgeT = ((index / 7) % 5) / 4f * 2f - 1f
                    val br = tubeR * bridgeT
                    val ringR = majorR + br * cos(theta * 6f - insideOutFlow)
                    out.x = ringR * cos(theta)
                    out.z = ringR * sin(theta)
                    out.y = br * sin(theta * 6f - insideOutFlow)
                    out.boost = 0.92f
                    out.isHighlight = abs(bridgeT) < 0.25f
                } else {
                    val ringR = majorR + tubeR * cos(phiBase)
                    out.x = ringR * cos(theta)
                    out.z = ringR * sin(theta)
                    out.y = tubeR * sin(phiBase)
                    out.boost = 1.25f
                    out.isHighlight = strand == 0
                }
            }

            HologramStyle.CELESTIAL_ASTROLABE_CLOCK -> {
                val ring = index % 5
                val r = when (ring) {
                    0 -> 0.36f
                    1 -> 0.56f
                    2 -> 0.76f
                    3 -> 0.96f
                    else -> 1.08f
                } * (1f + audioBoost * 0.08f)
                val gearSpeed = when (ring) {
                    0 -> 1.8f
                    1 -> -1.2f
                    2 -> 0.85f
                    3 -> -0.55f
                    else -> 0.32f
                }
                val a = ratio * TWO_PI * 4f + timeSec * gearSpeed
                val tiltX = 0.35f * sin(ring * 1.1f + timeSec * 0.35f) + ring * 0.28f
                val tiltZ = ring * 0.52f + timeSec * 0.18f
                val px = cos(a) * r
                val py = sin(a) * r
                val y1 = py * cos(tiltX)
                val z1 = py * sin(tiltX)
                out.x = px * cos(tiltZ) - y1 * sin(tiltZ)
                out.y = px * sin(tiltZ) + y1 * cos(tiltZ)
                out.z = z1
                val isStarMarker = index % 12 == 0
                out.boost = if (isStarMarker) 1.55f else 0.98f
                out.isHighlight = isStarMarker || ring == 0
            }

            HologramStyle.PLASMA_LIGHTNING_STORM -> {
                when {
                    ratio < 0.48f -> {
                        // Outer translucent plasma containment orb
                        val orbR = 0.96f + audioBoost * 0.10f + 0.02f * sin(timeSec * 8f + phase)
                        out.x = gx * orbR
                        out.y = gy * orbR
                        out.z = gz * orbR
                        out.boost = 0.88f
                        out.isHighlight = false
                    }
                    ratio < 0.62f -> {
                        // Dense high-voltage nucleus
                        val coreR = 0.22f + audioBoost * 0.14f
                        out.x = gx * coreR
                        out.y = gy * coreR
                        out.z = gz * coreR
                        out.boost = 1.55f
                        out.isHighlight = true
                    }
                    else -> {
                        // Branching internal high-voltage arcs crackling from core to shell
                        val boltIdx = index % 6
                        val boltStep = ((ratio - 0.62f) / 0.38f)
                        val seedTick = (timeSec * (11f + audioBoost * 8f)).toInt()
                        val dirAngle = boltIdx * TWO_PI / 6f + sin(seedTick * 1.7f + boltIdx) * 0.65f
                        val dirElev = cos(seedTick * 2.3f + boltIdx * 1.9f) * 0.78f
                        val dx = cos(dirElev) * cos(dirAngle)
                        val dy = sin(dirElev)
                        val dz = cos(dirElev) * sin(dirAngle)
                        val jag = sin(boltStep * 14f + seedTick * 3.1f + phase) * 0.13f * (1f - abs(boltStep - 0.5f))
                        val rad = 0.18f + boltStep * 0.78f
                        out.x = dx * rad + jag
                        out.y = dy * rad - jag * 0.8f
                        out.z = dz * rad + jag * 0.6f
                        out.boost = 1.48f
                        out.isHighlight = true
                    }
                }
            }

            HologramStyle.ORIGAMI_CYBER_FALCON -> {
                val flapRate = timeSec * (2.6f + audioBoost * 2.4f)
                when {
                    ratio < 0.26f -> {
                        // Sleek geometric falcon fuselage, pointed beak (+z) & forked tail (-z)
                        val u = ratio / 0.26f
                        val z = -0.78f + u * 1.42f
                        val bodyTaper = if (z > 0.2f) (1f - (z - 0.2f) / 0.48f).coerceAtLeast(0.06f)
                        else (0.28f + (z + 0.78f) * 0.25f)
                        val side = if (index % 2 == 0) 1f else -1f
                        out.x = side * bodyTaper * 0.26f
                        out.y = -0.06f + abs(z) * 0.08f + sin(flapRate) * 0.06f
                        out.z = z
                        out.boost = if (z > 0.45f) 1.5f else 1.1f
                        out.isHighlight = z > 0.45f
                    }
                    else -> {
                        // Twin origami delta wings flapping smoothly in 3D
                        val side = if (index % 2 == 0) 1f else -1f
                        val wu = ((ratio - 0.26f) / 0.74f)
                        val chord = ((index / 2) % 5) / 4f // 0 trailing -> 1 leading edge
                        val span = 0.18f + wu * (0.98f + audioBoost * 0.16f)
                        val sweepZ = (0.34f - wu * 0.56f) * (1f - (1f - chord) * 0.55f) - (1f - chord) * 0.34f
                        val wingFlap = sin(flapRate - wu * 1.35f) * (0.38f + audioBoost * 0.24f) * wu
                        out.x = side * span
                        out.y = -0.10f - wingFlap
                        out.z = sweepZ
                        out.boost = if (chord > 0.8f || wu > 0.86f) 1.42f else 1.0f
                        out.isHighlight = chord > 0.8f
                    }
                }
            }

            HologramStyle.HYPER_GRID_WAVE_TERRAIN -> {
                // 22x22 3D topographic wave matrix synced to audio frequency
                val gridN = 22
                val gxIdx = index % gridN
                val gzIdx = (index / gridN) % gridN
                val u = (gxIdx.toFloat() / (gridN - 1)) * 2f - 1f
                val v = (gzIdx.toFloat() / (gridN - 1)) * 2f - 1f
                val worldX = u * 1.06f
                val worldZ = v * 1.06f
                val waveT = timeSec * (2.4f + audioBoost * 2.2f)
                val distCenter = sqrt(worldX * worldX + worldZ * worldZ)
                val mountainH = sin(worldX * 3.4f + waveT) * cos(worldZ * 3.2f - waveT * 0.8f) *
                    (0.24f + audioBoost * 0.52f) +
                    cos(distCenter * 5.2f - waveT * 1.3f) * (0.10f + audioBoost * 0.22f)
                // Tilt forward toward viewer so mountain peaks read vividly in 3D
                val tilt = 0.55f
                val rawY = -mountainH + 0.14f
                out.x = worldX
                out.y = rawY * cos(tilt) - worldZ * sin(tilt)
                out.z = rawY * sin(tilt) + worldZ * cos(tilt)
                out.boost = 1.0f + abs(mountainH) * 1.1f
                out.isHighlight = mountainH > 0.18f
            }

            HologramStyle.CHRONOS_HOURGLASS_VORTEX -> {
                if (ratio < 0.62f) {
                    // Upper & lower glowing hourglass chambers
                    val u = ratio / 0.62f
                    val y = (u * 2f - 1f) * 0.94f
                    val chamberR = 0.10f + abs(y) * 0.66f
                    val spinAngle = ratio * TWO_PI * 7f + timeSec * 0.5f
                    out.x = cos(spinAngle) * chamberR
                    out.y = y
                    out.z = sin(spinAngle) * chamberR
                    out.boost = if (abs(y) > 0.84f || abs(y) < 0.14f) 1.35f else 0.95f
                    out.isHighlight = abs(y) > 0.84f
                } else {
                    // Zero-gravity sand cascade pouring down neck & spiraling back upward outside
                    val su = (ratio - 0.62f) / 0.38f
                    val cycle = (su + timeSec * (0.55f + audioBoost * 0.85f)) % 1f
                    val isAscendingOuter = (index % 2 == 0)
                    if (!isAscendingOuter) {
                        val y = -0.82f + cycle * 1.64f
                        val neckPinch = (0.04f + abs(y) * 0.36f)
                        val theta = cycle * 10f + phase
                        out.x = cos(theta) * neckPinch
                        out.y = y
                        out.z = sin(theta) * neckPinch
                        out.boost = 1.4f
                        out.isHighlight = abs(y) < 0.18f
                    } else {
                        val y = 0.82f - cycle * 1.64f
                        val swirlR = 0.22f + abs(y) * 0.58f
                        val theta = -cycle * 8f + phase
                        out.x = cos(theta) * swirlR
                        out.y = y
                        out.z = sin(theta) * swirlR
                        out.boost = 1.2f
                        out.isHighlight = true
                    }
                }
            }

            else -> Unit
        }
    }

    fun drawVectorLayer(
        drawScope: DrawScope,
        style: HologramStyle,
        centerX: Float,
        centerY: Float,
        baseRadius: Float,
        cosY: Float,
        sinY: Float,
        cosX: Float,
        sinX: Float,
        timeSec: Float,
        audio: Float,
        alphaScale: Float,
        colorTheme: OmniColorTheme,
    ) {
        if (alphaScale <= 0.05f) return

        fun project(px: Float, py: Float, pz: Float): HologramPatternEngine.Projected3D {
            return HologramPatternEngine.project3D(
                px, py, pz, centerX, centerY, baseRadius, cosY, sinY, cosX, sinX,
            )
        }

        fun DrawScope.drawDepth3DSegment(
            a: HologramPatternEngine.Projected3D,
            b: HologramPatternEngine.Projected3D,
            color: Color,
            baseStroke: Float,
            baseAlpha: Float,
        ) {
            val lum = ((a.depthBrightness + b.depthBrightness) * 0.5f).coerceIn(0.20f, 1.0f)
            val s = ((a.scale + b.scale) * 0.5f).coerceIn(0.55f, 1.6f)
            drawLine(
                color = color.copy(alpha = (baseAlpha * lum * alphaScale).coerceIn(0f, 1f)),
                start = Offset(a.x, a.y),
                end = Offset(b.x, b.y),
                strokeWidth = (baseStroke * s).coerceIn(0.75f, 4.2f),
                cap = StrokeCap.Round,
            )
        }

        with(drawScope) {
            when (style) {
                HologramStyle.DYSON_SPHERE_CAGE -> {
                    val cageR = 0.98f + audio * 0.10f
                    val baseA = (0.45f + audio * 0.35f)
                    for (edge in DYSON_EDGES) {
                        val a = DYSON_VERTS[edge[0]]
                        val b = DYSON_VERTS[edge[1]]
                        drawDepth3DSegment(
                            project(a[0] * cageR, a[1] * cageR, a[2] * cageR),
                            project(b[0] * cageR, b[1] * cageR, b[2] * cageR),
                            colorTheme.primary,
                            1.6f,
                            baseA,
                        )
                    }
                    val origin = project(0f, 0f, 0f)
                    for (k in 0 until 4) {
                        val node = DYSON_VERTS[(k * 3) % DYSON_VERTS.size]
                        drawDepth3DSegment(
                            origin,
                            project(node[0] * cageR, node[1] * cageR, node[2] * cageR),
                            colorTheme.highlight,
                            1.7f,
                            0.58f,
                        )
                    }
                }

                HologramStyle.CELESTIAL_ASTROLABE_CLOCK -> {
                    val c = Offset(centerX, centerY)
                    val handA = timeSec * 1.4f
                    val handB = -timeSec * 0.55f
                    drawCircle(
                        color = colorTheme.primary.copy(alpha = 0.42f * alphaScale),
                        radius = baseRadius * 0.92f,
                        center = c,
                        style = Stroke(1.6f),
                    )
                    val origin = project(0f, 0f, 0f)
                    drawDepth3DSegment(origin, project(cos(handA) * 0.88f, sin(handA) * 0.88f, 0.14f), colorTheme.highlight, 2.5f, 0.85f)
                    drawDepth3DSegment(origin, project(cos(handB) * 0.62f, sin(handB) * 0.62f, -0.14f), colorTheme.primary, 2.1f, 0.78f)
                }

                HologramStyle.PLASMA_LIGHTNING_STORM -> {
                    val tick = (timeSec * (11f + audio * 8f)).toInt()
                    val baseA = (0.62f + audio * 0.36f)
                    for (b in 0 until 5) {
                        val ang = b * TWO_PI / 5f + sin(tick * 1.9f + b) * 0.7f
                        val elv = cos(tick * 2.5f + b * 1.6f) * 0.75f
                        val dx = cos(elv) * cos(ang)
                        val dy = sin(elv)
                        val dz = cos(elv) * sin(ang)
                        var prev = project(dx * 0.16f, dy * 0.16f, dz * 0.16f)
                        for (seg in 1..4) {
                            val t = seg / 4f
                            val jitter = if (seg == 4) 0f else sin(tick * 3.7f + seg * 5f + b) * 0.15f
                            val cur = project(
                                dx * (0.16f + t * 0.78f) + jitter,
                                dy * (0.16f + t * 0.78f) - jitter * 0.7f,
                                dz * (0.16f + t * 0.78f) + jitter * 0.5f,
                            )
                            drawDepth3DSegment(prev, cur, colorTheme.highlight, 2.2f, baseA)
                            prev = cur
                        }
                    }
                }

                HologramStyle.ORIGAMI_CYBER_FALCON -> {
                    val flap = sin(timeSec * (2.6f + audio * 2.4f)) * (0.38f + audio * 0.24f)
                    val beak = project(0f, -0.02f, -0.66f)
                    val tail = project(0f, 0.04f, 0.78f)
                    val tipL = project(-1.14f, -0.10f - flap, 0.22f)
                    val tipR = project(1.14f, -0.10f - flap, 0.22f)
                    val baseA = 0.56f + audio * 0.34f
                    drawDepth3DSegment(beak, tipL, colorTheme.highlight, 1.9f, baseA)
                    drawDepth3DSegment(beak, tipR, colorTheme.highlight, 1.9f, baseA)
                    drawDepth3DSegment(tipL, tail, colorTheme.highlight, 1.9f, baseA)
                    drawDepth3DSegment(tipR, tail, colorTheme.highlight, 1.9f, baseA)
                    drawDepth3DSegment(beak, tail, colorTheme.primary, 2.0f, baseA)
                }

                HologramStyle.CHRONOS_HOURGLASS_VORTEX -> {
                    val baseA = 0.52f + audio * 0.34f
                    val topL = project(-0.68f, -0.94f, 0f)
                    val topR = project(0.68f, -0.94f, 0f)
                    val botL = project(-0.68f, 0.94f, 0f)
                    val botR = project(0.68f, 0.94f, 0f)
                    val neck = project(0f, 0f, 0f)
                    drawDepth3DSegment(topL, topR, colorTheme.primary, 1.9f, baseA)
                    drawDepth3DSegment(botL, botR, colorTheme.primary, 1.9f, baseA)
                    drawDepth3DSegment(topL, botR, colorTheme.primary, 1.6f, baseA)
                    drawDepth3DSegment(topR, botL, colorTheme.primary, 1.6f, baseA)
                    drawCircle(colorTheme.highlight.copy(alpha = (baseA * alphaScale).coerceIn(0f, 1f)), 4f * neck.scale, Offset(neck.x, neck.y))
                }

                else -> Unit
            }
        }
    }

    fun drawMiniGlyph(
        drawScope: DrawScope,
        style: HologramStyle,
        cx: Float,
        cy: Float,
        r: Float,
        primary: Color,
        highlight: Color,
    ) {
        with(drawScope) {
            when (style) {
                HologramStyle.MOBIUS_INFINITY_LOOP -> {
                    val path = Path()
                    for (i in 0..24) {
                        val t = (i / 24f) * TWO_PI
                        val x = cx + sin(t) * r * 1.05f
                        val y = cy + sin(t * 2f) * r * 0.45f
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    drawPath(path, highlight, style = Stroke(1.8f))
                }

                HologramStyle.DYSON_SPHERE_CAGE -> {
                    drawCircle(highlight, r * 0.34f, Offset(cx, cy))
                    val pts = Array(6) { k ->
                        val a = k * PI.toFloat() / 3f
                        Offset(cx + cos(a) * r * 0.95f, cy + sin(a) * r * 0.95f)
                    }
                    for (k in 0 until 6) {
                        drawLine(primary, pts[k], pts[(k + 1) % 6], 1.6f)
                        drawLine(primary.copy(alpha = 0.55f), Offset(cx, cy), pts[k], 1.1f)
                    }
                }

                HologramStyle.CYBER_OCTOPUS_NEBULA -> {
                    drawCircle(highlight, r * 0.36f, Offset(cx, cy - r * 0.36f))
                    for (t in -3..3 step 2) {
                        val path = Path().apply {
                            moveTo(cx + t * r * 0.08f, cy - r * 0.1f)
                            quadraticTo(
                                cx + t * r * 0.35f,
                                cy + r * 0.35f,
                                cx + t * r * 0.28f,
                                cy + r * 0.95f,
                            )
                        }
                        drawPath(path, primary, style = Stroke(1.6f, cap = StrokeCap.Round))
                    }
                }

                HologramStyle.QUANTUM_STRING_VIBRATION -> {
                    for (k in -1..1) {
                        val path = Path()
                        for (step in 0..16) {
                            val u = step / 16f
                            val x = cx - r + u * r * 2f
                            val y = cy + k * 3.5f + sin(u * 3f * PI.toFloat() + k) * r * 0.42f
                            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, if (k == 0) highlight else primary, style = Stroke(1.6f))
                    }
                }

                HologramStyle.HOLOGRAPHIC_DNA_TORUS -> {
                    drawOval(
                        color = primary,
                        topLeft = Offset(cx - r, cy - r * 0.62f),
                        size = Size(r * 2f, r * 1.24f),
                        style = Stroke(2.2f),
                    )
                    drawOval(
                        color = highlight,
                        topLeft = Offset(cx - r * 0.45f, cy - r * 0.24f),
                        size = Size(r * 0.9f, r * 0.48f),
                        style = Stroke(1.6f),
                    )
                }

                HologramStyle.CELESTIAL_ASTROLABE_CLOCK -> {
                    drawCircle(primary, r * 0.95f, Offset(cx, cy), style = Stroke(1.5f))
                    drawCircle(primary.copy(alpha = 0.7f), r * 0.58f, Offset(cx, cy), style = Stroke(1.4f))
                    drawLine(highlight, Offset(cx, cy), Offset(cx + r * 0.68f, cy - r * 0.52f), 1.8f, StrokeCap.Round)
                    drawLine(highlight, Offset(cx, cy), Offset(cx - r * 0.42f, cy + r * 0.28f), 1.5f, StrokeCap.Round)
                }

                HologramStyle.PLASMA_LIGHTNING_STORM -> {
                    drawCircle(primary.copy(alpha = 0.65f), r * 0.92f, Offset(cx, cy), style = Stroke(1.5f))
                    val bolt = Path().apply {
                        moveTo(cx + r * 0.2f, cy - r * 0.75f)
                        lineTo(cx - r * 0.28f, cy - r * 0.04f)
                        lineTo(cx + r * 0.12f, cy + r * 0.04f)
                        lineTo(cx - r * 0.22f, cy + r * 0.75f)
                    }
                    drawPath(bolt, highlight, style = Stroke(2.0f, cap = StrokeCap.Round))
                }

                HologramStyle.ORIGAMI_CYBER_FALCON -> {
                    val path = Path().apply {
                        moveTo(cx, cy - r * 0.78f)
                        lineTo(cx - r * 0.98f, cy + r * 0.16f)
                        lineTo(cx, cy + r * 0.68f)
                        lineTo(cx + r * 0.98f, cy + r * 0.16f)
                        close()
                    }
                    drawPath(path, highlight, style = Stroke(1.7f))
                    drawLine(primary, Offset(cx, cy - r * 0.78f), Offset(cx, cy + r * 0.68f), 1.4f)
                }

                HologramStyle.HYPER_GRID_WAVE_TERRAIN -> {
                    for (row in -1..1) {
                        val path = Path()
                        for (c in 0..8) {
                            val t = c / 8f
                            val x = cx - r + t * r * 2f
                            val y = cy + row * r * 0.38f - sin(t * PI.toFloat() * 2f + row) * r * 0.24f
                            if (c == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, if (row == 0) highlight else primary, style = Stroke(1.5f))
                    }
                }

                HologramStyle.CHRONOS_HOURGLASS_VORTEX -> {
                    val glass = Path().apply {
                        moveTo(cx - r * 0.68f, cy - r * 0.85f)
                        lineTo(cx + r * 0.68f, cy - r * 0.85f)
                        lineTo(cx - r * 0.68f, cy + r * 0.85f)
                        lineTo(cx + r * 0.68f, cy + r * 0.85f)
                        close()
                    }
                    drawPath(glass, primary, style = Stroke(1.7f))
                    drawCircle(highlight, 2.8f, Offset(cx, cy))
                }

                else -> Unit
            }
        }
    }
}
