package com.example.data.local

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ConversationTurn(
    val userSpeech: String,
    val assistantReply: String = "",
    val executedTools: List<String> = emptyList(),
    val timestampMillis: Long = System.currentTimeMillis(),
)

object SessionMemoryManager {

    private const val SLOT_LAST_COMPLETED = 1
    private const val SLOT_IN_PROGRESS_BUFFER = 2
    private const val MAX_SAVED_TURNS = 10
    private const val PREFS_GREETING_HISTORY = "omni_greeting_history"
    private const val KEY_RECENT_GREETINGS = "recent_greetings_json"
    private const val MAX_GREETING_HISTORY = 5

    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private val turnsLock = Any()

    private val currentTurns = ArrayDeque<ConversationTurn>(MAX_SAVED_TURNS + 2)

    @Volatile
    private var cachedLastCompleted: SessionSnapshotEntity? = null

    fun recordRecentGreeting(context: Context, openingLine: String) {
        val clean = openingLine.replace(Regex("\\s+"), " ").trim().take(200)
        if (clean.isBlank()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_GREETING_HISTORY, Context.MODE_PRIVATE)
        val existing = getRecentGreetings(context).toMutableList()
        existing.removeAll { it.equals(clean, ignoreCase = true) }
        existing.add(clean)
        while (existing.size > MAX_GREETING_HISTORY) {
            existing.removeAt(0)
        }
        val arr = JSONArray()
        existing.forEach { arr.put(it) }
        prefs.edit().putString(KEY_RECENT_GREETINGS, arr.toString()).apply()
    }

    fun getRecentGreetings(context: Context): List<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_GREETING_HISTORY, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECENT_GREETINGS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Prepares a new session: promotes any leftover unfinalized active-session buffer (e.g. from OS kill)
     * into SLOT_LAST_COMPLETED, loads the previous completed session for startup greeting/recall,
     * and clears the in-memory active turn buffer.
     */
    suspend fun onSessionStarting(repository: OmniRepository): SessionSnapshotEntity? {
        return ioMutex.withLock {
            val pendingSnapshot = synchronized(turnsLock) {
                if (currentTurns.isNotEmpty()) {
                    val copy = currentTurns.toList()
                    currentTurns.clear()
                    copy
                } else {
                    emptyList()
                }
            }

            if (pendingSnapshot.isNotEmpty()) {
                val finalized = buildSnapshotEntity(SLOT_LAST_COMPLETED, pendingSnapshot)
                repository.upsertSessionSnapshot(finalized)
                repository.deleteSessionSnapshot(SLOT_IN_PROGRESS_BUFFER)
                cachedLastCompleted = finalized
            } else {
                val leftoverBuffer = repository.getSessionSnapshot(SLOT_IN_PROGRESS_BUFFER)
                if (leftoverBuffer != null && leftoverBuffer.turnCount > 0) {
                    val promoted = leftoverBuffer.copy(slotId = SLOT_LAST_COMPLETED)
                    repository.upsertSessionSnapshot(promoted)
                    repository.deleteSessionSnapshot(SLOT_IN_PROGRESS_BUFFER)
                    cachedLastCompleted = promoted
                } else {
                    cachedLastCompleted = repository.getSessionSnapshot(SLOT_LAST_COMPLETED)
                }
            }
            cachedLastCompleted
        }
    }

    /**
     * Records a real user-Omni conversation turn (keeps the last 10 turns) and checkpoints it
     * immediately to SLOT_IN_PROGRESS_BUFFER so unexpected app kills never lose context.
     */
    fun recordTurn(
        repository: OmniRepository,
        userSpeech: String,
        assistantReply: String = "",
        executedTools: List<String> = emptyList(),
    ) {
        val cleanUser = userSpeech.trim()
        if (!isRecordableUserTurn(cleanUser)) return

        val turn = ConversationTurn(
            userSpeech = cleanUser.take(280),
            assistantReply = assistantReply.trim().take(360),
            executedTools = executedTools.distinct().take(6),
            timestampMillis = System.currentTimeMillis(),
        )

        val snapshotList = synchronized(turnsLock) {
            currentTurns.addLast(turn)
            while (currentTurns.size > MAX_SAVED_TURNS) {
                currentTurns.removeFirst()
            }
            currentTurns.toList()
        }

        persistScope.launch {
            ioMutex.withLock {
                val bufferSnapshot = buildSnapshotEntity(SLOT_IN_PROGRESS_BUFFER, snapshotList)
                repository.upsertSessionSnapshot(bufferSnapshot)
            }
        }
    }

    /**
     * Finalizes the active session (e.g. on "Stop"/"Bondho how", app minimize, or app close):
     * persists the last 5-10 turns, a 1-sentence recap of the last topic/task, and timestamp.
     * Safe to call multiple times; leaves prior saved session intact if current session had no turns.
     */
    fun finalizeCurrentSessionAsync(repository: OmniRepository) {
        val turnsSnapshot = synchronized(turnsLock) {
            if (currentTurns.isEmpty()) {
                emptyList()
            } else {
                val copy = currentTurns.toList()
                currentTurns.clear()
                copy
            }
        }

        persistScope.launch {
            ioMutex.withLock {
                if (turnsSnapshot.isNotEmpty()) {
                    val completed = buildSnapshotEntity(SLOT_LAST_COMPLETED, turnsSnapshot)
                    repository.upsertSessionSnapshot(completed)
                    repository.deleteSessionSnapshot(SLOT_IN_PROGRESS_BUFFER)
                    cachedLastCompleted = completed
                } else {
                    val leftoverBuffer = repository.getSessionSnapshot(SLOT_IN_PROGRESS_BUFFER)
                    if (leftoverBuffer != null && leftoverBuffer.turnCount > 0) {
                        val completed = leftoverBuffer.copy(slotId = SLOT_LAST_COMPLETED)
                        repository.upsertSessionSnapshot(completed)
                        repository.deleteSessionSnapshot(SLOT_IN_PROGRESS_BUFFER)
                        cachedLastCompleted = completed
                    }
                }
            }
        }
    }

    suspend fun getLastCompletedSession(repository: OmniRepository): SessionSnapshotEntity? {
        cachedLastCompleted?.let { return it }
        return ioMutex.withLock {
            val loaded = repository.getSessionSnapshot(SLOT_LAST_COMPLETED)
            cachedLastCompleted = loaded
            loaded
        }
    }

    fun getCachedLastSession(): SessionSnapshotEntity? = cachedLastCompleted

    suspend fun formatLastSessionForPrompt(repository: OmniRepository): String {
        val snapshot = getLastCompletedSession(repository)
        return formatSnapshotForPrompt(snapshot)
    }

    fun formatSnapshotForPrompt(snapshot: SessionSnapshotEntity?): String {
        if (snapshot == null || snapshot.turnCount <= 0) {
            return "Last Conversation Context: (First session — no previous conversation history yet)"
        }
        val turns = parseTurnsJson(snapshot.turnsJson)
        val savedAtText = formatTimestamp(snapshot.savedAtMillis)
        val relativeAge = formatRelativeTime(snapshot.savedAtMillis)

        return buildString {
            append("Last Saved Session (").append(savedAtText).append(" • ").append(relativeAge).append("):\n")
            append("- Previous Context Note: ").append(snapshot.summary).append('\n')
            append("- Last Topic/Task: ").append(snapshot.lastTopic).append('\n')
            if (turns.isNotEmpty()) {
                append("- Last ").append(turns.size).append(" Conversation Turns (oldest -> newest):\n")
                turns.forEachIndexed { idx, turn ->
                    append("  ").append(idx + 1).append(". Mubarak Sir: \"").append(turn.userSpeech).append("\"")
                    if (turn.executedTools.isNotEmpty()) {
                        append(" | Actions: ").append(turn.executedTools.joinToString(", "))
                    }
                    if (turn.assistantReply.isNotBlank()) {
                        append(" | Omni: \"").append(turn.assistantReply).append("\"")
                    }
                    append('\n')
                }
            }
        }.trimEnd()
    }

    fun buildStartupGreetingInstruction(
        context: Context,
        isAutoLaunch: Boolean,
        lastSession: SessionSnapshotEntity?,
    ): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val timeOfDay = when (hour) {
            in 5..11 -> "Morning (সকাল)"
            in 12..16 -> "Afternoon (দুপুর/বিকাল)"
            in 17..20 -> "Evening (সন্ধ্যা)"
            else -> "Night (রাত)"
        }
        val recentGreetings = getRecentGreetings(context)
        val avoidBlock = if (recentGreetings.isNotEmpty()) {
            buildString {
                append("RECENT OPENINGS ALREADY USED (NEVER repeat any of these verbatim — craft a completely fresh opening):\n")
                recentGreetings.forEach { append("- \"").append(it).append("\"\n") }
            }.trimEnd()
        } else {
            ""
        }

        if (lastSession == null || lastSession.turnCount <= 0 || lastSession.summary.isBlank()) {
            val triggerDesc = if (isAutoLaunch) "just opened the app" else "just woke you up"
            return """
                Mubarak Sir $triggerDesc. Local time of day: $timeOfDay.
                $avoidBlock

                FRESH LAUNCH GREETING RULES:
                - Address the user strictly as "Mubarak Sir" in 1–2 warm, witty, 100% human-like JARVIS / Stonic AI / Archer AI sentences (natural Bengali, Banglish, or English).
                - Invent a brand-new, creative opening line (never robotic or repetitive), acknowledge the time of day naturally, and ask what Mubarak Sir wants to tackle right now.
                - STRICT RULE: NEVER call yourself a language model/AI bot and NEVER use the word "summary", "সামারি", or "আগের কথার সারসংক্ষেপ".
            """.trimIndent()
        }

        val relativeAge = formatRelativeTime(lastSession.savedAtMillis)
        val recentTurnsSnippet = parseTurnsJson(lastSession.turnsJson)
            .takeLast(3)
            .joinToString(" -> ") { turn ->
                val actionHint = if (turn.executedTools.isNotEmpty()) " [${turn.executedTools.joinToString(",")}]" else ""
                "\"${turn.userSpeech.take(70)}\"$actionHint"
            }

        val eventVerb = if (isAutoLaunch) "just launched the app" else "just woke you up"
        return """
            Mubarak Sir $eventVerb ($relativeAge after your previous conversation). Local time of day: $timeOfDay.
            PREVIOUS CONVERSATION CONTEXT TO WEAVE IN ORGANICALLY:
            - Context Note: ${lastSession.summary}
            - Last Topic/Task: ${lastSession.lastTopic}
            - Recent Turns: $recentTurnsSnippet
            $avoidBlock

            DYNAMIC LAUNCH GREETING RULES:
            - Address the user strictly as "Mubarak Sir".
            - Speak in 1–2 super-natural, witty, warm, human-like JARVIS / Stonic AI / Archer AI sentences (in natural Bengali, Banglish, or English matching Mubarak Sir's usual style).
            - Craft a completely FRESH opening line (never repeat earlier openings) and organically mention/follow up on what Mubarak Sir was last working on or talking about above!
            - STRICT RULE: NEVER say the word "summary", "সামারি", or "আগের কথার সারসংক্ষেপ" — bring up the previous topic smoothly like a sharp human executive assistant!
            - Example vibe only (adapt strictly to the real context above without inventing fake names):
              "শুভ সকাল Mubarak Sir! গতকাল আপনি রাহুলকে মেসেজ পাঠানোর কথা বলছিলেন, আজ কি ওটা নিয়ে কিছু করবেন নাকি নতুন কোনো প্ল্যান আছে?"
        """.trimIndent()
    }

    private fun buildSnapshotEntity(
        slotId: Int,
        turns: List<ConversationTurn>,
    ): SessionSnapshotEntity {
        val trimmed = turns.takeLast(MAX_SAVED_TURNS)
        val lastTurn = trimmed.last()
        val lastTopic = extractTopic(trimmed)
        val recap = buildOneSentenceRecap(trimmed, lastTopic)
        val turnsJson = serializeTurnsJson(trimmed)
        return SessionSnapshotEntity(
            slotId = slotId,
            summary = recap,
            lastTopic = lastTopic,
            turnsJson = turnsJson,
            turnCount = trimmed.size,
            savedAtMillis = lastTurn.timestampMillis,
        )
    }

    private fun extractTopic(turns: List<ConversationTurn>): String {
        val lastTurn = turns.lastOrNull() ?: return "General Conversation"
        val toolLabels = turns.takeLast(3).flatMap { it.executedTools }.distinct()
        val userSnippet = lastTurn.userSpeech
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(56)
        return when {
            toolLabels.isNotEmpty() && userSnippet.isNotBlank() ->
                "$userSnippet (${toolLabels.take(2).joinToString(", ")})"
            userSnippet.isNotBlank() -> userSnippet
            toolLabels.isNotEmpty() -> toolLabels.take(2).joinToString(", ")
            else -> "Voice Conversation"
        }
    }

    private fun buildOneSentenceRecap(
        turns: List<ConversationTurn>,
        lastTopic: String,
    ): String {
        val lastTurn = turns.last()
        val firstTurn = turns.first()
        val toolsRecent = turns.takeLast(3).flatMap { it.executedTools }.distinct()
        val actionText = if (toolsRecent.isNotEmpty()) {
            " with Omni executing ${toolsRecent.take(3).joinToString(", ")}"
        } else {
            ""
        }
        val replyHint = if (lastTurn.assistantReply.isNotBlank()) {
            " (Omni replied: \"${lastTurn.assistantReply.take(80)}\")"
        } else {
            ""
        }

        return if (turns.size <= 1) {
            "Last conversation ($lastTopic): Mubarak Sir said \"${lastTurn.userSpeech.take(100)}\"$actionText$replyHint."
        } else {
            "Across ${turns.size} turns, Mubarak Sir moved from \"${firstTurn.userSpeech.take(60)}\" to \"${lastTurn.userSpeech.take(90)}\"$actionText$replyHint."
        }
    }

    private fun serializeTurnsJson(turns: List<ConversationTurn>): String {
        val arr = JSONArray()
        for (turn in turns) {
            val toolsArr = JSONArray()
            turn.executedTools.forEach { toolsArr.put(it) }
            arr.put(
                JSONObject()
                    .put("user", turn.userSpeech)
                    .put("assistant", turn.assistantReply)
                    .put("tools", toolsArr)
                    .put("ts", turn.timestampMillis),
            )
        }
        return arr.toString()
    }

    internal fun parseTurnsJson(raw: String): List<ConversationTurn> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val user = obj.optString("user").trim()
                    if (user.isBlank()) continue
                    val assistant = obj.optString("assistant").trim()
                    val toolsArr = obj.optJSONArray("tools")
                    val tools = buildList {
                        if (toolsArr != null) {
                            for (j in 0 until toolsArr.length()) {
                                val t = toolsArr.optString(j).trim()
                                if (t.isNotEmpty()) add(t)
                            }
                        }
                    }
                    val ts = obj.optLong("ts", System.currentTimeMillis())
                    add(ConversationTurn(user, assistant, tools, ts))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun isRecordableUserTurn(text: String): Boolean {
        if (text.isBlank()) return false
        val prefixesToSkip = listOf(
            "ALARM WAKE-UP CALL",
            "SELF-WAKING REMINDER",
            "WEATHER SENTINEL ALERT",
            "PROACTIVE SYSTEM ALERT",
            "Boss just launched Omni",
            "Boss just woke you up",
            "Boss responded to your wake-up alarm",
            "Mubarak Sir just",
            "Mubarak Sir responded",
        )
        return prefixesToSkip.none { text.startsWith(it, ignoreCase = false) }
    }

    private fun formatTimestamp(millis: Long): String {
        if (millis <= 0L) return "Unknown time"
        return SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(millis))
    }

    private fun formatRelativeTime(millis: Long): String {
        if (millis <= 0L) return "recently"
        val diffMs = (System.currentTimeMillis() - millis).coerceAtLeast(0L)
        val minutes = diffMs / 60_000L
        val hours = minutes / 60L
        val days = hours / 24L
        return when {
            minutes < 1L -> "just now"
            minutes < 60L -> "$minutes min ago"
            hours < 24L -> "$hours hr ago"
            days == 1L -> "yesterday"
            else -> "$days days ago"
        }
    }
}
