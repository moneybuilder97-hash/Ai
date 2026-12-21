package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class OmniAppMode(
    val id: String,
    val label: String,
    val subtitle: String,
) {
    ASSISTANT("ASSISTANT", "ASSISTANT", "Voice, Camera & Smart Control"),
    AGENT("AGENT", "AGENT", "4-Agent Autonomous Squad"),
    TEACHER("TEACHER", "TEACHER", "English & Chemistry Tutor");

    companion object {
        fun fromId(id: String?): OmniAppMode {
            val clean = id?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.id == clean } ?: ASSISTANT
        }
    }
}

enum class VoiceGender {
    MALE,
    FEMALE,
}

enum class OmniVoiceProfile(
    val id: String,
    val gender: VoiceGender,
    val geminiVoiceName: String,
    val title: String,
    val subtitle: String,
    val emotionStyle: String,
    val previewSample: String,
    val ttsPitch: Float,
    val ttsRate: Float,
) {
    // 5 Female Voices
    ARIA_PRIME(
        id = "ARIA_PRIME",
        gender = VoiceGender.FEMALE,
        geminiVoiceName = "Aoede",
        title = "ARIA-Prime",
        subtitle = "Female • Warm, witty, expressive JARVIS-grade poise",
        emotionStyle = "warm, expressive, intelligent Friday/Aria-like female voice with natural human emotion",
        previewSample = "Hello Mubarak Sir, ARIA-Prime online. Ready whenever you are!",
        ttsPitch = 1.08f,
        ttsRate = 1.02f,
    ),
    NOVA_CORE(
        id = "NOVA_CORE",
        gender = VoiceGender.FEMALE,
        geminiVoiceName = "Kore",
        title = "NOVA-Core",
        subtitle = "Female • Crisp, vibrant, empathetic neural spark",
        emotionStyle = "bright, empathetic, energetic female voice with friendly human inflection",
        previewSample = "Mubarak Sir, NOVA-Core reporting in — systems sharp and synced.",
        ttsPitch = 1.14f,
        ttsRate = 1.06f,
    ),
    LYRA_ECHO(
        id = "LYRA_ECHO",
        gender = VoiceGender.FEMALE,
        geminiVoiceName = "Leda",
        title = "LYRA-Echo",
        subtitle = "Female • Silky, poised, soothing executive focus",
        emotionStyle = "poised, silky, deeply attentive female voice with gentle warmth and precision",
        previewSample = "Always at your side, Mubarak Sir. LYRA-Echo listening smoothly.",
        ttsPitch = 1.02f,
        ttsRate = 0.96f,
    ),
    VEGA_PULSE(
        id = "VEGA_PULSE",
        gender = VoiceGender.FEMALE,
        geminiVoiceName = "Zephyr",
        title = "VEGA-Pulse",
        subtitle = "Female • Breezy, quick-witted, modern conversationalist",
        emotionStyle = "breezy, bright, quick-witted modern female voice with playful charm",
        previewSample = "Hey Mubarak Sir, VEGA-Pulse locked in — what's our next move?",
        ttsPitch = 1.18f,
        ttsRate = 1.08f,
    ),
    AURA_MIST(
        id = "AURA_MIST",
        gender = VoiceGender.FEMALE,
        geminiVoiceName = "Aoede",
        title = "AURA-Mist",
        subtitle = "Female • Calm, mindful, serene guardian tone",
        emotionStyle = "serene, comforting, mindful female voice with calm empathy and clarity",
        previewSample = "Peace and clarity, Mubarak Sir. AURA-Mist is standing by for you.",
        ttsPitch = 0.98f,
        ttsRate = 0.93f,
    ),

    // 5 Male Voices
    ARCHER_ZERO(
        id = "ARCHER_ZERO",
        gender = VoiceGender.MALE,
        geminiVoiceName = "Fenrir",
        title = "ARCHER-Zero",
        subtitle = "Male • Deep, confident, witty JARVIS & Archer flagship",
        emotionStyle = "deep, confident, witty, caring Jarvis-like male voice with natural human pacing and emotion",
        previewSample = "Good to hear you, Mubarak Sir. ARCHER-Zero fully operational.",
        ttsPitch = 0.88f,
        ttsRate = 1.00f,
    ),
    ORION_DEEP(
        id = "ORION_DEEP",
        gender = VoiceGender.MALE,
        geminiVoiceName = "Charon",
        title = "ORION-Deep",
        subtitle = "Male • Calm, resonant, grounded tactical voice",
        emotionStyle = "calm, resonant, steady, protective male voice with subtle warmth and authority",
        previewSample = "Mubarak Sir, ORION-Deep calibrated. All circuits green.",
        ttsPitch = 0.78f,
        ttsRate = 0.95f,
    ),
    TITAN_VANGUARD(
        id = "TITAN_VANGUARD",
        gender = VoiceGender.MALE,
        geminiVoiceName = "Orus",
        title = "TITAN-Vanguard",
        subtitle = "Male • Crisp, charismatic, strategic commander",
        emotionStyle = "charismatic, articulate, strategic male voice with dry humor and sharp clarity",
        previewSample = "TITAN-Vanguard ready, Mubarak Sir. Give the word and we execute.",
        ttsPitch = 0.84f,
        ttsRate = 1.03f,
    ),
    KRONOS_LOGIC(
        id = "KRONOS_LOGIC",
        gender = VoiceGender.MALE,
        geminiVoiceName = "Puck",
        title = "KRONOS-Logic",
        subtitle = "Male • Playful, street-smart, Stonic AI energy",
        emotionStyle = "lively, street-smart, upbeat male voice with witty banter and friendly energy",
        previewSample = "Yo Mubarak Sir, KRONOS-Logic synced up — let's crush today's tasks!",
        ttsPitch = 0.96f,
        ttsRate = 1.07f,
    ),
    ATLAS_GUARD(
        id = "ATLAS_GUARD",
        gender = VoiceGender.MALE,
        geminiVoiceName = "Fenrir",
        title = "ATLAS-Guard",
        subtitle = "Male • Steady, reassuring, protective mentor",
        emotionStyle = "warm, grounded, empathetic mentor male voice that reassures Mubarak Sir naturally",
        previewSample = "ATLAS-Guard watching your back, Mubarak Sir. Everything is under control.",
        ttsPitch = 0.82f,
        ttsRate = 0.94f,
    );

    companion object {
        fun fromId(id: String?): OmniVoiceProfile {
            return when (id) {
                "MALE_JARVIS" -> ARCHER_ZERO
                "MALE_CHARON" -> ORION_DEEP
                "MALE_ORUS" -> TITAN_VANGUARD
                "MALE_PUCK" -> KRONOS_LOGIC
                "MALE_SAGE" -> ATLAS_GUARD
                "FEMALE_FRIDAY" -> ARIA_PRIME
                "FEMALE_KORE" -> NOVA_CORE
                "FEMALE_LEDA" -> LYRA_ECHO
                "FEMALE_ZEPHYR" -> VEGA_PULSE
                "FEMALE_ATHENA" -> AURA_MIST
                else -> entries.firstOrNull { it.id == id } ?: ARCHER_ZERO
            }
        }
    }
}

enum class OmniColorTheme(
    val id: String,
    val displayName: String,
    val primary: Color,
    val secondary: Color,
    val highlight: Color,
) {
    JARVIS_CYAN(
        id = "JARVIS_CYAN",
        displayName = "Jarvis Cyan",
        primary = Color(0xFF00F0FF),
        secondary = Color(0xFF2979FF),
        highlight = Color(0xFFA8F9FF),
    ),
    STARK_GOLD(
        id = "STARK_GOLD",
        displayName = "Stark Gold",
        primary = Color(0xFFFFB800),
        secondary = Color(0xFFFF6D00),
        highlight = Color(0xFFFFE57F),
    ),
    QUANTUM_PURPLE(
        id = "QUANTUM_PURPLE",
        displayName = "Quantum Purple",
        primary = Color(0xFFB026FF),
        secondary = Color(0xFF651FFF),
        highlight = Color(0xFFE1B5FF),
    ),
    EMERALD_MATRIX(
        id = "EMERALD_MATRIX",
        displayName = "Emerald Matrix",
        primary = Color(0xFF00FF88),
        secondary = Color(0xFF00BFA5),
        highlight = Color(0xFFB9F6CA),
    ),
    CRIMSON_FURY(
        id = "CRIMSON_FURY",
        displayName = "Crimson Fury",
        primary = Color(0xFFFF2A54),
        secondary = Color(0xFFFF6B6B),
        highlight = Color(0xFFFFB3C1),
    );

    companion object {
        fun fromId(id: String?): OmniColorTheme {
            return entries.firstOrNull { it.id == id } ?: JARVIS_CYAN
        }
    }
}

enum class HologramVisualMode(
    val id: String,
    val label: String,
) {
    ORB("ORB", "ORB"),
    FEMALE_AI("FEMALE_AI", "FEMALE AI"),
    MALE_AI("MALE_AI", "MALE AI");

    companion object {
        fun fromId(id: String?): HologramVisualMode {
            return when (id) {
                ORB.id, "GLOBE_ONLY", "AUTO_MORPH" -> ORB
                FEMALE_AI.id -> FEMALE_AI
                MALE_AI.id, "AVATAR_ONLY" -> MALE_AI
                else -> ORB
            }
        }
    }
}

enum class HologramAvatarDisplayMode(
    val id: String,
    val label: String,
) {
    BOTH_TOGETHER("BOTH_TOGETHER", "Both Together"),
    MALE_ONLY("MALE_ONLY", "Male Only"),
    FEMALE_ONLY("FEMALE_ONLY", "Female Only");

    companion object {
        fun fromId(id: String?): HologramAvatarDisplayMode {
            return entries.firstOrNull { it.id == id } ?: BOTH_TOGETHER
        }
    }
}

enum class HologramStyle(
    val id: String,
    val indexBadge: String,
    val displayName: String,
    val shortTag: String,
) {
    QUANTUM_DNA_HELIX("QUANTUM_DNA_HELIX", "01", "Quantum DNA", "Double Helix"),
    ARC_REACTOR("ARC_REACTOR", "02", "Arc Reactor", "Plasma Core"),
    NEURAL_BRAIN_SYNAPSE("NEURAL_BRAIN_SYNAPSE", "03", "Neural Synapse", "Firing Web"),
    BLACK_HOLE("BLACK_HOLE", "04", "Event Horizon", "Black Hole"),
    SOLAR_PLASMA_FLARE("SOLAR_PLASMA_FLARE", "05", "Solar Plasma", "Coronal Loops"),
    COSMIC_VORTEX_SPIRAL("COSMIC_VORTEX_SPIRAL", "06", "Cosmic Vortex", "Spiral Nebula"),
    CYBER_TESSERACT("CYBER_TESSERACT", "07", "Cyber Tesseract", "4D Hypercube"),
    SOUNDWAVE_AURORA("SOUNDWAVE_AURORA", "08", "Aurora Ribbon", "Voice Waves"),
    ATOMIC_ORBITAL("ATOMIC_ORBITAL", "09", "Atomic Orbital", "Bohr Rings"),
    MATRIX_HARMONIC("MATRIX_HARMONIC", "10", "Matrix Sphere", "Digital Rain"),
    CYBER_LOTUS("CYBER_LOTUS", "11", "Cyber Lotus", "Blooming Mandala"),
    QUANTUM_GYROSCOPE("QUANTUM_GYROSCOPE", "12", "Gyroscope", "3D Gimbals"),
    FERROFLUID_SPIKE("FERROFLUID_SPIKE", "13", "Ferrofluid", "Magnetic Spikes"),
    SPECTRUM_EQUALIZER_ORB("SPECTRUM_EQUALIZER_ORB", "14", "Spectrum Orb", "3D Equalizer"),
    SUPERNOVA_STARBURST("SUPERNOVA_STARBURST", "15", "Supernova", "Light Burst"),
    WORMHOLE_TUNNEL("WORMHOLE_TUNNEL", "16", "Time Tunnel", "Warp Rings"),
    CYBER_CRYSTAL_PRISM("CYBER_CRYSTAL_PRISM", "17", "Crystal Prism", "Icosahedron"),
    PHOENIX_WINGS("PHOENIX_WINGS", "18", "Phoenix Wings", "Energy Flight"),
    SONAR_RADAR_PULSE("SONAR_RADAR_PULSE", "19", "Sonar Radar", "Pulse Sweep"),
    METATRON_CUBE("METATRON_CUBE", "20", "Metatron Cube", "Sacred Matrix"),
    MOBIUS_INFINITY_LOOP("MOBIUS_INFINITY_LOOP", "21", "Mobius Loop", "Infinity Strip"),
    DYSON_SPHERE_CAGE("DYSON_SPHERE_CAGE", "22", "Dyson Sphere", "Energy Lattice"),
    CYBER_OCTOPUS_NEBULA("CYBER_OCTOPUS_NEBULA", "23", "Cyber Octopus", "Tentacle Nebula"),
    QUANTUM_STRING_VIBRATION("QUANTUM_STRING_VIBRATION", "24", "Quantum String", "Calabi-Yau"),
    HOLOGRAPHIC_DNA_TORUS("HOLOGRAPHIC_DNA_TORUS", "25", "DNA Torus", "Donut Vortex"),
    CELESTIAL_ASTROLABE_CLOCK("CELESTIAL_ASTROLABE_CLOCK", "26", "Astrolabe Clock", "Star Rings"),
    PLASMA_LIGHTNING_STORM("PLASMA_LIGHTNING_STORM", "27", "Plasma Storm", "Lightning Orb"),
    ORIGAMI_CYBER_FALCON("ORIGAMI_CYBER_FALCON", "28", "Cyber Falcon", "Origami Wing"),
    HYPER_GRID_WAVE_TERRAIN("HYPER_GRID_WAVE_TERRAIN", "29", "Hyper-Grid Wave", "3D Terrain"),
    CHRONOS_HOURGLASS_VORTEX("CHRONOS_HOURGLASS_VORTEX", "30", "Chronos Glass", "Zero-G Vortex"),
    STANDARD_GLOBE("STANDARD_GLOBE", "00", "Earth Globe", "Classic Sphere");

    companion object {
        fun fromId(id: String?): HologramStyle {
            return entries.firstOrNull { it.id == id } ?: ARC_REACTOR
        }
    }
}

data class OmniConfig(
    val apiKey: String = "",
    val modelName: String = DEFAULT_MODEL_NAME,
    val voiceLocale: String = DEFAULT_VOICE_LOCALE,
    val voiceProfile: OmniVoiceProfile = OmniVoiceProfile.ARCHER_ZERO,
    val colorTheme: OmniColorTheme = OmniColorTheme.JARVIS_CYAN,
    val hologramMode: HologramVisualMode = HologramVisualMode.ORB,
    val avatarDisplayMode: HologramAvatarDisplayMode = HologramAvatarDisplayMode.MALE_ONLY,
    val hologramStyle: HologramStyle = HologramStyle.ARC_REACTOR,
    val autoAnimationMorph: Boolean = false,
    val proactiveAlertsEnabled: Boolean = true,
    val smartNotificationReaderEnabled: Boolean = true,
    val jarvisSoundFxEnabled: Boolean = true,
    val soundFxVolume: Float = 0.72f,
    val weatherSentinelEnabled: Boolean = true,
    val weatherCity: String = "",
    val soulPersonaNote: String = "",
    val hasCompletedOnboarding: Boolean = false,
    val appMode: OmniAppMode = OmniAppMode.ASSISTANT,
    val alarmStyleWithName: String = DEFAULT_ALARM_STYLE_WITH_NAME,
    val alarmStyleWithoutName: String = DEFAULT_ALARM_STYLE_WITHOUT_NAME,
) {
    companion object {
        const val DEFAULT_MODEL_NAME = "gemini-3.5-flash-lite"
        const val DEFAULT_VOICE_LOCALE = "bn-BD"
        const val DEFAULT_ALARM_STYLE_WITH_NAME =
            "Mubarak Sir, দয়া করে শুনুন—আপনার নির্ধারিত কাজের সময় হয়ে গেছে।"
        const val DEFAULT_ALARM_STYLE_WITHOUT_NAME =
            "সময় হয়ে গেছে, এখন আপনার নির্ধারিত কাজটি করার পালা।"
    }
}

class SecureConfigStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun current(): OmniConfig = sharedConfig.value

    val config: StateFlow<OmniConfig> = sharedConfig.asStateFlow()

    init {
        if (sharedConfig.value.apiKey.isEmpty() && prefs.contains(KEY_MODEL_NAME)) {
            sharedConfig.value = loadConfig()
        } else if (!hasInitialized) {
            hasInitialized = true
            sharedConfig.value = loadConfig()
        }
    }

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, completed).apply()
        sharedConfig.value = sharedConfig.value.copy(hasCompletedOnboarding = completed)
    }

    fun setAppMode(mode: OmniAppMode) {
        prefs.edit().putString(KEY_APP_MODE, mode.id).apply()
        sharedConfig.value = sharedConfig.value.copy(appMode = mode)
    }

    fun setSoundFxVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        prefs.edit().putFloat(KEY_SOUND_FX_VOLUME, clamped).apply()
        sharedConfig.value = sharedConfig.value.copy(soundFxVolume = clamped)
    }

    fun setAlarmStyles(withName: String, withoutName: String) {
        val cleanWithName = withName.trim()
        val cleanWithoutName = withoutName.trim()
        prefs.edit()
            .putString(KEY_ALARM_STYLE_WITH_NAME, cleanWithName)
            .putString(KEY_ALARM_STYLE_WITHOUT_NAME, cleanWithoutName)
            .apply()
        sharedConfig.value = sharedConfig.value.copy(
            alarmStyleWithName = cleanWithName,
            alarmStyleWithoutName = cleanWithoutName,
        )
    }

    fun saveConfig(
        apiKey: String,
        modelName: String,
        voiceLocale: String,
        voiceProfile: OmniVoiceProfile,
        colorTheme: OmniColorTheme = current().colorTheme,
        hologramMode: HologramVisualMode = current().hologramMode,
        avatarDisplayMode: HologramAvatarDisplayMode = current().avatarDisplayMode,
        hologramStyle: HologramStyle = current().hologramStyle,
        autoAnimationMorph: Boolean = current().autoAnimationMorph,
        proactiveAlertsEnabled: Boolean = current().proactiveAlertsEnabled,
        smartNotificationReaderEnabled: Boolean = current().smartNotificationReaderEnabled,
        jarvisSoundFxEnabled: Boolean = current().jarvisSoundFxEnabled,
        soundFxVolume: Float = current().soundFxVolume,
        weatherSentinelEnabled: Boolean = current().weatherSentinelEnabled,
        weatherCity: String = current().weatherCity,
        soulPersonaNote: String = current().soulPersonaNote,
        hasCompletedOnboarding: Boolean = current().hasCompletedOnboarding,
        appMode: OmniAppMode = current().appMode,
        alarmStyleWithName: String = current().alarmStyleWithName,
        alarmStyleWithoutName: String = current().alarmStyleWithoutName,
    ) {
        val cleanKey = apiKey.trim()
        val cleanModel = modelName.trim().ifEmpty { OmniConfig.DEFAULT_MODEL_NAME }
        val cleanLocale = voiceLocale.trim().ifEmpty { OmniConfig.DEFAULT_VOICE_LOCALE }
        val cleanWeatherCity = weatherCity.trim()
        val cleanSoulNote = soulPersonaNote.trim()
        val cleanAlarmWithName = alarmStyleWithName.trim()
        val cleanAlarmWithoutName = alarmStyleWithoutName.trim()

        val clampedVolume = soundFxVolume.coerceIn(0f, 1f)
        val encryptedKey = if (cleanKey.isEmpty()) "" else encrypt(cleanKey)
        prefs.edit()
            .putString(KEY_API_KEY_ENC, encryptedKey)
            .putString(KEY_MODEL_NAME, cleanModel)
            .putString(KEY_VOICE_LOCALE, cleanLocale)
            .putString(KEY_VOICE_PROFILE, voiceProfile.id)
            .putString(KEY_COLOR_THEME, colorTheme.id)
            .putString(KEY_HOLOGRAM_MODE, hologramMode.id)
            .putString(KEY_AVATAR_DISPLAY_MODE, avatarDisplayMode.id)
            .putString(KEY_HOLOGRAM_STYLE, hologramStyle.id)
            .putBoolean(KEY_AUTO_MORPH, autoAnimationMorph)
            .putBoolean(KEY_PROACTIVE_ALERTS, proactiveAlertsEnabled)
            .putBoolean(KEY_SMART_NOTIF_READER, smartNotificationReaderEnabled)
            .putBoolean(KEY_SOUND_FX_ENABLED, jarvisSoundFxEnabled)
            .putFloat(KEY_SOUND_FX_VOLUME, clampedVolume)
            .putBoolean(KEY_WEATHER_SENTINEL, weatherSentinelEnabled)
            .putString(KEY_WEATHER_CITY, cleanWeatherCity)
            .putString(KEY_SOUL_PERSONA_NOTE, cleanSoulNote)
            .putBoolean(KEY_ONBOARDING_DONE, hasCompletedOnboarding)
            .putString(KEY_APP_MODE, appMode.id)
            .putString(KEY_ALARM_STYLE_WITH_NAME, cleanAlarmWithName)
            .putString(KEY_ALARM_STYLE_WITHOUT_NAME, cleanAlarmWithoutName)
            .apply()

        sharedConfig.value = OmniConfig(
            apiKey = cleanKey,
            modelName = cleanModel,
            voiceLocale = cleanLocale,
            voiceProfile = voiceProfile,
            colorTheme = colorTheme,
            hologramMode = hologramMode,
            avatarDisplayMode = avatarDisplayMode,
            hologramStyle = hologramStyle,
            autoAnimationMorph = autoAnimationMorph,
            proactiveAlertsEnabled = proactiveAlertsEnabled,
            smartNotificationReaderEnabled = smartNotificationReaderEnabled,
            jarvisSoundFxEnabled = jarvisSoundFxEnabled,
            soundFxVolume = clampedVolume,
            weatherSentinelEnabled = weatherSentinelEnabled,
            weatherCity = cleanWeatherCity,
            soulPersonaNote = cleanSoulNote,
            hasCompletedOnboarding = hasCompletedOnboarding,
            appMode = appMode,
            alarmStyleWithName = cleanAlarmWithName,
            alarmStyleWithoutName = cleanAlarmWithoutName,
        )
    }

    private fun loadConfig(): OmniConfig {
        val encryptedKey = prefs.getString(KEY_API_KEY_ENC, "") ?: ""
        val decryptedKey = if (encryptedKey.isEmpty()) "" else decrypt(encryptedKey)
        val model = prefs.getString(KEY_MODEL_NAME, OmniConfig.DEFAULT_MODEL_NAME)
            ?.ifBlank { OmniConfig.DEFAULT_MODEL_NAME } ?: OmniConfig.DEFAULT_MODEL_NAME
        val locale = prefs.getString(KEY_VOICE_LOCALE, OmniConfig.DEFAULT_VOICE_LOCALE)
            ?.ifBlank { OmniConfig.DEFAULT_VOICE_LOCALE } ?: OmniConfig.DEFAULT_VOICE_LOCALE
        val profile = OmniVoiceProfile.fromId(prefs.getString(KEY_VOICE_PROFILE, null))
        val theme = OmniColorTheme.fromId(prefs.getString(KEY_COLOR_THEME, null))
        val holoMode = HologramVisualMode.fromId(prefs.getString(KEY_HOLOGRAM_MODE, null))
        val avatarDisplay = HologramAvatarDisplayMode.fromId(prefs.getString(KEY_AVATAR_DISPLAY_MODE, null))
        val holoStyle = HologramStyle.fromId(prefs.getString(KEY_HOLOGRAM_STYLE, null))
        val autoMorph = false
        val proactiveAlerts = prefs.getBoolean(KEY_PROACTIVE_ALERTS, true)
        val smartNotifReader = prefs.getBoolean(KEY_SMART_NOTIF_READER, true)
        val soundFx = prefs.getBoolean(KEY_SOUND_FX_ENABLED, true)
        val soundFxVolume = prefs.getFloat(KEY_SOUND_FX_VOLUME, 0.72f).coerceIn(0f, 1f)
        val weatherSentinel = prefs.getBoolean(KEY_WEATHER_SENTINEL, true)
        val weatherCity = prefs.getString(KEY_WEATHER_CITY, "")?.trim().orEmpty()
        val soulNote = prefs.getString(KEY_SOUL_PERSONA_NOTE, "")?.trim().orEmpty()
        val onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        val appMode = OmniAppMode.fromId(prefs.getString(KEY_APP_MODE, null))
        val alarmWithName = if (prefs.contains(KEY_ALARM_STYLE_WITH_NAME)) {
            prefs.getString(KEY_ALARM_STYLE_WITH_NAME, OmniConfig.DEFAULT_ALARM_STYLE_WITH_NAME).orEmpty()
        } else {
            OmniConfig.DEFAULT_ALARM_STYLE_WITH_NAME
        }
        val alarmWithoutName = if (prefs.contains(KEY_ALARM_STYLE_WITHOUT_NAME)) {
            prefs.getString(KEY_ALARM_STYLE_WITHOUT_NAME, OmniConfig.DEFAULT_ALARM_STYLE_WITHOUT_NAME).orEmpty()
        } else {
            OmniConfig.DEFAULT_ALARM_STYLE_WITHOUT_NAME
        }
        return OmniConfig(
            apiKey = decryptedKey,
            modelName = model,
            voiceLocale = locale,
            voiceProfile = profile,
            colorTheme = theme,
            hologramMode = holoMode,
            avatarDisplayMode = avatarDisplay,
            hologramStyle = holoStyle,
            autoAnimationMorph = autoMorph,
            proactiveAlertsEnabled = proactiveAlerts,
            smartNotificationReaderEnabled = smartNotifReader,
            jarvisSoundFxEnabled = soundFx,
            soundFxVolume = soundFxVolume,
            weatherSentinelEnabled = weatherSentinel,
            weatherCity = weatherCity,
            soulPersonaNote = soulNote,
            hasCompletedOnboarding = onboardingDone,
            appMode = appMode,
            alarmStyleWithName = alarmWithName,
            alarmStyleWithoutName = alarmWithoutName,
        )
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            "$ivB64:$dataB64"
        }.getOrDefault("")
    }

    private fun decrypt(payload: String): String {
        return runCatching {
            val parts = payload.split(":")
            if (parts.size != 2) return ""
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        }.getOrDefault("")
    }

    companion object {
        private const val PREFS_NAME = "omni_secure_config"
        private const val KEY_API_KEY_ENC = "api_key_enc"
        private const val KEY_MODEL_NAME = "model_name"
        private const val KEY_VOICE_LOCALE = "voice_locale"
        private const val KEY_VOICE_PROFILE = "voice_profile"
        private const val KEY_COLOR_THEME = "color_theme"
        private const val KEY_HOLOGRAM_MODE = "hologram_mode"
        private const val KEY_AVATAR_DISPLAY_MODE = "hologram_avatar_display_mode"
        private const val KEY_HOLOGRAM_STYLE = "hologram_style"
        private const val KEY_AUTO_MORPH = "auto_animation_morph"
        private const val KEY_PROACTIVE_ALERTS = "proactive_alerts_enabled"
        private const val KEY_SMART_NOTIF_READER = "smart_notif_reader_enabled"
        private const val KEY_SOUND_FX_ENABLED = "jarvis_sound_fx_enabled"
        private const val KEY_SOUND_FX_VOLUME = "sound_fx_volume"
        private const val KEY_WEATHER_SENTINEL = "weather_sentinel_enabled"
        private const val KEY_WEATHER_CITY = "weather_city"
        private const val KEY_SOUL_PERSONA_NOTE = "soul_persona_note"
        private const val KEY_ONBOARDING_DONE = "onboarding_completed"
        private const val KEY_APP_MODE = "app_mode"
        private const val KEY_ALARM_STYLE_WITH_NAME = "alarm_style_with_name"
        private const val KEY_ALARM_STYLE_WITHOUT_NAME = "alarm_style_without_name"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "omni_gemini_key_aes"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        @Volatile
        private var hasInitialized = false
        private val sharedConfig = MutableStateFlow(OmniConfig())
    }
}
