package com.example.agent

import com.example.data.OmniColorTheme
import com.example.overlay.HologramAnimationController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AgentVisualState {
    SLEEP,
    WAKE,
    LISTENING,
    THINKING,
    EXECUTING,
    SPEAKING,
}

enum class UserMood(val id: String, val displayLabel: String) {
    NEUTRAL("NEUTRAL", "Neutral"),
    SAD_STRESSED("SAD_STRESSED", "Stressed / Sad"),
    ANGRY_FRUSTRATED("ANGRY_FRUSTRATED", "Frustrated"),
    HAPPY_EXCITED("HAPPY_EXCITED", "Upbeat / Happy");

    companion object {
        fun fromId(raw: String?): UserMood {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.id == clean } ?: NEUTRAL
        }
    }
}

sealed class AgentAction {
    data class OpenApp(val packageName: String) : AgentAction()

    data class Click(
        val targetText: String = "",
        val x: Int = 0,
        val y: Int = 0,
    ) : AgentAction()

    data class Type(
        val targetText: String = "",
        val inputText: String,
        val submit: Boolean = true,
    ) : AgentAction()

    data class Scroll(val direction: String) : AgentAction()

    data class SystemCommand(val command: String) : AgentAction()

    data class Done(val reply: String) : AgentAction()
}

data class UiNodeInfo(
    val index: Int,
    val className: String,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val centerX: Int,
    val centerY: Int,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val checked: Boolean,
    val focused: Boolean,
)

data class ScreenSnapshot(
    val packageName: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val nodes: List<UiNodeInfo>,
) {
    /**
     * Ultra-compact < 2KB UI payload for sub-500ms Gemini Live inference.
     */
    fun toCompactPromptSummary(): String {
        val sb = StringBuilder(1024)
        sb.append("Pkg:").append(packageName.ifBlank { "unknown" })
            .append(" Res:").append(screenWidth).append('x').append(screenHeight).append('\n')
        if (nodes.isEmpty()) {
            sb.append("UI:(empty)")
            return sb.toString()
        }
        val maxBytes = 1850
        for (n in nodes) {
            if (sb.length >= maxBytes) break
            val label = n.text.ifBlank { n.contentDescription }.ifBlank { n.viewId }.take(40)
            if (label.isBlank() && !n.editable && !n.clickable) continue
            sb.append('#').append(n.index)
                .append('[').append(n.className.take(10)).append(']')
            if (label.isNotBlank()) sb.append('"').append(label).append('"')
            sb.append('@').append(n.centerX).append(',').append(n.centerY)
            if (n.editable) sb.append('*')
            if (n.clickable) sb.append('+')
            sb.append('\n')
        }
        return sb.toString()
    }

    fun toPromptSummary(): String = toCompactPromptSummary()
}

data class StepHistoryEntry(
    val stepNumber: Int,
    val screenPackage: String,
    val actionSummary: String,
    val outcome: String,
)

enum class AgentSubAgentId {
    NEXUS_PLANNER,
    SPECTRA_VISION,
    EXECUTOR_BOT,
    GUARDIAN_CORE,
}

data class AgentSubAgentStatus(
    val id: AgentSubAgentId,
    val codeName: String,
    val roleLabel: String,
    val statusLabel: String,
    val detail: String,
    val isActive: Boolean = false,
)

fun defaultAgentSquadStates(): List<AgentSubAgentStatus> = listOf(
    AgentSubAgentStatus(
        id = AgentSubAgentId.NEXUS_PLANNER,
        codeName = "NEXUS-PLANNER",
        roleLabel = "Goal & Step Planner",
        statusLabel = "STANDBY",
        detail = "Ready to break goals into steps",
        isActive = false,
    ),
    AgentSubAgentStatus(
        id = AgentSubAgentId.SPECTRA_VISION,
        codeName = "SPECTRA-VISION",
        roleLabel = "Screen & UI Scanner",
        statusLabel = "STANDBY",
        detail = "Accessibility & Vision ready",
        isActive = false,
    ),
    AgentSubAgentStatus(
        id = AgentSubAgentId.EXECUTOR_BOT,
        codeName = "EXECUTOR-BOT",
        roleLabel = "Multi-Step Actor",
        statusLabel = "STANDBY",
        detail = "Awaiting Boss permission",
        isActive = false,
    ),
    AgentSubAgentStatus(
        id = AgentSubAgentId.GUARDIAN_CORE,
        codeName = "GUARDIAN-CORE",
        roleLabel = "Safety & Checkpoint",
        statusLabel = "ACTIVE",
        detail = "Auto-checkpoint & safety lock armed",
        isActive = true,
    ),
)

data class OmniRuntimeStatus(
    val isServiceRunning: Boolean = false,
    val isMicMuted: Boolean = false,
    val isFloatHudVisible: Boolean = false,
    val visualState: AgentVisualState = AgentVisualState.SLEEP,
    val audioLevel: Float = 0f,
    val lastHeardText: String = "",
    val lastSpokenReply: String = "",
    val currentStatusNote: String = "Standby",
    val isAlarmLoopActive: Boolean = false,
    val hasAlarmLoopEverStarted: Boolean = false,
    val activeAlarmReason: String = "",
    val detectedMood: UserMood = UserMood.NEUTRAL,
    val moodColorOverride: OmniColorTheme? = null,
    val isFrontCameraActive: Boolean = false,
    val cameraOpenRequestSeq: Long = 0L,
    val isAgentTaskExecuting: Boolean = false,
    val agentSquadStates: List<AgentSubAgentStatus> = defaultAgentSquadStates(),
)

object OmniRuntimeState {
    private val _status = MutableStateFlow(OmniRuntimeStatus())
    val status: StateFlow<OmniRuntimeStatus> = _status.asStateFlow()

    fun updateServiceRunning(running: Boolean) {
        val nextState = if (running) _status.value.visualState else AgentVisualState.SLEEP
        _status.update {
            it.copy(
                isServiceRunning = running,
                isMicMuted = if (running) it.isMicMuted else false,
                visualState = nextState,
                audioLevel = if (running) it.audioLevel else 0f,
                currentStatusNote = if (running) it.currentStatusNote else "Offline",
                isAlarmLoopActive = if (running) it.isAlarmLoopActive else false,
                detectedMood = if (running) it.detectedMood else UserMood.NEUTRAL,
                moodColorOverride = if (running) it.moodColorOverride else null,
            )
        }
        appendSystemLog("CORE", if (running) "OMNI AI Core activated" else "OMNI AI Core standby (0% drain)")
        HologramAnimationController.onVisualStateChanged(nextState)
    }

    fun updateMicMuted(muted: Boolean) {
        _status.update {
            it.copy(
                isMicMuted = muted,
                currentStatusNote = if (muted) "Mic Muted" else "Listening...",
            )
        }
        appendSystemLog("VOICE", if (muted) "Mic muted" else "Mic unmuted")
    }

    fun updateFloatHudVisible(visible: Boolean) {
        _status.update { it.copy(isFloatHudVisible = visible) }
        appendSystemLog("HUD", if (visible) "Floating Voice HUD active" else "Floating Voice HUD closed")
    }

    fun resetSessionTranscripts() {
        _status.update {
            it.copy(
                lastHeardText = "",
                lastSpokenReply = "",
                currentStatusNote = "Fresh session ready",
            )
        }
        _chatMessages.value = emptyList()
        appendSystemLog("CORE", "Session restarted for Mubarak Sir")
    }

    fun updateVisualState(state: AgentVisualState, note: String? = null) {
        _status.update {
            it.copy(
                visualState = state,
                currentStatusNote = note ?: it.currentStatusNote,
                audioLevel = if (state == AgentVisualState.SLEEP) 0f else it.audioLevel,
            )
        }
        HologramAnimationController.onVisualStateChanged(state)
    }

    fun updateAudioLevel(level: Float) {
        _status.update { it.copy(audioLevel = level.coerceIn(0f, 1f)) }
    }

    fun updateLastHeard(text: String) {
        _status.update { it.copy(lastHeardText = text) }
        appendChatMessage(ChatSender.YOU, text)
        appendSystemLog("VOICE", "You: $text")
    }

    fun updateLastReply(reply: String) {
        _status.update { it.copy(lastSpokenReply = reply) }
        appendChatMessage(ChatSender.ARCHER, reply)
        appendSystemLog("OMNI", reply)
    }

    /** Live streaming bubble: updates the in-progress entry instead of stacking duplicates. */
    fun updateStreamingText(sender: ChatSender, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        _chatMessages.update { list ->
            val last = list.lastOrNull()
            if (last != null && last.id == streamingEntryId && last.sender == sender) {
                list.dropLast(1) + last.copy(text = clean)
            } else {
                val entry = ChatMessageEntry(sender = sender, text = clean)
                streamingEntryId = entry.id
                (list + entry).takeLast(80)
            }
        }
        if (sender == ChatSender.ARCHER) {
            _status.update { it.copy(lastSpokenReply = clean) }
        } else {
            _status.update { it.copy(lastHeardText = clean) }
        }
    }

    /** Finalize a streamed bubble with the authoritative final text (no duplicate bubble). */
    fun completeStreamingText(sender: ChatSender, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            streamingEntryId = -1L
            return
        }
        _chatMessages.update { list ->
            val last = list.lastOrNull()
            if (last != null && last.id == streamingEntryId && last.sender == sender) {
                list.dropLast(1) + last.copy(text = clean)
            } else {
                (list + ChatMessageEntry(sender = sender, text = clean)).takeLast(80)
            }
        }
        streamingEntryId = -1L
        if (sender == ChatSender.ARCHER) {
            _status.update { it.copy(lastSpokenReply = clean) }
            appendSystemLog("OMNI", clean)
        } else {
            _status.update { it.copy(lastHeardText = clean) }
            appendSystemLog("VOICE", "You: $clean")
        }
    }

    fun updateAlarmLoopState(active: Boolean, reason: String = "") {
        _status.update {
            it.copy(
                isAlarmLoopActive = active,
                hasAlarmLoopEverStarted = it.hasAlarmLoopEverStarted || active,
                activeAlarmReason = if (active) reason else "",
            )
        }
    }

    fun updateDetectedMood(mood: UserMood) {
        val overrideTheme = when (mood) {
            UserMood.SAD_STRESSED -> OmniColorTheme.EMERALD_MATRIX
            UserMood.ANGRY_FRUSTRATED -> OmniColorTheme.JARVIS_CYAN
            UserMood.HAPPY_EXCITED -> OmniColorTheme.STARK_GOLD
            UserMood.NEUTRAL -> null
        }
        _status.update {
            it.copy(
                detectedMood = mood,
                moodColorOverride = overrideTheme,
            )
        }
    }

    fun updateCameraLens(useFront: Boolean) {
        _status.update { it.copy(isFrontCameraActive = useFront) }
        appendSystemLog("VISION", if (useFront) "Switched to Front (Selfie) Camera" else "Switched to Back (Rear) Camera")
    }

    fun requestOpenLiveCamera(useFront: Boolean) {
        _status.update {
            it.copy(
                isFrontCameraActive = useFront,
                cameraOpenRequestSeq = it.cameraOpenRequestSeq + 1L,
            )
        }
        appendSystemLog("VISION", if (useFront) "Opening Front (Selfie) Camera" else "Opening Back (Rear) Camera")
    }

    fun updateAgentSquadState(
        activeAgent: AgentSubAgentId?,
        statusLabel: String,
        detail: String,
        isExecuting: Boolean = true,
    ) {
        _status.update { current ->
            val updatedList = current.agentSquadStates.map { agent ->
                when {
                    agent.id == activeAgent -> agent.copy(
                        statusLabel = statusLabel,
                        detail = detail,
                        isActive = true,
                    )
                    agent.id == AgentSubAgentId.GUARDIAN_CORE -> agent.copy(
                        statusLabel = if (isExecuting) "GUARDING" else "ACTIVE",
                        detail = if (isExecuting) "Listening for Boss stop override" else "Permissions & Room save ready",
                        isActive = true,
                    )
                    else -> agent.copy(
                        statusLabel = "STANDBY",
                        isActive = false,
                    )
                }
            }
            current.copy(
                isAgentTaskExecuting = isExecuting,
                agentSquadStates = updatedList,
            )
        }
    }

    fun resetAgentSquadToIdle(note: String = "Awaiting Boss permission") {
        _status.update { current ->
            current.copy(
                isAgentTaskExecuting = false,
                agentSquadStates = defaultAgentSquadStates().map {
                    if (it.id == AgentSubAgentId.EXECUTOR_BOT) it.copy(detail = note) else it
                },
            )
        }
    }

    fun detectCameraSwitchIntent(text: String): Boolean? {
        val norm = text.trim().lowercase()
        if (norm.isEmpty()) return null
        val mentionsCamera = norm.contains("camera") || norm.contains("ক্যামেরা") ||
            norm.contains("selfie") || norm.contains("সেলফি") || norm.contains("cam")
        if (!mentionsCamera) return null

        val wantsFront = norm.contains("front") || norm.contains("selfie") ||
            norm.contains("সামনের") || norm.contains("সামনে") || norm.contains("সেলফি")
        if (wantsFront) return true

        val wantsBack = norm.contains("back") || norm.contains("rear") ||
            norm.contains("পিছনের") || norm.contains("পিছনে") || norm.contains("পেছনের") || norm.contains("পেছনে")
        if (wantsBack) return false

        return null
    }

    fun isAgentStopOverrideCommand(text: String): Boolean {
        val norm = text.trim().lowercase()
        if (norm.isEmpty()) return false
        val triggers = listOf(
            "স্টপ করো", "স্টপ কর", "থামো", "থাম", "এটা করো না", "এটা করিস না", "বন্ধ করো",
            "কাজ বন্ধ", "থামিয়ে দাও", "stop koro", "eta koro na", "thamo",
            "stop task", "pause task", "cancel task", "abort task", "halt",
            "stop it", "don't do it", "do not do it", "stop",
        )
        return triggers.any { phrase ->
            if (phrase == "stop") {
                norm == "stop" || norm.startsWith("stop ") || norm.endsWith(" stop") || norm.contains(" stop ")
            } else {
                norm.contains(phrase)
            }
        }
    }

    fun isAgentResumeConfirmCommand(text: String): Boolean {
        val norm = text.trim().lowercase()
        val yesTriggers = listOf(
            "হ্যাঁ", "হাঁ", "শুরু করো", "চালিয়ে যাও", "ওই জায়গা থেকেই", "আগের কাজ",
            "yes", "resume", "continue", "proceed", "go ahead", "ha", "shuru koro",
        )
        return yesTriggers.any { norm.contains(it) }
    }

    fun isAgentResumeDeclineCommand(text: String): Boolean {
        val norm = text.trim().lowercase()
        val noTriggers = listOf(
            "না", "নতুন কাজ", "বাদ দাও", "দরকার নেই", "no", "new task", "cancel", "discard", "skip",
        )
        return noTriggers.any { norm == it || norm.contains(it) }
    }

    @Volatile
    private var streamingEntryId: Long = -1L

    private val _chatMessages = MutableStateFlow<List<ChatMessageEntry>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessageEntry>> = _chatMessages.asStateFlow()

    private val _systemLogs = MutableStateFlow<List<SystemLogEntry>>(emptyList())
    val systemLogs: StateFlow<List<SystemLogEntry>> = _systemLogs.asStateFlow()

    fun appendChatMessage(sender: ChatSender, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        _chatMessages.update { list ->
            val last = list.lastOrNull()
            if (last != null && last.sender == sender && last.text == clean &&
                (System.currentTimeMillis() - last.timestampMillis) < 2500L
            ) {
                list
            } else {
                (list + ChatMessageEntry(sender = sender, text = clean)).takeLast(80)
            }
        }
    }

    fun appendSystemLog(category: String, message: String) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        _systemLogs.update { list ->
            (list + SystemLogEntry(category = category.uppercase(), message = clean)).takeLast(120)
        }
    }

    fun clearSystemLogs() {
        _systemLogs.value = emptyList()
    }
}

enum class ChatSender {
    ARCHER,
    YOU,
}

data class ChatMessageEntry(
    val id: Long = System.nanoTime(),
    val sender: ChatSender,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class SystemLogEntry(
    val id: Long = System.nanoTime(),
    val category: String,
    val message: String,
    val timestampMillis: Long = System.currentTimeMillis(),
)
