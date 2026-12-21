package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import com.example.agent.OmniRuntimeState
import com.example.data.SecureConfigStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object JarvisSoundEngine {

    private const val SAMPLE_RATE = 22050
    private const val MORPH_COOLDOWN_MS = 1800L
    private const val SPEAK_HUM_COOLDOWN_MS = 450L
    private const val SEARCH_PULSE_COOLDOWN_MS = 350L

    @Volatile
    private var soundPool: SoundPool? = null

    @Volatile
    private var speakingHumId: Int = 0

    @Volatile
    private var openAppPortalId: Int = 0

    @Volatile
    private var clickTypeBlipId: Int = 0

    @Volatile
    private var scrollNavGlideId: Int = 0

    @Volatile
    private var searchMemoryPulseId: Int = 0

    @Volatile
    private var hologramMorphId: Int = 0

    @Volatile
    private var sleepPowerDownId: Int = 0

    @Volatile
    private var alertConfirmId: Int = 0

    @Volatile
    private var isInitialized = false

    @Volatile
    private var isAlarmMuted = false

    @Volatile
    private var lastMorphSoundAtMs = 0L

    @Volatile
    private var lastSpeakingHumAtMs = 0L

    @Volatile
    private var lastSearchPulseAtMs = 0L

    @Volatile
    private var pendingSoundId: Int = 0

    @Volatile
    private var pendingSoundVolume: Float = 0.24f

    private val loadedSoundIds = Collections.synchronizedSet(HashSet<Int>())
    private val lock = Any()

    fun setAlarmMuted(muted: Boolean) {
        isAlarmMuted = muted
    }

    fun isAlarmSuppressed(): Boolean {
        return isAlarmMuted || OmniRuntimeState.status.value.isAlarmLoopActive
    }

    fun ensureInitialized(context: Context) {
        if (isInitialized) return
        synchronized(lock) {
            if (isInitialized) return
            val appCtx = context.applicationContext
            val pool = SoundPool.Builder()
                .setMaxStreams(8)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .build()

            pool.setOnLoadCompleteListener { sp, sampleId, status ->
                if (status == 0) {
                    loadedSoundIds.add(sampleId)
                    if (pendingSoundId == sampleId && !isAlarmSuppressed()) {
                        val vol = pendingSoundVolume
                        pendingSoundId = 0
                        runCatching { sp.play(sampleId, vol, vol, 1, 0, 1.0f) }
                    }
                }
            }

            speakingHumId = pool.load(
                writeWavToCache(appCtx, "sfx_speaking_hum.wav", synthesizeSpeakingHum()).absolutePath,
                1,
            )
            openAppPortalId = pool.load(
                writeWavToCache(appCtx, "sfx_open_app_portal.wav", synthesizeOpenAppPortal()).absolutePath,
                1,
            )
            clickTypeBlipId = pool.load(
                writeWavToCache(appCtx, "sfx_click_type_blip.wav", synthesizeClickTypeBlip()).absolutePath,
                1,
            )
            scrollNavGlideId = pool.load(
                writeWavToCache(appCtx, "sfx_scroll_nav_glide.wav", synthesizeScrollNavGlide()).absolutePath,
                1,
            )
            searchMemoryPulseId = pool.load(
                writeWavToCache(appCtx, "sfx_search_memory_pulse.wav", synthesizeSearchMemoryPulse()).absolutePath,
                1,
            )
            hologramMorphId = pool.load(
                writeWavToCache(appCtx, "sfx_hologram_morph.wav", synthesizeHologramMorph()).absolutePath,
                1,
            )
            sleepPowerDownId = pool.load(
                writeWavToCache(appCtx, "sfx_sleep_powerdown.wav", synthesizeSleepPowerDown()).absolutePath,
                1,
            )
            alertConfirmId = pool.load(
                writeWavToCache(appCtx, "sfx_alert_confirm.wav", synthesizeAlertConfirm()).absolutePath,
                1,
            )

            soundPool = pool
            isInitialized = true
        }
    }

    // 1. Omni Speaking (Voice Output Start): Soft, warm neural hologram resonance hum (~180ms)
    fun playSpeakingHum(context: Context) {
        if (!isEnabled(context)) return
        val now = SystemClock.elapsedRealtime()
        if ((now - lastSpeakingHumAtMs) < SPEAK_HUM_COOLDOWN_MS) return
        lastSpeakingHumAtMs = now
        playSound(context, speakingHumId, volume = 0.22f)
    }

    // 2. Opening an App (OPEN_APP): Futuristic upward harmonic sweep / portal launch sound
    fun playOpenAppPortal(context: Context) {
        if (!isEnabled(context)) return
        playSound(context, openAppPortalId, volume = 0.25f)
    }

    // 3. Clicking / Typing on Screen (CLICK / TYPE): Crisp, short high-tech digital micro-blip
    fun playClickOrTypeBlip(context: Context) {
        if (!isEnabled(context)) return
        playSound(context, clickTypeBlipId, volume = 0.23f)
    }

    // 4. Scrolling / Navigating (SCROLL / BACK / HOME / RECENTS): Smooth whoosh / phase-shift audio glide
    fun playScrollOrNavGlide(context: Context) {
        if (!isEnabled(context)) return
        playSound(context, scrollNavGlideId, volume = 0.24f)
    }

    // 5. Searching News / Memory Recall: Rapid, subtle data-matrix telemetry tick-pulse
    fun playSearchOrMemoryPulse(context: Context, respectCooldown: Boolean = true) {
        if (!isEnabled(context)) return
        val now = SystemClock.elapsedRealtime()
        if (respectCooldown && (now - lastSearchPulseAtMs) < SEARCH_PULSE_COOLDOWN_MS) return
        lastSearchPulseAtMs = now
        playSound(context, searchMemoryPulseId, volume = 0.24f)
    }

    // 6. 3D Hologram Shape Morphing: Deep ethereal energy shift sound
    fun playHologramMorph(context: Context, respectCooldown: Boolean = false) {
        if (!isEnabled(context)) return
        val now = SystemClock.elapsedRealtime()
        if (respectCooldown && (now - lastMorphSoundAtMs) < MORPH_COOLDOWN_MS) return
        lastMorphSoundAtMs = now
        playSound(context, hologramMorphId, volume = 0.25f)
    }

    // 7. Entering Sleep Mode ("Stop" / "Bondho how"): Smooth downward power-down chime
    fun playSleepPowerDown(context: Context) {
        if (!isEnabled(context)) return
        playSound(context, sleepPowerDownId, volume = 0.26f)
    }

    fun playWakeOrMorph(context: Context, respectCooldown: Boolean = false) {
        playHologramMorph(context, respectCooldown)
    }

    fun playActionOrScan(context: Context) {
        playSearchOrMemoryPulse(context, respectCooldown = false)
    }

    fun playAlertOrLockConfirm(context: Context) {
        if (!isEnabled(context)) return
        playSound(context, alertConfirmId, volume = 0.26f)
    }

    fun playAlarmChime(context: Context) {
        ensureInitialized(context)
        if (alertConfirmId == 0) return
        if (!loadedSoundIds.contains(alertConfirmId)) {
            pendingSoundId = alertConfirmId
            pendingSoundVolume = 0.28f
            return
        }
        runCatching {
            soundPool?.play(alertConfirmId, 0.28f, 0.28f, 1, 0, 1.0f)
        }
    }

    private fun isEnabled(context: Context): Boolean {
        if (isAlarmSuppressed()) return false
        return SecureConfigStore(context).current().jarvisSoundFxEnabled
    }

    private fun playSound(context: Context, soundId: Int, volume: Float) {
        if (isAlarmSuppressed()) return
        ensureInitialized(context)
        if (soundId == 0) return
        val scaledVolume = (volume * (SecureConfigStore(context).current().soundFxVolume / 0.72f))
            .coerceIn(0f, 0.45f)
        if (scaledVolume <= 0.005f) return
        if (!loadedSoundIds.contains(soundId)) {
            pendingSoundId = soundId
            pendingSoundVolume = scaledVolume
            return
        }
        runCatching {
            soundPool?.play(soundId, scaledVolume, scaledVolume, 1, 0, 1.0f)
        }
    }

    private fun writeWavToCache(context: Context, filename: String, pcmSamples: ShortArray): File {
        val file = File(context.cacheDir, filename)
        val wavBytes = encodePcm16ToWav(pcmSamples, SAMPLE_RATE)
        FileOutputStream(file).use { it.write(wavBytes) }
        return file
    }

    // 1. Soft, warm neural hologram resonance hum (~180ms)
    private fun synthesizeSpeakingHum(): ShortArray {
        val durationSec = 0.18f
        val total = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(total)
        var phase1 = 0.0
        var phase2 = 0.0
        var phase3 = 0.0
        for (i in 0 until total) {
            val t = i.toFloat() / total
            val env = (sin(PI * t) * sin(PI * t)).toFloat() * exp(-0.8f * t)
            val f1 = 138.0 + 18.0 * sin(PI * t)
            val f2 = f1 * 1.5
            val f3 = f1 * 2.0
            phase1 += 2.0 * PI * f1 / SAMPLE_RATE
            phase2 += 2.0 * PI * f2 / SAMPLE_RATE
            phase3 += 2.0 * PI * f3 / SAMPLE_RATE
            val sample = (sin(phase1) * 0.56 + sin(phase2) * 0.30 + sin(phase3) * 0.14) * env * 0.52
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // 2. Futuristic upward harmonic sweep / portal launch (~220ms)
    private fun synthesizeOpenAppPortal(): ShortArray {
        val durationSec = 0.22f
        val total = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(total)
        var phase1 = 0.0
        var phase2 = 0.0
        var phase3 = 0.0
        for (i in 0 until total) {
            val t = i.toFloat() / total
            val env = sin(PI * t).toFloat() * exp(-1.3f * t)
            val f1 = 240.0 + 680.0 * (t * t)
            val f2 = f1 * 1.5
            val f3 = f1 * 2.02
            phase1 += 2.0 * PI * f1 / SAMPLE_RATE
            phase2 += 2.0 * PI * f2 / SAMPLE_RATE
            phase3 += 2.0 * PI * f3 / SAMPLE_RATE
            val sample = (sin(phase1) * 0.52 + sin(phase2) * 0.32 + sin(phase3) * 0.16) * env * 0.54
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // 3. Crisp, short high-tech digital micro-blip (~65ms)
    private fun synthesizeClickTypeBlip(): ShortArray {
        val durationSec = 0.065f
        val total = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(total)
        var phase = 0.0
        for (i in 0 until total) {
            val t = i.toFloat() / total
            val env = sin(PI * t).toFloat() * exp(-3.4f * t)
            val freq = 1320.0 + 440.0 * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val mod = sin(phase * 1.5) * 0.22
            val sample = (sin(phase) * 0.78 + mod) * env * 0.52
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // 4. Smooth whoosh / phase-shift audio glide (~155ms)
    private fun synthesizeScrollNavGlide(): ShortArray {
        val durationSec = 0.155f
        val total = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(total)
        var phase1 = 0.0
        var phase2 = 0.0
        for (i in 0 until total) {
            val t = i.toFloat() / total
            val env = sin(PI * t).toFloat() * exp(-1.6f * t)
            val freq = 540.0 - 270.0 * t + 75.0 * sin(PI * 2.0 * t)
            phase1 += 2.0 * PI * freq / SAMPLE_RATE
            phase2 += 2.0 * PI * (freq * 1.25) / SAMPLE_RATE
            val sample = (sin(phase1) * 0.65 + sin(phase2) * 0.35) * env * 0.48
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // 5. Rapid, subtle data-matrix telemetry tick-pulse (~175ms, 3 crisp pulses)
    private fun synthesizeSearchMemoryPulse(): ShortArray {
        val durationSec = 0.175f
        val total = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(total)
        var phase = 0.0
        for (i in 0 until total) {
            val t = i.toFloat() / total
            val (localT, freq) = when {
                t < 0.32f -> (t / 0.32f) to 1080.0
                t < 0.64f -> ((t - 0.32f) / 0.32f) to 1440.0
                else -> ((t - 0.64f) / 0.36f) to 1820.0
            }
            val env = sin(PI * localT).toFloat() * exp(-3.2f * localT)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val harmonic = sin(phase * 1.5) * 0.20
            val sample = (sin(phase) * 0.80 + harmonic) * env * 0.50
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // 6. Deep ethereal energy shift sound for 3D hologram morphing (~280ms)
    private fun synthesizeHologramMorph(): ShortArray {
        val durationSec = 0.28f
        val total = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(total)
        var phase1 = 0.0
        var phase2 = 0.0
        var phase3 = 0.0
        for (i in 0 until total) {
            val t = i.toFloat() / total
            val env = sin(PI * t).toFloat() * exp(-1.1f * t)
            val f1 = 115.0 + 195.0 * sin(PI * 0.5 * t)
            val f2 = f1 * 1.498
            val f3 = f1 * 2.015
            phase1 += 2.0 * PI * f1 / SAMPLE_RATE
            phase2 += 2.0 * PI * f2 / SAMPLE_RATE
            phase3 += 2.0 * PI * f3 / SAMPLE_RATE
            val sample = (sin(phase1) * 0.52 + sin(phase2) * 0.30 + sin(phase3) * 0.18) * env * 0.54
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // 7. Smooth downward power-down chime for Sleep Mode (~290ms)
    private fun synthesizeSleepPowerDown(): ShortArray {
        val durationSec = 0.29f
        val total = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(total)
        var phase1 = 0.0
        var phase2 = 0.0
        for (i in 0 until total) {
            val t = i.toFloat() / total
            val env = sin(PI * t).toFloat() * exp(-1.35f * t)
            val f1 = 740.0 * exp(-1.62 * t)
            val f2 = f1 * 1.5
            phase1 += 2.0 * PI * f1 / SAMPLE_RATE
            phase2 += 2.0 * PI * f2 / SAMPLE_RATE
            val sample = (sin(phase1) * 0.70 + sin(phase2) * 0.30) * env * 0.54
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // Distinct two-note ascending sci-fi chime (~200ms) for settings/geofence confirmation
    private fun synthesizeAlertConfirm(): ShortArray {
        val durationSec = 0.20f
        val total = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(total)
        var phase = 0.0
        for (i in 0 until total) {
            val t = i.toFloat() / total
            val localT = if (t < 0.48f) t / 0.48f else (t - 0.48f) / 0.52f
            val env = sin(PI * localT).toFloat() * exp(-1.8f * localT)
            val freq = if (t < 0.48f) 660.0 else 990.0
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val harmonic = sin(phase * 2.0) * 0.2
            val sample = (sin(phase) * 0.8 + harmonic) * env * 0.52
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    fun encodePcm16ToWav(pcm: ShortArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val byteDataLen = pcm.size * 2
        val out = ByteArrayOutputStream(44 + byteDataLen)

        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }

        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        writeIntLE(36 + byteDataLen)
        out.write("WAVE".toByteArray(Charsets.US_ASCII))
        out.write("fmt ".toByteArray(Charsets.US_ASCII))
        writeIntLE(16) // PCM chunk size
        writeShortLE(1) // AudioFormat = PCM
        writeShortLE(1) // Mono
        writeIntLE(sampleRate)
        writeIntLE(sampleRate * 2)
        writeShortLE(2)
        writeShortLE(16)
        out.write("data".toByteArray(Charsets.US_ASCII))
        writeIntLE(byteDataLen)

        for (sample in pcm) {
            val s = sample.toInt()
            out.write(s and 0xFF)
            out.write((s shr 8) and 0xFF)
        }
        return out.toByteArray()
    }
}
