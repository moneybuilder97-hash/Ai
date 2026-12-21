package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.agent.AgentVisualState
import com.example.agent.ChatSender
import com.example.agent.GeminiAgentClient
import com.example.agent.GeminiLiveClient
import com.example.agent.OmniAgentOrchestrator
import com.example.agent.OmniRuntimeState
import com.example.agent.RoutineManager
import com.example.alarm.OmniAlarmReceiver
import com.example.audio.JarvisSoundEngine
import com.example.audio.SciFiAudioSynthesizer
import com.example.data.OmniAppMode
import com.example.data.OmniVoiceProfile
import com.example.data.SecureConfigStore
import com.example.data.local.AgentCheckpointEntity
import com.example.data.local.OmniRepository
import com.example.data.local.SessionMemoryManager
import com.example.overlay.OverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class OmniVoiceService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var configStore: SecureConfigStore
    private lateinit var repository: OmniRepository
    private lateinit var liveClient: GeminiLiveClient
    private lateinit var silentMicAudio: SilentMicAudioController
    private lateinit var orchestrator: OmniAgentOrchestrator
    private lateinit var overlayService: OverlayService

    private var speechRecognizer: SpeechRecognizer? = null
    private var previewTts: TextToSpeech? = null
    private var isPreviewTtsReady = false
    private var alarmNagJob: Job? = null
    private var serviceWakeLock: PowerManager.WakeLock? = null
    private val systemAlertReceiver = SystemAlertReceiver()
    @Volatile
    private var isAlertReceiverRegistered = false

    @Volatile
    private var isServiceAlive = false
    @Volatile
    private var isAwake = false
    @Volatile
    private var isListeningActive = false
    @Volatile
    private var isMicMuted = false
    @Volatile
    private var isAlarmLoopActive = false
    @Volatile
    private var activeAlarmId: Long = -1L
    @Volatile
    private var pendingCheckpointToConfirm: AgentCheckpointEntity? = null

    override fun onCreate() {
        super.onCreate()
        isServiceAlive = true
        configStore = SecureConfigStore(this)
        repository = OmniRepository(this)
        silentMicAudio = SilentMicAudioController(this)
        overlayService = OverlayService(this)
        JarvisSoundEngine.ensureInitialized(this)

        liveClient = GeminiLiveClient(
            context = this,
            configStore = configStore,
            repository = repository,
            scope = serviceScope,
            onSpeechStarted = {
                pauseRecognizerForPlayback()
                if (!isAlarmLoopActive) {
                    JarvisSoundEngine.playSpeakingHum(this@OmniVoiceService)
                }
            },
            onSpeechFinished = {
                if (isServiceAlive && isAwake) {
                    OmniRuntimeState.updateVisualState(
                        AgentVisualState.WAKE,
                        if (isMicMuted) "Mic Muted" else "Listening...",
                    )
                    if (!isMicMuted) {
                        scheduleRestartListening(delayMs = MIC_RESTART_DELAY_MS)
                    }
                }
            },
            onRoutineSleepRequested = {
                if (isServiceAlive) {
                    mainHandler.post { shutDownCompletely() }
                }
            },
        )

        orchestrator = OmniAgentOrchestrator(
            context = this,
            configStore = configStore,
            repository = repository,
            liveClient = liveClient,
            restClient = GeminiAgentClient(),
            scope = serviceScope,
            onTurnCompleted = {
                if (isServiceAlive && isAwake && !liveClient.isSpeaking()) {
                    OmniRuntimeState.updateVisualState(
                        AgentVisualState.WAKE,
                        if (isMicMuted) "Mic Muted" else "Listening...",
                    )
                    if (!isMicMuted) {
                        scheduleRestartListening(delayMs = MIC_RESTART_DELAY_MS)
                    }
                }
            },
            onSleepRequested = {
                enterSleepMode()
            },
        )

        serviceScope.launch(Dispatchers.IO) {
            RoutineManager.ensureBuiltInRoutinesSeeded(repository)
        }

        registerSystemAlertReceiver()
        createNotificationChannel()
        startAsForeground()
        OmniRuntimeState.updateServiceRunning(true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_AUTO_WAKE_ON_LAUNCH -> {
                val showOverlay = intent.getBooleanExtra(EXTRA_SHOW_OVERLAY, true)
                if (!isAlarmLoopActive) JarvisSoundEngine.setAlarmMuted(false)
                if (showOverlay) {
                    overlayService.show()
                    JarvisSoundEngine.playHologramMorph(this)
                }
                if (!isAwake && !isAlarmLoopActive) {
                    wakeUpWithContext(speakGreeting = true, isAutoLaunch = true, startMicImmediately = false)
                } else if (!liveClient.isSpeaking() && !orchestrator.isTaskRunning()) {
                    scheduleRestartListening(delayMs = MIC_RESTART_DELAY_MS)
                }
            }
            ACTION_WAKE -> {
                if (!isAlarmLoopActive) JarvisSoundEngine.setAlarmMuted(false)
                overlayService.show()
                JarvisSoundEngine.playHologramMorph(this)
                wakeUpWithContext(speakGreeting = true, isAutoLaunch = false, startMicImmediately = false)
            }
            ACTION_PROACTIVE_ALERT -> {
                val prompt = intent.getStringExtra(SystemAlertReceiver.EXTRA_ALERT_PROMPT).orEmpty()
                val label = intent.getStringExtra(SystemAlertReceiver.EXTRA_ALERT_STATUS_LABEL)
                    .orEmpty().ifBlank { "Guardian Alert" }
                if (prompt.isNotBlank()) {
                    JarvisSoundEngine.playAlertOrLockConfirm(this)
                    if (!isAwake) {
                        if (android.provider.Settings.canDrawOverlays(this)) {
                            overlayService.show()
                        }
                        wakeUp(speakGreeting = false, greetingInstruction = "", startMicImmediately = false)
                    }
                    orchestrator.triggerProactiveAlert(prompt, label)
                }
            }
            ACTION_RUN_ROUTINE -> {
                val routineId = intent.getLongExtra(EXTRA_ROUTINE_ID, -1L)
                if (routineId > 0L) {
                    JarvisSoundEngine.playHologramMorph(this)
                    if (!isAwake) {
                        overlayService.show()
                        wakeUp(speakGreeting = false, greetingInstruction = "")
                    }
                    orchestrator.runRoutineDirect(routineId)
                }
            }
            ACTION_RUN_TEXT_GOAL -> {
                val textGoal = intent.getStringExtra(EXTRA_TEXT_GOAL).orEmpty().trim()
                val includeContext = intent.getBooleanExtra(EXTRA_INCLUDE_CONTEXT, true)
                if (textGoal.isNotBlank()) {
                    if (!isAwake) {
                        wakeUp(speakGreeting = false, greetingInstruction = "", startMicImmediately = false)
                    }
                    OmniRuntimeState.updateLastHeard(textGoal)
                    orchestrator.startGoal(userSpeech = textGoal, includeDeviceContext = includeContext)
                }
            }
            ACTION_SPEAK_TEXT -> {
                val instruction = intent.getStringExtra(EXTRA_TEXT_GOAL).orEmpty().trim()
                if (instruction.isNotBlank()) {
                    if (!isAwake) {
                        wakeUp(speakGreeting = false, greetingInstruction = "", startMicImmediately = false)
                    }
                    orchestrator.startGoal(
                        userSpeech = "Speak this directly and naturally to Mubarak Sir right now (never say the words 'summary' or 'সামারি'):\n$instruction",
                        includeDeviceContext = false,
                    )
                }
            }
            ACTION_ALARM_TRIGGERED -> {
                JarvisSoundEngine.setAlarmMuted(true)
                overlayService.show()
                val alarmId = intent.getLongExtra(OmniAlarmReceiver.EXTRA_ALARM_ID, -1L)
                val reason = intent.getStringExtra(OmniAlarmReceiver.EXTRA_ALARM_REASON).orEmpty()
                    .ifBlank { "Scheduled Reminder" }
                startAutonomousAlarmWakeLoop(alarmId, reason)
            }
            ACTION_DISMISS_ALARM -> {
                stopAlarmLoopAndAcknowledge(userReply = "I am awake now")
            }
            ACTION_SHOW_FLOAT_HUD -> {
                if (!isAlarmLoopActive) JarvisSoundEngine.setAlarmMuted(false)
                overlayService.show()
                JarvisSoundEngine.playHologramMorph(this)
                if (!isAwake && !isAlarmLoopActive) {
                    wakeUpWithContext(speakGreeting = false, isAutoLaunch = false, startMicImmediately = !isMicMuted)
                } else if (!isMicMuted && !liveClient.isSpeaking() && !orchestrator.isTaskRunning()) {
                    scheduleRestartListening(delayMs = MIC_RESTART_DELAY_MS)
                }
            }
            ACTION_TOGGLE_AI_LOOP -> {
                if (isAwake) {
                    pauseAiLoopKeepingHud()
                } else {
                    if (!isAlarmLoopActive) JarvisSoundEngine.setAlarmMuted(false)
                    JarvisSoundEngine.playHologramMorph(this)
                    wakeUpWithContext(speakGreeting = false, isAutoLaunch = false, startMicImmediately = !isMicMuted)
                }
            }
            ACTION_TOGGLE_MUTE -> {
                isMicMuted = !isMicMuted
                OmniRuntimeState.updateMicMuted(isMicMuted)
                if (isMicMuted) {
                    pauseRecognizerForPlayback()
                } else if (isAwake && !liveClient.isSpeaking() && !orchestrator.isTaskRunning()) {
                    scheduleRestartListening(delayMs = MIC_RESTART_DELAY_MS)
                }
            }
            ACTION_PREVIEW_VOICE -> {
                val profileId = intent.getStringExtra(EXTRA_VOICE_PROFILE_ID)
                val profile = OmniVoiceProfile.fromId(profileId)
                playVoicePreview(profile)
            }
            ACTION_ANNOUNCE_AGENT_CHECKPOINT -> {
                if (!isAwake && !isAlarmLoopActive) {
                    wakeUp(speakGreeting = false, greetingInstruction = "", startMicImmediately = true)
                }
                announceUnfinishedCheckpointIfPresent()
            }
            ACTION_SLEEP, ACTION_STOP_SERVICE -> {
                shutDownCompletely()
            }
            else -> {
                // Zero-drain guarantee: never leave background mic or service running unexpectedly
                if (!isAwake && !isAlarmLoopActive) {
                    shutDownCompletely()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (::repository.isInitialized) {
            if (::orchestrator.isInitialized && orchestrator.isTaskRunning()) {
                orchestrator.cancelActiveTask(userOverrideReason = "অ্যাপ থেকে বের হয়ে যাওয়ার")
            }
            SessionMemoryManager.finalizeCurrentSessionAsync(repository)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isServiceAlive = false
        isAwake = false
        isAlarmLoopActive = false
        JarvisSoundEngine.setAlarmMuted(false)
        if (::repository.isInitialized) {
            SessionMemoryManager.finalizeCurrentSessionAsync(repository)
        }
        unregisterSystemAlertReceiver()
        alarmNagJob?.cancel()
        releaseAlarmWakeLock()
        mainHandler.removeCallbacksAndMessages(null)
        orchestrator.cancelActiveTask()
        SciFiAudioSynthesizer.releaseImmediate()
        liveClient.close()
        destroyRecognizer()
        runCatching {
            previewTts?.stop()
            previewTts?.shutdown()
        }
        previewTts = null
        isPreviewTtsReady = false
        silentMicAudio.restoreStreams()
        overlayService.hide()
        OmniRuntimeState.updateAlarmLoopState(false)
        OmniRuntimeState.updateAudioLevel(0f)
        OmniRuntimeState.updateVisualState(AgentVisualState.SLEEP, "Stopped (0% Drain)")
        OmniRuntimeState.updateServiceRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startAutonomousAlarmWakeLoop(alarmId: Long, reason: String) {
        JarvisSoundEngine.setAlarmMuted(true)
        alarmNagJob?.cancel()
        activeAlarmId = alarmId
        isAwake = true
        isAlarmLoopActive = true
        OmniRuntimeState.updateAlarmLoopState(true, reason)
        OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, "Reminder: $reason")
        refreshNotification()
        acquireAlarmWakeLock()
        orchestrator.prewarm()

        alarmNagJob = serviceScope.launch {
            val alarmEntity = withContext(Dispatchers.IO) {
                if (alarmId > 0L) repository.getAlarmById(alarmId) else null
            }
            val cfg = configStore.current()
            val actualReason = alarmEntity?.reason?.ifBlank { reason } ?: reason
            val useNameStyle = alarmEntity?.useNameStyle ?: true
            val chosenStyleTemplate = if (useNameStyle) cfg.alarmStyleWithName else cfg.alarmStyleWithoutName
            val allowName = shouldUseNameForAlarm(useNameStyle, chosenStyleTemplate)
            val scheduleNote = alarmEntity?.scheduleSummary()?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            val timeLabel = alarmEntity?.formattedTime12h()
                ?: java.text.SimpleDateFormat("hh:mm a", Locale.US).format(java.util.Date())
            val exactAnnouncement = buildAlarmAnnouncement(
                timeLabel = timeLabel,
                reason = actualReason,
                useNameStyle = useNameStyle,
                styleTemplate = chosenStyleTemplate,
            )

            OmniRuntimeState.updateAlarmLoopState(true, actualReason)
            OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, "$timeLabel • $actualReason")
            OmniRuntimeState.appendSystemLog(
                "ALARM",
                "[$timeLabel • ${if (allowName) "WITH NAME" else "NO NAME"}] $exactAnnouncement",
            )

            var attempt = 1
            while (isActive && isServiceAlive && isAlarmLoopActive) {
                JarvisSoundEngine.playAlarmChime(this@OmniVoiceService)
                delay(280L)
                if (!isActive || !isAlarmLoopActive) break

                val hasApiKey = configStore.current().apiKey.isNotBlank()
                if (hasApiKey) {
                    val previousReply = OmniRuntimeState.status.value.lastSpokenReply
                    val recentPhrases = getRecentAlarmPhrases(this@OmniVoiceService)
                    val prompt = buildDynamicAlarmPrompt(
                        timeLabel = timeLabel,
                        reason = actualReason,
                        scheduleNote = scheduleNote,
                        useNameStyle = useNameStyle,
                        styleTemplate = chosenStyleTemplate,
                        attempt = attempt,
                        recentPhrases = recentPhrases,
                    )
                    orchestrator.speakPromptSync(prompt)
                    val spokenReply = OmniRuntimeState.status.value.lastSpokenReply.trim()
                    if (spokenReply.isNotBlank() && spokenReply != previousReply) {
                        recordRecentAlarmPhrase(this@OmniVoiceService, spokenReply)
                    }
                } else {
                    OmniRuntimeState.updateVisualState(AgentVisualState.SPEAKING, exactAnnouncement)
                    OmniRuntimeState.updateLastReply(exactAnnouncement)
                    recordRecentAlarmPhrase(this@OmniVoiceService, exactAnnouncement)
                    speakAnnouncementViaTts(exactAnnouncement)
                }
                if (!isActive || !isAlarmLoopActive) break
                OmniRuntimeState.updateVisualState(
                    AgentVisualState.LISTENING,
                    if (allowName) "Waiting for Mubarak Sir..." else "Waiting for response...",
                )
                scheduleRestartListening(delayMs = MIC_RESTART_DELAY_MS)
                delay(5500L)
                attempt++
            }
        }
    }

    private fun stopAlarmLoopAndAcknowledge(userReply: String?) {
        if (!isAlarmLoopActive) return
        isAlarmLoopActive = false
        alarmNagJob?.cancel()
        alarmNagJob = null
        releaseAlarmWakeLock()
        OmniRuntimeState.updateAlarmLoopState(false)
        JarvisSoundEngine.setAlarmMuted(false)

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(OmniAlarmReceiver.ALARM_NOTIF_ID)
        activeAlarmId = -1L

        if (!userReply.isNullOrBlank()) {
            orchestrator.startGoal(
                userSpeech = "Mubarak Sir responded to your scheduled reminder with: \"$userReply\". Acknowledge warmly to Mubarak Sir in 1 short human sentence and ask what Mubarak Sir wants to do next.",
                includeDeviceContext = false,
            )
        }
    }

    private fun acquireAlarmWakeLock() {
        runCatching {
            if (serviceWakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            serviceWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Omni:AlarmLoopLock").apply {
                acquire(180_000L)
            }
        }
    }

    private fun releaseAlarmWakeLock() {
        runCatching {
            if (serviceWakeLock?.isHeld == true) {
                serviceWakeLock?.release()
            }
        }
        serviceWakeLock = null
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val wakeIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OmniVoiceService::class.java).setAction(ACTION_WAKE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val sleepIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, OmniVoiceService::class.java).setAction(ACTION_SLEEP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, OmniVoiceService::class.java).setAction(ACTION_STOP_SERVICE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val contentText = if (isAwake) {
            getString(R.string.notification_text_active)
        } else {
            getString(R.string.notification_text_sleep)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(contentText)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .addAction(
                0,
                if (isAwake) getString(R.string.action_sleep) else getString(R.string.action_wake),
                if (isAwake) sleepIntent else wakeIntent,
            )
            .addAction(0, getString(R.string.action_shutdown), stopIntent)
            .build()
    }

    private fun refreshNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notification_channel_description)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun initAndStartSpeechRecognizer() {
        if (!isServiceAlive) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            OmniRuntimeState.updateVisualState(AgentVisualState.SLEEP, "Microphone permission required")
            return
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            OmniRuntimeState.updateVisualState(AgentVisualState.SLEEP, "Speech recognition unavailable")
            return
        }

        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(omniRecognitionListener)
            }
        }
        startListeningCycle()
    }

    private fun startListeningCycle() {
        if (!isServiceAlive || !isAwake || isMicMuted || liveClient.isSpeaking()) return
        if (isListeningActive) return

        val recognizer = speechRecognizer ?: return
        val localeTag = configStore.current().voiceLocale.ifBlank { "bn-BD" }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 650L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L)
        }

        // Mute system & notification streams BEFORE mic start/restart so ZERO beep/chime sounds
        silentMicAudio.muteForMicLoop()

        runCatching {
            isListeningActive = true
            recognizer.startListening(intent)
        }.onFailure {
            isListeningActive = false
            scheduleRestartListening(delayMs = 150L)
        }
    }

    private fun pauseRecognizerForPlayback() {
        mainHandler.post {
            isListeningActive = false
            silentMicAudio.muteForMicLoop()
            runCatching { speechRecognizer?.cancel() }
        }
    }

    private fun destroyRecognizer() {
        mainHandler.post {
            isListeningActive = false
            silentMicAudio.muteForMicLoop()
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            silentMicAudio.restoreStreams()
        }
    }

    private fun scheduleRestartListening(delayMs: Long) {
        if (!isServiceAlive || !isAwake || isMicMuted) return
        mainHandler.removeCallbacks(restartListeningRunnable)
        mainHandler.postDelayed(restartListeningRunnable, delayMs)
    }

    private val restartListeningRunnable = Runnable {
        if (isServiceAlive && isAwake && !isMicMuted && !liveClient.isSpeaking()) {
            if (speechRecognizer == null) {
                initAndStartSpeechRecognizer()
            } else {
                startListeningCycle()
            }
        }
    }

    private val omniRecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (isAwake && !orchestrator.isTaskRunning() && !liveClient.isSpeaking()) {
                OmniRuntimeState.updateVisualState(AgentVisualState.LISTENING, "Listening...")
            }
        }

        override fun onBeginningOfSpeech() {
            if (isAwake && !liveClient.isSpeaking()) {
                OmniRuntimeState.updateVisualState(AgentVisualState.LISTENING, "Listening...")
            }
        }

        override fun onRmsChanged(rmsdB: Float) {
            if (isAwake && !liveClient.isSpeaking()) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                OmniRuntimeState.updateAudioLevel(normalized)
            }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            isListeningActive = false
            if (isAwake && !orchestrator.isTaskRunning() && !liveClient.isSpeaking()) {
                OmniRuntimeState.updateAudioLevel(0f)
                OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, "Processing...")
            }
        }

        override fun onError(error: Int) {
            isListeningActive = false
            if (isAwake && !orchestrator.isTaskRunning() && !liveClient.isSpeaking()) {
                OmniRuntimeState.updateAudioLevel(0f)
                OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, "Listening...")
            }
            if (isAwake && isServiceAlive) {
                val retryDelay = when (error) {
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 180L
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 2000L
                    else -> MIC_RESTART_DELAY_MS
                }
                scheduleRestartListening(retryDelay)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partials = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = partials?.firstOrNull()?.trim().orEmpty()
            if (text.isEmpty()) return

            val isAgentBusy = configStore.current().appMode == OmniAppMode.AGENT &&
                (orchestrator.isTaskRunning() || liveClient.isSpeaking() || OmniRuntimeState.status.value.isAgentTaskExecuting)
            if (isAgentBusy && OmniRuntimeState.isAgentStopOverrideCommand(text)) {
                handleAgentStopOverride("আপনি থামতে বলেছিলেন")
                return
            }
            if (isStopCommand(text)) {
                handleImmediateStop()
                return
            }
            if (isEndCallCommand(text)) {
                handleImmediateEndCall()
                return
            }
            // Show Sir's words live while he is still speaking.
            OmniRuntimeState.updateStreamingText(ChatSender.YOU, text)
        }

        override fun onResults(results: Bundle?) {
            isListeningActive = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val transcript = matches.firstOrNull()?.trim().orEmpty()
            if (transcript.isNotEmpty() && isAwake) {
                OmniRuntimeState.completeStreamingText(ChatSender.YOU, transcript)
                handleRecognizedSpeech(transcript)
            }
            if (isAwake && isServiceAlive) {
                scheduleRestartListening(delayMs = MIC_RESTART_DELAY_MS)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun handleRecognizedSpeech(rawTranscript: String) {
        val isAgentBusy = configStore.current().appMode == OmniAppMode.AGENT &&
            (orchestrator.isTaskRunning() || liveClient.isSpeaking() || OmniRuntimeState.status.value.isAgentTaskExecuting)
        if (isAgentBusy && OmniRuntimeState.isAgentStopOverrideCommand(rawTranscript)) {
            handleAgentStopOverride("আপনি থামতে বলেছিলেন")
            return
        }

        if (isStopCommand(rawTranscript)) {
            handleImmediateStop()
            return
        }

        if (isEndCallCommand(rawTranscript)) {
            handleImmediateEndCall()
            return
        }

        if (isAlarmLoopActive) {
            stopAlarmLoopAndAcknowledge(userReply = rawTranscript)
            return
        }

        if (!isAwake) return

        val pendingCp = pendingCheckpointToConfirm
        if (pendingCp != null && configStore.current().appMode == OmniAppMode.AGENT) {
            pendingCheckpointToConfirm = null
            if (OmniRuntimeState.isAgentResumeConfirmCommand(rawTranscript)) {
                orchestrator.startGoal(
                    userSpeech = "RESUME AGENT CHECKPOINT: Mubarak Sir just permitted you to resume '${pendingCp.taskDescription}' from step ${pendingCp.currentStepIndex + 1} of ${pendingCp.totalSteps}. Last progress note: ${pendingCp.planStepsJson}. Continue smoothly step by step.",
                    includeDeviceContext = true,
                )
                return
            } else if (OmniRuntimeState.isAgentResumeDeclineCommand(rawTranscript)) {
                serviceScope.launch(Dispatchers.IO) { repository.abandonActiveCheckpoints() }
                orchestrator.startGoal(
                    userSpeech = "Mubarak Sir declined resuming the old checkpoint and wants a new task. Confirm warmly in 1 crisp Bangla/Banglish sentence and ask what new task Mubarak Sir wants.",
                    includeDeviceContext = false,
                )
                return
            }
        }

        val cameraLensTarget = OmniRuntimeState.detectCameraSwitchIntent(rawTranscript)
        if (cameraLensTarget != null) {
            OmniRuntimeState.requestOpenLiveCamera(cameraLensTarget)
            val lensName = if (cameraLensTarget) "Front (Selfie)" else "Back (Rear)"
            orchestrator.startGoal(
                userSpeech = "Mubarak Sir asked: \"$rawTranscript\". You ALREADY switched Live Camera to the $lensName camera just now. Confirm briefly and warmly in Mubarak Sir's language.",
                includeDeviceContext = false,
            )
            return
        }

        orchestrator.startGoal(rawTranscript)
    }

    private fun handleAgentStopOverride(reason: String) {
        orchestrator.cancelActiveTask(userOverrideReason = reason)
        JarvisSoundEngine.playAlertOrLockConfirm(this)
        val confirmText = "ঠিক আছে Mubarak Sir, কাজটা এখানেই থামিয়ে সেভ করে রাখলাম।"
        OmniRuntimeState.updateLastReply(confirmText)
        OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, "Task Paused • Checkpoint Saved")
        orchestrator.startGoal(
            userSpeech = "Speak this short confirmation calmly to Mubarak Sir: \"$confirmText\"",
            includeDeviceContext = false,
        )
    }

    private fun announceUnfinishedCheckpointIfPresent() {
        if (configStore.current().appMode != OmniAppMode.AGENT) return
        serviceScope.launch(Dispatchers.IO) {
            val cp = repository.getLatestUnfinishedCheckpoint() ?: return@launch
            pendingCheckpointToConfirm = cp
            val exactPrompt = repository.buildCheckpointResumePrompt(cp)
            OmniRuntimeState.updateLastReply(exactPrompt)
            orchestrator.startGoal(
                userSpeech = "Speak this exact checkpoint question naturally and warmly to Mubarak Sir right now and wait for their answer: \"$exactPrompt\"",
                includeDeviceContext = false,
            )
        }
    }

    private fun wakeUpWithContext(
        speakGreeting: Boolean,
        isAutoLaunch: Boolean,
        startMicImmediately: Boolean = true,
    ) {
        isAwake = true
        refreshNotification()
        OmniRuntimeState.updateVisualState(
            if (speakGreeting) AgentVisualState.THINKING else AgentVisualState.WAKE,
            when {
                speakGreeting -> "Waking up..."
                isMicMuted -> "Mic Muted"
                else -> "Listening..."
            },
        )
        if (!isMicMuted && (startMicImmediately || !speakGreeting)) {
            mainHandler.post { initAndStartSpeechRecognizer() }
        }
        serviceScope.launch(Dispatchers.IO) {
            val lastSession = SessionMemoryManager.onSessionStarting(repository)
            orchestrator.prewarm()
            val unfinishedCp = if (configStore.current().appMode == OmniAppMode.AGENT) {
                repository.getLatestUnfinishedCheckpoint()
            } else {
                null
            }
            if (speakGreeting && isServiceAlive && isAwake) {
                if (unfinishedCp != null) {
                    pendingCheckpointToConfirm = unfinishedCp
                    val cpPrompt = repository.buildCheckpointResumePrompt(unfinishedCp)
                    orchestrator.startGoal(
                        userSpeech = "Speak this checkpoint question naturally to Mubarak Sir right now and wait for confirmation: \"$cpPrompt\"",
                        includeDeviceContext = false,
                        isStartupGreeting = true,
                    )
                } else {
                    val greetingInstruction = SessionMemoryManager.buildStartupGreetingInstruction(
                        context = this@OmniVoiceService,
                        isAutoLaunch = isAutoLaunch,
                        lastSession = lastSession,
                    )
                    orchestrator.startGoal(
                        userSpeech = greetingInstruction,
                        includeDeviceContext = false,
                        isStartupGreeting = true,
                    )
                }
            }
        }
    }

    private fun wakeUp(
        speakGreeting: Boolean,
        greetingInstruction: String,
        startMicImmediately: Boolean = true,
    ) {
        isAwake = true
        refreshNotification()
        serviceScope.launch(Dispatchers.IO) {
            SessionMemoryManager.onSessionStarting(repository)
        }
        orchestrator.prewarm()
        OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, if (speakGreeting) "Waking up..." else "Listening...")
        if (startMicImmediately) {
            mainHandler.post { initAndStartSpeechRecognizer() }
        }
        if (speakGreeting && greetingInstruction.isNotBlank()) {
            orchestrator.startGoal(
                userSpeech = greetingInstruction,
                includeDeviceContext = false,
                isStartupGreeting = true,
            )
        }
    }

    private fun handleImmediateStop() {
        shutDownCompletely()
    }

    private fun handleImmediateEndCall() {
        CallController.endActiveCall(this)
        shutDownCompletely()
    }

    private fun enterSleepMode() {
        shutDownCompletely()
    }

    private fun pauseAiLoopKeepingHud() {
        isAwake = false
        orchestrator.cancelActiveTask()
        liveClient.close()
        pauseRecognizerForPlayback()
        mainHandler.removeCallbacks(restartListeningRunnable)
        OmniRuntimeState.updateAudioLevel(0f)
        OmniRuntimeState.updateVisualState(AgentVisualState.SLEEP, "Standby")
        refreshNotification()
        JarvisSoundEngine.playSleepPowerDown(this)
    }

    private fun playVoicePreview(profile: OmniVoiceProfile) {
        JarvisSoundEngine.playWakeOrMorph(this, respectCooldown = false)
        speakWithTts(profile.previewSample, profile, "omni_preview_${profile.id}")
    }

    private suspend fun speakAnnouncementViaTts(text: String) {
        val profile = configStore.current().voiceProfile
        speakWithTts(text, profile, "omni_alarm_${System.currentTimeMillis()}")
        delay(3200L)
    }

    private fun speakWithTts(text: String, profile: OmniVoiceProfile, utteranceId: String) {
        val localeTag = configStore.current().voiceLocale.ifBlank { "bn-BD" }
        val speakNow = { engine: TextToSpeech ->
            runCatching {
                engine.language = Locale.forLanguageTag(localeTag)
                engine.setPitch(profile.ttsPitch)
                engine.setSpeechRate(profile.ttsRate)
                engine.speak(
                    text,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    utteranceId,
                )
            }
            Unit
        }
        val existing = previewTts
        if (existing != null && isPreviewTtsReady) {
            speakNow(existing)
            return
        }
        mainHandler.post {
            previewTts = TextToSpeech(this) { status ->
                isPreviewTtsReady = status == TextToSpeech.SUCCESS
                if (isPreviewTtsReady) {
                    previewTts?.let(speakNow)
                }
            }
        }
    }

    private fun shutDownCompletely() {
        // Kill the recognizer synchronously FIRST so the mic stops this instant.
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        isListeningActive = false
        val wasAwake = isAwake
        val wasAlarmLoop = isAlarmLoopActive || JarvisSoundEngine.isAlarmSuppressed()
        if (wasAwake && !wasAlarmLoop) {
            JarvisSoundEngine.playSleepPowerDown(this)
        }
        isAwake = false
        isAlarmLoopActive = false
        isServiceAlive = false
        activeAlarmId = -1L
        JarvisSoundEngine.setAlarmMuted(false)
        SessionMemoryManager.finalizeCurrentSessionAsync(repository)
        alarmNagJob?.cancel()
        alarmNagJob = null
        releaseAlarmWakeLock()
        mainHandler.removeCallbacksAndMessages(null)
        orchestrator.cancelActiveTask()
        liveClient.close()
        destroyRecognizer()
        silentMicAudio.restoreStreams()
        overlayService.hide()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(OmniAlarmReceiver.ALARM_NOTIF_ID)

        OmniRuntimeState.updateAlarmLoopState(false)
        OmniRuntimeState.updateAudioLevel(0f)
        OmniRuntimeState.updateVisualState(AgentVisualState.SLEEP, "Stopped (0% Drain)")
        OmniRuntimeState.updateServiceRunning(false)
        stopSelf()
    }

    private fun isStopCommand(text: String): Boolean {
        val lower = text.lowercase().trim()
        return STOP_PHRASES.any { phrase -> lower == phrase || lower.contains(phrase) }
    }

    private fun isEndCallCommand(text: String): Boolean {
        val lower = text.lowercase().trim()
        return END_CALL_PHRASES.any { phrase -> lower == phrase || lower.contains(phrase) }
    }

    private fun registerSystemAlertReceiver() {
        if (isAlertReceiverRegistered) return
        runCatching {
            val filter = SystemAlertReceiver.createIntentFilter()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(systemAlertReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(systemAlertReceiver, filter)
            }
            isAlertReceiverRegistered = true
        }
    }

    private fun unregisterSystemAlertReceiver() {
        if (!isAlertReceiverRegistered) return
        runCatching { unregisterReceiver(systemAlertReceiver) }
        isAlertReceiverRegistered = false
    }

    companion object {
        const val ACTION_AUTO_WAKE_ON_LAUNCH = "com.example.omni.ACTION_AUTO_WAKE_ON_LAUNCH"
        const val ACTION_WAKE = "com.example.omni.ACTION_WAKE"
        const val ACTION_SLEEP = "com.example.omni.ACTION_SLEEP"
        const val ACTION_STOP_SERVICE = "com.example.omni.ACTION_STOP_SERVICE"
        const val ACTION_SHOW_FLOAT_HUD = "com.example.omni.ACTION_SHOW_FLOAT_HUD"
        const val ACTION_TOGGLE_AI_LOOP = "com.example.omni.ACTION_TOGGLE_AI_LOOP"
        const val ACTION_TOGGLE_MUTE = "com.example.omni.ACTION_TOGGLE_MUTE"
        const val ACTION_PREVIEW_VOICE = "com.example.omni.ACTION_PREVIEW_VOICE"
        const val ACTION_ALARM_TRIGGERED = "com.example.omni.ACTION_ALARM_TRIGGERED"
        const val ACTION_DISMISS_ALARM = "com.example.omni.ACTION_DISMISS_ALARM"
        const val ACTION_PROACTIVE_ALERT = "com.example.omni.ACTION_PROACTIVE_ALERT"
        const val ACTION_RUN_ROUTINE = "com.example.omni.ACTION_RUN_ROUTINE"
        const val ACTION_RUN_TEXT_GOAL = "com.example.omni.ACTION_RUN_TEXT_GOAL"
        const val ACTION_SPEAK_TEXT = "com.example.omni.ACTION_SPEAK_TEXT"
        const val ACTION_ANNOUNCE_AGENT_CHECKPOINT = "com.example.omni.ACTION_ANNOUNCE_AGENT_CHECKPOINT"
        const val EXTRA_ROUTINE_ID = "extra_routine_id"
        const val EXTRA_SHOW_OVERLAY = "extra_show_overlay"
        const val EXTRA_TEXT_GOAL = "extra_text_goal"
        const val EXTRA_INCLUDE_CONTEXT = "extra_include_context"
        const val EXTRA_STATUS_LABEL = "extra_status_label"
        const val EXTRA_VOICE_PROFILE_ID = "extra_voice_profile_id"

        private const val ALARM_HISTORY_PREFS = "omni_alarm_phrase_history"
        private const val KEY_RECENT_ALARM_PHRASES = "recent_alarm_phrases_json"
        private const val MAX_RECENT_ALARM_PHRASES = 5

        private val USER_NAME_REGEX = Regex(
            pattern = """\b(mubarak\s+sir|mubarak)\b|মোবারক\s*স্যার|মুবারক\s*স্যার|মোবারক|মুবারক""",
            option = RegexOption.IGNORE_CASE,
        )

        fun styleContainsUserName(template: String): Boolean {
            return USER_NAME_REGEX.containsMatchIn(template)
        }

        fun shouldUseNameForAlarm(useNameStyle: Boolean, styleTemplate: String): Boolean {
            return useNameStyle && styleContainsUserName(styleTemplate)
        }

        private fun stripUserNameTokens(text: String): String {
            return text
                .replace(USER_NAME_REGEX, "")
                .replace(Regex("""^\s*[,—\-:]+\s*"""), "")
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
        }

        fun getRecentAlarmPhrases(context: Context): List<String> {
            val prefs = context.applicationContext.getSharedPreferences(ALARM_HISTORY_PREFS, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_RECENT_ALARM_PHRASES, "[]").orEmpty()
            return runCatching {
                val arr = org.json.JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val line = arr.optString(i).trim()
                        if (line.isNotEmpty()) add(line)
                    }
                }
            }.getOrDefault(emptyList())
        }

        fun recordRecentAlarmPhrase(context: Context, phrase: String) {
            val clean = phrase.trim().take(240)
            if (clean.isEmpty()) return
            val current = getRecentAlarmPhrases(context).filterNot { it.equals(clean, ignoreCase = true) }
            val updated = (listOf(clean) + current).take(MAX_RECENT_ALARM_PHRASES)
            val arr = org.json.JSONArray().apply { updated.forEach { put(it) } }
            context.applicationContext
                .getSharedPreferences(ALARM_HISTORY_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_RECENT_ALARM_PHRASES, arr.toString())
                .apply()
        }

        fun buildAlarmAnnouncement(
            timeLabel: String,
            reason: String,
            useNameStyle: Boolean = true,
            styleTemplate: String? = null,
        ): String {
            val cleanTime = timeLabel.trim().ifBlank { "নির্ধারিত সময়" }
            val cleanReason = reason.trim().ifBlank { "নির্ধারিত কাজ" }
            val effectiveTemplate = styleTemplate?.trim().orEmpty().ifBlank {
                if (useNameStyle) {
                    com.example.data.OmniConfig.DEFAULT_ALARM_STYLE_WITH_NAME
                } else {
                    com.example.data.OmniConfig.DEFAULT_ALARM_STYLE_WITHOUT_NAME
                }
            }
            val allowName = shouldUseNameForAlarm(useNameStyle, effectiveTemplate)
            return if (allowName) {
                "Mubarak Sir, এখন $cleanTime বাজে। আপনি মনে করিয়ে দিতে বলেছিলেন: $cleanReason!"
            } else {
                val cleanBase = stripUserNameTokens(effectiveTemplate).ifBlank { "এখন নির্ধারিত সময় হয়ে গেছে।" }
                val cleanReasonSafe = stripUserNameTokens(cleanReason).ifBlank { "নির্ধারিত কাজ" }
                "$cleanBase এখন $cleanTime বাজে — মনে করিয়ে দিচ্ছি: $cleanReasonSafe!"
            }
        }

        fun buildDynamicAlarmPrompt(
            timeLabel: String,
            reason: String,
            scheduleNote: String,
            useNameStyle: Boolean,
            styleTemplate: String,
            attempt: Int,
            recentPhrases: List<String>,
        ): String {
            val cleanTime = timeLabel.trim().ifBlank { "নির্ধারিত সময়" }
            val cleanReason = reason.trim().ifBlank { "নির্ধারিত কাজ" }
            val effectiveTemplate = styleTemplate.trim().ifBlank {
                if (useNameStyle) {
                    com.example.data.OmniConfig.DEFAULT_ALARM_STYLE_WITH_NAME
                } else {
                    com.example.data.OmniConfig.DEFAULT_ALARM_STYLE_WITHOUT_NAME
                }
            }
            val allowName = shouldUseNameForAlarm(useNameStyle, effectiveTemplate)
            val safeTemplateForPrompt = if (allowName) effectiveTemplate else stripUserNameTokens(effectiveTemplate)
            val avoidBlock = if (recentPhrases.isNotEmpty()) {
                val lines = recentPhrases.joinToString("\n") { "- \"$it\"" }
                "\nPREVIOUSLY SPOKEN ALARM LINES (DO NOT REPEAT OR CLOSELY COPY ANY OF THESE):\n$lines"
            } else {
                ""
            }
            val nameRuleBlock = if (allowName) {
                "ADDRESSING RULE: With Name Style is ACTIVE and the style template contains the user's name. Address him respectfully as \"Mubarak Sir\" (in natural Bangla/Banglish/English matching the template)."
            } else {
                "STRICT NO-NAME RULE: You are STRICTLY FORBIDDEN from saying \"Mubarak\", \"Mubarak Sir\", \"Sir\", or ANY name in this entire alarm announcement! Even though your global instructions normally mention his name, for THIS alarm you MUST completely omit his name."
            }
            val attemptHint = when (attempt) {
                1 -> "First trigger at $cleanTime."
                2 -> "Follow-up Attempt 2 — he hasn't responded yet. Gently nudge him again with a totally different opening."
                else -> "Follow-up Attempt $attempt — keep it warm, caring, concise, and distinctly worded."
            }

            return """
                SELF-WAKING SMART ALARM$scheduleNote — $attemptHint
                TIME: $cleanTime
                ALARM REASON: "$cleanReason"
                STYLE TEMPLATE (match its mood/tone, DO NOT recite verbatim every time): "$safeTemplateForPrompt"
                $nameRuleBlock
                UNIQUENESS REQUIREMENT: Craft ONE fresh, natural, human, non-repetitive spoken reminder right now in 1–2 warm sentences incorporating the alarm reason and time. Never sound robotic.$avoidBlock
            """.trimIndent()
        }

        private const val CHANNEL_ID = "omni_voice_core_channel"
        private const val NOTIFICATION_ID = 7001
        private const val MIC_RESTART_DELAY_MS = 50L

        private val STOP_PHRASES = listOf(
            "stop",
            "bondho how",
            "bondho hou",
            "bondho ho",
            "bondho",
            "thamo",
            "বন্ধ হও",
            "থামো",
            "থাম",
        )

        private val END_CALL_PHRASES = listOf(
            "call kato",
            "call kata",
            "end call",
            "কল কাটো",
            "ফোন কাটো",
        )
    }
}
