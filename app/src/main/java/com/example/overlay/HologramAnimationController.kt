package com.example.overlay

import com.example.agent.AgentVisualState
import com.example.data.HologramStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AnimationBucket {
    SPEAKING_AVATAR,
    LISTENING_WAVES,
    THINKING_INTELLIGENCE,
    EXECUTING_POWER,
    SLEEP_IDLE,
}

data class AutoHologramSelection(
    val style: HologramStyle = HologramStyle.QUANTUM_STRING_VIBRATION,
    val preferAvatar: Boolean = false,
    val bucket: AnimationBucket = AnimationBucket.LISTENING_WAVES,
    val sequenceNumber: Long = 0L,
)

/**
 * Context-aware state controller that rotates smoothly through all 30 sci-fi hologram styles
 * based on Omni's live state (Listening, Thinking/Searching/Memory, Executing Phone Actions, or Speaking).
 */
object HologramAnimationController {

    private val LISTENING_STYLES = listOf(
        HologramStyle.QUANTUM_STRING_VIBRATION,
        HologramStyle.HYPER_GRID_WAVE_TERRAIN,
        HologramStyle.SPECTRUM_EQUALIZER_ORB,
        HologramStyle.SOUNDWAVE_AURORA,
        HologramStyle.FERROFLUID_SPIKE,
        HologramStyle.SONAR_RADAR_PULSE,
    )

    private val THINKING_STYLES = listOf(
        HologramStyle.MOBIUS_INFINITY_LOOP,
        HologramStyle.HOLOGRAPHIC_DNA_TORUS,
        HologramStyle.CHRONOS_HOURGLASS_VORTEX,
        HologramStyle.NEURAL_BRAIN_SYNAPSE,
        HologramStyle.QUANTUM_DNA_HELIX,
        HologramStyle.CYBER_TESSERACT,
        HologramStyle.METATRON_CUBE,
        HologramStyle.MATRIX_HARMONIC,
    )

    private val EXECUTING_STYLES = listOf(
        HologramStyle.DYSON_SPHERE_CAGE,
        HologramStyle.PLASMA_LIGHTNING_STORM,
        HologramStyle.CELESTIAL_ASTROLABE_CLOCK,
        HologramStyle.ORIGAMI_CYBER_FALCON,
        HologramStyle.CYBER_OCTOPUS_NEBULA,
        HologramStyle.ARC_REACTOR,
        HologramStyle.BLACK_HOLE,
        HologramStyle.QUANTUM_GYROSCOPE,
        HologramStyle.ATOMIC_ORBITAL,
        HologramStyle.SOLAR_PLASMA_FLARE,
        HologramStyle.COSMIC_VORTEX_SPIRAL,
        HologramStyle.CYBER_LOTUS,
        HologramStyle.SUPERNOVA_STARBURST,
        HologramStyle.WORMHOLE_TUNNEL,
        HologramStyle.CYBER_CRYSTAL_PRISM,
        HologramStyle.PHOENIX_WINGS,
    )

    private val ALL_THIRTY_STYLES: List<HologramStyle> =
        LISTENING_STYLES + THINKING_STYLES + EXECUTING_STYLES

    private var listeningCursor = 0
    private var thinkingCursor = 0
    private var executingCursor = 0
    private var showcaseCursor = 0
    private var lastBucket: AnimationBucket? = null
    private var lastTransitionAtMs: Long = 0L

    private val _selection = MutableStateFlow(AutoHologramSelection())
    val selection: StateFlow<AutoHologramSelection> = _selection.asStateFlow()

    @Synchronized
    fun onVisualStateChanged(newState: AgentVisualState) {
        val bucket = bucketFor(newState)
        if (bucket == AnimationBucket.SLEEP_IDLE) {
            lastBucket = bucket
            return
        }

        if (bucket == AnimationBucket.SPEAKING_AVATAR) {
            lastBucket = bucket
            _selection.value = _selection.value.copy(
                preferAvatar = true,
                bucket = bucket,
                sequenceNumber = _selection.value.sequenceNumber + 1L,
            )
            return
        }

        val now = System.currentTimeMillis()
        // Pick a fresh style whenever entering this category from another category
        // (coalescing rapid sub-400ms duplicate updates inside the same bucket)
        if (bucket != lastBucket || now - lastTransitionAtMs > 4_000L) {
            lastBucket = bucket
            lastTransitionAtMs = now
            advanceWithinBucket(bucket)
        }
    }

    @Synchronized
    fun rotateNext(visualState: AgentVisualState, isServiceRunning: Boolean) {
        if (!isServiceRunning) {
            // In-app HUD showcase rotates smoothly across all 30 unique designs over time
            val style = nextFromAllThirty()
            _selection.value = AutoHologramSelection(
                style = style,
                preferAvatar = false,
                bucket = AnimationBucket.EXECUTING_POWER,
                sequenceNumber = _selection.value.sequenceNumber + 1L,
            )
            return
        }

        val bucket = bucketFor(visualState)
        if (bucket == AnimationBucket.SPEAKING_AVATAR || bucket == AnimationBucket.SLEEP_IDLE) return
        lastTransitionAtMs = System.currentTimeMillis()
        advanceWithinBucket(bucket)
    }

    private fun advanceWithinBucket(bucket: AnimationBucket) {
        val currentStyle = _selection.value.style
        val nextStyle = when (bucket) {
            AnimationBucket.LISTENING_WAVES -> {
                var candidate = LISTENING_STYLES[listeningCursor % LISTENING_STYLES.size]
                listeningCursor++
                if (candidate == currentStyle && LISTENING_STYLES.size > 1) {
                    candidate = LISTENING_STYLES[listeningCursor % LISTENING_STYLES.size]
                    listeningCursor++
                }
                candidate
            }

            AnimationBucket.THINKING_INTELLIGENCE -> {
                var candidate = THINKING_STYLES[thinkingCursor % THINKING_STYLES.size]
                thinkingCursor++
                if (candidate == currentStyle && THINKING_STYLES.size > 1) {
                    candidate = THINKING_STYLES[thinkingCursor % THINKING_STYLES.size]
                    thinkingCursor++
                }
                candidate
            }

            AnimationBucket.EXECUTING_POWER -> {
                var candidate = EXECUTING_STYLES[executingCursor % EXECUTING_STYLES.size]
                executingCursor++
                if (candidate == currentStyle && EXECUTING_STYLES.size > 1) {
                    candidate = EXECUTING_STYLES[executingCursor % EXECUTING_STYLES.size]
                    executingCursor++
                }
                candidate
            }

            else -> currentStyle
        }

        _selection.value = AutoHologramSelection(
            style = nextStyle,
            preferAvatar = false,
            bucket = bucket,
            sequenceNumber = _selection.value.sequenceNumber + 1L,
        )
    }

    private fun nextFromAllThirty(): HologramStyle {
        val style = ALL_THIRTY_STYLES[showcaseCursor % ALL_THIRTY_STYLES.size]
        showcaseCursor++
        return style
    }

    private fun bucketFor(state: AgentVisualState): AnimationBucket = when (state) {
        AgentVisualState.SLEEP -> AnimationBucket.SLEEP_IDLE
        AgentVisualState.SPEAKING -> AnimationBucket.SPEAKING_AVATAR
        AgentVisualState.WAKE, AgentVisualState.LISTENING -> AnimationBucket.LISTENING_WAVES
        AgentVisualState.THINKING -> AnimationBucket.THINKING_INTELLIGENCE
        AgentVisualState.EXECUTING -> AnimationBucket.EXECUTING_POWER
    }
}
