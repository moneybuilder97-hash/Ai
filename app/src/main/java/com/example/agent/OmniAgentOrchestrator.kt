package com.example.agent

import android.content.Context
import com.example.audio.JarvisSoundEngine
import com.example.audio.SciFiAudioSynthesizer
import com.example.audio.SciFiTaskTrack
import com.example.data.OmniAppMode
import com.example.data.SecureConfigStore
import com.example.data.local.OmniRepository
import com.example.data.local.RoutineEntity
import com.example.data.local.SessionMemoryManager
import com.example.service.CallController
import com.example.service.OmniAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class OmniAgentOrchestrator(
    private val context: Context,
    private val configStore: SecureConfigStore,
    private val repository: OmniRepository,
    private val liveClient: GeminiLiveClient,
    private val restClient: GeminiAgentClient,
    private val scope: CoroutineScope,
    private val onTurnCompleted: () -> Unit,
    private val onSleepRequested: () -> Unit,
) {

    private var activeTaskJob: Job? = null
    @Volatile
    private var suppressAutoPauseOnCancel = false

    // Mid-task steering: goals Sir queued with "এটাও করো" run after the current
    // one; short notes/questions are injected into the running REST loop.
    private val pendingGoals = java.util.ArrayDeque<String>()
    private val steerNotes = mutableListOf<String>()

    fun isTaskRunning(): Boolean = activeTaskJob?.isActive == true

    fun cancelActiveTask(userOverrideReason: String? = null) {
        suppressAutoPauseOnCancel = userOverrideReason != null
        liveClient.interruptPlaybackAndTurn()
        SciFiAudioSynthesizer.stopWithFadeOut()
        activeTaskJob?.cancel()
        activeTaskJob = null
        if (userOverrideReason != null) {
            OmniRuntimeState.resetAgentSquadToIdle("Paused: $userOverrideReason")
            scope.launch(Dispatchers.IO) {
                repository.pauseActiveCheckpoint(userOverrideReason)
            }
        } else {
            OmniRuntimeState.resetAgentSquadToIdle()
        }
    }

    fun prewarm() {
        liveClient.prewarm()
    }

    fun startGoal(
        userSpeech: String,
        includeDeviceContext: Boolean = true,
        isStartupGreeting: Boolean = false,
    ) {
        // Mid-task steering: while a goal is running, Sir's words are classified
        // instead of blindly cancelling everything.
        if (isTaskRunning() && userSpeech.isNotBlank() && !isStartupGreeting) {
            when (OmniRuntimeState.classifySteer(userSpeech)) {
                SteerIntent.STOP -> {
                    cancelActiveTask(userOverrideReason = "Sir মাঝপথে থামতে বলেছিলেন")
                    synchronized(pendingGoals) { pendingGoals.clear() }
                    OmniRuntimeState.clearQueuedGoalDisplays()
                    OmniRuntimeState.updateLastReply("ঠিক আছে Mubarak Sir, থামিয়ে দিলাম।")
                    OmniRuntimeState.setLiveActivity("Sir বলেছেন থামতে — কাজ থামিয়ে দেওয়া হয়েছে")
                    return
                }
                SteerIntent.ADD -> {
                    synchronized(pendingGoals) { pendingGoals.addLast(userSpeech) }
                    OmniRuntimeState.enqueueGoalDisplay(userSpeech)
                    OmniRuntimeState.updateVisualState(
                        AgentVisualState.EXECUTING,
                        "Queued: ${userSpeech.take(50)}"
                    )
                    OmniRuntimeState.setLiveActivity("Sir-এর পরের কাজ কিউতে রাখা হয়েছে: ${userSpeech.take(60)}")
                    return
                }
                SteerIntent.NOTE -> {
                    synchronized(steerNotes) { steerNotes.add(userSpeech) }
                    OmniRuntimeState.setLiveActivity("Sir মাঝপথে বলেছেন: ${userSpeech.take(80)}")
                    return
                }
                SteerIntent.REPLACE -> {
                    // Drop the current goal (and its queue): the new command wins.
                    synchronized(pendingGoals) { pendingGoals.clear() }
                    OmniRuntimeState.clearQueuedGoalDisplays()
                    OmniRuntimeState.setLiveActivity("Sir নতুন কাজ বলেছেন — আগেরটি ছেড়ে এটাতে যাচ্ছি: ${userSpeech.take(60)}")
                }
            }
        }
        cancelActiveTask()
        suppressAutoPauseOnCancel = false
        val isAgentMode = configStore.current().appMode == OmniAppMode.AGENT && includeDeviceContext && !isStartupGreeting
        if (isAgentMode) {
            // Blueprint phase: main agent divides the work among the specialist
            // assistants first — visible live in the squad/HUD.
            OmniRuntimeState.setBlueprint(userSpeech, isAgentMode = true)
            OmniRuntimeState.updateAgentSquadState(
                activeAgent = AgentSubAgentId.NEXUS_PLANNER,
                statusLabel = "PLANNING",
                detail = "Breaking down: ${userSpeech.take(40)}",
                isExecuting = true,
            )
        }
        activeTaskJob = scope.launch {
            try {
                var goalNow = userSpeech
                var contextNow = includeDeviceContext
                var greetingNow = isStartupGreeting
                while (true) {
                    runRealtimeOrFallback(goalNow, contextNow, greetingNow)
                    // Sir queued more work mid-task ("এটাও করো"): run it next.
                    val nextGoal = synchronized(pendingGoals) {
                        if (pendingGoals.isEmpty()) null else pendingGoals.removeFirst()
                    } ?: break
                    OmniRuntimeState.dequeueGoalDisplay(nextGoal)
                    OmniRuntimeState.setLiveActivity("কিউয়ের পরের কাজ শুরু: ${nextGoal.take(60)}")
                    goalNow = nextGoal
                    contextNow = true
                    greetingNow = false
                }
                if (isAgentMode) {
                    OmniRuntimeState.completeBlueprint()
                    OmniRuntimeState.resetAgentSquadToIdle("Awaiting Boss next command")
                }
            } catch (_: CancellationException) {
                if (isAgentMode && !suppressAutoPauseOnCancel) {
                    OmniRuntimeState.resetAgentSquadToIdle("Paused mid-task")
                    scope.launch(Dispatchers.IO) {
                        repository.pauseActiveCheckpoint("মাঝপথে থেমে যাওয়ায়")
                    }
                }
            } finally {
                onTurnCompleted()
            }
        }
    }

    fun triggerProactiveAlert(prompt: String, statusLabel: String) {
        if (isTaskRunning() || liveClient.isSpeaking()) return
        activeTaskJob = scope.launch {
            try {
                OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, statusLabel)
                liveClient.runTurn(prompt, includeDeviceContext = false)
            } catch (_: CancellationException) {
                // Interrupted
            } finally {
                onTurnCompleted()
            }
        }
    }

    fun runRoutineDirect(routineId: Long) {
        cancelActiveTask()
        activeTaskJob = scope.launch {
            try {
                RoutineManager.ensureBuiltInRoutinesSeeded(repository)
                val target = repository.getAllRoutinesOnce().firstOrNull { it.id == routineId } ?: return@launch
                executeRoutineAndSpeak(target)
            } catch (_: CancellationException) {
                // Interrupted
            } finally {
                onTurnCompleted()
            }
        }
    }

    suspend fun speakPromptSync(instruction: String) {
        val config = configStore.current()
        if (config.apiKey.isBlank()) return
        liveClient.runTurn(instruction, includeDeviceContext = false)
    }

    private suspend fun runRealtimeOrFallback(
        userGoal: String,
        includeDeviceContext: Boolean,
        isStartupGreeting: Boolean,
    ) {
        val config = configStore.current()
        if (config.apiKey.isBlank()) {
            OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, "API key required in settings")
            return
        }

        if (includeDeviceContext) {
            RoutineManager.ensureBuiltInRoutinesSeeded(repository)
            val savedRoutines = repository.getAllRoutinesOnce()
            val matchedRoutine = RoutineManager.findMatchingRoutine(savedRoutines, userGoal)
            if (matchedRoutine != null) {
                executeRoutineAndSpeak(matchedRoutine)
                return
            }
        }

        OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, "Thinking...")

        val liveHandled = liveClient.runTurn(
            userSpeech = userGoal,
            includeDeviceContext = includeDeviceContext,
            isStartupGreeting = isStartupGreeting,
        )
        if (liveHandled) {
            return
        }

        runLightweightRestLoop(userGoal)
    }

    private suspend fun executeRoutineAndSpeak(routine: RoutineEntity) {
        val result = RoutineManager.executeRoutine(context, configStore, repository, routine)
        SessionMemoryManager.recordTurn(
            repository = repository,
            userSpeech = "Run routine: ${routine.name}",
            assistantReply = result.summaryLogs.joinToString("; "),
            executedTools = listOf("ran routine (${result.routineName})"),
        )
        OmniRuntimeState.updateVisualState(AgentVisualState.THINKING, "${result.routineName} complete")
        val config = configStore.current()
        if (config.apiKey.isNotBlank()) {
            liveClient.runTurn(result.speechPrompt, includeDeviceContext = false)
        }
        if (result.shouldSleepAfterSpeech) {
            onSleepRequested()
        }
    }

    private suspend fun runLightweightRestLoop(userGoal: String) {
        val config = configStore.current()
        val isAgentMode = config.appMode == OmniAppMode.AGENT
        val maxSteps = if (isAgentMode) MAX_AGENT_STEPS else MAX_STEPS
        val accessibility = OmniAccessibilityService.instance
        val history = mutableListOf<StepHistoryEntry>()
        var sendCount = 0
        val installedAppsSummary = InstalledAppsProvider.formatForPrompt(context)
        val lastSessionContext = SessionMemoryManager.formatLastSessionForPrompt(repository)

        if (isAgentMode) {
            SciFiAudioSynthesizer.startTaskLoop(context, SciFiTaskTrack.AGENT_MULTI_STEP, 18_000L)
            repository.saveOrUpdateCheckpoint(
                taskDescription = userGoal.take(80),
                planStepsJson = "Initializing 4-Agent Squad plan",
                currentStepIndex = 0,
                totalSteps = maxSteps,
                stopReason = "",
                isPaused = false,
                isCompleted = false,
            )
        }

        try {
            for (step in 1..maxSteps) {
                if (!scope.isActive) return

            if (isAgentMode) {
                OmniRuntimeState.updateAgentSquadState(
                    activeAgent = AgentSubAgentId.SPECTRA_VISION,
                    statusLabel = "SCANNING",
                    detail = "Step $step: reading UI tree",
                    isExecuting = true,
                )
            }

            // Sir's mid-task notes/questions arrive here, before the next decision.
            val notesNow = synchronized(steerNotes) {
                val drained = steerNotes.toList()
                steerNotes.clear()
                drained
            }
            for (note in notesNow) {
                history.add(
                    StepHistoryEntry(
                        stepNumber = step,
                        screenPackage = "mid-task",
                        actionSummary = "SIR MID-TASK NOTE: $note",
                        outcome = "NOTED",
                    )
                )
                OmniRuntimeState.appendSystemLog("STEER", note.take(120))
            }

            val snapshot = accessibility?.scanCurrentScreen()
            val result = restClient.decideNextAction(
                apiKey = config.apiKey,
                modelName = config.modelName,
                userGoal = userGoal,
                screenSnapshot = snapshot,
                installedAppsSummary = installedAppsSummary,
                history = history,
                lastSessionContext = lastSessionContext,
                appMode = config.appMode,
            )

            val action = result.getOrElse {
                OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, "Connection error")
                if (isAgentMode) {
                    repository.pauseActiveCheckpoint("নেটওয়ার্ক সংযোগ বিচ্ছিন্ন হওয়ায়")
                    OmniRuntimeState.resetAgentSquadToIdle("Connection interrupted")
                }
                return
            }

            if (action is AgentAction.Done) {
                OmniRuntimeState.updateLastReply(action.reply)
                OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, action.reply)
                if (isAgentMode) {
                    OmniRuntimeState.completeBlueprint()
                    OmniRuntimeState.setLiveActivity("কাজ সম্পন্ন: ${action.reply.take(80)}")
                    repository.completeActiveCheckpoint()
                    OmniRuntimeState.resetAgentSquadToIdle("Completed or awaiting Boss")
                }
                SessionMemoryManager.recordTurn(
                    repository = repository,
                    userSpeech = userGoal,
                    assistantReply = action.reply,
                    executedTools = history.map { it.actionSummary },
                )
                // REST fallback produced text only — speak it now (fire-and-forget via the
                // live voice) so the reply is HEARD, not just shown. A new turn/stop cancels it cleanly.
                if (config.apiKey.isNotBlank() && !liveClient.isSpeaking()) {
                    scope.launch {
                        runCatching {
                            speakPromptSync(
                                "Say this exact short reply to Mubarak Sir naturally, warmly and completely, then stop speaking: \"" + action.reply + "\""
                            )
                        }
                    }
                }
                return
            }

            if (isAgentMode) {
                OmniRuntimeState.updateAgentSquadState(
                    activeAgent = AgentSubAgentId.EXECUTOR_BOT,
                    statusLabel = "EXECUTING",
                    detail = "Step $step: ${describeAction(action)}",
                    isExecuting = true,
                )
            }

            // Exact-count guard: one instruction => send exactly once (AGENT allows one slack repeat).
            val isSendType = action is AgentAction.Type && action.submit
            val sendCap = if (isAgentMode) 2 else 1
            if (isSendType && sendCount >= sendCap) {
                val doneReply = "হয়ে গেছে Mubarak Sir, একবারই করে দিয়েছি!"
                OmniRuntimeState.updateLastReply(doneReply)
                OmniRuntimeState.updateVisualState(AgentVisualState.WAKE, doneReply)
                if (isAgentMode) {
                    repository.completeActiveCheckpoint()
                    OmniRuntimeState.resetAgentSquadToIdle("Completed or awaiting Boss")
                }
                SessionMemoryManager.recordTurn(
                    repository = repository,
                    userSpeech = userGoal,
                    assistantReply = doneReply,
                    executedTools = history.map { it.actionSummary },
                )
                return
            }

            val outcome = executeAction(action, accessibility)
            // Live mini-HUD feed: what is happening on screen, step by step.
            OmniRuntimeState.setLiveActivity(
                "Step $step: ${describeAction(action)} -> ${if (outcome) "SUCCESS" else "FAILED"}" +
                    (snapshot?.packageName?.let { "  •  $it" } ?: "")
            )
            if (isAgentMode) OmniRuntimeState.updateBlueprintProgress(step, maxSteps)
            if (isSendType && outcome) sendCount++
            history.add(
                StepHistoryEntry(
                    stepNumber = step,
                    screenPackage = snapshot?.packageName ?: "unknown",
                    actionSummary = describeAction(action),
                    outcome = if (outcome) "SUCCESS" else "FAILED",
                ),
            )

            if (isAgentMode) {
                repository.saveOrUpdateCheckpoint(
                    taskDescription = userGoal.take(80),
                    planStepsJson = history.joinToString(" | ") { "${it.stepNumber}.${it.actionSummary}" }.take(400),
                    currentStepIndex = step,
                    totalSteps = maxSteps,
                    stopReason = "",
                    isPaused = false,
                    isCompleted = false,
                )
            }

            if (action is AgentAction.SystemCommand && action.command.equals("END_CALL", ignoreCase = true)) {
                onSleepRequested()
                return
            }

                delay(if (isAgentMode) STEP_SETTLE_DELAY_MS else 350L)
            }
        } finally {
            if (isAgentMode) {
                SciFiAudioSynthesizer.stopWithFadeOut()
            }
        }
    }

    private suspend fun executeAction(
        action: AgentAction,
        accessibility: OmniAccessibilityService?,
    ): Boolean {
        return when (action) {
            is AgentAction.OpenApp -> {
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Opening ${action.packageName}...")
                openTargetApp(action.packageName, accessibility)
            }

            is AgentAction.Click -> {
                JarvisSoundEngine.playClickOrTypeBlip(context)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Tapping ${action.targetText}...")
                accessibility?.clickTarget(action.targetText, action.x, action.y) ?: false
            }

            is AgentAction.Type -> {
                JarvisSoundEngine.playClickOrTypeBlip(context)
                SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.TYPING_INPUT, 850L)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Typing...")
                accessibility?.typeIntoTarget(action.targetText, action.inputText, action.submit)
                    ?: false
            }

            is AgentAction.Scroll -> {
                JarvisSoundEngine.playScrollOrNavGlide(context)
                SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.SCROLL_NAV, 650L)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Scrolling ${action.direction}...")
                accessibility?.scrollScreen(action.direction) ?: false
            }

            is AgentAction.SystemCommand -> {
                JarvisSoundEngine.playScrollOrNavGlide(context)
                SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.SCROLL_NAV, 650L)
                OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "System: ${action.command}...")
                if (action.command.equals("END_CALL", ignoreCase = true)) {
                    CallController.endActiveCall(context)
                } else {
                    accessibility?.executeSystemCommand(action.command) ?: false
                }
            }

            is AgentAction.Done -> true
        }
    }

    private fun openTargetApp(
        target: String,
        accessibility: OmniAccessibilityService?,
    ): Boolean {
        JarvisSoundEngine.playOpenAppPortal(context)
        val lower = target.lowercase()
        when {
            lower.contains("youtube") || lower.contains("music") || lower.contains("spotify") || lower.contains("video") -> {
                SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.MEDIA_YOUTUBE, 1500L)
            }

            lower.contains("whatsapp") || lower.contains("imo") -> {
                SciFiAudioSynthesizer.playActionBurst(context, SciFiTaskTrack.MESSAGING_WHATSAPP_IMO, 1600L)
            }
        }
        return if (accessibility != null) {
            accessibility.openApp(target)
        } else {
            val pkg = InstalledAppsProvider.resolvePackageName(context, target) ?: return false
            val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent); true }.getOrDefault(false)
        }
    }

    private fun describeAction(action: AgentAction): String = when (action) {
        is AgentAction.OpenApp -> "OPEN_APP(${action.packageName})"
        is AgentAction.Click -> "CLICK(${action.targetText.ifBlank { "${action.x},${action.y}" }})"
        is AgentAction.Type -> "TYPE(${action.inputText.take(20)})"
        is AgentAction.Scroll -> "SCROLL(${action.direction})"
        is AgentAction.SystemCommand -> "SYSTEM(${action.command})"
        is AgentAction.Done -> "DONE"
    }

    companion object {
        private const val MAX_STEPS = 10
        private const val MAX_AGENT_STEPS = 20
        private const val STEP_SETTLE_DELAY_MS = 550L
    }
}
