package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.agent.AgentVisualState
import com.example.agent.OmniRuntimeState
import com.example.data.SecureConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

enum class SciFiTaskTrack {
    MESSAGING_WHATSAPP_IMO,
    MEDIA_YOUTUBE,
    SCROLL_NAV,
    TYPING_INPUT,
    VISION_SCAN,
    AGENT_MULTI_STEP,
}

/**
 * Real-time procedural AudioTrack PCM synthesizer generating subtle, futuristic
 * task-specific background music & tactile soundscapes with zero external audio assets.
 * Automatically ducks when OMNI AI is speaking and fades out smoothly on task finish.
 */
object SciFiAudioSynthesizer {

    internal const val SAMPLE_RATE = 22050
    private const val CHUNK_FRAMES = 1024
    private const val FADE_IN_MS = 120L
    private const val FADE_OUT_MS = 380L
    private const val BASE_MIX_CEILING = 0.24f

    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    @Volatile
    private var playbackJob: Job? = null

    @Volatile
    private var activeTrack: AudioTrack? = null

    @Volatile
    private var currentTrackType: SciFiTaskTrack? = null

    @Volatile
    private var fadeOutRequested = false

    fun startTaskLoop(
        context: Context,
        track: SciFiTaskTrack,
        maxDurationMs: Long = 8_500L,
    ) {
        launchStream(context.applicationContext, track, durationMs = maxDurationMs)
    }

    fun playActionBurst(
        context: Context,
        track: SciFiTaskTrack,
        durationMs: Long = 1_150L,
    ) {
        launchStream(context.applicationContext, track, durationMs = durationMs)
    }

    fun stopWithFadeOut() {
        fadeOutRequested = true
    }

    fun releaseImmediate() {
        synchronized(lock) {
            fadeOutRequested = false
            currentTrackType = null
            playbackJob?.cancel()
            playbackJob = null
            stopAndReleaseTrack(activeTrack)
            activeTrack = null
        }
    }

    private fun launchStream(
        appContext: Context,
        track: SciFiTaskTrack,
        durationMs: Long,
    ) {
        val cfg = SecureConfigStore(appContext).current()
        if (!cfg.jarvisSoundFxEnabled || cfg.soundFxVolume <= 0.01f || JarvisSoundEngine.isAlarmSuppressed()) {
            return
        }

        synchronized(lock) {
            playbackJob?.cancel()
            stopAndReleaseTrack(activeTrack)
            activeTrack = null
            fadeOutRequested = false
            currentTrackType = track

            playbackJob = audioScope.launch {
                val minBuf = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(CHUNK_FRAMES * 4)

                val trackPlayer = runCatching {
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build(),
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build(),
                        )
                        .setBufferSizeInBytes(minBuf)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build()
                }.getOrNull() ?: return@launch

                activeTrack = trackPlayer
                runCatching { trackPlayer.play() }

                val totalFramesLimit = ((durationMs.coerceAtLeast(250L) / 1000.0) * SAMPLE_RATE).toLong()
                val fadeInFrames = ((FADE_IN_MS / 1000.0) * SAMPLE_RATE).toFloat().coerceAtLeast(1f)
                val fadeOutFrames = ((FADE_OUT_MS / 1000.0) * SAMPLE_RATE).toFloat().coerceAtLeast(1f)

                var sampleOffset = 0L
                var fadeOutStartFrame = -1L
                var currentDuck = 1.0f

                while (isActive && sampleOffset < totalFramesLimit) {
                    val liveCfg = SecureConfigStore(appContext).current()
                    if (!liveCfg.jarvisSoundFxEnabled ||
                        liveCfg.soundFxVolume <= 0.01f ||
                        JarvisSoundEngine.isAlarmSuppressed()
                    ) {
                        break
                    }

                    if (fadeOutRequested && fadeOutStartFrame < 0L) {
                        fadeOutStartFrame = sampleOffset
                    } else if (fadeOutStartFrame < 0L && sampleOffset >= totalFramesLimit - fadeOutFrames.toLong()) {
                        fadeOutStartFrame = (totalFramesLimit - fadeOutFrames.toLong()).coerceAtLeast(0L)
                    }

                    val targetDuck = if (OmniRuntimeState.status.value.visualState == AgentVisualState.SPEAKING) {
                        0.30f
                    } else {
                        1.0f
                    }
                    currentDuck += (targetDuck - currentDuck) * 0.35f

                    val chunkFrames = minOf(CHUNK_FRAMES.toLong(), totalFramesLimit - sampleOffset).toInt()
                    val pcm = generatePcmChunk(
                        track = track,
                        sampleOffset = sampleOffset,
                        frameCount = chunkFrames,
                        sampleRate = SAMPLE_RATE,
                        volumeGain = liveCfg.soundFxVolume * BASE_MIX_CEILING * currentDuck,
                    )

                    // Apply smooth fade-in and fade-out envelopes per sample
                    var reachedEndOfFade = false
                    for (i in 0 until chunkFrames) {
                        val absIdx = sampleOffset + i
                        val inEnv = (absIdx.toFloat() / fadeInFrames).coerceIn(0f, 1f)
                        val outEnv = if (fadeOutStartFrame >= 0L) {
                            val elapsedOut = (absIdx - fadeOutStartFrame).toFloat()
                            val remaining = (1f - elapsedOut / fadeOutFrames).coerceIn(0f, 1f)
                            if (remaining <= 0.001f) reachedEndOfFade = true
                            remaining
                        } else {
                            1f
                        }
                        val shaped = (pcm[i].toFloat() * inEnv * outEnv).toInt().coerceIn(-32767, 32767)
                        pcm[i] = shaped.toShort()
                    }

                    val written = runCatching {
                        trackPlayer.write(pcm, 0, pcm.size)
                    }.getOrDefault(-1)

                    sampleOffset += chunkFrames
                    if (written < 0 || reachedEndOfFade) break
                }

                stopAndReleaseTrack(trackPlayer)
                if (activeTrack === trackPlayer) activeTrack = null
                if (currentTrackType == track) currentTrackType = null
                fadeOutRequested = false
            }
        }
    }

    private fun stopAndReleaseTrack(track: AudioTrack?) {
        if (track == null) return
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
            track.stop()
        }
        runCatching { track.release() }
    }

    internal fun generatePcmChunk(
        track: SciFiTaskTrack,
        sampleOffset: Long,
        frameCount: Int,
        sampleRate: Int = SAMPLE_RATE,
        volumeGain: Float = 1.0f,
    ): ShortArray {
        val out = ShortArray(frameCount)
        val gain = volumeGain.coerceIn(0f, 1.0f)
        for (i in 0 until frameCount) {
            val t = (sampleOffset + i).toDouble() / sampleRate.toDouble()
            val rawSample = when (track) {
                SciFiTaskTrack.MESSAGING_WHATSAPP_IMO -> synthMessagingWave(t)
                SciFiTaskTrack.MEDIA_YOUTUBE -> synthMediaRiserChord(t)
                SciFiTaskTrack.SCROLL_NAV -> synthScrollWhoosh(t)
                SciFiTaskTrack.TYPING_INPUT -> synthTypingChimes(t)
                SciFiTaskTrack.VISION_SCAN -> synthVisionSonar(t)
                SciFiTaskTrack.AGENT_MULTI_STEP -> synthAgentTacticalRhythm(t)
            }
            val limited = tanh(rawSample * 1.15) * gain
            out[i] = (limited * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // Warm futuristic telemetry pulse & soft harmonic Dsus2/Am9 pad (D3, A3, E4 + gentle ping)
    private fun synthMessagingWave(t: Double): Double {
        val beatCycle = (t % 0.60) / 0.60
        val pulseEnv = 0.42 + 0.58 * sin(PI * beatCycle) * exp(-2.1 * beatCycle)
        val pad = sin(2.0 * PI * 146.83 * t) * 0.42 +
            sin(2.0 * PI * 220.00 * t) * 0.30 +
            sin(2.0 * PI * 329.63 * t) * 0.22
        val telemetryPing = sin(2.0 * PI * 880.0 * t) * exp(-9.0 * beatCycle) * 0.24
        return pad * pulseEnv * 0.78 + telemetryPing
    }

    // Energetic cyber-bass riser (A1->E2) & crystalline harmonic chord sequence
    private fun synthMediaRiserChord(t: Double): Double {
        val loopT = (t % 1.60) / 1.60
        val bassFreq = 55.0 + 27.5 * loopT
        val sawApprox = sin(2.0 * PI * bassFreq * t) * 0.50 +
            sin(4.0 * PI * bassFreq * t) * 0.24 +
            sin(6.0 * PI * bassFreq * t) * 0.12
        val arpIdx = ((t / 0.20).toInt()) % 4
        val arpFreq = when (arpIdx) {
            0 -> 440.0
            1 -> 554.37
            2 -> 659.25
            else -> 880.0
        }
        val notePhase = (t % 0.20) / 0.20
        val noteEnv = exp(-4.5 * notePhase) * sin(PI * notePhase)
        val crystal = (sin(2.0 * PI * arpFreq * t) + 0.35 * sin(4.0 * PI * arpFreq * t)) * noteEnv * 0.45
        return sawApprox * 0.55 + crystal
    }

    // Crisp holographic whoosh & quantum tick-pulse on every scroll/swipe
    private fun synthScrollWhoosh(t: Double): Double {
        val cycle = (t % 0.48) / 0.48
        val sweepFreq = 860.0 - 540.0 * cycle + 90.0 * sin(2.0 * PI * 3.0 * cycle)
        val env = sin(PI * cycle) * exp(-1.8 * cycle)
        val shimmer = sin(2.0 * PI * sweepFreq * t) * 0.62 +
            sin(2.0 * PI * (sweepFreq * 1.498) * t) * 0.30
        val tickEnv = exp(-28.0 * cycle)
        val tick = sin(2.0 * PI * 1420.0 * t) * tickEnv * 0.35
        return shimmer * env * 0.80 + tick
    }

    // Rapid, soft neural-keystroke digital chimes while typing text
    private fun synthTypingChimes(t: Double): Double {
        val stepDur = 0.095
        val stepIdx = (t / stepDur).toInt()
        val local = (t % stepDur) / stepDur
        val noteTable = doubleArrayOf(1046.5, 1318.5, 1567.98, 1760.0, 1396.91, 1975.53)
        val freq = noteTable[stepIdx % noteTable.size]
        val env = sin(PI * local) * exp(-5.2 * local)
        return (sin(2.0 * PI * freq * t) * 0.78 + sin(3.0 * PI * freq * t) * 0.22) * env * 0.82
    }

    // Deep sci-fi sonar/radar sweep hum (110Hz carrier + periodic 740Hz sonar ping echo)
    private fun synthVisionSonar(t: Double): Double {
        val carrier = sin(2.0 * PI * 110.0 * t) * (0.68 + 0.32 * sin(2.0 * PI * 0.8 * t)) +
            sin(2.0 * PI * 165.0 * t) * 0.22
        val pingPhase = (t % 1.15) / 1.15
        val pingEnv = sin(PI * (pingPhase * 3.0).coerceAtMost(1.0)) * exp(-4.8 * pingPhase)
        val ping = sin(2.0 * PI * 740.0 * t) * pingEnv * 0.44
        return carrier * 0.56 + ping
    }

    // Dynamic JARVIS-style tactical background synth rhythm (124 BPM sub-bass + arpeggio)
    private fun synthAgentTacticalRhythm(t: Double): Double {
        val sixteenthDur = 60.0 / 124.0 / 4.0 // ~0.12097s
        val step = (t / sixteenthDur).toInt()
        val local = (t % sixteenthDur) / sixteenthDur
        val kickCycle = (t % (sixteenthDur * 4.0)) / (sixteenthDur * 4.0)
        val kickFreq = 58.0 + 95.0 * exp(-18.0 * kickCycle)
        val subKick = sin(2.0 * PI * kickFreq * t) * exp(-6.0 * kickCycle) * 0.55

        val arpNotes = doubleArrayOf(220.0, 261.63, 329.63, 392.0, 329.63, 440.0, 392.0, 523.25)
        val arpFreq = arpNotes[step % arpNotes.size]
        val arpEnv = sin(PI * local) * exp(-3.4 * local)
        val synth = (sin(2.0 * PI * arpFreq * t) * 0.72 + sin(4.0 * PI * arpFreq * t) * 0.28) * arpEnv * 0.42
        return subKick + synth
    }
}
