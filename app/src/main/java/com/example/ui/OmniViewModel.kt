package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.agent.AgentVisualState
import com.example.agent.ChatMessageEntry
import com.example.agent.ChatSender
import com.example.agent.OmniRuntimeState
import com.example.agent.OmniRuntimeStatus
import com.example.agent.RoutineManager
import com.example.agent.RoutineStep
import com.example.agent.SystemLogEntry
import com.example.agent.VisionAnalyzerClient
import com.example.alarm.OmniAlarmScheduler
import com.example.audio.JarvisSoundEngine
import com.example.audio.SciFiAudioSynthesizer
import com.example.audio.SciFiTaskTrack
import com.example.data.HardwareTelemetry
import com.example.data.HardwareTelemetryMonitor
import com.example.data.HeadlineFeedState
import com.example.data.HologramAvatarDisplayMode
import com.example.data.HologramStyle
import com.example.data.HologramVisualMode
import com.example.data.NewsHeadline
import com.example.data.NewsHeadlineProvider
import com.example.data.OmniAppMode
import com.example.data.OmniColorTheme
import com.example.data.OmniConfig
import com.example.data.OmniPermissionId
import com.example.data.OmniPermissionStatus
import com.example.data.OmniVoiceProfile
import com.example.data.PermissionChecker
import com.example.data.SecureConfigStore
import com.example.data.local.AgentCheckpointEntity
import com.example.data.local.AlarmRecurrence
import com.example.data.local.DailyTaskEntity
import com.example.data.local.GeofenceLocationEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.OmniRepository
import com.example.data.local.RoutineEntity
import com.example.data.local.ScheduledAlarmEntity
import com.example.location.GeofenceLocationManager
import com.example.service.OmniAccessibilityService
import com.example.service.OmniVoiceService
import com.example.weather.WeatherSentinelScheduler
import com.example.weather.WeatherSentinelWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class SetupDashboardUiState(
    val permissions: List<OmniPermissionStatus> = emptyList(),
    val apiKeyInput: String = "",
    val modelNameInput: String = OmniConfig.DEFAULT_MODEL_NAME,
    val voiceLocaleInput: String = OmniConfig.DEFAULT_VOICE_LOCALE,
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
    val weatherCityInput: String = "",
    val soulPersonaNoteInput: String = "",
    val isCheckingWeather: Boolean = false,
    val isNotificationListenerGranted: Boolean = false,
    val isLocationPermissionGranted: Boolean = false,
    val isAcquiringGps: Boolean = false,
    val isAnalyzingVision: Boolean = false,
    val lastVisionResult: String = "",
    val isSendingChat: Boolean = false,
    val activeSheet: ArcherSheetType = ArcherSheetType.NONE,
    val isSavedRecently: Boolean = false,
    val statusBannerMessage: String? = null,
    val showBootSequence: Boolean = true,
    val hasCompletedOnboarding: Boolean = false,
    val isTestingApiKey: Boolean = false,
    val apiKeyTestMessage: String? = null,
    val apiKeyTestSuccess: Boolean? = null,
    val canScheduleExactAlarms: Boolean = true,
    val appMode: OmniAppMode = OmniAppMode.ASSISTANT,
    val alarmStyleWithNameInput: String = OmniConfig.DEFAULT_ALARM_STYLE_WITH_NAME,
    val alarmStyleWithoutNameInput: String = OmniConfig.DEFAULT_ALARM_STYLE_WITHOUT_NAME,
) {
    val grantedCount: Int get() = permissions.count { it.isGranted }
    val totalCount: Int get() = permissions.size
    val allGranted: Boolean get() = permissions.isNotEmpty() && grantedCount == totalCount
    val hasCameraPermission: Boolean
        get() = permissions.firstOrNull { it.id == OmniPermissionId.CAMERA }?.isGranted == true
}

class OmniViewModel(application: Application) : AndroidViewModel(application) {

    private val configStore = SecureConfigStore(application)
    private val repository = OmniRepository(application)
    private val visionClient = VisionAnalyzerClient()
    private var localPreviewTts: TextToSpeech? = null
    private var isLocalPreviewTtsReady = false

    private val _uiState = MutableStateFlow(
        SetupDashboardUiState(
            permissions = PermissionChecker.checkAll(application),
            apiKeyInput = configStore.current().apiKey,
            modelNameInput = configStore.current().modelName,
            voiceLocaleInput = configStore.current().voiceLocale,
            voiceProfile = configStore.current().voiceProfile,
            colorTheme = configStore.current().colorTheme,
            hologramMode = configStore.current().hologramMode,
            avatarDisplayMode = configStore.current().avatarDisplayMode,
            hologramStyle = configStore.current().hologramStyle,
            autoAnimationMorph = configStore.current().autoAnimationMorph,
            proactiveAlertsEnabled = configStore.current().proactiveAlertsEnabled,
            smartNotificationReaderEnabled = configStore.current().smartNotificationReaderEnabled,
            jarvisSoundFxEnabled = configStore.current().jarvisSoundFxEnabled,
            soundFxVolume = configStore.current().soundFxVolume,
            weatherSentinelEnabled = configStore.current().weatherSentinelEnabled,
            weatherCityInput = configStore.current().weatherCity,
            soulPersonaNoteInput = configStore.current().soulPersonaNote,
            isNotificationListenerGranted = PermissionChecker.isNotificationListenerEnabled(application),
            isLocationPermissionGranted = PermissionChecker.isFullLocationGranted(application),
            showBootSequence = !configStore.current().hasCompletedOnboarding,
            hasCompletedOnboarding = configStore.current().hasCompletedOnboarding,
            canScheduleExactAlarms = OmniAlarmScheduler.canScheduleExactAlarms(application),
            appMode = configStore.current().appMode,
            alarmStyleWithNameInput = configStore.current().alarmStyleWithName,
            alarmStyleWithoutNameInput = configStore.current().alarmStyleWithoutName,
        ),
    )
    val uiState: StateFlow<SetupDashboardUiState> = _uiState.asStateFlow()

    val runtimeStatus: StateFlow<OmniRuntimeStatus> = OmniRuntimeState.status

    val headlineFeed: StateFlow<HeadlineFeedState> = NewsHeadlineProvider.feedState

    val chatMessages: StateFlow<List<ChatMessageEntry>> = OmniRuntimeState.chatMessages

    val systemLogs: StateFlow<List<SystemLogEntry>> = OmniRuntimeState.systemLogs

    val telemetry: StateFlow<HardwareTelemetry> = HardwareTelemetryMonitor
        .observe(application)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = HardwareTelemetry(),
        )

    val memories: StateFlow<List<MemoryEntity>> = repository.memories
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val activeAlarms: StateFlow<List<ScheduledAlarmEntity>> = repository.activeAlarms
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val allAlarms: StateFlow<List<ScheduledAlarmEntity>> = repository.allAlarms
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val routines: StateFlow<List<RoutineEntity>> = repository.routines
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val geofenceLocations: StateFlow<List<GeofenceLocationEntity>> = repository.geofenceLocations
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val todayTasks: StateFlow<List<DailyTaskEntity>> = repository.observeTodayTasks()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    val activeCheckpoint: StateFlow<AgentCheckpointEntity?> = repository.activeCheckpoint
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null,
        )

    init {
        JarvisSoundEngine.ensureInitialized(application)
        WeatherSentinelScheduler.schedulePeriodic(application)
        OmniRuntimeState.appendSystemLog("CORE", "OMNI AI HUD ready for Mubarak Sir (Creator: Mubarak Hasan)")
        viewModelScope.launch(Dispatchers.IO) {
            RoutineManager.ensureBuiltInRoutinesSeeded(repository)
            NewsHeadlineProvider.refreshHeadlines(force = false)
        }
    }

    override fun onCleared() {
        runCatching {
            localPreviewTts?.stop()
            localPreviewTts?.shutdown()
        }
        localPreviewTts = null
        isLocalPreviewTtsReady = false
        super.onCleared()
    }

    fun finishBootSequence() {
        _uiState.update { it.copy(showBootSequence = false) }
    }

    fun testGeminiApiKey() {
        val current = _uiState.value
        val key = current.apiKeyInput.trim()
        val model = current.modelNameInput.trim().ifBlank { OmniConfig.DEFAULT_MODEL_NAME }
        if (key.isEmpty()) {
            _uiState.update {
                it.copy(
                    apiKeyTestSuccess = false,
                    apiKeyTestMessage = "Paste your Gemini API key first, Mubarak Sir.",
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isTestingApiKey = true,
                apiKeyTestMessage = null,
                apiKeyTestSuccess = null,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val result = visionClient.testApiKey(apiKey = key, modelName = model)
            result.fold(
                onSuccess = { reply ->
                    saveConfiguration(showBanner = false)
                    _uiState.update {
                        it.copy(
                            isTestingApiKey = false,
                            apiKeyTestSuccess = true,
                            apiKeyTestMessage = "Key verified ($model): $reply",
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isTestingApiKey = false,
                            apiKeyTestSuccess = false,
                            apiKeyTestMessage = err.message ?: "Key verification failed.",
                        )
                    }
                },
            )
        }
    }

    fun completeOnboarding(openSettingsAfter: Boolean = false) {
        saveConfiguration(showBanner = false)
        configStore.setOnboardingCompleted(true)
        _uiState.update {
            it.copy(
                showBootSequence = false,
                hasCompletedOnboarding = true,
                activeSheet = if (openSettingsAfter) ArcherSheetType.SETTING else ArcherSheetType.NONE,
            )
        }
        OmniRuntimeState.appendSystemLog("CORE", "Onboarding complete — entering OMNI AI HUD")
        autoGreetOnAppLaunch()
    }

    fun reopenOnboarding() {
        _uiState.update {
            it.copy(
                showBootSequence = false,
                hasCompletedOnboarding = false,
                activeSheet = ArcherSheetType.NONE,
            )
        }
    }

    fun openSheet(sheet: ArcherSheetType) {
        _uiState.update { it.copy(activeSheet = sheet) }
    }

    fun closeSheet() {
        _uiState.update { it.copy(activeSheet = ArcherSheetType.NONE) }
    }

    fun refreshHeadlines(force: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            NewsHeadlineProvider.refreshHeadlines(force = force)
        }
    }

    fun restartSession() {
        com.example.data.local.SessionMemoryManager.finalizeCurrentSessionAsync(repository)
        OmniRuntimeState.resetSessionTranscripts()
        refreshPermissions()
        refreshHeadlines(force = true)
        JarvisSoundEngine.playWakeOrMorph(getApplication(), respectCooldown = false)
        setBanner("Fresh OMNI session ready for Mubarak Sir.")
    }

    fun refreshAndOpenHistory() {
        refreshPermissions()
        refreshHeadlines(force = true)
        openSheet(ArcherSheetType.CHAT)
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        _uiState.update {
            it.copy(
                permissions = PermissionChecker.checkAll(ctx),
                isNotificationListenerGranted = PermissionChecker.isNotificationListenerEnabled(ctx),
                isLocationPermissionGranted = PermissionChecker.isFullLocationGranted(ctx),
                canScheduleExactAlarms = OmniAlarmScheduler.canScheduleExactAlarms(ctx),
            )
        }
    }

    fun onApiKeyChanged(value: String) {
        _uiState.update {
            it.copy(
                apiKeyInput = value,
                isSavedRecently = false,
                apiKeyTestMessage = null,
                apiKeyTestSuccess = null,
            )
        }
    }

    fun onModelNameChanged(value: String) {
        _uiState.update { it.copy(modelNameInput = value, isSavedRecently = false) }
    }

    fun onVoiceLocaleChanged(locale: String) {
        _uiState.update { it.copy(voiceLocaleInput = locale, isSavedRecently = false) }
        saveConfiguration(showBanner = false)
    }

    fun onVoiceProfileSelected(profile: OmniVoiceProfile) {
        _uiState.update { it.copy(voiceProfile = profile, isSavedRecently = false) }
        saveConfiguration(showBanner = false)
    }

    fun previewVoiceProfile(profile: OmniVoiceProfile) {
        onVoiceProfileSelected(profile)
        val ctx = getApplication<Application>()
        if (OmniRuntimeState.status.value.isServiceRunning) {
            val intent = Intent(ctx, OmniVoiceService::class.java).apply {
                action = OmniVoiceService.ACTION_PREVIEW_VOICE
                putExtra(OmniVoiceService.EXTRA_VOICE_PROFILE_ID, profile.id)
            }
            runCatching { ctx.startService(intent) }
            return
        }
        JarvisSoundEngine.playWakeOrMorph(ctx, respectCooldown = false)
        val localeTag = configStore.current().voiceLocale.ifBlank { "en-US" }
        val speakNow = { engine: TextToSpeech ->
            runCatching {
                engine.language = Locale.forLanguageTag(localeTag)
                engine.setPitch(profile.ttsPitch)
                engine.setSpeechRate(profile.ttsRate)
                engine.speak(
                    profile.previewSample,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "vm_preview_${profile.id}",
                )
            }
            Unit
        }
        val existing = localPreviewTts
        if (existing != null && isLocalPreviewTtsReady) {
            speakNow(existing)
            return
        }
        localPreviewTts = TextToSpeech(ctx) { status ->
            isLocalPreviewTtsReady = status == TextToSpeech.SUCCESS
            if (isLocalPreviewTtsReady) {
                localPreviewTts?.let(speakNow)
            }
        }
    }

    fun onColorThemeSelected(theme: OmniColorTheme) {
        _uiState.update { it.copy(colorTheme = theme, isSavedRecently = false) }
        saveConfiguration(showBanner = false)
    }

    fun onAppModeSelected(mode: OmniAppMode) {
        _uiState.update { it.copy(appMode = mode) }
        configStore.setAppMode(mode)
        JarvisSoundEngine.playHologramMorph(getApplication(), respectCooldown = false)
        OmniRuntimeState.appendSystemLog("MODE", "Switched OMNI mode -> ${mode.label}")

        if (mode == OmniAppMode.AGENT) {
            viewModelScope.launch(Dispatchers.IO) {
                val unfinished = repository.getLatestUnfinishedCheckpoint()
                if (unfinished != null && !unfinished.isCompleted) {
                    val prompt = repository.buildCheckpointResumePrompt(unfinished)
                    OmniRuntimeState.updateLastReply(prompt)
                    if (OmniRuntimeState.status.value.isServiceRunning) {
                        val ctx = getApplication<Application>()
                        val intent = Intent(ctx, OmniVoiceService::class.java).apply {
                            action = OmniVoiceService.ACTION_ANNOUNCE_AGENT_CHECKPOINT
                        }
                        runCatching { ctx.startService(intent) }
                    }
                }
            }
        }
    }

    fun toggleCameraLens(useFront: Boolean) {
        OmniRuntimeState.updateCameraLens(useFront)
        JarvisSoundEngine.playClickOrTypeBlip(getApplication())
    }

    fun resumeAgentCheckpoint(checkpoint: AgentCheckpointEntity) {
        val resumeGoal =
            "RESUME AGENT CHECKPOINT: Resume '${checkpoint.taskDescription}' from step ${checkpoint.currentStepIndex + 1} of ${checkpoint.totalSteps}. Last note: ${checkpoint.planStepsJson}. Continue step by step cleanly."
        if (OmniRuntimeState.status.value.isServiceRunning) {
            sendChatMessage(resumeGoal)
        } else {
            val started = startAiServiceInternal(showOverlay = false)
            if (started) {
                viewModelScope.launch {
                    kotlinx.coroutines.delay(450L)
                    sendChatMessage(resumeGoal)
                }
            }
        }
    }

    fun discardAgentCheckpoint() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.abandonActiveCheckpoints()
            OmniRuntimeState.resetAgentSquadToIdle("Awaiting Boss permission")
            setBanner("Cleared old checkpoint — ready for a fresh Agent task, Mubarak Sir.")
        }
    }

    fun onHologramModeSelected(mode: HologramVisualMode) {
        val updatedAvatarDisplay = when (mode) {
            HologramVisualMode.FEMALE_AI -> HologramAvatarDisplayMode.FEMALE_ONLY
            HologramVisualMode.MALE_AI -> HologramAvatarDisplayMode.MALE_ONLY
            HologramVisualMode.ORB -> _uiState.value.avatarDisplayMode
        }
        _uiState.update {
            it.copy(
                hologramMode = mode,
                avatarDisplayMode = updatedAvatarDisplay,
                autoAnimationMorph = false,
                isSavedRecently = false,
            )
        }
        saveConfiguration(showBanner = false)
        JarvisSoundEngine.playHologramMorph(getApplication(), respectCooldown = false)
    }

    fun onAvatarDisplayModeSelected(mode: HologramAvatarDisplayMode) {
        _uiState.update { it.copy(avatarDisplayMode = mode, isSavedRecently = false) }
        saveConfiguration(showBanner = false)
    }

    fun onHologramStyleSelected(style: HologramStyle) {
        _uiState.update {
            it.copy(
                hologramStyle = style,
                hologramMode = HologramVisualMode.ORB,
                autoAnimationMorph = false,
                isSavedRecently = false,
            )
        }
        saveConfiguration(showBanner = false)
    }

    fun onAutoMorphToggled(enabled: Boolean) {
        _uiState.update {
            it.copy(
                autoAnimationMorph = false,
                isSavedRecently = false,
            )
        }
        saveConfiguration(showBanner = false)
    }

    fun onProactiveAlertsToggled(enabled: Boolean) {
        _uiState.update { it.copy(proactiveAlertsEnabled = enabled, isSavedRecently = false) }
        saveConfiguration(showBanner = false)
    }

    fun onSmartNotificationReaderToggled(enabled: Boolean) {
        _uiState.update { it.copy(smartNotificationReaderEnabled = enabled, isSavedRecently = false) }
        saveConfiguration(showBanner = false)
    }

    fun onJarvisSoundFxToggled(enabled: Boolean) {
        _uiState.update { it.copy(jarvisSoundFxEnabled = enabled, isSavedRecently = false) }
        saveConfiguration(showBanner = false)
        if (enabled) {
            JarvisSoundEngine.playAlertOrLockConfirm(getApplication())
        }
    }

    fun onSoundFxVolumeChanged(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _uiState.update { it.copy(soundFxVolume = clamped, isSavedRecently = false) }
        configStore.setSoundFxVolume(clamped)
    }

    fun onWeatherSentinelToggled(enabled: Boolean) {
        _uiState.update { it.copy(weatherSentinelEnabled = enabled, isSavedRecently = false) }
        saveConfiguration(showBanner = false)
        val ctx = getApplication<Application>()
        if (enabled) {
            WeatherSentinelScheduler.schedulePeriodic(ctx)
        } else {
            WeatherSentinelScheduler.cancelPeriodic(ctx)
        }
    }

    fun onWeatherCityChanged(city: String) {
        _uiState.update { it.copy(weatherCityInput = city, isSavedRecently = false) }
    }

    fun onSoulPersonaNoteChanged(note: String) {
        _uiState.update { it.copy(soulPersonaNoteInput = note, isSavedRecently = false) }
    }

    fun onAlarmStyleWithNameChanged(value: String) {
        _uiState.update { it.copy(alarmStyleWithNameInput = value, isSavedRecently = false) }
        configStore.setAlarmStyles(
            withName = value,
            withoutName = _uiState.value.alarmStyleWithoutNameInput,
        )
    }

    fun onAlarmStyleWithoutNameChanged(value: String) {
        _uiState.update { it.copy(alarmStyleWithoutNameInput = value, isSavedRecently = false) }
        configStore.setAlarmStyles(
            withName = _uiState.value.alarmStyleWithNameInput,
            withoutName = value,
        )
    }

    fun saveAlarmSpeakingStyles() {
        val current = _uiState.value
        configStore.setAlarmStyles(
            withName = current.alarmStyleWithNameInput,
            withoutName = current.alarmStyleWithoutNameInput,
        )
        JarvisSoundEngine.playAlertOrLockConfirm(getApplication())
        setBanner("Alarm speaking styles saved for Mubarak Sir.")
    }

    fun checkWeatherNow() {
        saveConfiguration(showBanner = false)
        val ctx = getApplication<Application>()
        _uiState.update { it.copy(isCheckingWeather = true) }
        val req = WeatherSentinelScheduler.runImmediateCheck(ctx)
        viewModelScope.launch {
            val finishedInfo = WorkManager.getInstance(ctx)
                .getWorkInfoByIdFlow(req.id)
                .firstOrNull { info -> info != null && info.state.isFinished }
            val msg = finishedInfo?.outputData?.getString(WeatherSentinelWorker.KEY_OUT_MESSAGE)
                ?: "Weather check finished."
            OmniRuntimeState.appendSystemLog("WEATHER", msg)
            _uiState.update {
                it.copy(
                    isCheckingWeather = false,
                    statusBannerMessage = msg,
                )
            }
        }
    }

    fun previewJarvisSoundFx() {
        val ctx = getApplication<Application>()
        JarvisSoundEngine.playWakeOrMorph(ctx, respectCooldown = false)
        SciFiAudioSynthesizer.playActionBurst(ctx, SciFiTaskTrack.AGENT_MULTI_STEP, durationMs = 1650L)
    }

    fun saveCurrentGpsLocation(name: String, category: String, radiusMeters: Float) {
        val ctx = getApplication<Application>()
        if (!PermissionChecker.isForegroundLocationGranted(ctx)) {
            setBanner("Grant GPS Location permission first to pin coordinates.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isAcquiringGps = true) }
            val coords = GeofenceLocationManager.getCurrentCoordinates(ctx)
            coords.fold(
                onSuccess = { (lat, lon) ->
                    val (arriveJson, departJson) = GeofenceLocationManager.defaultStepsForCategory(category, name)
                    repository.saveGeofenceLocation(
                        GeofenceLocationEntity(
                            name = name,
                            category = category,
                            latitude = lat,
                            longitude = lon,
                            radiusMeters = radiusMeters,
                            onArriveStepsJson = arriveJson,
                            onDepartStepsJson = departJson,
                            isEnabled = true,
                        ),
                    )
                    val registered = GeofenceLocationManager.registerAllGeofences(ctx, repository)
                    JarvisSoundEngine.playAlertOrLockConfirm(ctx)
                    _uiState.update {
                        it.copy(
                            isAcquiringGps = false,
                            statusBannerMessage = if (registered) {
                                "\"$name\" geofence saved & active!"
                            } else {
                                "\"$name\" saved (enable GPS & Allow Always for background trigger)."
                            },
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isAcquiringGps = false,
                            statusBannerMessage = err.message ?: "GPS fix unavailable.",
                        )
                    }
                },
            )
        }
    }

    fun toggleLocationEnabled(location: GeofenceLocationEntity, enabled: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateGeofenceLocation(location.copy(isEnabled = enabled))
            GeofenceLocationManager.registerAllGeofences(ctx, repository)
        }
    }

    fun simulateLocationTransition(location: GeofenceLocationEntity, isArrival: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = GeofenceLocationManager.executeLocationTransition(
                context = ctx,
                repository = repository,
                configStore = configStore,
                location = location,
                isArrival = isArrival,
            )
            JarvisSoundEngine.playAlertOrLockConfirm(ctx)
            setBanner("${outcome.displayTitle}: ${outcome.displayBody}")
        }
    }

    fun deleteGeofenceLocation(id: Long) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteGeofenceLocationById(id)
            GeofenceLocationManager.registerAllGeofences(ctx, repository)
        }
    }

    fun saveConfiguration(showBanner: Boolean = true) {
        val current = _uiState.value
        val model = current.modelNameInput.trim().ifEmpty { OmniConfig.DEFAULT_MODEL_NAME }
        configStore.saveConfig(
            apiKey = current.apiKeyInput,
            modelName = model,
            voiceLocale = current.voiceLocaleInput,
            voiceProfile = current.voiceProfile,
            colorTheme = current.colorTheme,
            hologramMode = current.hologramMode,
            avatarDisplayMode = current.avatarDisplayMode,
            hologramStyle = current.hologramStyle,
            autoAnimationMorph = current.autoAnimationMorph,
            proactiveAlertsEnabled = current.proactiveAlertsEnabled,
            smartNotificationReaderEnabled = current.smartNotificationReaderEnabled,
            jarvisSoundFxEnabled = current.jarvisSoundFxEnabled,
            soundFxVolume = current.soundFxVolume,
            weatherSentinelEnabled = current.weatherSentinelEnabled,
            weatherCity = current.weatherCityInput,
            soulPersonaNote = current.soulPersonaNoteInput,
            appMode = current.appMode,
            alarmStyleWithName = current.alarmStyleWithNameInput,
            alarmStyleWithoutName = current.alarmStyleWithoutNameInput,
        )
        WeatherSentinelScheduler.schedulePeriodic(getApplication())
        _uiState.update {
            it.copy(
                modelNameInput = model,
                isSavedRecently = true,
                statusBannerMessage = if (showBanner) "ARCHER neural core & soul saved." else it.statusBannerMessage,
            )
        }
    }

    fun addManualMemory(content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            repository.saveMemory(content.trim(), category = "note")
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            repository.deleteMemoryById(id)
        }
    }

    fun addDailyTask(title: String) {
        if (title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.addDailyTask(title.trim())
            OmniRuntimeState.appendSystemLog("TASK", "Added task: ${title.trim()}")
        }
    }

    fun toggleDailyTask(task: DailyTaskEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val next = !task.isCompleted
            repository.setDailyTaskCompleted(task, next)
            OmniRuntimeState.appendSystemLog(
                "TASK",
                if (next) "Completed: ${task.title}" else "Reopened: ${task.title}",
            )
        }
    }

    fun deleteDailyTask(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteDailyTaskById(id)
        }
    }

    fun clearSystemLogs() {
        OmniRuntimeState.clearSystemLogs()
    }

    fun sendChatMessage(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val ctx = getApplication<Application>()
        if (OmniRuntimeState.status.value.isServiceRunning) {
            val intent = Intent(ctx, OmniVoiceService::class.java).apply {
                action = OmniVoiceService.ACTION_RUN_TEXT_GOAL
                putExtra(OmniVoiceService.EXTRA_TEXT_GOAL, clean)
                putExtra(OmniVoiceService.EXTRA_INCLUDE_CONTEXT, true)
            }
            ctx.startService(intent)
            return
        }

        val cfg = configStore.current()
        if (cfg.apiKey.isBlank()) {
            setBanner("Enter your Gemini API key in SETTING first, Mubarak Sir.")
            openSheet(ArcherSheetType.SETTING)
            return
        }
        OmniRuntimeState.updateLastHeard(clean)
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSendingChat = true) }
            val result = visionClient.answerQuickTextQuery(
                apiKey = cfg.apiKey,
                modelName = cfg.modelName,
                prompt = clean,
                soulPersonaNote = cfg.soulPersonaNote,
                appMode = cfg.appMode,
            )
            result.fold(
                onSuccess = { reply ->
                    OmniRuntimeState.updateLastReply(reply)
                },
                onFailure = { err ->
                    setBanner(err.message ?: "Unable to reach Gemini right now.")
                },
            )
            _uiState.update { it.copy(isSendingChat = false) }
        }
    }

    fun speakHeadline(headline: NewsHeadline) {
        val ctx = getApplication<Application>()
        val cfg = configStore.current()
        if (cfg.apiKey.isBlank()) {
            setBanner("Add your Gemini API key in SETTING so ARCHER can brief headlines.")
            openSheet(ArcherSheetType.SETTING)
            return
        }

        val prompt = "Brief Mubarak Sir conversationally in 2–3 crisp sentences on this AI/Tech headline (never use the words 'summary' or 'সামারি'): \"${headline.title}\" (source: ${headline.source})."
        if (OmniRuntimeState.status.value.isServiceRunning) {
            val intent = Intent(ctx, OmniVoiceService::class.java).apply {
                action = OmniVoiceService.ACTION_SPEAK_TEXT
                putExtra(OmniVoiceService.EXTRA_TEXT_GOAL, prompt)
                putExtra(OmniVoiceService.EXTRA_STATUS_LABEL, "Headline Briefing")
            }
            ctx.startService(intent)
            closeSheet()
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isAnalyzingVision = true) }
            val res = visionClient.answerQuickTextQuery(
                apiKey = cfg.apiKey,
                modelName = cfg.modelName,
                prompt = prompt,
                soulPersonaNote = cfg.soulPersonaNote,
                appMode = cfg.appMode,
            )
            res.fold(
                onSuccess = { reply ->
                    OmniRuntimeState.updateLastHeard("Headline: ${headline.title}")
                    OmniRuntimeState.updateLastReply(reply)
                    closeSheet()
                },
                onFailure = { err ->
                    setBanner(err.message ?: "Could not analyze headline.")
                },
            )
            _uiState.update { it.copy(isAnalyzingVision = false) }
        }
    }

    fun analyzeScreenSilently() {
        val cfg = configStore.current()
        if (cfg.apiKey.isBlank()) {
            setBanner("Set your Gemini API key in SETTING first, Mubarak Sir.")
            openSheet(ArcherSheetType.SETTING)
            return
        }
        val accessibility = OmniAccessibilityService.instance
        if (accessibility == null) {
            setBanner("Enable Accessibility Service in SETTING for silent Share Screen vision.")
            openSheet(ArcherSheetType.SETTING)
            return
        }

        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isAnalyzingVision = true) }
            OmniRuntimeState.appendSystemLog("VISION", "Silent screen scan requested")
            SciFiAudioSynthesizer.startTaskLoop(ctx, SciFiTaskTrack.VISION_SCAN, maxDurationMs = 10_000L)
            try {
                val bitmap = accessibility.captureScreenBitmap()
                val snapshot = accessibility.scanCurrentScreen()
                val prompt = "Inspect what is currently on Mubarak Sir's phone screen and give helpful, human insight in 2–3 crisp sentences (never say 'summary' or 'সামারি')."

                val res = if (bitmap != null) {
                    visionClient.analyzeImageWithPrompt(
                        apiKey = cfg.apiKey,
                        modelName = cfg.modelName,
                        bitmap = bitmap,
                        userPrompt = prompt,
                        soulPersonaNote = cfg.soulPersonaNote,
                        appMode = cfg.appMode,
                    ).also { bitmap.recycle() }
                } else {
                    visionClient.analyzeScreenUiSummary(
                        apiKey = cfg.apiKey,
                        modelName = cfg.modelName,
                        uiSummary = snapshot.toCompactPromptSummary(),
                        userPrompt = prompt,
                        soulPersonaNote = cfg.soulPersonaNote,
                        appMode = cfg.appMode,
                    )
                }

                res.fold(
                    onSuccess = { insight ->
                        OmniRuntimeState.updateLastHeard("[Share Screen Scan]")
                        OmniRuntimeState.updateLastReply(insight)
                        OmniRuntimeState.appendSystemLog("VISION", "Screen Insight: ${insight.take(90)}")
                        _uiState.update { it.copy(lastVisionResult = insight) }
                        if (OmniRuntimeState.status.value.isServiceRunning) {
                            val speakIntent = Intent(ctx, OmniVoiceService::class.java).apply {
                                action = OmniVoiceService.ACTION_SPEAK_TEXT
                                putExtra(OmniVoiceService.EXTRA_TEXT_GOAL, insight)
                                putExtra(OmniVoiceService.EXTRA_STATUS_LABEL, "Screen Vision")
                            }
                            ctx.startService(speakIntent)
                        } else {
                            setBanner("Screen insight ready in Transcript.")
                        }
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Silent screen analysis failed."
                        OmniRuntimeState.appendSystemLog("VISION", "Error: $msg")
                        setBanner(msg)
                    },
                )
            } finally {
                SciFiAudioSynthesizer.stopWithFadeOut()
                _uiState.update { it.copy(isAnalyzingVision = false) }
            }
        }
    }

    fun sendChatSnapImage(bitmap: Bitmap, question: String) {
        val clean = question.trim().ifBlank {
            "Analyze this image, receipt, or code and tell Mubarak Sir how to act on it."
        }
        OmniRuntimeState.updateLastHeard("[Snap & Act] $clean")
        analyzeCameraBitmap(bitmap, clean)
    }

    fun analyzeCameraBitmap(bitmap: Bitmap, question: String) {
        val cfg = configStore.current()
        if (cfg.apiKey.isBlank()) {
            bitmap.recycle()
            setBanner("Set your Gemini API key in SETTING first, Mubarak Sir.")
            openSheet(ArcherSheetType.SETTING)
            return
        }
        val ctx = getApplication<Application>()
        val cleanQuestion = question.trim().ifBlank {
            "Look at this live camera frame and explain clearly what you see for Mubarak Sir."
        }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isAnalyzingVision = true, isSendingChat = true) }
            OmniRuntimeState.appendSystemLog("VISION", "Snap / Live Camera capture analyzing...")
            SciFiAudioSynthesizer.startTaskLoop(ctx, SciFiTaskTrack.VISION_SCAN, maxDurationMs = 10_000L)
            try {
                val res = visionClient.analyzeImageWithPrompt(
                    apiKey = cfg.apiKey,
                    modelName = cfg.modelName,
                    bitmap = bitmap,
                    userPrompt = cleanQuestion,
                    soulPersonaNote = cfg.soulPersonaNote,
                    appMode = cfg.appMode,
                )
                bitmap.recycle()

                res.fold(
                    onSuccess = { insight ->
                        OmniRuntimeState.updateLastHeard("[Vision] $cleanQuestion")
                        OmniRuntimeState.updateLastReply(insight)
                        OmniRuntimeState.appendSystemLog("VISION", "Vision Insight: ${insight.take(90)}")
                        _uiState.update { it.copy(lastVisionResult = insight) }
                        if (OmniRuntimeState.status.value.isServiceRunning) {
                            val speakIntent = Intent(ctx, OmniVoiceService::class.java).apply {
                                action = OmniVoiceService.ACTION_SPEAK_TEXT
                                putExtra(OmniVoiceService.EXTRA_TEXT_GOAL, insight)
                                putExtra(OmniVoiceService.EXTRA_STATUS_LABEL, "Camera Vision")
                            }
                            ctx.startService(speakIntent)
                        }
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Live Camera vision failed."
                        OmniRuntimeState.appendSystemLog("VISION", "Error: $msg")
                        _uiState.update { it.copy(lastVisionResult = msg) }
                        setBanner(msg)
                    },
                )
            } finally {
                SciFiAudioSynthesizer.stopWithFadeOut()
                _uiState.update { it.copy(isAnalyzingVision = false, isSendingChat = false) }
            }
        }
    }

    fun saveOrUpdateSmartAlarm(
        editingId: Long?,
        hourOfDay: Int,
        minute: Int,
        reason: String,
        recurrenceType: String,
        totalDays: Int,
        useNameStyle: Boolean = true,
    ) {
        val ctx = getApplication<Application>()
        val cleanReason = reason.trim().ifBlank { "Scheduled Reminder" }
        val safeTotal = if (recurrenceType == AlarmRecurrence.MULTI_DAY) totalDays.coerceIn(1, 365) else 1
        val triggerAtMillis = OmniAlarmScheduler.computeTriggerMillisForTime(hourOfDay, minute)

        viewModelScope.launch(Dispatchers.IO) {
            val savedId = if (editingId != null && editingId > 0L) {
                val existing = repository.getAlarmById(editingId)
                if (existing != null) {
                    OmniAlarmScheduler.cancelAlarm(ctx, existing.id)
                    repository.updateExistingAlarmSchedule(
                        existing = existing,
                        triggerAtMillis = triggerAtMillis,
                        reason = cleanReason,
                        recurrenceType = recurrenceType,
                        hourOfDay = hourOfDay,
                        minute = minute,
                        totalDays = safeTotal,
                        isEnabled = true,
                        useNameStyle = useNameStyle,
                    )
                    existing.id
                } else {
                    repository.insertAlarm(
                        triggerAtMillis = triggerAtMillis,
                        reason = cleanReason,
                        originalPhrase = "",
                        recurrenceType = recurrenceType,
                        hourOfDay = hourOfDay,
                        minute = minute,
                        totalDays = safeTotal,
                        useNameStyle = useNameStyle,
                    )
                }
            } else {
                repository.insertAlarm(
                    triggerAtMillis = triggerAtMillis,
                    reason = cleanReason,
                    originalPhrase = "",
                    recurrenceType = recurrenceType,
                    hourOfDay = hourOfDay,
                    minute = minute,
                    totalDays = safeTotal,
                    useNameStyle = useNameStyle,
                )
            }

            OmniAlarmScheduler.scheduleAlarm(
                context = ctx,
                alarmId = savedId,
                triggerAtMillis = triggerAtMillis,
                reason = cleanReason,
            )
            val savedAlarm = repository.getAlarmById(savedId)
            val label = savedAlarm?.formattedTime12h() ?: String.format(java.util.Locale.US, "%02d:%02d", hourOfDay, minute)
            val styleTag = if (useNameStyle) "With Name" else "No Name"
            JarvisSoundEngine.playAlertOrLockConfirm(ctx)
            OmniRuntimeState.appendSystemLog(
                "ALARM",
                "Saved alarm $label • $cleanReason (${savedAlarm?.durationBadgeText() ?: recurrenceType} • $styleTag)",
            )
            setBanner("Alarm set for $label — $cleanReason ($styleTag)")
        }
    }

    fun toggleSmartAlarm(alarm: ScheduledAlarmEntity, enabled: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            if (!enabled) {
                OmniAlarmScheduler.cancelAlarm(ctx, alarm.id)
                repository.updateAlarm(alarm.copy(isEnabled = false))
                OmniRuntimeState.appendSystemLog("ALARM", "Paused alarm ${alarm.formattedTime12h()} (${alarm.reason})")
                setBanner("Paused alarm: ${alarm.formattedTime12h()}")
            } else {
                val triggerAtMillis = OmniAlarmScheduler.computeTriggerMillisForTime(alarm.hourOfDay, alarm.minute)
                val daysToRestore = if (alarm.recurrenceType == AlarmRecurrence.MULTI_DAY) {
                    if (alarm.remainingDays > 0) alarm.remainingDays else alarm.totalDays.coerceAtLeast(1)
                } else {
                    alarm.totalDays.coerceAtLeast(1)
                }
                val updated = if (alarm.recurrenceType == AlarmRecurrence.MULTI_DAY && alarm.remainingDays > 0 && alarm.remainingDays < alarm.totalDays) {
                    alarm.copy(triggerAtMillis = triggerAtMillis, isEnabled = true).also {
                        repository.updateAlarm(it)
                    }
                } else {
                    repository.updateExistingAlarmSchedule(
                        existing = alarm,
                        triggerAtMillis = triggerAtMillis,
                        reason = alarm.reason,
                        recurrenceType = alarm.recurrenceType,
                        hourOfDay = alarm.hourOfDay,
                        minute = alarm.minute,
                        totalDays = daysToRestore,
                        isEnabled = true,
                    )
                }
                OmniAlarmScheduler.scheduleAlarm(
                    context = ctx,
                    alarmId = updated.id,
                    triggerAtMillis = updated.triggerAtMillis,
                    reason = updated.reason,
                )
                JarvisSoundEngine.playAlertOrLockConfirm(ctx)
                OmniRuntimeState.appendSystemLog("ALARM", "Enabled alarm ${updated.formattedTime12h()} (${updated.reason})")
                setBanner("Alarm active for ${updated.formattedTime12h()}")
            }
        }
    }

    fun cancelScheduledAlarm(id: Long) {
        val ctx = getApplication<Application>()
        OmniAlarmScheduler.cancelAlarm(ctx, id)
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteAlarmById(id)
            OmniRuntimeState.appendSystemLog("ALARM", "Deleted alarm #$id")
        }
    }

    fun addCustomRoutine(name: String, triggerPhrase: String, steps: List<RoutineStep>) {
        if (name.isBlank() || steps.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            RoutineManager.ensureBuiltInRoutinesSeeded(repository)
            repository.saveRoutine(
                name = name.trim(),
                triggerPhrases = triggerPhrase.trim().ifBlank { name.trim().lowercase() },
                stepsJson = RoutineManager.serializeSteps(steps),
                isBuiltIn = false,
            )
            setBanner("Routine \"$name\" saved! Say \"$triggerPhrase\" anytime.")
        }
    }

    fun deleteCustomRoutine(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteCustomRoutineById(id)
        }
    }

    fun runRoutine(routine: RoutineEntity) {
        val ctx = getApplication<Application>()
        val perms = PermissionChecker.checkAll(ctx)
        val micGranted = perms.firstOrNull { it.id == OmniPermissionId.MICROPHONE }?.isGranted == true
        val overlayGranted = perms.firstOrNull { it.id == OmniPermissionId.OVERLAY }?.isGranted == true

        if (OmniRuntimeState.status.value.isServiceRunning || (micGranted && overlayGranted)) {
            val intent = Intent(ctx, OmniVoiceService::class.java).apply {
                action = OmniVoiceService.ACTION_RUN_ROUTINE
                putExtra(OmniVoiceService.EXTRA_ROUTINE_ID, routine.id)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !OmniRuntimeState.status.value.isServiceRunning) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
            setBanner("Running \"${routine.name}\"...")
        } else {
            viewModelScope.launch {
                val res = RoutineManager.executeRoutine(ctx, configStore, repository, routine)
                setBanner("${res.routineName}: ${res.summaryLogs.joinToString(" • ")}")
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun setBanner(message: String) {
        _uiState.update { it.copy(statusBannerMessage = message) }
    }

    fun autoGreetOnAppLaunch(): Boolean {
        val ctx = getApplication<Application>()
        val cfg = configStore.current()
        if (!cfg.hasCompletedOnboarding) return false
        if (cfg.apiKey.isBlank()) return false
        if (OmniRuntimeState.status.value.isServiceRunning) return false

        val perms = PermissionChecker.checkAll(ctx)
        val micGranted = perms.firstOrNull { it.id == OmniPermissionId.MICROPHONE }?.isGranted == true
        if (!micGranted) return false

        val intent = Intent(ctx, OmniVoiceService::class.java).apply {
            action = OmniVoiceService.ACTION_AUTO_WAKE_ON_LAUNCH
            putExtra(OmniVoiceService.EXTRA_SHOW_OVERLAY, false)
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
            true
        }.getOrDefault(false)
    }

    fun toggleStartOrStopAi(showOverlayOnStart: Boolean = false): Boolean {
        if (OmniRuntimeState.status.value.isServiceRunning) {
            stopOmniService()
            return false
        }
        return startAiServiceInternal(showOverlay = showOverlayOnStart)
    }

    fun toggleMicListening(): Boolean {
        if (!OmniRuntimeState.status.value.isServiceRunning) {
            return startAiServiceInternal(showOverlay = false)
        }
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, OmniVoiceService::class.java).setAction(OmniVoiceService.ACTION_TOGGLE_MUTE)
        runCatching { ctx.startService(intent) }
        return !OmniRuntimeState.status.value.isMicMuted
    }

    fun launchOmniService(): Boolean = launchFloatHud()

    fun launchFloatHud(): Boolean {
        saveConfiguration(showBanner = false)
        val ctx = getApplication<Application>()
        val perms = PermissionChecker.checkAll(ctx)
        _uiState.update { it.copy(permissions = perms) }

        val micGranted = perms.firstOrNull { it.id == OmniPermissionId.MICROPHONE }?.isGranted == true
        val overlayGranted = perms.firstOrNull { it.id == OmniPermissionId.OVERLAY }?.isGranted == true
        if (!micGranted) {
            setBanner("Grant Microphone permission first so OMNI can listen hands-free.")
            openSheet(ArcherSheetType.SETTING)
            return false
        }
        if (!overlayGranted) {
            setBanner("Grant Display Over Other Apps so the 4-button Floating Voice HUD can appear.")
            openSheet(ArcherSheetType.SETTING)
            return false
        }

        val intent = Intent(ctx, OmniVoiceService::class.java).setAction(OmniVoiceService.ACTION_SHOW_FLOAT_HUD)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !OmniRuntimeState.status.value.isServiceRunning) {
            ctx.startForegroundService(intent)
        } else {
            ctx.startService(intent)
        }
        return true
    }

    private fun startAiServiceInternal(showOverlay: Boolean): Boolean {
        saveConfiguration(showBanner = false)
        val ctx = getApplication<Application>()
        val perms = PermissionChecker.checkAll(ctx)
        _uiState.update { it.copy(permissions = perms) }

        val micGranted = perms.firstOrNull { it.id == OmniPermissionId.MICROPHONE }?.isGranted == true
        val overlayGranted = perms.firstOrNull { it.id == OmniPermissionId.OVERLAY }?.isGranted == true

        if (!micGranted) {
            setBanner("Grant Microphone permission first so ARCHER can listen hands-free.")
            openSheet(ArcherSheetType.SETTING)
            return false
        }
        if (showOverlay && !overlayGranted) {
            setBanner("Grant Display Over Other Apps so the floating hologram loop can run.")
            openSheet(ArcherSheetType.SETTING)
            return false
        }

        val intent = Intent(ctx, OmniVoiceService::class.java).apply {
            action = OmniVoiceService.ACTION_AUTO_WAKE_ON_LAUNCH
            putExtra(OmniVoiceService.EXTRA_SHOW_OVERLAY, showOverlay)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ctx.startForegroundService(intent)
        } else {
            ctx.startService(intent)
        }
        return true
    }

    fun wakeOmni() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, OmniVoiceService::class.java).setAction(OmniVoiceService.ACTION_WAKE)
        ctx.startService(intent)
    }

    fun sleepOmni() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, OmniVoiceService::class.java).setAction(OmniVoiceService.ACTION_SLEEP)
        ctx.startService(intent)
    }

    fun stopOmniService() {
        val ctx = getApplication<Application>()
        // Flip the UI to OFF instantly — never wait for the service handshake.
        OmniRuntimeState.updateServiceRunning(false)
        OmniRuntimeState.updateVisualState(AgentVisualState.SLEEP, "Offline")
        val intent = Intent(ctx, OmniVoiceService::class.java).setAction(OmniVoiceService.ACTION_STOP_SERVICE)
        runCatching { ctx.startService(intent) }
        // Belt-and-suspenders: directly stop the service so it dies this instant.
        runCatching { ctx.stopService(Intent(ctx, OmniVoiceService::class.java)) }
        setBanner("ARCHER Core shut down (0% drain).")
    }
}
