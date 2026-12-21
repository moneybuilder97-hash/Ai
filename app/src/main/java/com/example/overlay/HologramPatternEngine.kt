package com.example.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.data.HologramStyle
import com.example.data.OmniColorTheme
import com.example.ui.theme.ObsidianVoid
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal class MutableHoloPoint(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var boost: Float = 1f,
    var isHighlight: Boolean = false,
)

internal object HologramPatternEngine {

    private const val TWO_PI = (2.0 * PI).toFloat()

    // 28 3D neuron hubs for Neural Brain Synapse
    private val NEURON_HUBS: Array<FloatArray> by lazy {
        val golden = PI * (3.0 - sqrt(5.0))
        Array(28) { idx ->
            val y = 1.0 - (idx.toDouble() / 27.0) * 2.0
            val r = sqrt((1.0 - y * y).coerceAtLeast(0.0))
            val th = golden * idx
            floatArrayOf(
                (cos(th) * r * 0.92).toFloat(),
                (y * 0.80).toFloat(),
                (sin(th) * r * 0.88).toFloat(),
            )
        }
    }

    // 4D Tesseract 16 vertices & 32 edges
    private val TESSERACT_VERTS: Array<FloatArray> by lazy {
        Array(16) { i ->
            floatArrayOf(
                if ((i and 1) == 0) -1f else 1f,
                if ((i and 2) == 0) -1f else 1f,
                if ((i and 4) == 0) -1f else 1f,
                if ((i and 8) == 0) -1f else 1f,
            )
        }
    }

    private val TESSERACT_EDGES: Array<IntArray> by lazy {
        val list = ArrayList<IntArray>(32)
        for (i in 0 until 16) {
            for (bit in 0 until 4) {
                val j = i xor (1 shl bit)
                if (i < j) list.add(intArrayOf(i, j))
            }
        }
        list.toTypedArray()
    }

    // Icosahedron 12 vertices & 30 edges for Cyber Crystal Prism
    private val ICOSA_VERTS: Array<FloatArray> by lazy {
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

    private val ICOSA_EDGES: Array<IntArray> by lazy {
        val edges = ArrayList<IntArray>(30)
        for (i in 0 until 12) {
            for (j in i + 1 until 12) {
                val dx = ICOSA_VERTS[i][0] - ICOSA_VERTS[j][0]
                val dy = ICOSA_VERTS[i][1] - ICOSA_VERTS[j][1]
                val dz = ICOSA_VERTS[i][2] - ICOSA_VERTS[j][2]
                val dist = sqrt(dx * dx + dy * dy + dz * dz)
                if (dist < 1.15f) edges.add(intArrayOf(i, j))
            }
        }
        edges.toTypedArray()
    }

    // Metatron's Cube 13 Fruit-of-Life nodes (3D layered)
    private val METATRON_NODES: Array<FloatArray> by lazy {
        val list = ArrayList<FloatArray>(13)
        list.add(floatArrayOf(0f, 0f, 0f))
        for (k in 0 until 6) {
            val a = k * TWO_PI / 6f
            list.add(floatArrayOf(cos(a) * 0.52f, sin(a) * 0.52f, if (k % 2 == 0) 0.14f else -0.14f))
            list.add(floatArrayOf(cos(a) * 1.02f, sin(a) * 1.02f, if (k % 2 == 0) -0.18f else 0.18f))
        }
        list.toTypedArray()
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
        audio: Float,
        out: MutableHoloPoint,
    ) {
        val ratio = index.toFloat() / (total - 1).coerceAtLeast(1)
        val audioBoost = audio.coerceIn(0f, 1f)

        if (AdvancedHologramPatterns.isAdvancedStyle(style)) {
            AdvancedHologramPatterns.computeParticlePoint(
                style = style,
                index = index,
                total = total,
                gx = gx,
                gy = gy,
                gz = gz,
                phase = phase,
                timeSec = timeSec,
                audioBoost = audioBoost,
                out = out,
            )
            return
        }

        when (style) {
            HologramStyle.STANDARD_GLOBE -> {
                val pulse = 1f + sin(timeSec * 3f + gy * 4f) * 0.04f + audioBoost * 0.10f
                out.x = gx * pulse
                out.y = gy * pulse
                out.z = gz * pulse
                out.boost = 1f
                out.isHighlight = abs(gy) < 0.08f
            }

            HologramStyle.QUANTUM_DNA_HELIX -> {
                val twistSpeed = timeSec * (1.8f + audioBoost * 3.8f)
                val y = (ratio * 2f - 1f) * 1.08f
                val helixAngle = y * 4.4f + twistSpeed
                val radius = 0.48f + audioBoost * 0.18f
                if (index % 5 == 0) {
                    // Base-pair rung connecting strand A and B
                    val rungT = ((index / 5) % 9) / 8f * 2f - 1f
                    out.x = cos(helixAngle) * radius * rungT
                    out.y = y
                    out.z = sin(helixAngle) * radius * rungT
                    out.boost = 0.9f
                    out.isHighlight = abs(rungT) < 0.25f
                } else {
                    val strandOffset = if (index % 2 == 0) 0f else PI.toFloat()
                    val a = helixAngle + strandOffset
                    out.x = cos(a) * radius
                    out.y = y
                    out.z = sin(a) * radius
                    out.boost = 1.25f
                    out.isHighlight = index % 2 == 0
                }
            }

            HologramStyle.ARC_REACTOR -> {
                when {
                    ratio < 0.18f -> {
                        // Intense pulsing plasma core
                        val coreScale = 0.24f + audioBoost * 0.14f + 0.03f * sin(timeSec * 8f)
                        out.x = gx * coreScale
                        out.y = gy * coreScale
                        out.z = gz * coreScale
                        out.boost = 1.45f
                        out.isHighlight = true
                    }
                    ratio < 0.65f -> {
                        // 10 radial induction coils + outer rings
                        val u = (ratio - 0.18f) / 0.47f
                        val ringIdx = index % 2
                        val r = if (ringIdx == 0) 0.62f else 0.95f + audioBoost * 0.1f
                        val spin = timeSec * (if (ringIdx == 0) 1.4f else -0.9f)
                        val a = u * TWO_PI + spin
                        val coilMod = if ((index % 10) < 3) 0.08f else 0f
                        out.x = cos(a) * (r + coilMod)
                        out.y = sin(a) * (r + coilMod)
                        out.z = (if (ringIdx == 0) 0.08f else -0.06f) * sin(a * 5f + timeSec * 3f)
                        out.boost = 1.15f
                        out.isHighlight = ringIdx == 0
                    }
                    else -> {
                        // Glowing inverted triangle perimeter particles
                        val u = (ratio - 0.65f) / 0.35f
                        val seg = (u * 3f).toInt().coerceIn(0, 2)
                        val segT = (u * 3f) - seg
                        val tri = arrayOf(
                            0f to 0.78f,
                            -0.72f to -0.48f,
                            0.72f to -0.48f,
                        )
                        val p0 = tri[seg]
                        val p1 = tri[(seg + 1) % 3]
                        val scale = 1f + audioBoost * 0.12f
                        out.x = (p0.first + (p1.first - p0.first) * segT) * scale
                        out.y = (p0.second + (p1.second - p0.second) * segT) * scale
                        out.z = 0.16f + 0.04f * sin(timeSec * 5f + phase)
                        out.boost = 1.3f
                        out.isHighlight = true
                    }
                }
            }

            HologramStyle.NEURAL_BRAIN_SYNAPSE -> {
                val hubA = NEURON_HUBS[index % NEURON_HUBS.size]
                val hubB = NEURON_HUBS[(index * 7 + 3) % NEURON_HUBS.size]
                val travel = ((timeSec * (1.2f + audioBoost * 2.2f) + phase) % 1f)
                val isNode = index % 4 == 0
                if (isNode) {
                    val pulse = 1f + 0.16f * sin(timeSec * 6f + phase) * (0.4f + audioBoost)
                    out.x = hubA[0] * pulse
                    out.y = hubA[1] * pulse
                    out.z = hubA[2] * pulse
                    out.boost = 1.4f
                    out.isHighlight = true
                } else {
                    out.x = hubA[0] + (hubB[0] - hubA[0]) * travel
                    out.y = hubA[1] + (hubB[1] - hubA[1]) * travel
                    out.z = hubA[2] + (hubB[2] - hubA[2]) * travel
                    out.boost = 0.9f + audioBoost * 0.4f
                    out.isHighlight = travel > 0.78f
                }
            }

            HologramStyle.BLACK_HOLE -> {
                when {
                    ratio < 0.68f -> {
                        // Swirling relativistic accretion disk
                        val u = ratio / 0.68f
                        val r = 0.42f + u * 0.85f
                        val angularVel = (2.6f / r.coerceAtLeast(0.35f)) * (1f + audioBoost * 0.9f)
                        val theta = phase + timeSec * angularVel
                        out.x = cos(theta) * r
                        out.z = sin(theta) * r
                        out.y = sin(theta * 2f + timeSec) * 0.04f * (1f + audioBoost)
                        out.boost = if (r < 0.62f) 1.35f else 0.95f
                        out.isHighlight = r < 0.56f
                    }
                    else -> {
                        // Bent gravitational-lensing photon halo arc above & below singularity
                        val u = (ratio - 0.68f) / 0.32f
                        val theta = u * TWO_PI + timeSec * 1.4f
                        val r = 0.44f + 0.12f * sin(u * 12f) + audioBoost * 0.08f
                        val signY = if (index % 2 == 0) 1f else -1f
                        out.x = cos(theta) * r
                        out.y = abs(sin(theta)) * r * 0.88f * signY
                        out.z = sin(theta) * 0.22f
                        out.boost = 1.25f
                        out.isHighlight = true
                    }
                }
            }

            HologramStyle.SOLAR_PLASMA_FLARE -> {
                if (ratio < 0.72f) {
                    // Turbulent boiling solar surface
                    val boil = 0.76f + 0.12f * sin(gx * 7f + timeSec * 4.5f) * cos(gy * 7f - timeSec * 3.8f) +
                        audioBoost * 0.15f
                    out.x = gx * boil
                    out.y = gy * boil
                    out.z = gz * boil
                    out.boost = 1.1f
                    out.isHighlight = boil > 0.86f
                } else {
                    // Erupting magnetic coronal flare loops
                    val u = (ratio - 0.72f) / 0.28f
                    val loopIdx = index % 4
                    val t = (u * 4f) % 1f
                    val loopBaseAngle = loopIdx * (PI.toFloat() / 2f) + timeSec * 0.4f
                    val arch = sin(t * PI.toFloat()) * (0.48f + audioBoost * 0.46f)
                    val span = (t - 0.5f) * 0.75f
                    val baseR = 0.76f + arch
                    out.x = cos(loopBaseAngle) * baseR - sin(loopBaseAngle) * span * 0.35f
                    out.y = span
                    out.z = sin(loopBaseAngle) * baseR + cos(loopBaseAngle) * span * 0.35f
                    out.boost = 1.35f
                    out.isHighlight = true
                }
            }

            HologramStyle.COSMIC_VORTEX_SPIRAL -> {
                val arm = index % 3
                val armOffset = arm * TWO_PI / 3f
                val r = 0.08f + ratio * 1.12f
                val swirl = timeSec * (1.5f + audioBoost * 1.6f)
                val theta = r * 5.2f + armOffset - swirl + (phase * 0.12f)
                val funnelY = (1f - ratio) * 0.36f * sin(timeSec * 1.5f + r * 3f) + (phase - PI.toFloat()) * 0.04f
                out.x = cos(theta) * r
                out.y = funnelY
                out.z = sin(theta) * r
                out.boost = if (r < 0.32f) 1.45f else 1.0f
                out.isHighlight = r < 0.28f || index % 9 == 0
            }

            HologramStyle.CYBER_TESSERACT -> {
                val wAngle1 = timeSec * (0.95f + audioBoost * 1.3f)
                val wAngle2 = timeSec * 0.65f
                val edgeIndex = index % TESSERACT_EDGES.size
                val edge = TESSERACT_EDGES[edgeIndex]
                val t = ((index / TESSERACT_EDGES.size).toFloat() / (total / TESSERACT_EDGES.size).coerceAtLeast(1) +
                    timeSec * 0.55f) % 1f

                val v0 = project4DVertex(TESSERACT_VERTS[edge[0]], wAngle1, wAngle2, audioBoost)
                val v1 = project4DVertex(TESSERACT_VERTS[edge[1]], wAngle1, wAngle2, audioBoost)
                out.x = v0[0] + (v1[0] - v0[0]) * t
                out.y = v0[1] + (v1[1] - v0[1]) * t
                out.z = v0[2] + (v1[2] - v0[2]) * t
                out.boost = if (t < 0.12f || t > 0.88f) 1.45f else 0.95f
                out.isHighlight = t < 0.12f || t > 0.88f
            }

            HologramStyle.SOUNDWAVE_AURORA -> {
                val ribbon = index % 5
                val ribbonZ = (ribbon - 2) * 0.26f
                val x = (ratio * 2f - 1f) * 1.24f
                val amp = 0.26f + audioBoost * 0.62f
                val wave1 = sin(x * 3.4f + timeSec * (2.6f + ribbon * 0.45f) + ribbon)
                val wave2 = cos(x * 6.2f - timeSec * 1.9f + phase * 0.3f) * 0.35f
                val curtainH = ((index % 7) / 6f - 0.5f) * (0.28f + audioBoost * 0.32f)
                out.x = x
                out.y = (wave1 + wave2) * amp + curtainH
                out.z = ribbonZ + sin(x * 2f + timeSec) * 0.18f
                out.boost = 1.05f + audioBoost * 0.35f
                out.isHighlight = ribbon == 2 || abs(curtainH) < 0.05f
            }

            HologramStyle.ATOMIC_ORBITAL -> {
                if (ratio < 0.22f) {
                    val nucScale = 0.22f + audioBoost * 0.09f
                    out.x = gx * nucScale + sin(timeSec * 14f + phase) * 0.02f
                    out.y = gy * nucScale + cos(timeSec * 14f + phase) * 0.02f
                    out.z = gz * nucScale
                    out.boost = 1.5f
                    out.isHighlight = true
                } else {
                    val orbitIdx = index % 4
                    val tiltX = orbitIdx * (PI.toFloat() / 4f) + 0.35f
                    val tiltZ = orbitIdx * 0.85f
                    val speed = timeSec * (2.8f + orbitIdx * 0.65f + audioBoost * 2.5f)
                    val theta = ratio * TWO_PI * 4f + speed
                    val rx = 1.02f * cos(theta)
                    val ry = 0.42f * sin(theta)
                    // Rotate ellipse into 3D orbital plane
                    val y1 = ry * cos(tiltX)
                    val z1 = ry * sin(tiltX)
                    out.x = rx * cos(tiltZ) - y1 * sin(tiltZ)
                    out.y = rx * sin(tiltZ) + y1 * cos(tiltZ)
                    out.z = z1
                    out.boost = if (index % 15 == 0) 1.6f else 0.95f
                    out.isHighlight = index % 15 == 0
                }
            }

            HologramStyle.MATRIX_HARMONIC -> {
                val colCount = 20
                val col = index % colCount
                val rowInCol = (index / colCount).toFloat() / (total / colCount).coerceAtLeast(1)
                val lon = (col.toFloat() / colCount) * TWO_PI
                val fall = ((rowInCol + timeSec * (0.45f + (col % 3) * 0.14f)) % 1f)
                val lat = (fall * 2f - 1f) * (PI.toFloat() * 0.48f)
                val eqBar = 0.86f + abs(sin(lon * 3f + timeSec * 5f)) * (0.14f + audioBoost * 0.36f)
                out.x = cos(lat) * cos(lon) * eqBar
                out.y = sin(lat) * eqBar
                out.z = cos(lat) * sin(lon) * eqBar
                out.boost = if (fall > 0.84f) 1.45f else 0.95f
                out.isHighlight = fall > 0.84f
            }

            HologramStyle.CYBER_LOTUS -> {
                val layer = index % 3
                val petals = when (layer) {
                    0 -> 6f
                    1 -> 10f
                    else -> 14f
                }
                val theta = ratio * TWO_PI * 3f + timeSec * (if (layer % 2 == 0) 0.45f else -0.35f)
                val bloom = 0.35f + audioBoost * 0.55f
                val rBase = 0.34f + layer * 0.27f
                val petalWave = abs(cos(petals * 0.5f * theta))
                val r = rBase * (0.48f + 0.65f * petalWave) * (0.85f + bloom * 0.35f)
                val cupHeight = (layer * 0.22f - 0.18f) * (1f - bloom * 0.45f) + petalWave * 0.24f
                out.x = cos(theta) * r
                out.y = cupHeight - 0.15f
                out.z = sin(theta) * r
                out.boost = 1.15f
                out.isHighlight = petalWave > 0.86f
            }

            HologramStyle.QUANTUM_GYROSCOPE -> {
                if (ratio < 0.15f) {
                    val s = 0.24f + audioBoost * 0.12f
                    out.x = gx * s
                    out.y = gy * s
                    out.z = gz * s
                    out.boost = 1.45f
                    out.isHighlight = true
                } else {
                    val ring = index % 4
                    val r = 0.52f + ring * 0.16f
                    val a = ratio * TWO_PI * 6f
                    val speed = timeSec * (1.2f + ring * 0.55f + audioBoost * 1.8f)
                    val px = cos(a) * r
                    val py = sin(a) * r
                    val tiltA = speed * (if (ring % 2 == 0) 1f else -1f)
                    val tiltB = speed * 0.7f + ring * 0.8f
                    val x1 = px * cos(tiltA)
                    val z1 = px * sin(tiltA)
                    out.x = x1
                    out.y = py * cos(tiltB) - z1 * sin(tiltB)
                    out.z = py * sin(tiltB) + z1 * cos(tiltB)
                    out.boost = 1.1f
                    out.isHighlight = ring == 0 || ring == 3
                }
            }

            HologramStyle.FERROFLUID_SPIKE -> {
                val freq = 5f
                val t = timeSec * (2.6f + audioBoost * 2.5f)
                val harmonic = abs(sin(gx * freq + t) * cos(gy * freq - t * 0.8f) * sin(gz * freq + t * 0.6f))
                val spike = harmonic.pow(2.4f) * (0.28f + audioBoost * 0.88f)
                val rad = 0.66f + spike
                out.x = gx * rad
                out.y = gy * rad
                out.z = gz * rad
                out.boost = 1f + spike * 0.75f
                out.isHighlight = spike > 0.22f
            }

            HologramStyle.SPECTRUM_EQUALIZER_ORB -> {
                val band = index % 24
                val tier = (index / 24) % 4
                val freqWave = abs(sin(band * 0.7f + timeSec * 7.5f) * cos(band * 0.35f - timeSec * 4.2f))
                val barLen = 0.68f + (tier / 3f) * (0.16f + freqWave * (0.32f + audioBoost * 0.68f))
                out.x = gx * barLen
                out.y = gy * barLen
                out.z = gz * barLen
                out.boost = 1f + tier * 0.14f
                out.isHighlight = tier == 3
            }

            HologramStyle.SUPERNOVA_STARBURST -> {
                val cycle = (timeSec * (0.75f + audioBoost * 1.4f) + (index % 7) * 0.08f) % 1f
                val burstCurve = sin(cycle * PI.toFloat()).pow(0.75f)
                val rad = 0.18f + burstCurve * (0.98f + audioBoost * 0.45f)
                val streakTwist = cycle * 0.6f
                val rx = gx * cos(streakTwist) - gz * sin(streakTwist)
                val rz = gx * sin(streakTwist) + gz * cos(streakTwist)
                out.x = rx * rad
                out.y = gy * rad
                out.z = rz * rad
                out.boost = 1.4f - cycle * 0.4f
                out.isHighlight = cycle < 0.28f || cycle > 0.85f
            }

            HologramStyle.WORMHOLE_TUNNEL -> {
                val ringCount = 14
                val ringIdx = index % ringCount
                val inRingU = ((index / ringCount).toFloat() / (total / ringCount).coerceAtLeast(1))
                val depthTravel = ((ringIdx.toFloat() / ringCount) + timeSec * (0.55f + audioBoost * 0.9f)) % 1f
                val z = -1.45f + depthTravel * 2.35f
                val funnelR = 0.24f + depthTravel * 0.88f
                val twist = depthTravel * 4.5f + timeSec * 1.2f
                val angle = inRingU * TWO_PI + twist
                out.x = cos(angle) * funnelR
                out.y = sin(angle) * funnelR
                out.z = z
                out.boost = 0.85f + depthTravel * 0.6f
                out.isHighlight = depthTravel > 0.72f
            }

            HologramStyle.CYBER_CRYSTAL_PRISM -> {
                val edgeIndex = index % ICOSA_EDGES.size
                val edge = ICOSA_EDGES[edgeIndex]
                val t = ((index / ICOSA_EDGES.size).toFloat() / (total / ICOSA_EDGES.size).coerceAtLeast(1) +
                    timeSec * 0.4f) % 1f
                val scale = 0.94f + audioBoost * 0.16f
                val v0 = ICOSA_VERTS[edge[0]]
                val v1 = ICOSA_VERTS[edge[1]]
                out.x = (v0[0] + (v1[0] - v0[0]) * t) * scale
                out.y = (v0[1] + (v1[1] - v0[1]) * t) * scale
                out.z = (v0[2] + (v1[2] - v0[2]) * t) * scale
                out.boost = if (t < 0.1f || t > 0.9f) 1.5f else 1.0f
                out.isHighlight = t < 0.1f || t > 0.9f
            }

            HologramStyle.PHOENIX_WINGS -> {
                if (ratio < 0.18f) {
                    // Heart / core sphere
                    val s = 0.28f + audioBoost * 0.10f
                    out.x = gx * s
                    out.y = gy * s
                    out.z = gz * s
                    out.boost = 1.4f
                    out.isHighlight = true
                } else {
                    // Symmetric twin particle wings flapping in 3D
                    val side = if (index % 2 == 0) 1f else -1f
                    val u = ((ratio - 0.18f) / 0.82f)
                    val featherLayer = (index / 2) % 4
                    val span = 0.24f + u * (0.98f + audioBoost * 0.22f)
                    val flap = sin(timeSec * (2.8f + audioBoost * 2.5f) - span * 2.4f) * (0.20f + audioBoost * 0.26f)
                    val archY = -0.35f + sin(u * PI.toFloat()) * 0.56f - featherLayer * 0.14f + flap
                    out.x = side * span
                    out.y = -archY
                    out.z = sin(span * 2.5f + featherLayer) * 0.24f - abs(flap) * 0.4f
                    out.boost = 1.15f + (1f - u) * 0.25f
                    out.isHighlight = featherLayer == 0
                }
            }

            HologramStyle.SONAR_RADAR_PULSE -> {
                val ring = index % 5
                val baseR = 0.22f + ring * 0.20f
                val pulseRipple = ((timeSec * (0.85f + audioBoost * 0.9f) + ring * 0.2f) % 1f)
                val angle = ratio * TWO_PI * 3f + timeSec * 0.35f
                val r = if (ring == 4) 0.15f + pulseRipple * 1.05f else baseR
                // Tilt radar plane like an angled hologram dish
                out.x = cos(angle) * r
                out.y = sin(angle) * r * 0.42f + (if (ring == 4) -0.05f else 0f)
                out.z = sin(angle) * r * 0.88f
                val beamAngle = (timeSec * 2.4f) % TWO_PI
                val nearBeam = abs(((angle % TWO_PI) - beamAngle)) < 0.35f
                out.boost = if (nearBeam || ring == 4) 1.45f else 0.9f
                out.isHighlight = nearBeam
            }

            HologramStyle.METATRON_CUBE -> {
                // Distribute particles along all 78 connecting sacred lines + outer hex circles
                val totalPairs = 78
                val pairIdx = index % totalPairs
                var count = 0
                var nA = 0
                var nB = 1
                outer@ for (a in 0 until 13) {
                    for (b in a + 1 until 13) {
                        if (count == pairIdx) {
                            nA = a; nB = b
                            break@outer
                        }
                        count++
                    }
                }
                val t = ((index / totalPairs).toFloat() / (total / totalPairs).coerceAtLeast(1) +
                    timeSec * (0.35f + audioBoost * 0.5f)) % 1f
                val va = METATRON_NODES[nA]
                val vb = METATRON_NODES[nB]
                val scale = 0.95f + audioBoost * 0.14f
                out.x = (va[0] + (vb[0] - va[0]) * t) * scale
                out.y = (va[1] + (vb[1] - va[1]) * t) * scale
                out.z = (va[2] + (vb[2] - va[2]) * t) * scale
                out.boost = if (t < 0.12f || t > 0.88f) 1.45f else 0.92f
                out.isHighlight = t < 0.12f || t > 0.88f
            }

            else -> Unit
        }
    }

    internal const val HOLO_FOV = 2.65f

    internal data class Projected3D(
        val x: Float,
        val y: Float,
        val z: Float,
        val scale: Float,
        val depthBrightness: Float,
    )

    internal fun project3D(
        px: Float,
        py: Float,
        pz: Float,
        centerX: Float,
        centerY: Float,
        baseRadius: Float,
        cosY: Float,
        sinY: Float,
        cosX: Float,
        sinX: Float,
    ): Projected3D {
        val rx1 = px * cosY - pz * sinY
        val rz1 = px * sinY + pz * cosY
        val ry2 = py * cosX - rz1 * sinX
        val rz2 = py * sinX + rz1 * cosX
        val camDepth = (HOLO_FOV + rz2).coerceAtLeast(0.75f)
        val persp = HOLO_FOV / camDepth
        val brightness = ((1.20f - rz2) / 2.25f).coerceIn(0.22f, 1.0f)
        return Projected3D(
            x = centerX + rx1 * baseRadius * persp,
            y = centerY + ry2 * baseRadius * persp,
            z = rz2,
            scale = persp,
            depthBrightness = brightness,
        )
    }

    private data class DepthLine3D(
        val p0: Projected3D,
        val p1: Projected3D,
        val color: Color,
        val baseStroke: Float,
        val baseAlpha: Float,
    ) {
        val midZ: Float get() = (p0.z + p1.z) * 0.5f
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

        fun project(px: Float, py: Float, pz: Float): Projected3D {
            return project3D(px, py, pz, centerX, centerY, baseRadius, cosY, sinY, cosX, sinX)
        }

        val depthLines = ArrayList<DepthLine3D>(64)

        with(drawScope) {
            when (style) {
                HologramStyle.ARC_REACTOR -> {
                    val c = Offset(centerX, centerY)
                    drawCircle(
                        color = colorTheme.highlight.copy(alpha = (0.35f + audio * 0.45f) * alphaScale),
                        radius = baseRadius * (0.28f + audio * 0.12f),
                        center = c,
                        style = Stroke(width = 2.4f),
                    )
                    val s = 1f + audio * 0.12f
                    val p0 = project(0f, 0.78f * s, -0.18f)
                    val p1 = project(-0.72f * s, -0.48f * s, -0.18f)
                    val p2 = project(0.72f * s, -0.48f * s, -0.18f)
                    val pBack0 = project(0f, 0.78f * s, 0.18f)
                    val pBack1 = project(-0.72f * s, -0.48f * s, 0.18f)
                    val pBack2 = project(0.72f * s, -0.48f * s, 0.18f)
                    depthLines.add(DepthLine3D(p0, p1, colorTheme.highlight, 2.2f, 0.70f))
                    depthLines.add(DepthLine3D(p1, p2, colorTheme.highlight, 2.2f, 0.70f))
                    depthLines.add(DepthLine3D(p2, p0, colorTheme.highlight, 2.2f, 0.70f))
                    depthLines.add(DepthLine3D(pBack0, pBack1, colorTheme.primary, 1.6f, 0.45f))
                    depthLines.add(DepthLine3D(pBack1, pBack2, colorTheme.primary, 1.6f, 0.45f))
                    depthLines.add(DepthLine3D(pBack2, pBack0, colorTheme.primary, 1.6f, 0.45f))
                    depthLines.add(DepthLine3D(p0, pBack0, colorTheme.secondary, 1.4f, 0.40f))
                    depthLines.add(DepthLine3D(p1, pBack1, colorTheme.secondary, 1.4f, 0.40f))
                    depthLines.add(DepthLine3D(p2, pBack2, colorTheme.secondary, 1.4f, 0.40f))
                }

                HologramStyle.NEURAL_BRAIN_SYNAPSE -> {
                    val baseA = (0.28f + audio * 0.40f)
                    for (i in NEURON_HUBS.indices) {
                        val a = NEURON_HUBS[i]
                        val b = NEURON_HUBS[(i * 7 + 3) % NEURON_HUBS.size]
                        depthLines.add(
                            DepthLine3D(
                                project(a[0], a[1], a[2]),
                                project(b[0], b[1], b[2]),
                                colorTheme.primary,
                                1.55f,
                                baseA,
                            ),
                        )
                    }
                }

                HologramStyle.BLACK_HOLE -> {
                    val c = Offset(centerX, centerY)
                    val holeR = baseRadius * 0.34f
                    drawCircle(
                        color = ObsidianVoid.copy(alpha = 0.94f * alphaScale),
                        radius = holeR,
                        center = c,
                    )
                    drawCircle(
                        color = colorTheme.highlight.copy(alpha = (0.65f + audio * 0.3f) * alphaScale),
                        radius = holeR,
                        center = c,
                        style = Stroke(width = 2.2f),
                    )
                }

                HologramStyle.CYBER_TESSERACT -> {
                    val wAngle1 = timeSec * (0.95f + audio * 1.3f)
                    val wAngle2 = timeSec * 0.65f
                    val baseA = (0.55f + audio * 0.35f)
                    for (edge in TESSERACT_EDGES) {
                        val v0 = project4DVertex(TESSERACT_VERTS[edge[0]], wAngle1, wAngle2, audio)
                        val v1 = project4DVertex(TESSERACT_VERTS[edge[1]], wAngle1, wAngle2, audio)
                        depthLines.add(
                            DepthLine3D(
                                project(v0[0], v0[1], v0[2]),
                                project(v1[0], v1[1], v1[2]),
                                colorTheme.primary,
                                1.9f,
                                baseA,
                            ),
                        )
                    }
                }

                HologramStyle.CYBER_CRYSTAL_PRISM -> {
                    val scale = 0.94f + audio * 0.16f
                    val baseA = (0.56f + audio * 0.35f)
                    for (edge in ICOSA_EDGES) {
                        val a = ICOSA_VERTS[edge[0]]
                        val b = ICOSA_VERTS[edge[1]]
                        depthLines.add(
                            DepthLine3D(
                                project(a[0] * scale, a[1] * scale, a[2] * scale),
                                project(b[0] * scale, b[1] * scale, b[2] * scale),
                                colorTheme.highlight,
                                1.9f,
                                baseA,
                            ),
                        )
                    }
                }

                HologramStyle.SONAR_RADAR_PULSE -> {
                    val beamAngle = timeSec * 2.4f
                    val origin = project(0f, 0f, 0f)
                    val end = project(cos(beamAngle) * 1.05f, sin(beamAngle) * 0.44f, sin(beamAngle) * 0.92f)
                    depthLines.add(DepthLine3D(origin, end, colorTheme.highlight, 2.7f, 0.85f))
                }

                HologramStyle.METATRON_CUBE -> {
                    val scale = 0.95f + audio * 0.14f
                    val baseA = (0.28f + audio * 0.30f)
                    for (a in 0 until 13) {
                        for (b in a + 1 until 13) {
                            val va = METATRON_NODES[a]
                            val vb = METATRON_NODES[b]
                            depthLines.add(
                                DepthLine3D(
                                    project(va[0] * scale, va[1] * scale, va[2] * scale),
                                    project(vb[0] * scale, vb[1] * scale, vb[2] * scale),
                                    colorTheme.primary,
                                    1.3f,
                                    baseA,
                                ),
                            )
                        }
                    }
                }

                HologramStyle.SUPERNOVA_STARBURST -> {
                    val rayCount = 12
                    val lineAlpha = (0.35f + audio * 0.45f) * alphaScale
                    val centerProj = project(0f, 0f, 0f)
                    for (k in 0 until rayCount) {
                        val a = k * TWO_PI / rayCount + timeSec * 0.4f
                        val len = 0.65f + 0.55f * abs(sin(timeSec * 3.5f + k)) + audio * 0.45f
                        val end = project(cos(a) * len, sin(a) * len, sin(a * 2f) * 0.42f)
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    colorTheme.highlight.copy(alpha = (lineAlpha * end.depthBrightness).coerceIn(0f, 1f)),
                                    Color.Transparent,
                                ),
                                start = Offset(centerProj.x, centerProj.y),
                                end = Offset(end.x, end.y),
                            ),
                            start = Offset(centerProj.x, centerProj.y),
                            end = Offset(end.x, end.y),
                            strokeWidth = (2.2f * end.scale).coerceIn(0.9f, 4f),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                else -> Unit
            }

            if (depthLines.isNotEmpty()) {
                depthLines.sortByDescending { it.midZ }
                for (line in depthLines) {
                    val depthLum = ((line.p0.depthBrightness + line.p1.depthBrightness) * 0.5f).coerceIn(0.18f, 1.0f)
                    val avgScale = ((line.p0.scale + line.p1.scale) * 0.5f).coerceIn(0.55f, 1.6f)
                    val finalAlpha = (line.baseAlpha * depthLum * alphaScale).coerceIn(0f, 1f)
                    drawLine(
                        color = line.color.copy(alpha = finalAlpha),
                        start = Offset(line.p0.x, line.p0.y),
                        end = Offset(line.p1.x, line.p1.y),
                        strokeWidth = (line.baseStroke * avgScale).coerceIn(0.75f, 4.2f),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        if (AdvancedHologramPatterns.isAdvancedStyle(style)) {
            AdvancedHologramPatterns.drawVectorLayer(
                drawScope = drawScope,
                style = style,
                centerX = centerX,
                centerY = centerY,
                baseRadius = baseRadius,
                cosY = cosY,
                sinY = sinY,
                cosX = cosX,
                sinX = sinX,
                timeSec = timeSec,
                audio = audio,
                alphaScale = alphaScale,
                colorTheme = colorTheme,
            )
        }
    }

    private fun project4DVertex(v: FloatArray, a1: Float, a2: Float, audio: Float): FloatArray {
        val x = v[0] * 0.66f
        val y = v[1] * 0.66f
        val z = v[2] * 0.66f
        val w = v[3] * 0.66f

        // Rotate XW
        val rx = x * cos(a1) - w * sin(a1)
        val rw1 = x * sin(a1) + w * cos(a1)
        // Rotate ZW
        val rz = z * cos(a2) - rw1 * sin(a2)
        val rw2 = z * sin(a2) + rw1 * cos(a2)

        val dist4D = 1.85f + audio * 0.2f
        val proj = 1.35f / (dist4D - rw2).coerceAtLeast(0.55f)
        return floatArrayOf(rx * proj, y * proj, rz * proj)
    }
}

@Composable
fun HologramStyleMiniGlyph(
    style: HologramStyle,
    colorTheme: OmniColorTheme,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.38f
        val primary = colorTheme.primary
        val highlight = colorTheme.highlight

        when (style) {
            HologramStyle.QUANTUM_DNA_HELIX -> {
                for (i in 0..8) {
                    val t = i / 8f
                    val y = cy - r + t * r * 2f
                    val dx = sin(t * 2f * PI.toFloat()) * r * 0.65f
                    drawLine(primary.copy(alpha = 0.55f), Offset(cx - dx, y), Offset(cx + dx, y), strokeWidth = 1.4f)
                    drawCircle(highlight, 2.6f, Offset(cx - dx, y))
                    drawCircle(primary, 2.6f, Offset(cx + dx, y))
                }
            }
            HologramStyle.ARC_REACTOR -> {
                drawCircle(primary, r, Offset(cx, cy), style = Stroke(2f))
                drawCircle(highlight, r * 0.38f, Offset(cx, cy))
                val path = Path().apply {
                    moveTo(cx, cy + r * 0.72f)
                    lineTo(cx - r * 0.65f, cy - r * 0.48f)
                    lineTo(cx + r * 0.65f, cy - r * 0.48f)
                    close()
                }
                drawPath(path, highlight.copy(alpha = 0.85f), style = Stroke(1.6f))
            }
            HologramStyle.NEURAL_BRAIN_SYNAPSE -> {
                val pts = listOf(
                    Offset(cx - r * 0.6f, cy - r * 0.3f),
                    Offset(cx, cy - r * 0.7f),
                    Offset(cx + r * 0.65f, cy - r * 0.25f),
                    Offset(cx - r * 0.35f, cy + r * 0.55f),
                    Offset(cx + r * 0.45f, cy + r * 0.55f),
                    Offset(cx, cy),
                )
                pts.forEach { a ->
                    pts.forEach { b ->
                        drawLine(primary.copy(alpha = 0.35f), a, b, strokeWidth = 1f)
                    }
                }
                pts.forEach { drawCircle(highlight, 2.6f, it) }
            }
            HologramStyle.BLACK_HOLE -> {
                drawCircle(ObsidianVoid, r * 0.42f, Offset(cx, cy))
                drawCircle(highlight, r * 0.44f, Offset(cx, cy), style = Stroke(2f))
                drawOval(
                    color = primary,
                    topLeft = Offset(cx - r * 1.05f, cy - r * 0.28f),
                    size = androidx.compose.ui.geometry.Size(r * 2.1f, r * 0.56f),
                    style = Stroke(1.8f),
                )
            }
            HologramStyle.SOLAR_PLASMA_FLARE -> {
                drawCircle(primary.copy(alpha = 0.85f), r * 0.65f, Offset(cx, cy), style = Stroke(2.2f))
                drawArc(highlight, -40f, 120f, false, Offset(cx - r, cy - r), androidx.compose.ui.geometry.Size(r * 2f, r * 2f), style = Stroke(2f))
                drawArc(primary, 140f, 120f, false, Offset(cx - r, cy - r), androidx.compose.ui.geometry.Size(r * 2f, r * 2f), style = Stroke(2f))
            }
            HologramStyle.COSMIC_VORTEX_SPIRAL -> {
                for (i in 0..18) {
                    val t = i / 18f
                    val a = t * 4.5f * PI.toFloat()
                    val rad = t * r
                    drawCircle(if (i < 5) highlight else primary, 2.1f, Offset(cx + cos(a) * rad, cy + sin(a) * rad))
                }
            }
            HologramStyle.CYBER_TESSERACT -> {
                val o = r * 0.82f
                val i = r * 0.42f
                drawRect(primary, Offset(cx - o, cy - o), androidx.compose.ui.geometry.Size(o * 2, o * 2), style = Stroke(1.6f))
                drawRect(highlight, Offset(cx - i, cy - i), androidx.compose.ui.geometry.Size(i * 2, i * 2), style = Stroke(1.6f))
                drawLine(primary, Offset(cx - o, cy - o), Offset(cx - i, cy - i), 1.3f)
                drawLine(primary, Offset(cx + o, cy - o), Offset(cx + i, cy - i), 1.3f)
                drawLine(primary, Offset(cx - o, cy + o), Offset(cx - i, cy + i), 1.3f)
                drawLine(primary, Offset(cx + o, cy + o), Offset(cx + i, cy + i), 1.3f)
            }
            HologramStyle.SOUNDWAVE_AURORA -> {
                for (layer in -1..1) {
                    val path = Path()
                    for (xStep in 0..12) {
                        val t = xStep / 12f
                        val x = cx - r + t * r * 2f
                        val y = cy + layer * 4f + sin(t * 2f * PI.toFloat() + layer) * r * 0.4f
                        if (xStep == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, if (layer == 0) highlight else primary, style = Stroke(1.8f))
                }
            }
            HologramStyle.ATOMIC_ORBITAL -> {
                drawCircle(highlight, 3.5f, Offset(cx, cy))
                drawOval(primary, Offset(cx - r, cy - r * 0.35f), androidx.compose.ui.geometry.Size(r * 2f, r * 0.7f), style = Stroke(1.5f))
                drawOval(primary, Offset(cx - r * 0.35f, cy - r), androidx.compose.ui.geometry.Size(r * 0.7f, r * 2f), style = Stroke(1.5f))
            }
            HologramStyle.MATRIX_HARMONIC -> {
                for (col in -2..2) {
                    for (row in -2..2) {
                        if (col * col + row * row <= 6) {
                            drawCircle(if (row == 2) highlight else primary, 2f, Offset(cx + col * r * 0.36f, cy + row * r * 0.36f))
                        }
                    }
                }
            }
            HologramStyle.CYBER_LOTUS -> {
                for (k in 0 until 8) {
                    val a = k * PI.toFloat() / 4f
                    drawLine(primary, Offset(cx, cy), Offset(cx + cos(a) * r, cy + sin(a) * r), 1.6f)
                    drawCircle(highlight, 2.2f, Offset(cx + cos(a) * r * 0.85f, cy + sin(a) * r * 0.85f))
                }
            }
            HologramStyle.QUANTUM_GYROSCOPE -> {
                drawCircle(primary, r, Offset(cx, cy), style = Stroke(1.6f))
                drawOval(highlight, Offset(cx - r * 0.75f, cy - r * 0.35f), androidx.compose.ui.geometry.Size(r * 1.5f, r * 0.7f), style = Stroke(1.6f))
                drawCircle(highlight, 3.2f, Offset(cx, cy))
            }
            HologramStyle.FERROFLUID_SPIKE -> {
                val path = Path()
                for (i in 0..16) {
                    val a = i * 2f * PI.toFloat() / 16f
                    val rad = if (i % 2 == 0) r * 1.05f else r * 0.52f
                    val pt = Offset(cx + cos(a) * rad, cy + sin(a) * rad)
                    if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                path.close()
                drawPath(path, primary, style = Stroke(1.8f))
            }
            HologramStyle.SPECTRUM_EQUALIZER_ORB -> {
                for (k in 0 until 12) {
                    val a = k * 2f * PI.toFloat() / 12f
                    val len = if (k % 2 == 0) r * 1.05f else r * 0.72f
                    drawLine(primary, Offset(cx + cos(a) * r * 0.4f, cy + sin(a) * r * 0.4f), Offset(cx + cos(a) * len, cy + sin(a) * len), 2f, StrokeCap.Round)
                }
            }
            HologramStyle.SUPERNOVA_STARBURST -> {
                drawCircle(highlight, 3.5f, Offset(cx, cy))
                for (k in 0 until 8) {
                    val a = k * PI.toFloat() / 4f
                    drawLine(primary, Offset(cx, cy), Offset(cx + cos(a) * r, cy + sin(a) * r), 1.8f)
                }
            }
            HologramStyle.WORMHOLE_TUNNEL -> {
                drawCircle(primary, r, Offset(cx, cy), style = Stroke(1.5f))
                drawCircle(primary.copy(alpha = 0.8f), r * 0.65f, Offset(cx, cy), style = Stroke(1.5f))
                drawCircle(highlight, r * 0.32f, Offset(cx, cy), style = Stroke(1.5f))
            }
            HologramStyle.CYBER_CRYSTAL_PRISM -> {
                val pts = Array(6) { k ->
                    val a = k * PI.toFloat() / 3f - PI.toFloat() / 2f
                    Offset(cx + cos(a) * r * 0.9f, cy + sin(a) * r * 0.9f)
                }
                for (k in 0 until 6) {
                    drawLine(highlight, pts[k], pts[(k + 1) % 6], 1.6f)
                    drawLine(primary.copy(alpha = 0.7f), Offset(cx, cy), pts[k], 1.2f)
                }
            }
            HologramStyle.PHOENIX_WINGS -> {
                drawCircle(highlight, 3.2f, Offset(cx, cy))
                drawArc(primary, 190f, 110f, false, Offset(cx - r * 1.1f, cy - r * 0.7f), androidx.compose.ui.geometry.Size(r, r * 1.2f), style = Stroke(2f))
                drawArc(primary, 240f, 110f, false, Offset(cx + r * 0.1f, cy - r * 0.7f), androidx.compose.ui.geometry.Size(r, r * 1.2f), style = Stroke(2f))
            }
            HologramStyle.SONAR_RADAR_PULSE -> {
                drawCircle(primary.copy(alpha = 0.55f), r, Offset(cx, cy), style = Stroke(1.4f))
                drawCircle(primary.copy(alpha = 0.75f), r * 0.55f, Offset(cx, cy), style = Stroke(1.4f))
                drawLine(highlight, Offset(cx, cy), Offset(cx + r * 0.78f, cy - r * 0.55f), 2f, StrokeCap.Round)
            }
            HologramStyle.METATRON_CUBE -> {
                val pts = Array(6) { k ->
                    val a = k * PI.toFloat() / 3f
                    Offset(cx + cos(a) * r * 0.9f, cy + sin(a) * r * 0.9f)
                }
                for (i in 0 until 6) {
                    drawLine(highlight, pts[i], pts[(i + 1) % 6], 1.4f)
                    drawLine(primary.copy(alpha = 0.55f), pts[i], pts[(i + 2) % 6], 1.1f)
                }
                drawCircle(highlight, 2.5f, Offset(cx, cy))
            }
            HologramStyle.STANDARD_GLOBE -> {
                drawCircle(primary, r * 0.9f, Offset(cx, cy), style = Stroke(1.8f))
                drawOval(highlight.copy(alpha = 0.7f), Offset(cx - r * 0.45f, cy - r * 0.9f), androidx.compose.ui.geometry.Size(r * 0.9f, r * 1.8f), style = Stroke(1.4f))
                drawLine(primary.copy(alpha = 0.7f), Offset(cx - r * 0.9f, cy), Offset(cx + r * 0.9f, cy), 1.4f)
            }
            else -> {
                AdvancedHologramPatterns.drawMiniGlyph(
                    drawScope = this,
                    style = style,
                    cx = cx,
                    cy = cy,
                    r = r,
                    primary = primary,
                    highlight = highlight,
                )
            }
        }
    }
}
