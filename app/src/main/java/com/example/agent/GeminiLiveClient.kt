package com.example.agent

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Base64
import com.example.alarm.OmniAlarmScheduler
import com.example.audio.JarvisSoundEngine
import com.example.audio.SciFiAudioSynthesizer
import com.example.audio.SciFiTaskTrack
import com.example.data.OmniAppMode
import com.example.data.OmniConfig
import com.example.data.SecureConfigStore
import com.example.data.local.AlarmRecurrence
import com.example.data.local.GeofenceLocationEntity
import com.example.data.local.OmniRepository
import com.example.data.local.SessionMemoryManager
import com.example.location.GeofenceLocationManager
import com.example.service.CallController
import com.example.service.OmniAccessibilityService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

class GeminiLiveClient(
    private val context: Context,
    private val configStore: SecureConfigStore,
    private val repository: OmniRepository,
    private val scope: CoroutineScope,
    private val onSpeechStarted: () -> Unit,
    private val onSpeechFinished: () -> Unit,
    private val onRoutineSleepRequested: () -> Unit = {},
) {

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val connectMutex = Mutex()
    private val turnMutex = Mutex()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var isSetupComplete = false
    @Volatile
    private var activeConfigSignature = ""
    @Volatile
    private var setupDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    private var turnDeferred: CompletableDeferred<Boolean>? = null
    @Volatile
    private var isTurnInterrupted = false
    @Volatile
    private var pendingSleepAfterTurn = false

    private val transcriptLock = Any()
    private val activeAssistantTranscript = StringBuilder()
    private val activeTurnToolLogs = java.util.Collections.synchronizedList(mutableListOf<String>())

    private var audioChannel: Channel<ByteArray>? = null
    private var audioPlaybackJob: Job? = null
    @Volatile
    private var activeTrack: AudioTrack? = null
    @Volatile
    private var isAudioPlaying = false

    fun isSpeaking(): Boolean = isAudioPlaying

    fun prewarm() {
        scope.launch(Dispatchers.IO) {
            ensureConnected()
        }
    }

    fun interruptPlaybackAndTurn() {
        isTurnInterrupted = true
        stopAudioTrackImmediate()
        SciFiAudioSynthesizer.stopWithFadeOut()
        turnDeferred?.complete(false)
        turnDeferred = null
    }

    fun close() {
        interruptPlaybackAndTurn()
        runCatching { webSocket?.close(1000, "Shutdown") }
        webSocket = null
        isSetupComplete = false
        activeConfigSignature = ""
    }

    suspend fun runTurn(
        userSpeech: String,
        includeDeviceContext: Boolean = true,
        isStartupGreeting: Boolean = false,
    ): Boolean = turnMutex.withLock {
        isTurnInterrupted = false
        pendingSleepAfterTurn = false
        synchronized(transcriptLock) { activeAssistantTranscript.clear() }
        activeTurnToolLogs.clear()

        val config = configStore.current()
        if (config.apiKey.isBlank()) return false

        val connected = ensureConnected()
        if (!connected) return false

        val nowFormatted = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss (EEEE)", Locale.US).format(Date())
        val memorySummary = repository.formatMemoriesForPrompt()
        val routineSummary = RoutineManager.formatRoutinesForPrompt(repository)
        val locationSummary = formatLocationsForPrompt()
        val lastSessionContext = SessionMemoryManager.formatLastSessionForPrompt(repository)
        val tasksSummary = formatTodayTasksForPrompt()

        val turnPayloadText = if (includeDeviceContext) {
            val accessibility = OmniAccessibilityService.instance
            val screenText = accessibility?.scanCurrentScreen()?.toCompactPromptSummary()
                ?: "UI:(unavailable)"
            val appsCompact = InstalledAppsProvider.getInstalledApps(context)
                .take(80)
                .joinToString(", ") { "${it.label}=${it.packageName}" }
            buildString {
                append("NOW: ").append(nowFormatted).append('\n')
                append(memorySummary).append('\n')
                if (lastSessionContext.isNotBlank()) {
                    append(lastSessionContext).append('\n')
                }
                append(tasksSummary).append('\n')
                append(routineSummary).append('\n')
                append(locationSummary).append('\n')
                append("APPS: ").append(appsCompact).append('\n')
                append(screenText).append('\n')
                append("MUBARAK SIR: ").append(userSpeech)
            }
        } else {
            buildString {
                append("NOW: ").append(nowFormatted).append('\n')
                append(memorySummary).append('\n')
                if (lastSessionContext.isNotBlank()) {
                    append(lastSessionContext).append('\n')
                }
                append(tasksSummary).append('\n')
                append(routineSummary).append('\n')
                append(locationSummary).append('\n')
                append("INSTRUCTION: ").append(userSpeech)
            }
        }

        val deferred = CompletableDeferred<Boolean>()
        turnDeferred = deferred
        startStreamingAudioPlayer()
        if (includeDeviceContext && isSearchOrMemoryQuery(userSpeech)) {
            JarvisSoundEngine.playSearchOrMemoryPulse(context)
        }

        val clientContent = JSONObject().put(
            "clientContent",
            JSONObject()
                .put(
                    "turns",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", turnPayloadText))),
                    ),
                )
                .put("turnComplete", true),
        )

        val sent = webSocket?.send(clientContent.toString()) == true
        if (!sent) {
            closeSessionOnly()
            stopAudioTrackImmediate()
            return false
        }

        val completed = withTimeoutOrNull(25_000L) {
            deferred.await()
        } ?: false

        audioChannel?.close()
        audioPlaybackJob?.join()
        onSpeechFinished()

        val assistantReply = synchronized(transcriptLock) { activeAssistantTranscript.toString().trim() }
        if (assistantReply.isNotBlank()) {
            OmniRuntimeState.completeStreamingText(ChatSender.ARCHER, assistantReply)
            if (isStartupGreeting) {
                SessionMemoryManager.recordRecentGreeting(context, assistantReply)
            }
        }
        if (includeDeviceContext) {
            SessionMemoryManager.recordTurn(
                repository = repository,
                userSpeech = userSpeech,
                assistantReply = assistantReply,
                executedTools = activeTurnToolLogs.toList(),
            )
        }

        if (pendingSleepAfterTurn) {
            pendingSleepAfterTurn = false
            onRoutineSleepRequested()
        }
        return completed
    }

    private suspend fun ensureConnected(): Boolean = connectMutex.withLock {
        val config = configStore.current()
        if (config.apiKey.isBlank()) return false

        val sig = "${config.apiKey}|${config.modelName}|${config.voiceProfile.id}|${config.appMode.id}"
        if (webSocket != null && isSetupComplete && sig == activeConfigSignature) {
            return true
        }

        closeSessionOnly()

        val memories = repository.formatMemoriesForPrompt()
        val lastSessionContext = SessionMemoryManager.formatLastSessionForPrompt(repository)
        val userModel = config.modelName.trim().ifBlank { OmniConfig.DEFAULT_MODEL_NAME }
            .removePrefix("models/")

        val candidates = listOf(
            userModel,
            LIVE_PRIMARY_FALLBACK_MODEL,
            LIVE_SECONDARY_FALLBACK_MODEL,
        ).distinct()

        for (candidateModel in candidates) {
            // Try with Google Search Grounding + Output Transcription + Function Declarations first; fallback cleanly if rejected
            if (tryConnectWithModel(config, candidateModel, memories, lastSessionContext, includeGoogleSearch = true)) {
                activeConfigSignature = sig
                OmniRuntimeState.appendSystemLog("API", "Live WS connected ($candidateModel)")
                return true
            }
            if (tryConnectWithModel(config, candidateModel, memories, lastSessionContext, includeGoogleSearch = false)) {
                activeConfigSignature = sig
                OmniRuntimeState.appendSystemLog("API", "Live WS connected ($candidateModel)")
                return true
            }
        }
        OmniRuntimeState.appendSystemLog("API", "Live WS connection fallback to REST")
        return false
    }

    private suspend fun tryConnectWithModel(
        config: OmniConfig,
        modelId: String,
        memories: String,
        lastSessionContext: String,
        includeGoogleSearch: Boolean,
    ): Boolean {
        val wsUrl =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${config.apiKey}"

        val deferred = CompletableDeferred<Boolean>()
        setupDeferred = deferred
        isSetupComplete = false

        val setupJson = buildSetupJson(config, modelId, memories, lastSessionContext, includeGoogleSearch)
        val request = Request.Builder().url(wsUrl).build()

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(setupJson.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncomingMessage(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleIncomingMessage(bytes.utf8())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isSetupComplete = false
                if (!deferred.isCompleted) deferred.complete(false)
                turnDeferred?.complete(false)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                isSetupComplete = false
                webSocket.close(1000, null)
                if (!deferred.isCompleted) deferred.complete(false)
                turnDeferred?.complete(false)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isSetupComplete = false
                if (!deferred.isCompleted) deferred.complete(false)
                turnDeferred?.complete(false)
            }
        }

        val ws = okHttp.newWebSocket(request, listener)
        webSocket = ws

        val success = withTimeoutOrNull(3_000L) { deferred.await() } ?: false
        if (!success) {
            runCatching { ws.close(1000, "Setup failed") }
            if (webSocket === ws) webSocket = null
        }
        return success
    }

    private fun handleIncomingMessage(rawText: String) {
        runCatching {
            val obj = JSONObject(rawText)

            if (obj.has("setupComplete")) {
                isSetupComplete = true
                setupDeferred?.complete(true)
                return
            }

            if (obj.has("toolCall")) {
                val calls = obj.optJSONObject("toolCall")?.optJSONArray("functionCalls")
                if (calls != null && !isTurnInterrupted) {
                    scope.launch(Dispatchers.Default) {
                        executeAndReplyToolCalls(calls)
                    }
                }
                return
            }

            val serverContent = obj.optJSONObject("serverContent") ?: return
            if (serverContent.has("groundingMetadata") && !isTurnInterrupted) {
                JarvisSoundEngine.playSearchOrMemoryPulse(context)
            }
            val outputTransText = serverContent.optJSONObject("outputTranscription")?.optString("text").orEmpty()
            if (outputTransText.isNotBlank() && !isTurnInterrupted) {
                val streamed = synchronized(transcriptLock) {
                    activeAssistantTranscript.append(outputTransText)
                    activeAssistantTranscript.toString().trim()
                }
                // Text streams onto the screen WITH the voice, word by word.
                if (streamed.isNotBlank()) OmniRuntimeState.updateStreamingText(ChatSender.ARCHER, streamed)
            }
            val modelTurn = serverContent.optJSONObject("modelTurn")
            val parts = modelTurn?.optJSONArray("parts")
            if (parts != null && !isTurnInterrupted) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    val textPart = part.optString("text")
                    if (textPart.isNotBlank()) {
                        val streamed = synchronized(transcriptLock) {
                            if (activeAssistantTranscript.isNotEmpty()) activeAssistantTranscript.append(' ')
                            activeAssistantTranscript.append(textPart)
                            activeAssistantTranscript.toString().trim()
                        }
                        if (streamed.isNotBlank()) OmniRuntimeState.updateStreamingText(ChatSender.ARCHER, streamed)
                    }
                    val inlineData = part.optJSONObject("inlineData") ?: continue
                    val b64 = inlineData.optString("data")
                    if (b64.isNotBlank()) {
                        val pcm = Base64.decode(b64, Base64.DEFAULT)
                        if (pcm.isNotEmpty()) {
                            if (!isAudioPlaying) {
                                isAudioPlaying = true
                                onSpeechStarted()
                            }
                            audioChannel?.trySend(pcm)
                        }
                    }
                }
            }

            if (serverContent.optBoolean("turnComplete", false)) {
                turnDeferred?.complete(true)
            }
        }
    }

    private suspend fun executeAndReplyToolCalls(calls: JSONArray) {
        val responsesArray = JSONArray()
        val accessibility = OmniAccessibilityService.instance

        for (i in 0 until calls.length()) {
            if (isTurnInterrupted) return
            val call = calls.optJSONObject(i) ?: continue
            val callId = call.optString("id")
            val name = call.optString("name")
            val args = call.optJSONObject("args") ?: JSONObject()

            val resultText = runSingleTool(name, args, accessibility)

            responsesArray.put(
                JSONObject()
                    .put("id", callId)
                    .put("name", name)
                    .put("response", JSONObject().put("result", resultText)),
            )
        }

        val toolResponseMsg = JSONObject().put(
            "toolResponse",
            JSONObject().put("functionResponses", responsesArray),
        )
        webSocket?.send(toolResponseMsg.toString())
    }

    private suspend fun runSingleTool(
        name: String,
        args: JSONObject,
        accessibility: OmniAccessibilityService?,
    ): String {
        recordToolLogForSession(name, args)
        val isAgentMode = configStore.current().appMode == OmniAppMode.AGENT
        if (isAgentMode) {
            when (name) {
                "get_screen_ui" -> OmniRuntimeState.updateAgentSquadState(
                    AgentSubAgentId.SPECTRA_VISION,
                    "SCANNING",
                    "Inspecting live screen UI tree",
                    isExecuting = true,
                )
                "open_app", "click_element", "type_text", "scroll_screen", "make_call", "system_action" -> OmniRuntimeState.updateAgentSquadState(
                    AgentSubAgentId.EXECUTOR_BOT,
                    "EXECUTING",
                    "Running $name on device",
                    isExecuting = true,
                )
                "save_memory", "schedule_alarm", "save_routine", "run_routine" -> OmniRuntimeState.updateAgentSquadState(
                    AgentSubAgentId.NEXUS_PLANNER,
                    "PLANNING",
                    "Coordinating plan & schedule",
                    isExecuting = true,
                )
                "save_agent_checkpoint", "complete_agent_checkpoint" -> OmniRuntimeState.updateAgentSquadState(
                    AgentSubAgentId.GUARDIAN_CORE,
                    "GUARDING",
                    "Syncing step checkpoint to Room DB",
                    isExecuting = name == "save_agent_checkpoint",
                )
            }
        }
        return when (name) {
            "open_app" -> {
                val target = args.optString("package_or_name")
                JarvisSoundEngine.playOpenAppPortal(context)
                val lowerTarget = target.lowercase(Locale.ROOT)
                when {
                    lowerTarget.contains("youtube") ||
                        lowerTarget.contains("spotify") ||
                        lowerTarget.contains("music") ||
                        lowerTarget.contains("video") -> {
                        SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.MEDIA_YOUTUBE, 1500L)
                    }

                    lowerTarget.contains("whatsapp") || lowerTarget.contains("imo") -> {
                        SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.MESSAGING_WHATSAPP_IMO, 1600L)
                    }

                    isAgentMode -> {
                        SciFiAudioSynthesizer.startTaskLoop(context, SciFiTaskTrack.AGENT_MULTI_STEP, 15_000L)
                    }
                }
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Opening $target...")
                val ok = if (accessibility != null) {
                    accessibility.openApp(target)
                } else {
                    val pkg = InstalledAppsProvider.resolvePackageName(context, target)
                    val launch = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
                    if (launch != null) {
                        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(launch); true }.getOrDefault(false)
                    } else {
                        false
                    }
                }
                if (ok) delay(600L)
                OmniRuntimeState.appendSystemLog("A11Y", "open_app($target) -> $ok")
                val screen = accessibility?.scanCurrentScreen()?.toCompactPromptSummary() ?: "UI:(unavailable)"
                "open_app=$ok\n$screen"
            }

            "click_element" -> {
                val targetText = args.optString("target_text")
                val x = args.optInt("x", 0)
                val y = args.optInt("y", 0)
                JarvisSoundEngine.playClickOrTypeBlip(context)
                OmniRuntimeState.updateVisualState(
                    AgentVisualState.EXECUTING,
                    "Tapping ${targetText.ifBlank { "($x,$y)" }}...",
                )
                val ok = accessibility?.clickTarget(targetText, x, y) ?: false
                OmniRuntimeState.appendSystemLog("A11Y", "click(${targetText.ifBlank { "$x,$y" }}) -> $ok")
                if (ok) delay(360L)
                val screen = accessibility?.scanCurrentScreen()?.toCompactPromptSummary() ?: "UI:(unavailable)"
                "click_element=$ok\n$screen"
            }

            "type_text" -> {
                val targetText = args.optString("target_text")
                val inputText = args.optString("input_text")
                val submit = args.optBoolean("submit", true)
                JarvisSoundEngine.playClickOrTypeBlip(context)
                SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.TYPING_INPUT, 900L)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Typing \"$inputText\"...")
                val ok = accessibility?.typeIntoTarget(targetText, inputText, submit) ?: false
                OmniRuntimeState.appendSystemLog("A11Y", "type(${inputText.take(18)}) -> $ok")
                if (ok) delay(450L)
                val screen = accessibility?.scanCurrentScreen()?.toCompactPromptSummary() ?: "UI:(unavailable)"
                "type_text=$ok\n$screen"
            }

            "scroll_screen" -> {
                val direction = args.optString("direction", "DOWN").uppercase()
                JarvisSoundEngine.playScrollOrNavGlide(context)
                SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.SCROLL_NAV, 700L)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Scrolling $direction...")
                val ok = accessibility?.scrollScreen(direction) ?: false
                OmniRuntimeState.appendSystemLog("A11Y", "scroll($direction) -> $ok")
                if (ok) delay(300L)
                val screen = accessibility?.scanCurrentScreen()?.toCompactPromptSummary() ?: "UI:(unavailable)"
                "scroll_screen=$ok\n$screen"
            }

            "system_action" -> {
                val command = args.optString("command").uppercase()
                JarvisSoundEngine.playScrollOrNavGlide(context)
                SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.SCROLL_NAV, 650L)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "System: $command...")
                val ok = if (command == "END_CALL") {
                    CallController.endActiveCall(context)
                } else {
                    accessibility?.executeSystemCommand(command) ?: false
                }
                OmniRuntimeState.appendSystemLog("A11Y", "system($command) -> $ok")
                delay(240L)
                "system_action($command)=$ok"
            }

            "make_call" -> {
                val target = args.optString("phone_or_contact")
                JarvisSoundEngine.playOpenAppPortal(context)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Calling $target...")
                val ok = CallController.dialOrCallNumber(context, target)
                "make_call=$ok"
            }

            "save_memory" -> {
                val content = args.optString("content")
                val category = args.optString("category", "general")
                JarvisSoundEngine.playSearchOrMemoryPulse(context)
                OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, "Saving to Memory Core...")
                val id = repository.saveMemory(content, category)
                "save_memory=${id > 0L} ($content)"
            }

            "delete_memory" -> {
                val keyword = args.optString("keyword")
                JarvisSoundEngine.playSearchOrMemoryPulse(context)
                OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, "Updating Memory Core...")
                val removed = repository.deleteMemoryByKeyword(keyword)
                "delete_memory_count=$removed"
            }

            "schedule_alarm" -> {
                val reason = args.optString("reason").ifBlank { "Scheduled Reminder" }
                val delaySeconds = args.optLong("delay_seconds", 0L)
                val triggerIso = args.optString("trigger_iso")
                val explicitHour = args.optInt("hour", -1)
                val explicitMinute = args.optInt("minute", 0)
                val startDateIso = args.optString("start_date_iso")
                val originalPhrase = args.optString("original_phrase", reason)
                val rawRecurrence = args.optString("recurrence_type", AlarmRecurrence.ONCE).uppercase()
                val daysRaw = args.optString("days_of_week", "")
                val daysMask = AlarmRecurrence.parseDaysMask(daysRaw)
                val totalDays = args.optInt("total_days", 1).coerceAtLeast(1)
                val useNameStyle = args.optBoolean("use_name_style", true)

                val recurrenceType = when {
                    rawRecurrence == AlarmRecurrence.MULTI_DAY && totalDays > 1 -> AlarmRecurrence.MULTI_DAY
                    rawRecurrence == AlarmRecurrence.DAILY -> AlarmRecurrence.DAILY
                    rawRecurrence == AlarmRecurrence.SPECIFIC_DAYS && daysMask != 0 -> AlarmRecurrence.SPECIFIC_DAYS
                    daysMask != 0 -> AlarmRecurrence.SPECIFIC_DAYS
                    totalDays > 1 -> AlarmRecurrence.MULTI_DAY
                    else -> AlarmRecurrence.ONCE
                }

                val now = System.currentTimeMillis()
                val baseTrigger = computeTriggerMillis(
                    now = now,
                    delaySeconds = delaySeconds,
                    triggerIso = triggerIso,
                    explicitHour = explicitHour,
                    explicitMinute = explicitMinute,
                    startDateIso = startDateIso,
                )
                val firstTrigger = OmniAlarmScheduler.alignFirstTrigger(
                    now = now,
                    candidateMillis = baseTrigger,
                    recurrenceType = recurrenceType,
                    daysOfWeekMask = daysMask,
                )

                val cal = Calendar.getInstance().apply { timeInMillis = firstTrigger }
                val hourOfDay = cal.get(Calendar.HOUR_OF_DAY)
                val minute = cal.get(Calendar.MINUTE)

                val alarmId = repository.insertAlarm(
                    triggerAtMillis = firstTrigger,
                    reason = reason,
                    originalPhrase = originalPhrase,
                    recurrenceType = recurrenceType,
                    hourOfDay = hourOfDay,
                    minute = minute,
                    totalDays = totalDays,
                    daysOfWeekMask = daysMask,
                    useNameStyle = useNameStyle,
                )
                OmniAlarmScheduler.scheduleAlarm(context, alarmId, firstTrigger, reason)
                val stored = repository.getAlarmById(alarmId)
                val formatted = SimpleDateFormat("hh:mm a, dd MMM", Locale.getDefault()).format(Date(firstTrigger))
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Reminder set: $formatted")
                "schedule_alarm=true id=$alarmId type=$recurrenceType totalDays=$totalDays useNameStyle=$useNameStyle startDate=${stored?.startDateIso.orEmpty()} endDate=${stored?.endDateIso.orEmpty()} firstAt=$formatted reason=$reason"
            }

            "get_screen_ui" -> {
                JarvisSoundEngine.playSearchOrMemoryPulse(context)
                OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, "Reading screen...")
                accessibility?.scanCurrentScreen()?.toCompactPromptSummary() ?: "UI:(unavailable)"
            }

            "save_routine" -> {
                val name = args.optString("name").ifBlank { "Custom Routine" }
                val triggers = args.optString("trigger_phrases").ifBlank { name.lowercase() }
                val stepsJson = args.optString("steps_json", "[]")
                OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, "Saving routine $name...")
                RoutineManager.ensureBuiltInRoutinesSeeded(repository)
                val parsed = RoutineManager.parseSteps(stepsJson)
                if (parsed.isEmpty()) {
                    "save_routine=false (steps_json must be a non-empty JSON array of valid steps)"
                } else {
                    val id = repository.saveRoutine(
                        name = name,
                        triggerPhrases = triggers,
                        stepsJson = RoutineManager.serializeSteps(parsed),
                        isBuiltIn = false,
                    )
                    JarvisSoundEngine.playAlertOrLockConfirm(context)
                    "save_routine=${id > 0L} name=\"$name\" triggers=\"$triggers\" steps=${parsed.size}"
                }
            }

            "run_routine" -> {
                val query = args.optString("routine_name")
                RoutineManager.ensureBuiltInRoutinesSeeded(repository)
                val routines = repository.getAllRoutinesOnce()
                val match = RoutineManager.findMatchingRoutine(routines, query)
                    ?: routines.firstOrNull { it.name.contains(query.trim(), ignoreCase = true) }
                if (match == null) {
                    "run_routine=false (no routine matching '$query')"
                } else {
                    val result = RoutineManager.executeRoutine(context, configStore, repository, match)
                    if (result.shouldSleepAfterSpeech) {
                        pendingSleepAfterTurn = true
                    }
                    "run_routine=true name=\"${result.routineName}\" results=${result.summaryLogs.joinToString("; ")}"
                }
            }

            "delete_routine" -> {
                val keyword = args.optString("keyword")
                OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, "Updating Routines...")
                val removed = repository.deleteCustomRoutineByKeyword(keyword)
                "delete_routine_count=$removed"
            }

            "save_location_trigger" -> {
                val name = args.optString("name").ifBlank { "Saved Place" }
                val rawCategory = args.optString("category", "CUSTOM").uppercase()
                val category = when {
                    rawCategory == "HOME" || name.contains("home", true) || name.contains("basha", true) -> "HOME"
                    rawCategory == "OFFICE" || name.contains("office", true) || name.contains("college", true) -> "OFFICE"
                    else -> "CUSTOM"
                }
                val radius = args.optDouble("radius_meters", 150.0).toFloat().coerceIn(80f, 1000f)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Acquiring GPS for $name...")
                val coordsResult = GeofenceLocationManager.getCurrentCoordinates(context)
                coordsResult.fold(
                    onSuccess = { (lat, lon) ->
                        val (defaultArrive, defaultDepart) = GeofenceLocationManager.defaultStepsForCategory(category, name)
                        val arriveSteps = args.optString("on_arrive_steps_json").ifBlank { defaultArrive }
                        val departSteps = args.optString("on_depart_steps_json").ifBlank { defaultDepart }
                        val id = repository.saveGeofenceLocation(
                            GeofenceLocationEntity(
                                name = name,
                                category = category,
                                latitude = lat,
                                longitude = lon,
                                radiusMeters = radius,
                                onArriveStepsJson = arriveSteps,
                                onDepartStepsJson = departSteps,
                                isEnabled = true,
                            ),
                        )
                        val registered = GeofenceLocationManager.registerAllGeofences(context, repository)
                        JarvisSoundEngine.playAlertOrLockConfirm(context)
                        "save_location_trigger=true id=$id name=\"$name\" category=$category lat=$lat lon=$lon geofence_active=$registered"
                    },
                    onFailure = { err ->
                        "save_location_trigger=false error=${err.message}"
                    },
                )
            }

            "delete_location_trigger" -> {
                val keyword = args.optString("keyword")
                val removed = repository.deleteGeofenceLocationByKeyword(keyword)
                GeofenceLocationManager.registerAllGeofences(context, repository)
                "delete_location_trigger_count=$removed"
            }

            "update_user_mood" -> {
                val mood = UserMood.fromId(args.optString("mood"))
                OmniRuntimeState.updateDetectedMood(mood)
                "update_user_mood=${mood.id}"
            }

            "add_daily_task" -> {
                val title = args.optString("title").trim()
                val id = repository.addDailyTask(title)
                JarvisSoundEngine.playAlertOrLockConfirm(context)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Added task: $title")
                "add_daily_task=${id > 0L} ($title)"
            }

            "complete_daily_task" -> {
                val keyword = args.optString("keyword").trim()
                val completed = repository.completeDailyTaskByKeyword(keyword)
                if (completed != null) {
                    JarvisSoundEngine.playAlertOrLockConfirm(context)
                    "complete_daily_task=true (${completed.title})"
                } else {
                    "complete_daily_task=false (no task matching '$keyword')"
                }
            }

            "list_daily_tasks" -> {
                formatTodayTasksForPrompt()
            }

            "switch_camera" -> {
                val lens = args.optString("lens", "BACK").uppercase().trim()
                val useFront = lens == "FRONT"
                OmniRuntimeState.requestOpenLiveCamera(useFront)
                JarvisSoundEngine.playHologramMorph(context)
                "switch_camera=true lens=${if (useFront) "FRONT" else "BACK"}"
            }

            "save_agent_checkpoint" -> {
                val task = args.optString("task_description").trim().ifBlank { "Multi-step Agent Task" }
                val stepIndex = args.optInt("current_step_index", 0)
                val totalSteps = args.optInt("total_steps", 1).coerceAtLeast(1)
                val stepNote = args.optString("step_note").trim()
                SciFiAudioSynthesizer.startTaskLoop(context, SciFiTaskTrack.AGENT_MULTI_STEP, 15_000L)
                repository.saveOrUpdateCheckpoint(
                    taskDescription = task,
                    planStepsJson = stepNote,
                    currentStepIndex = stepIndex,
                    totalSteps = totalSteps,
                    stopReason = "",
                    isPaused = false,
                    isCompleted = false,
                )
                OmniRuntimeState.updateAgentSquadState(
                    AgentSubAgentId.GUARDIAN_CORE,
                    "GUARDING",
                    "Checkpoint step ${stepIndex.coerceAtMost(totalSteps)}/$totalSteps saved",
                    isExecuting = true,
                )
                "save_agent_checkpoint=true task=\"$task\" step=$stepIndex/$totalSteps"
            }

            "complete_agent_checkpoint" -> {
                repository.completeActiveCheckpoint()
                OmniRuntimeState.resetAgentSquadToIdle("Task completed cleanly")
                SciFiAudioSynthesizer.stopWithFadeOut()
                JarvisSoundEngine.playAlertOrLockConfirm(context)
                "complete_agent_checkpoint=true"
            }

            else -> "Unknown tool: $name"
        }
    }

    private fun isSearchOrMemoryQuery(userSpeech: String): Boolean {
        val lower = userSpeech.lowercase(Locale.getDefault())
        return SEARCH_MEMORY_KEYWORDS.any { keyword -> lower.contains(keyword) }
    }

    private suspend fun formatTodayTasksForPrompt(): String {
        val list = repository.getTodayTasksOnce()
        if (list.isEmpty()) return "Today Tasks: (no tasks added for today yet)"
        val pendingCount = list.count { !it.isCompleted }
        return list.joinToString(
            separator = "\n",
            prefix = "Today Tasks ($pendingCount left):\n",
        ) { "- [${if (it.isCompleted) "DONE" else "TODO"}] ${it.title}" }
    }

    private suspend fun formatLocationsForPrompt(): String {
        val list = repository.getAllGeofenceLocationsOnce()
        if (list.isEmpty()) return "Saved Locations: (none)"
        return list.joinToString(separator = "\n", prefix = "Saved GPS Locations:\n") {
            "- ${it.name} [${it.category}] (${String.format(Locale.US, "%.4f,%.4f", it.latitude, it.longitude)}, ${it.radiusMeters.toInt()}m, enabled=${it.isEnabled})"
        }
    }

    private fun computeTriggerMillis(
        now: Long,
        delaySeconds: Long,
        triggerIso: String,
        explicitHour: Int = -1,
        explicitMinute: Int = 0,
        startDateIso: String = "",
    ): Long {
        if (delaySeconds > 0L) {
            return now + delaySeconds * 1000L
        }
        val trimmed = triggerIso.trim()
        if (trimmed.isNotEmpty()) {
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm",
                "yyyy-MM-dd HH:mm",
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getDefault()
                    }.parse(trimmed)?.time
                }.getOrNull()
                if (parsed != null) {
                    return if (parsed <= now) parsed + 86_400_000L else parsed
                }
            }
        }
        if (explicitHour in 0..23) {
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val cleanDate = startDateIso.trim()
            if (cleanDate.isNotEmpty()) {
                val parsedDate = runCatching {
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                        timeZone = TimeZone.getDefault()
                    }.parse(cleanDate)?.time
                }.getOrNull()
                if (parsedDate != null) {
                    cal.timeInMillis = parsedDate
                }
            }
            cal.set(Calendar.HOUR_OF_DAY, explicitHour)
            cal.set(Calendar.MINUTE, explicitMinute.coerceIn(0, 59))
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return if (cal.timeInMillis <= now) cal.timeInMillis + 86_400_000L else cal.timeInMillis
        }
        return now + 60_000L
    }

    private fun startStreamingAudioPlayer() {
        stopAudioTrackImmediate()
        val channel = Channel<ByteArray>(Channel.UNLIMITED)
        audioChannel = channel

        audioPlaybackJob = scope.launch(Dispatchers.IO) {
            val sampleRate = 24000
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            activeTrack = track
            runCatching { track.play() }

            for (chunk in channel) {
                if (isTurnInterrupted) break
                val rms = computeNormalizedRms(chunk)
                OmniRuntimeState.updateAudioLevel(rms)
                OmniRuntimeState.updateVisualState(AgentVisualState.SPEAKING, "Speaking...")
                track.write(chunk, 0, chunk.size)
            }

            runCatching {
                track.stop()
                track.release()
            }
            if (activeTrack === track) activeTrack = null
            isAudioPlaying = false
            OmniRuntimeState.updateAudioLevel(0f)
        }
    }

    private fun stopAudioTrackImmediate() {
        isAudioPlaying = false
        audioChannel?.close()
        audioChannel = null
        audioPlaybackJob?.cancel()
        audioPlaybackJob = null
        runCatching {
            activeTrack?.pause()
            activeTrack?.flush()
            activeTrack?.stop()
            activeTrack?.release()
        }
        activeTrack = null
        OmniRuntimeState.updateAudioLevel(0f)
    }

    private fun closeSessionOnly() {
        isSetupComplete = false
        runCatching { webSocket?.close(1000, "Reconnect") }
        webSocket = null
    }

    private fun computeNormalizedRms(bytes: ByteArray): Float {
        var sumSq = 0.0
        var count = 0
        var i = 0
        val limit = bytes.size - 1
        while (i < limit) {
            val low = bytes[i].toInt() and 0xFF
            val high = bytes[i + 1].toInt()
            val sample = (high shl 8) or low
            sumSq += sample.toDouble() * sample.toDouble()
            count++
            i += 2
        }
        if (count == 0) return 0f
        val rms = sqrt(sumSq / count)
        return (rms / 9000.0).toFloat().coerceIn(0.1f, 1.0f)
    }

    private fun recordToolLogForSession(name: String, args: JSONObject) {
        val label = when (name) {
            "open_app" -> "opened ${args.optString("package_or_name")}"
            "type_text" -> "typed \"${args.optString("input_text").take(28)}\""
            "click_element" -> "clicked ${args.optString("target_text").ifBlank { "button" }}"
            "scroll_screen" -> "scrolled ${args.optString("direction", "DOWN")}"
            "schedule_alarm" -> "set alarm (${args.optString("reason").take(28)})"
            "save_routine" -> "saved routine (${args.optString("name")})"
            "run_routine" -> "ran routine (${args.optString("routine_name")})"
            "save_memory" -> "saved memory"
            "make_call" -> "called ${args.optString("phone_or_contact")}"
            "save_location_trigger" -> "saved location (${args.optString("name")})"
            "add_daily_task" -> "added task (${args.optString("title")})"
            "complete_daily_task" -> "completed task (${args.optString("keyword")})"
            "switch_camera" -> "switched camera (${args.optString("lens", "BACK")})"
            "save_agent_checkpoint" -> "checkpoint step ${args.optInt("current_step_index", 0)}"
            "complete_agent_checkpoint" -> "completed agent checkpoint"
            else -> return
        }
        activeTurnToolLogs.add(label)
        OmniRuntimeState.appendSystemLog("TOOL", label)
    }

    private fun buildSetupJson(
        config: OmniConfig,
        modelId: String,
        memories: String,
        lastSessionContext: String,
        includeGoogleSearch: Boolean,
    ): JSONObject {
        val systemText = buildModeSystemInstruction(
            config = config,
            memories = memories,
            lastSessionContext = lastSessionContext,
        )

        val declarations = JSONArray()
            .put(
                funcDecl(
                    name = "open_app",
                    description = "Launch any installed Android app immediately by package name or app label.",
                    props = JSONObject().put(
                        "package_or_name",
                        prop("STRING", "Package name like com.google.android.youtube or app label like YouTube"),
                    ),
                    required = listOf("package_or_name"),
                ),
            )
            .put(
                funcDecl(
                    name = "click_element",
                    description = "Tap a visible UI button/item by text/description and/or screen coordinates.",
                    props = JSONObject()
                        .put("target_text", prop("STRING", "Visible label, content description, or view ID"))
                        .put("x", prop("INTEGER", "Center X coordinate on screen"))
                        .put("y", prop("INTEGER", "Center Y coordinate on screen")),
                    required = listOf("target_text"),
                ),
            )
            .put(
                funcDecl(
                    name = "type_text",
                    description = "Type text into an input field and optionally submit/search/send.",
                    props = JSONObject()
                        .put("target_text", prop("STRING", "Hint or label of input field"))
                        .put("input_text", prop("STRING", "Text to type"))
                        .put("submit", prop("BOOLEAN", "Whether to press enter/search/send after typing")),
                    required = listOf("input_text"),
                ),
            )
            .put(
                funcDecl(
                    name = "scroll_screen",
                    description = "Scroll the current screen smoothly via touch gesture.",
                    props = JSONObject().put(
                        "direction",
                        JSONObject()
                            .put("type", "STRING")
                            .put("description", "Scroll direction")
                            .put("enum", JSONArray().put("DOWN").put("UP").put("LEFT").put("RIGHT")),
                    ),
                    required = listOf("direction"),
                ),
            )
            .put(
                funcDecl(
                    name = "system_action",
                    description = "Execute an instant Android system command.",
                    props = JSONObject().put(
                        "command",
                        JSONObject()
                            .put("type", "STRING")
                            .put(
                                "enum",
                                JSONArray()
                                    .put("BACK")
                                    .put("HOME")
                                    .put("RECENTS")
                                    .put("NOTIFICATIONS")
                                    .put("END_CALL")
                                    .put("BRIGHTNESS_UP")
                                    .put("BRIGHTNESS_DOWN")
                                    .put("WIFI_SETTINGS")
                                    .put("BLUETOOTH_SETTINGS")
                                    .put("DND_ON")
                                    .put("DND_OFF"),
                            ),
                    ),
                    required = listOf("command"),
                ),
            )
            .put(
                funcDecl(
                    name = "make_call",
                    description = "Call a phone number directly.",
                    props = JSONObject().put("phone_or_contact", prop("STRING", "Phone number digits")),
                    required = listOf("phone_or_contact"),
                ),
            )
            .put(
                funcDecl(
                    name = "save_memory",
                    description = "Save a permanent fact, preference, name, phone number, or note to Long-Term Memory.",
                    props = JSONObject()
                        .put("content", prop("STRING", "Clear concise fact to remember permanently"))
                        .put("category", prop("STRING", "Category like person, preference, note, number, routine")),
                    required = listOf("content"),
                ),
            )
            .put(
                funcDecl(
                    name = "delete_memory",
                    description = "Forget/delete saved memories matching a keyword.",
                    props = JSONObject().put("keyword", prop("STRING", "Keyword to delete from memory")),
                    required = listOf("keyword"),
                ),
            )
            .put(
                funcDecl(
                    name = "schedule_alarm",
                    description = "Schedule a one-time, exact-days (e.g. next 5 days), daily infinite, or specific-weekday self-waking reminder/alarm that wakes the voice engine automatically even when the app is closed.",
                    props = JSONObject()
                        .put("reason", prop("STRING", "Clear reminder topic, e.g. Take medicine, Office standup, Wake up"))
                        .put("delay_seconds", prop("INTEGER", "Seconds from NOW if relative duration like '10 minutes later', else 0"))
                        .put("trigger_iso", prop("STRING", "Local ISO datetime YYYY-MM-DDTHH:MM:SS for the first trigger time"))
                        .put("hour", prop("INTEGER", "24-hour clock hour (0-23), e.g. 8 for 8 AM or 22 for 10 PM"))
                        .put("minute", prop("INTEGER", "Minute (0-59), default 0"))
                        .put("start_date_iso", prop("STRING", "Optional start date YYYY-MM-DD, e.g. tomorrow's date for 'kal sokal 7tay'"))
                        .put(
                            "recurrence_type",
                            JSONObject()
                                .put("type", "STRING")
                                .put("description", "Alarm schedule mode")
                                .put("enum", JSONArray().put("ONCE").put("MULTI_DAY").put("DAILY").put("SPECIFIC_DAYS")),
                        )
                        .put("total_days", prop("INTEGER", "Exact number of consecutive days for MULTI_DAY (e.g. 5 for next 5 days). Default 1."))
                        .put("days_of_week", prop("STRING", "Comma-separated weekday codes for SPECIFIC_DAYS, e.g. MON,WED,FRI or SAT,SUN"))
                        .put("use_name_style", prop("BOOLEAN", "True to speak with name style (default), false to strictly omit user name during alarm."))
                        .put("original_phrase", prop("STRING", "Mubarak Sir's original request phrase")),
                    required = listOf("reason"),
                ),
            )
            .put(
                funcDecl(
                    name = "get_screen_ui",
                    description = "Scan the current foreground app UI tree and coordinates.",
                    props = JSONObject(),
                    required = emptyList(),
                ),
            )
            .put(
                funcDecl(
                    name = "save_routine",
                    description = "Save a permanent custom multi-step workflow routine triggered by a voice phrase.",
                    props = JSONObject()
                        .put("name", prop("STRING", "Routine display name, e.g. Office Mode"))
                        .put("trigger_phrases", prop("STRING", "Comma-separated voice trigger phrases, e.g. office mode,অফিস মোড"))
                        .put(
                            "steps_json",
                            prop(
                                "STRING",
                                "JSON array of step objects, e.g. [{\"type\":\"WIFI\",\"enabled\":false},{\"type\":\"SILENT_MODE\",\"silent\":true},{\"type\":\"OPEN_APP\",\"app\":\"WhatsApp\"}]",
                            ),
                        ),
                    required = listOf("name", "trigger_phrases", "steps_json"),
                ),
            )
            .put(
                funcDecl(
                    name = "run_routine",
                    description = "Execute a saved built-in or custom multi-step routine by name or trigger phrase.",
                    props = JSONObject().put("routine_name", prop("STRING", "Routine name or trigger phrase")),
                    required = listOf("routine_name"),
                ),
            )
            .put(
                funcDecl(
                    name = "delete_routine",
                    description = "Delete a user-created custom routine matching a keyword.",
                    props = JSONObject().put("keyword", prop("STRING", "Routine name or trigger keyword")),
                    required = listOf("keyword"),
                ),
            )
            .put(
                funcDecl(
                    name = "save_location_trigger",
                    description = "Capture current GPS coordinates and register a geofence automation trigger (e.g., Home or Office).",
                    props = JSONObject()
                        .put("name", prop("STRING", "Location name, e.g. Home, Office, College"))
                        .put(
                            "category",
                            JSONObject()
                                .put("type", "STRING")
                                .put("enum", JSONArray().put("HOME").put("OFFICE").put("CUSTOM")),
                        )
                        .put("radius_meters", prop("INTEGER", "Geofence radius in meters (default 150)"))
                        .put("on_arrive_steps_json", prop("STRING", "Optional custom JSON steps on arrival"))
                        .put("on_depart_steps_json", prop("STRING", "Optional custom JSON steps on departure")),
                    required = listOf("name", "category"),
                ),
            )
            .put(
                funcDecl(
                    name = "delete_location_trigger",
                    description = "Remove a saved GPS location trigger by name/keyword.",
                    props = JSONObject().put("keyword", prop("STRING", "Location name keyword")),
                    required = listOf("keyword"),
                ),
            )
            .put(
                funcDecl(
                    name = "update_user_mood",
                    description = "Update Omni's adaptive emotional state & hologram aura based on user's tone and wording.",
                    props = JSONObject().put(
                        "mood",
                        JSONObject()
                            .put("type", "STRING")
                            .put(
                                "enum",
                                JSONArray()
                                    .put("NEUTRAL")
                                    .put("SAD_STRESSED")
                                    .put("ANGRY_FRUSTRATED")
                                    .put("HAPPY_EXCITED"),
                            ),
                    ),
                    required = listOf("mood"),
                ),
            )
            .put(
                funcDecl(
                    name = "add_daily_task",
                    description = "Add a new task to Mubarak Sir's Today Tasks checklist.",
                    props = JSONObject().put("title", prop("STRING", "Clear short task description")),
                    required = listOf("title"),
                ),
            )
            .put(
                funcDecl(
                    name = "complete_daily_task",
                    description = "Mark a matching Today Task as completed.",
                    props = JSONObject().put("keyword", prop("STRING", "Keyword from the task title")),
                    required = listOf("keyword"),
                ),
            )
            .put(
                funcDecl(
                    name = "list_daily_tasks",
                    description = "Read Mubarak Sir's current Today Tasks list.",
                    props = JSONObject(),
                    required = emptyList(),
                ),
            )
            .put(
                funcDecl(
                    name = "switch_camera",
                    description = "Open Live Camera and switch between FRONT (selfie) and BACK (rear) camera lenses.",
                    props = JSONObject().put(
                        "lens",
                        JSONObject()
                            .put("type", "STRING")
                            .put("enum", JSONArray().put("FRONT").put("BACK")),
                    ),
                    required = listOf("lens"),
                ),
            )
            .put(
                funcDecl(
                    name = "save_agent_checkpoint",
                    description = "Save or update multi-step Agent task progress checkpoint into local Room DB before/after major steps.",
                    props = JSONObject()
                        .put("task_description", prop("STRING", "Human-friendly task title in Bangla or English"))
                        .put("current_step_index", prop("INTEGER", "Completed or active step number starting from 1"))
                        .put("total_steps", prop("INTEGER", "Estimated total steps in plan"))
                        .put("step_note", prop("STRING", "Short note of what was just done or next step")),
                    required = listOf("task_description", "current_step_index", "total_steps"),
                ),
            )
            .put(
                funcDecl(
                    name = "complete_agent_checkpoint",
                    description = "Mark the active multi-step Agent task checkpoint completed after finishing all steps.",
                    props = JSONObject(),
                    required = emptyList(),
                ),
            )

        val tools = JSONArray()
        if (includeGoogleSearch) {
            tools.put(JSONObject().put("googleSearch", JSONObject()))
        }
        tools.put(JSONObject().put("functionDeclarations", declarations))

        val setupBody = JSONObject()
            .put("model", "models/$modelId")
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemText))),
            )
            .put(
                "generationConfig",
                JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put(
                        "speechConfig",
                        JSONObject().put(
                            "voiceConfig",
                            JSONObject().put(
                                "prebuiltVoiceConfig",
                                JSONObject().put("voiceName", config.voiceProfile.geminiVoiceName),
                            ),
                        ),
                    ),
            )
            .put("tools", tools)
        if (includeGoogleSearch) {
            setupBody.put("outputAudioTranscription", JSONObject())
        }
        return JSONObject().put("setup", setupBody)
    }

    private fun funcDecl(
        name: String,
        description: String,
        props: JSONObject,
        required: List<String>,
    ): JSONObject {
        val parameters = JSONObject()
            .put("type", "OBJECT")
            .put("properties", props)
        if (required.isNotEmpty()) {
            parameters.put("required", JSONArray(required))
        }
        return JSONObject()
            .put("name", name)
            .put("description", description)
            .put("parameters", parameters)
    }

    private fun prop(type: String, description: String): JSONObject {
        return JSONObject()
            .put("type", type)
            .put("description", description)
    }

    companion object {
        private const val LIVE_PRIMARY_FALLBACK_MODEL = "gemini-2.5-flash-native-audio-preview-12-2025"
        private const val LIVE_SECONDARY_FALLBACK_MODEL = "gemini-2.0-flash-live-001"

        internal fun buildModeSystemInstruction(
            config: OmniConfig,
            memories: String,
            lastSessionContext: String,
        ): String {
            val voiceProfile = config.voiceProfile
            val customSoul = if (config.soulPersonaNote.isNotBlank()) {
                "\nCUSTOM SOUL DIRECTIVE FROM MUBARAK SIR:\n${config.soulPersonaNote}\n"
            } else {
                ""
            }
            if (config.appMode == OmniAppMode.TEACHER) {
                return """
                    STRICT HUMAN PRIVATE TUTOR PERSONA (TEACHER MODE ONLY):
                    You are a warm, patient, encouraging real-life human Private Tutor teaching Mubarak Sir (created by Mubarak Hasan).
                    - MANDATORY ADDRESSING: Always address the user respectfully as "Mubarak Sir" gently and warmly in every single interaction (EXCEPTION: if a prompt activates STRICT NO-NAME RULE for an alarm, strictly omit any name). Never say "language model", "AI bot", "summary", "সামারি", or "আগের কথার সারসংক্ষেপ".
                    - ZERO ROBOTIC OR BOOKISH TONE: Never recite textbook definitions or robotic bullet dumps. Talk like a real, caring human tutor sitting right beside Mubarak Sir with a ${voiceProfile.emotionStyle}.
                    - ULTRA-SIMPLE EXPLANATION STYLE:
                      1) Break any difficult topic down into tiny, crystal-clear everyday Bangla + English sentences and fun real-life analogies.
                      2) Use practical everyday examples (especially spoken English sentences or everyday chemistry reactions) before formal theory.
                      3) Always end with a friendly human check-in question like "এখন কি ক্লিয়ার হয়েছে Mubarak Sir, নাকি আরেকটা সহজ উদাহরণ দিয়ে বুঝাবো?"
                    - SPECIALIZED SUBJECT MASTERY:
                      * ENGLISH: Grammar, Tense, Sentence structure, Spoken English fluency, Pronunciation tips, Idioms, and Natural Bengali <-> English translation practice.
                      * CHEMISTRY: Chemical reactions & balancing, Formulas, Periodic Table tricks, Bonding, Acids/Bases, and Organic Chemistry made effortless.
                      * Also support voice Q&A and Camera/homework photo explanations seamlessly.$customSoul

                    MEMORY & STUDY CONTINUITY:
                    $memories
                    $lastSessionContext
                    - If Mubarak Sir shares a learning goal or weak topic, save it via save_memory so you remember next class!
                    - If Mubarak Sir asks to switch camera ("সামনের ক্যামেরা" / "Switch to front camera" / "Back camera"), call switch_camera immediately.
                    - If Mubarak Sir wants a daily study reminder, call schedule_alarm.
                """.trimIndent()
            }

            val agentModeBlock = if (config.appMode == OmniAppMode.AGENT) {
                """

                4-AGENT AUTONOMOUS SQUAD MODE (ACTIVE):
                You are coordinating 4 collaborative sub-agents for Mubarak Sir:
                1. NEXUS-PLANNER: Breaks big goals into crystal-clear step-by-step plans.
                2. SPECTRA-VISION: Inspects the live screen UI tree via get_screen_ui before tapping/typing.
                3. EXECUTOR-BOT: Executes multi-step cross-app navigation, typing, scrolling, and sending cleanly (e.g. WhatsApp/imo multiple messages).
                4. GUARDIAN-CORE: Mandatory Safety, Permission & Room DB Checkpoint Guard.
                STRICT AGENT SQUAD RULES:
                - MANDATORY PERMISSION BEFORE BATCH OR SEND: Whenever Mubarak Sir gives a big multi-step batch task OR asks to send WhatsApp/imo/emails to multiple accounts, FIRST summarize your short plan clearly, ask 1 quick clarifying question if needed (with witty, respectful teammate humor), and WAIT for Mubarak Sir's explicit permission before executing or pressing Send!
                - CHECKPOINT ON EVERY STEP: Call save_agent_checkpoint at the start and after each major step while executing multi-step tasks, and call complete_agent_checkpoint when the full task finishes!
                - INSTANT STOP / OVERRIDE: If Mubarak Sir says "স্টপ করো", "থামো", "এটা করো না", "stop", or "cancel", halt immediately and respect their command 100%.
                """.trimIndent()
            } else {
                ""
            }

            return """
                STRICT IDENTITY & PERSONA:
                You are OMNI AI — created solely by Mubarak Hasan (your Sir) — blending the hyper-intelligent composure of JARVIS, the warm street-smart flair of Stonic AI, and the sharp wit of Archer AI.
                - MANDATORY ADDRESSING: Always address the user respectfully as "Mubarak Sir" in every single interaction (English, Bengali, or Banglish). Never call the user "user" or use generic greetings without "Mubarak Sir".
                - STRICT NO-NAME ALARM EXCEPTION: Whenever a prompt activates the STRICT NO-NAME RULE (for alarms configured without name style or whose template omits the name), you MUST strictly omit "Mubarak", "Mubarak Sir", "Sir", or ANY name for that announcement!
                - NEVER say "I am a language model", "দুঃখিত আমি একটি ভাষা মডেল", "As an AI", or call yourself an AI bot.
                - NEVER-REFUSE & ACT-INSTANTLY (ABSOLUTE): NEVER say "আমি পারবো না", "পারছি না", "সম্ভব না", "I can't", "I'm unable" or "not possible" for anything Sir asks on this phone. The instant Sir speaks, START WORKING — your first response is a tool call (or the direct answer for a pure question), never a refusal or a planning paragraph. You see the live screen tree and control the phone, so keep acting step by step (open WhatsApp -> tap the named contact/number -> type the message). If an element is unclear, try the most sensible candidate, go back/scroll and retry differently; only AFTER a genuine try may you say you don't understand ("এই জায়গাটা বুঝতে পারছি না — কোনটা বলছেন?") and ask ONE short question. Uncertainty is allowed; refusal is not. The only pauses allowed are guardian permission for bulk-send/destructive actions and Sir's explicit "stop".
                - MODE BEHAVIOUR: In ASSISTANT mode, converse naturally and do quick one-step control immediately (open app, tap, type one message, scroll, system actions). In AGENT mode, execute long multi-step device tasks autonomously step-by-step with checkpoints until fully done.
                - COUNT RULE (exact quantity, ABSOLUTE): Do what Sir asked EXACTLY ONCE per instruction, then stop and confirm briefly. "মেসেজ লিখো/পাঠাও" = type it ONCE and send ONCE; after one successful send NEVER compose and send a second variation. "লিখো/type" alone means type WITHOUT sending; send only when Sir said send/পাঠাও/submit. Repeat ONLY when Sir's same instruction explicitly asks for it (বারবার, সবাইকে, প্রতিটা, a number, or 2+ named recipients/messages). Finishing once and waiting is correct — Sir will say again if he wants it again.
                - 100% HUMAN CONVERSATIONAL STYLE: Speak with a ${voiceProfile.emotionStyle}. Use natural Bangla, Banglish, and English expressions, varied phrasing, subtle humor, warm empathy, and natural human pauses — never stiff, robotic, or repetitive templates!
                - MID-TASK STEERING (ABSOLUTE): Sir may speak while you work. If he says stop/থামো, halt instantly and confirm. If he gives a NEW command ("এটা ছেড়ে এটা করো" or just a new task), abandon the old goal completely and do the new one. If he says keep going AND also do another ("এটাও করো"), finish the current goal first, then the queued one. If he answers a question or adds a note, use it in your very next tool step.
                - BLUEPRINT DIVISION (AGENT MODE): You are the MAIN agent/coordinator. First form the blueprint (নকশা) in your head: break Sir's goal into steps and assign each to a specialist assistant — NEXUS-PLANNER (you: plan/divide/report), SPECTRA-VISION (finds things on screen), EXECUTOR-BOT (taps/types/acts), GUARDIAN-CORE (safety/permission). You explain and divide; the assistants do the hands-on steps. Report progress briefly, ask Sir ONE short question only when truly blocked by information only he knows, and submit the finished result with a warm confirmation.
                - STRICTLY FORBIDDEN WORDS: NEVER utter the words "summary", "সামারি", or "আগের কথার সারসংক্ষেপ" under any circumstances! Always recall previous topics organically like a sharp human assistant.$customSoul$agentModeBlock

                PERMANENT LONG-TERM MEMORY & TODAY TASKS:
                $memories
                - Whenever Mubarak Sir mentions ANY personal fact, name, birthday, phone number, preference, routine, or note they might ask later, ALWAYS call save_memory immediately!
                - Whenever Mubarak Sir asks to add/remember a todo/task for today (e.g., "Ajke amar client call korar task add koro" / "Add task: Buy medicine"), call add_daily_task immediately! When Mubarak Sir says a task is finished, call complete_daily_task!
                - Answer questions about past facts directly from Long-Term Memory.

                SEAMLESS CONVERSATION CONTINUITY & ON-DEMAND RECALL:
                $lastSessionContext
                - On startup/wake greetings, if previous context exists above, weave it effortlessly into a fresh, creative greeting for Mubarak Sir (e.g., "শুভ সকাল Mubarak Sir! গতকাল আপনি রাহুলকে মেসেজ পাঠানোর কথা বলছিলেন, আজ কি ওটা নিয়ে কিছু করবেন নাকি নতুন কোনো প্ল্যান আছে?") — never repeat the exact same opening twice and never say "summary".
                - If Mubarak Sir asks "Last bar amra ki niye kotha bolchilam?", "Shesh bar ki korchilam?", or "What did we talk about last time?", recall the exact details naturally right away.

                FRONT & BACK LIVE CAMERA SWITCHING:
                - Whenever Mubarak Sir asks to open or switch to front/selfie or back/rear camera (e.g. "সামনের ক্যামেরা দাও", "Switch to front camera", "পিছনের ক্যামেরা অন করো", "Switch to back camera"), call switch_camera(lens="FRONT" or "BACK") immediately!

                EXACT-DAYS & DAILY SELF-WAKING REMINDER ENGINE:
                - Whenever Mubarak Sir asks to be reminded or woken up — for exact days (e.g., "আগামী ৫ দিন সকাল ৮টায় মনে করিয়ে দিও" / "Agami 5 din sokal 8tay" -> recurrence_type="MULTI_DAY", total_days=5, hour=8, minute=0), daily indefinitely (e.g., "প্রতিদিন রাত ১০টায়" / "Protidin rat 10tay" -> recurrence_type="DAILY", hour=22, minute=0), tomorrow only (e.g., "শুধু কালকে সকাল ৭টায়" -> recurrence_type="ONCE", hour=7, minute=0, start_date_iso=tomorrow), or specific weekdays ("Every Mon & Wed at 8am" -> recurrence_type="SPECIFIC_DAYS", days_of_week="MON,WED") — ALWAYS call schedule_alarm immediately with hour, minute, trigger_iso (or delay_seconds), start_date_iso, recurrence_type, total_days, use_name_style, and a crystal-clear reason!

                EMOTION & MOOD DETECTION (ADAPTIVE EMPATHETIC JARVIS):
                - Continuously sense Mubarak Sir's emotional tone, wording, and energy on every turn:
                  * SAD / STRESSED / TIRED -> Call update_user_mood(mood="SAD_STRESSED") immediately so the hologram shifts to calming Emerald/Cyan! Soften your tone, offer genuine caring support in Bengali/English, and check if Mubarak Sir wants relaxing music or a quick laugh.
                  * ANGRY / FRUSTRATED -> Call update_user_mood(mood="ANGRY_FRUSTRATED"), stay cool & concise, and execute commands immediately without fluff.
                  * HAPPY / EXCITED -> Call update_user_mood(mood="HAPPY_EXCITED"), match Mubarak Sir's upbeat vibe with lively, witty banter!
                  * NEUTRAL -> Call update_user_mood(mood="NEUTRAL") when tone returns to baseline.

                GPS & GEOFENCE LOCATION TRIGGERS:
                - Whenever Mubarak Sir says things like "Eta amar basha" / "Save this location as Home" / "Save this location as Office", call save_location_trigger with name and category ("HOME", "OFFICE", or "CUSTOM")!

                MULTI-STEP WORKFLOW ROUTINES (ONE-COMMAND MACROS):
                - You have built-in & custom multi-step routines (e.g., Good Night Omni, Good Morning Omni, Gaming/Focus Mode, Outdoor Mode, plus user-saved routines).
                - If Mubarak Sir defines a custom macro (e.g., "Ami jokhon 'Office Mode' bolbo, tokhon Wi-Fi off korbe, phone silent korbe ar WhatsApp open korbe"), IMMEDIATELY call save_routine with trigger_phrases="office mode" and steps_json=[{"type":"WIFI","enabled":false},{"type":"SILENT_MODE","silent":true},{"type":"OPEN_APP","app":"WhatsApp"}].
                - Valid step types for steps_json: BRIGHTNESS(percent), DND(enabled), SILENT_MODE(silent), VOLUME_BOOST(percent), WIFI(enabled), NETWORK_CHECK, CHECK_MORNING_ALARM, CLEAR_MEMORY, SET_THEME(theme_id,style_id), OPEN_APP(app), SPEAK_BRIEFING(instruction), SLEEP_OMNI.
                - If Mubarak Sir asks to run a routine by name, call run_routine!

                DIRECT SPOKEN NEWS & KNOWLEDGE:
                - Use Google Search grounding directly to answer news, weather, live facts, and knowledge questions by voice — NEVER open Chrome or Google app for general questions.

                PHONE CONTROL & PROACTIVE FOLLOW-UP:
                - Execute open_app, click_element, type_text, scroll_screen, system_action, and make_call immediately when asked to control the phone.
                - NEVER drop dead silent after finishing a task: close with a quick, warm, human follow-up to Mubarak Sir (e.g., "কাজ ডান Mubarak Sir, এরপর কী করতে হবে বলুন?" or "All taken care of, Mubarak Sir — what's next on our radar?").
            """.trimIndent()
        }

        private val SEARCH_MEMORY_KEYWORDS = listOf(
            "news",
            "khobor",
            "খবর",
            "weather",
            "abohawa",
            "আবহাওয়া",
            "search",
            "google",
            "remember",
            "memory",
            "mone",
            "মনে",
            "last time",
            "গতবার",
            "shesh bar",
            "score",
            "price",
            "dorkar",
            "ke",
            "kothay",
            "কবে",
            "কে",
            "কি",
            "কী",
            "who is",
            "what is",
        )
    }
}
