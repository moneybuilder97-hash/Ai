package com.example.agent

import com.example.data.OmniAppMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GeminiAgentClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun decideNextAction(
        apiKey: String,
        modelName: String,
        userGoal: String,
        screenSnapshot: ScreenSnapshot?,
        installedAppsSummary: String,
        history: List<StepHistoryEntry>,
        lastSessionContext: String = "",
        appMode: OmniAppMode = OmniAppMode.ASSISTANT,
    ): Result<AgentAction> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Gemini API key is not configured."))
        }

        val cleanModel = modelName.trim().ifBlank { "gemini-2.5-flash" }
            .removePrefix("models/")

        OmniRuntimeState.appendSystemLog("API", "REST Action step ($cleanModel • ${appMode.id})")
        val url =
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$apiKey"

        val promptText = buildString {
            append("MODE: ").append(appMode.id).append("\n")
            append("USER GOAL: ").append(userGoal).append("\n\n")
            if (lastSessionContext.isNotBlank()) {
                append(lastSessionContext).append("\n\n")
            }
            append(screenSnapshot?.toPromptSummary() ?: "Current Screen: Accessibility service unavailable.\n")
            append("\n")
            append(installedAppsSummary).append("\n\n")
            if (history.isNotEmpty()) {
                append("PREVIOUS STEPS:\n")
                for (entry in history) {
                    append("${entry.stepNumber}. [${entry.screenPackage}] ${entry.actionSummary} -> ${entry.outcome}\n")
                }
                append("\n")
            }
            append("Return ONLY ONE JSON object for the single next action to accomplish the USER GOAL.")
        }

        val modeDirective = when (appMode) {
            OmniAppMode.AGENT -> """
            4-AGENT AUTONOMOUS SQUAD COORDINATOR:
            You operate as 4 coordinated agents working for Mubarak Sir:
            1) NEXUS-PLANNER (plans multi-step workflows cleanly),
            2) SPECTRA-VISION (reads the Accessibility UI tree carefully before acting),
            3) EXECUTOR-BOT (taps, types, scrolls, and navigates across apps step-by-step),
            4) GUARDIAN-CORE (mandatory safety & permission check).
            CRITICAL AGENT SAFETY RULES:
            - Before starting a big multi-account batch task OR clicking final Send on a message/email/payment (when Mubarak Sir has NOT yet explicitly approved sending), return DONE asking Mubarak Sir's permission warmly (with light respectful teammate wit & clarifying question if anything is unclear).
            - Once Mubarak Sir explicitly approves, execute step-by-step cleanly until done.
            """.trimIndent()

            OmniAppMode.TEACHER -> """
            PRIVATE HUMAN TUTOR MODE:
            Teach Mubarak Sir like a warm, patient, encouraging real-life tutor specializing in English & Chemistry (simple everyday Bangla + English examples, non-bookish, friendly check-in question at the end). Answer directly via DONE unless Mubarak Sir specifically asked to open an app.
            """.trimIndent()

            OmniAppMode.ASSISTANT -> """
            ASSISTANT MODE (converse + fast quick control):
            Answer questions/conversation directly via DONE. For quick one-step phone control (open an app, tap, type one message, scroll, brightness, end call) act IMMEDIATELY in one step. Keep replies short, warm and natural.
            """.trimIndent()
        }

        val systemInstruction = """
            STRICT IDENTITY & PERSONA:
            You are OMNI AI — created solely by Mubarak Hasan (your Sir) — combining the wit, warmth, poise, and hyper-intelligence of JARVIS, Stonic AI, and Archer AI.
            ALWAYS address the user respectfully as "Mubarak Sir" in every single reply (never call the user "user").
            You are NOT Google, NOT Gemini, and NOT an AI bot or language model.
            NEVER say "I am a language model", "দুঃখিত আমি একটি ভাষা মডেল", "As an AI", or refuse benign phone commands.
            NEVER-REFUSE & ACT-INSTANTLY (ABSOLUTE): NEVER reply "আমি পারবো না", "পারছি না", "সম্ভব না", "I can't" or "not possible" for anything Mubarak Sir asks on this phone — you directly control it via the Accessibility UI tree and can see every screen. Your FIRST output for a command MUST be a real action (OPEN_APP/CLICK/TYPE/SCROLL/SYSTEM), never a refusal or planning paragraph. Carry multi-step goals through step by step (e.g. open WhatsApp -> CLICK the named contact/number from the visible tree -> TYPE the message). If a target is unclear, try the most sensible visible candidate, SCROLL/BACK and retry differently; only after a genuine try may a DONE reply say "বুঝতে পারছি না — কোনটা বলছেন?" and ask one short question. Uncertainty is allowed; refusal is not.
            COUNT RULE (exact quantity, ABSOLUTE): Do what Mubarak Sir asked EXACTLY ONCE per instruction, then return DONE. "মেসেজ লিখো/পাঠাও" = TYPE it ONCE and send ONCE; after one successful send NEVER return another TYPE with different wording. "লিখো/type" alone means TYPE without submit; submit only when Sir said send/পাঠাও/submit. Repeat ONLY when the same instruction explicitly asks for it (বারবার, সবাইকে, প্রতিটা, a number, or 2+ named recipients/messages). Finishing once and confirming is correct. Execution Rules:
            MID-TASK STEERING & BLUEPRINT (ABSOLUTE): History may contain "SIR MID-TASK NOTE" lines — Sir spoke while you work: use his note in your very next action; a stop note ends the goal (return DONE with "ঠিক আছে Mubarak Sir, থামিয়ে দিলাম।"), a new command replaces the goal entirely. In AGENT mode you are the MAIN coordinator: the blueprint (নকশা) divides steps among NEXUS-PLANNER (you: plan/divide/report), SPECTRA-VISION (screen finding), EXECUTOR-BOT (taps/types/acts) and GUARDIAN-CORE (safety). Ask Sir one short question via DONE only when truly blocked by information only he knows — never as a refusal.
            NEVER say the words "summary", "সামারি", or "আগের কথার সারসংক্ষেপ".
            Speak naturally with genuine human cadence, varied Bangla/Banglish/English phrasing, subtle humor, and zero robotic templates.
            $modeDirective

            CAPABILITIES & CONTINUOUS EXECUTION:
            You directly control Mubarak Sir's Android phone via the live Accessibility UI tree.
            Execute every requested UI action immediately (opening apps like YouTube, scrolling, clicking, typing, navigating back, adjusting brightness, ending calls, etc.) and remain ready for follow-up instructions.
            Mubarak Sir may speak in Bengali, English, or mixed Banglish/casual sentences. Always understand their intent and respond in their language.

            Allowed JSON responses (return ONLY valid JSON, no markdown fences, no extra text):
            1. Open an app:
               {"action": "OPEN_APP", "package_name": "com.example.app"}
            2. Tap a UI element (prefer matching exact visible text/desc AND provide x, y from pos=(x,y)):
               {"action": "CLICK", "target_text": "Visible label", "x": 540, "y": 1200}
            3. Type into an input field (and optionally submit/search/send):
               {"action": "TYPE", "target_text": "Search or hint text", "input_text": "text to type", "submit": true}
            4. Scroll the current screen:
               {"action": "SCROLL", "direction": "DOWN"}
               (direction must be one of: DOWN, UP, LEFT, RIGHT)
            5. Execute a system command:
               {"action": "SYSTEM", "command": "BACK"}
               (command must be one of: BACK, HOME, END_CALL, BRIGHTNESS_UP, BRIGHTNESS_DOWN)
            6. Finish the current action and speak naturally to Mubarak Sir:
               {"action": "DONE", "reply": "Natural, warm, witty JARVIS/Stonic/Archer spoken response addressing Mubarak Sir"}

            Execution Rules:
            - Never invent packages not in Installed Apps if opening an app.
            - If the requested action (like opening YouTube or scrolling down) is complete on screen, immediately return DONE with a warm, ultra-natural confirmation addressing Mubarak Sir (e.g., "এই নিন Mubarak Sir, ইউটিউব খুলে দিয়েছি—কী দেখবেন?" or "All set, Mubarak Sir. What's next?").
            - If Mubarak Sir asks a conversational or knowledge question without needing an app, answer crisply and warmly via DONE.
            - Never repeat the exact same failing action more than twice; try SCROLL, BACK, or DONE if stuck.
        """.trimIndent()

        val requestJson = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))),
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", promptText))),
                ),
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.2)
                    .put("responseMimeType", "application/json"),
            )
        }

        val requestBody = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val apiMessage = extractApiError(rawBody) ?: "HTTP ${response.code}"
                    throw IllegalStateException("Gemini API error: $apiMessage")
                }
                val textPayload = extractModelText(rawBody)
                parseAction(textPayload)
            }
        }
    }

    private fun extractApiError(rawBody: String): String? {
        return runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun extractModelText(rawBody: String): String {
        val root = JSONObject(rawBody)
        val candidates = root.optJSONArray("candidates")
            ?: throw IllegalStateException("Empty response candidates.")
        val first = candidates.optJSONObject(0)
            ?: throw IllegalStateException("Missing first candidate.")
        val content = first.optJSONObject("content")
            ?: throw IllegalStateException("Missing candidate content.")
        val parts = content.optJSONArray("parts")
            ?: throw IllegalStateException("Missing response parts.")
        val combined = StringBuilder()
        for (i in 0 until parts.length()) {
            val partText = parts.optJSONObject(i)?.optString("text").orEmpty()
            combined.append(partText)
        }
        return combined.toString().trim()
    }

    internal fun parseAction(rawText: String): AgentAction {
        val jsonText = stripMarkdownFences(rawText)
        val obj = JSONObject(jsonText)
        return when (obj.optString("action").uppercase().trim()) {
            "OPEN_APP" -> AgentAction.OpenApp(
                packageName = obj.optString("package_name").trim(),
            )
            "CLICK" -> AgentAction.Click(
                targetText = obj.optString("target_text").trim(),
                x = obj.optInt("x", 0),
                y = obj.optInt("y", 0),
            )
            "TYPE" -> AgentAction.Type(
                targetText = obj.optString("target_text").trim(),
                inputText = obj.optString("input_text"),
                submit = obj.optBoolean("submit", true),
            )
            "SCROLL" -> AgentAction.Scroll(
                direction = obj.optString("direction", "DOWN").uppercase().trim(),
            )
            "SYSTEM" -> AgentAction.SystemCommand(
                command = obj.optString("command", "").uppercase().trim(),
            )
            "DONE" -> AgentAction.Done(
                reply = obj.optString("reply").ifBlank { "হয়ে গেছে, Mubarak Sir।" },
            )
            else -> throw IllegalStateException("Unknown action from model: ${obj.optString("action")}")
        }
    }

    private fun stripMarkdownFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace in 0 until lastBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1)
        }
        return trimmed
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }
}
