package com.example.agent

import android.content.Context
import com.example.data.HologramStyle
import com.example.data.HologramVisualMode
import com.example.data.OmniColorTheme
import com.example.data.SecureConfigStore
import com.example.data.local.OmniRepository
import com.example.data.local.RoutineEntity
import com.example.service.OmniAccessibilityService
import com.example.service.SystemActionController
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class RoutineStepType(val id: String, val label: String) {
    BRIGHTNESS("BRIGHTNESS", "Brightness"),
    DND("DND", "Do Not Disturb"),
    SILENT_MODE("SILENT_MODE", "Silent Mode"),
    VOLUME_BOOST("VOLUME_BOOST", "Volume"),
    WIFI("WIFI", "Wi-Fi"),
    NETWORK_CHECK("NETWORK_CHECK", "Network Check"),
    CHECK_MORNING_ALARM("CHECK_MORNING_ALARM", "Morning Alarm Check"),
    CLEAR_MEMORY("CLEAR_MEMORY", "Clear RAM"),
    SET_THEME("SET_THEME", "Hologram Theme"),
    OPEN_APP("OPEN_APP", "Open App"),
    SPEAK_BRIEFING("SPEAK_BRIEFING", "Jarvis Briefing"),
    SLEEP_OMNI("SLEEP_OMNI", "Sleep Mode");

    companion object {
        fun fromId(raw: String?): RoutineStepType? {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.id == clean }
        }
    }
}

data class RoutineStep(
    val type: RoutineStepType,
    val params: Map<String, String> = emptyMap(),
) {
    fun toDisplayChip(): String = when (type) {
        RoutineStepType.BRIGHTNESS -> "Brightness ${params["percent"] ?: "50"}%"
        RoutineStepType.DND -> if (params["enabled"]?.toBooleanStrictOrNull() != false) "DND ON" else "DND OFF"
        RoutineStepType.SILENT_MODE -> if (params["silent"]?.toBooleanStrictOrNull() != false) "Silent ON" else "Ringer Normal"
        RoutineStepType.VOLUME_BOOST -> "Volume ${params["percent"] ?: "100"}%"
        RoutineStepType.WIFI -> if (params["enabled"]?.toBooleanStrictOrNull() == true) "Wi-Fi ON" else "Wi-Fi OFF"
        RoutineStepType.NETWORK_CHECK -> "Wi-Fi/Data Check"
        RoutineStepType.CHECK_MORNING_ALARM -> "Check Morning Alarm"
        RoutineStepType.CLEAR_MEMORY -> "Clear Background RAM"
        RoutineStepType.SET_THEME -> {
            val theme = OmniColorTheme.fromId(params["theme_id"]).displayName
            "Theme: $theme"
        }
        RoutineStepType.OPEN_APP -> "Open ${params["app"].orEmpty().ifBlank { "App" }}"
        RoutineStepType.SPEAK_BRIEFING -> "AI Voice Briefing"
        RoutineStepType.SLEEP_OMNI -> "Sleep Mode"
    }
}

data class RoutineExecutionResult(
    val routineName: String,
    val summaryLogs: List<String>,
    val speechPrompt: String,
    val shouldSleepAfterSpeech: Boolean,
)

object RoutineManager {

    suspend fun ensureBuiltInRoutinesSeeded(repository: OmniRepository) {
        val existing = repository.getAllRoutinesOnce()
        val existingNames = existing.map { it.name.lowercase() }.toSet()

        for (builtIn in defaultBuiltInRoutines()) {
            if (builtIn.name.lowercase() !in existingNames) {
                repository.saveRoutine(
                    name = builtIn.name,
                    triggerPhrases = builtIn.triggerPhrases,
                    stepsJson = builtIn.stepsJson,
                    isBuiltIn = true,
                )
            }
        }
    }

    fun isRoutineCreationPhrase(transcript: String): Boolean {
        val lower = transcript.lowercase()
        return (lower.contains("jokhon") && (lower.contains("bolbo") || lower.contains("tokhon"))) ||
            lower.contains("when i say") ||
            lower.contains("create routine") ||
            lower.contains("save routine") ||
            lower.contains("new routine") ||
            lower.contains("routine banao") ||
            lower.contains("routine add")
    }

    fun findMatchingRoutine(
        routines: List<RoutineEntity>,
        spokenText: String,
    ): RoutineEntity? {
        val normalized = spokenText.lowercase().trim()
        if (normalized.isBlank() || isRoutineCreationPhrase(normalized)) return null

        val stripped = normalized
            .replace("omni", "")
            .replace("please", "")
            .replace("ekhon", "")
            .replace("chalu koro", "")
            .replace("activate", "")
            .replace("start", "")
            .replace("run", "")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Prefer exact phrase match first, then substring match for longer triggers
        for (routine in routines) {
            val triggers = routine.triggerPhrases
                .split(',')
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
            if (triggers.any { it == normalized || it == stripped }) {
                return routine
            }
        }

        for (routine in routines) {
            val triggers = routine.triggerPhrases
                .split(',')
                .map { it.trim().lowercase() }
                .filter { it.length >= 4 }
            if (triggers.any { normalized.contains(it) }) {
                return routine
            }
        }

        return null
    }

    suspend fun executeRoutine(
        context: Context,
        configStore: SecureConfigStore,
        repository: OmniRepository,
        routine: RoutineEntity,
    ): RoutineExecutionResult {
        val steps = parseSteps(routine.stepsJson)
        val logs = mutableListOf<String>()
        var customBriefingInstruction: String? = null
        var shouldSleepAfter = false

        OmniRuntimeState.updateVisualState(AgentVisualState.EXECUTING, "Routine: ${routine.name}...")

        for (step in steps) {
            when (step.type) {
                RoutineStepType.BRIGHTNESS -> {
                    val pct = step.params["percent"]?.toIntOrNull()?.coerceIn(2, 100) ?: 50
                    val ok = SystemActionController.setBrightnessPercent(context, pct)
                    logs.add(if (ok) "Screen brightness set to $pct%" else "Brightness requires Modify System Settings permission")
                }

                RoutineStepType.DND -> {
                    val enabled = step.params["enabled"]?.toBooleanStrictOrNull() ?: true
                    val ok = SystemActionController.setDoNotDisturb(context, enabled)
                    logs.add(if (ok) "Do Not Disturb ${if (enabled) "ON" else "OFF"}" else "DND requires Notification Policy access")
                }

                RoutineStepType.SILENT_MODE -> {
                    val silent = step.params["silent"]?.toBooleanStrictOrNull() ?: true
                    val ok = SystemActionController.setSilentMode(context, silent)
                    logs.add(if (ok) "Phone ringer ${if (silent) "Silent/Vibrate" else "Normal"}" else "Ringer mode unchanged")
                }

                RoutineStepType.VOLUME_BOOST -> {
                    val pct = step.params["percent"]?.toIntOrNull()?.coerceIn(10, 100) ?: 100
                    val ok = SystemActionController.boostVolumesToMax(context, pct)
                    logs.add(if (ok) "Media, call & ring volumes set to $pct%" else "Volume unchanged")
                }

                RoutineStepType.WIFI -> {
                    val enable = step.params["enabled"]?.toBooleanStrictOrNull() ?: false
                    val ok = SystemActionController.setWifiEnabledOrOpenPanel(context, enable)
                    logs.add(
                        if (ok) "Wi-Fi ${if (enable) "enabled/panel opened" else "turned off/panel opened"}"
                        else "Wi-Fi panel unavailable",
                    )
                }

                RoutineStepType.NETWORK_CHECK -> {
                    val status = SystemActionController.checkConnectivityStatus(context)
                    logs.add("Connectivity: $status")
                }

                RoutineStepType.CHECK_MORNING_ALARM -> {
                    val alarmNote = checkTomorrowsMorningAlarm(repository)
                    logs.add(alarmNote)
                }

                RoutineStepType.CLEAR_MEMORY -> {
                    val ramNote = SystemActionController.clearBackgroundMemory(context)
                    logs.add(ramNote)
                }

                RoutineStepType.SET_THEME -> {
                    val theme = OmniColorTheme.fromId(step.params["theme_id"])
                    val style = HologramStyle.fromId(step.params["style_id"])
                    val cfg = configStore.current()
                    configStore.saveConfig(
                        apiKey = cfg.apiKey,
                        modelName = cfg.modelName,
                        voiceLocale = cfg.voiceLocale,
                        voiceProfile = cfg.voiceProfile,
                        colorTheme = theme,
                        hologramMode = HologramVisualMode.ORB,
                        hologramStyle = style,
                        autoAnimationMorph = false,
                        proactiveAlertsEnabled = cfg.proactiveAlertsEnabled,
                        smartNotificationReaderEnabled = cfg.smartNotificationReaderEnabled,
                    )
                    logs.add("Hologram switched to ${theme.displayName} (${style.displayName})")
                }

                RoutineStepType.OPEN_APP -> {
                    val appName = step.params["app"].orEmpty().trim()
                    if (appName.isNotBlank()) {
                        val accessibility = OmniAccessibilityService.instance
                        val ok = if (accessibility != null) {
                            accessibility.openApp(appName)
                        } else {
                            val pkg = InstalledAppsProvider.resolvePackageName(context, appName)
                            val launch = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
                            if (launch != null) {
                                launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(launch); true }.getOrDefault(false)
                            } else {
                                false
                            }
                        }
                        logs.add(if (ok) "Opened $appName" else "Could not find app $appName")
                        if (ok) delay(350L)
                    }
                }

                RoutineStepType.SPEAK_BRIEFING -> {
                    customBriefingInstruction = step.params["instruction"]
                }

                RoutineStepType.SLEEP_OMNI -> {
                    shouldSleepAfter = true
                }
            }
            delay(110L)
        }

        val logsBlock = logs.joinToString("\n") { "- $it" }
        val speechPrompt = if (!customBriefingInstruction.isNullOrBlank()) {
            """
            ROUTINE EXECUTED: "${routine.name}"
            COMPLETED STEP RESULTS:
            $logsBlock

            INSTRUCTION: $customBriefingInstruction
            """.trimIndent()
        } else {
            """
            ROUTINE EXECUTED: "${routine.name}"
            COMPLETED STEP RESULTS:
            $logsBlock

            Speak a short, warm, human-like JARVIS/Stonic/Archer confirmation to Mubarak Sir describing the steps completed above in Mubarak Sir's language, and ask what Mubarak Sir needs next.
            """.trimIndent()
        }

        return RoutineExecutionResult(
            routineName = routine.name,
            summaryLogs = logs,
            speechPrompt = speechPrompt,
            shouldSleepAfterSpeech = shouldSleepAfter,
        )
    }

    private suspend fun checkTomorrowsMorningAlarm(repository: OmniRepository): String {
        val alarms = repository.getActiveAlarmsOnce()
        val now = System.currentTimeMillis()
        val windowEnd = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }.timeInMillis

        val morningAlarm = alarms.firstOrNull { it.triggerAtMillis in now..windowEnd }
        return if (morningAlarm != null) {
            val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(morningAlarm.triggerAtMillis))
            "Morning alarm IS already set for $fmt (${morningAlarm.reason})"
        } else {
            "NO morning alarm is set for tomorrow morning yet — gently ask Mubarak Sir if they want one set!"
        }
    }

    fun parseSteps(stepsJson: String): List<RoutineStep> {
        val out = mutableListOf<RoutineStep>()
        runCatching {
            val arr = JSONArray(stepsJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = RoutineStepType.fromId(obj.optString("type")) ?: continue
                val params = mutableMapOf<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key != "type") {
                        params[key] = obj.optString(key)
                    }
                }
                out.add(RoutineStep(type = type, params = params))
            }
        }
        return out
    }

    fun serializeSteps(steps: List<RoutineStep>): String {
        val arr = JSONArray()
        for (step in steps) {
            val obj = JSONObject().put("type", step.type.id)
            for ((k, v) in step.params) {
                obj.put(k, v)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    suspend fun formatRoutinesForPrompt(repository: OmniRepository): String {
        val list = repository.getAllRoutinesOnce()
        if (list.isEmpty()) return "Saved Routines: (none)"
        return list.joinToString("\n", prefix = "Available Multi-Step Routines:\n") {
            "- \"${it.name}\" (triggers: ${it.triggerPhrases})"
        }
    }

    private fun stepObj(type: RoutineStepType, vararg pairs: Pair<String, Any>): JSONObject {
        val obj = JSONObject().put("type", type.id)
        for ((k, v) in pairs) {
            obj.put(k, v)
        }
        return obj
    }

    private fun defaultBuiltInRoutines(): List<RoutineEntity> {
        val goodNightSteps = JSONArray()
            .put(stepObj(RoutineStepType.BRIGHTNESS, "percent" to 5))
            .put(stepObj(RoutineStepType.DND, "enabled" to true))
            .put(stepObj(RoutineStepType.CHECK_MORNING_ALARM))
            .put(
                stepObj(
                    RoutineStepType.SPEAK_BRIEFING,
                    "instruction" to "Wish Mubarak Sir Good Night in warm, caring JARVIS/Stonic/Archer style (e.g., \"শুভ রাত্রি Mubarak Sir...\"). Confirm brightness is lowered to minimum and Do Not Disturb is active. Mention the morning alarm check result (and gently remind Mubarak Sir if no morning alarm is set). Let Mubarak Sir know you are entering Sleep Mode now.",
                ),
            )
            .put(stepObj(RoutineStepType.SLEEP_OMNI))

        val goodMorningSteps = JSONArray()
            .put(stepObj(RoutineStepType.BRIGHTNESS, "percent" to 75))
            .put(stepObj(RoutineStepType.DND, "enabled" to false))
            .put(
                stepObj(
                    RoutineStepType.SPEAK_BRIEFING,
                    "instruction" to "Greet Mubarak Sir warmly for Good Morning in energetic JARVIS/Stonic/Archer style! Confirm brightness is restored and Do Not Disturb is off. Use Google Search grounding right now to speak today's weather and top 2-3 news headlines concisely, then ask Mubarak Sir for the first plan of the day.",
                ),
            )

        val gamingFocusSteps = JSONArray()
            .put(stepObj(RoutineStepType.BRIGHTNESS, "percent" to 95))
            .put(stepObj(RoutineStepType.DND, "enabled" to true))
            .put(stepObj(RoutineStepType.CLEAR_MEMORY))
            .put(
                stepObj(
                    RoutineStepType.SET_THEME,
                    "theme_id" to OmniColorTheme.STARK_GOLD.id,
                    "style_id" to HologramStyle.ARC_REACTOR.id,
                ),
            )
            .put(
                stepObj(
                    RoutineStepType.SPEAK_BRIEFING,
                    "instruction" to "Confirm Gaming / Focus Mode is engaged to Mubarak Sir in crisp JARVIS/Stonic/Archer style: brightness boosted, DND blocking distractions, background RAM cleared, and hologram switched to Stark Gold Arc Reactor. Ask Mubarak Sir what game or focus task to launch.",
                ),
            )

        val outdoorSteps = JSONArray()
            .put(stepObj(RoutineStepType.BRIGHTNESS, "percent" to 100))
            .put(stepObj(RoutineStepType.VOLUME_BOOST, "percent" to 100))
            .put(stepObj(RoutineStepType.NETWORK_CHECK))
            .put(
                stepObj(
                    RoutineStepType.SPEAK_BRIEFING,
                    "instruction" to "Confirm Outdoor Mode is active to Mubarak Sir: screen brightness is at 100%, volumes are boosted to maximum, and report the Wi-Fi / Mobile Data connectivity status from the step logs. Ask Mubarak Sir what's next.",
                ),
            )

        return listOf(
            RoutineEntity(
                name = "Good Night Omni",
                triggerPhrases = "good night omni,shuvo ratri,শুভ রাত্রি,good night",
                stepsJson = goodNightSteps.toString(),
                isBuiltIn = true,
            ),
            RoutineEntity(
                name = "Good Morning Omni",
                triggerPhrases = "good morning omni,shuvo sokal,শুভ সকাল,good morning",
                stepsJson = goodMorningSteps.toString(),
                isBuiltIn = true,
            ),
            RoutineEntity(
                name = "Gaming / Focus Mode",
                triggerPhrases = "gaming mode,focus mode,game mode,গেমিং মোড,ফোকাস মোড",
                stepsJson = gamingFocusSteps.toString(),
                isBuiltIn = true,
            ),
            RoutineEntity(
                name = "Outdoor Mode",
                triggerPhrases = "outdoor mode,baire jabo,bahire jabo,আউটডোর মোড",
                stepsJson = outdoorSteps.toString(),
                isBuiltIn = true,
            ),
        )
    }
}
