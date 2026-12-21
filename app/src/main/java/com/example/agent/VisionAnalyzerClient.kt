package com.example.agent

import android.graphics.Bitmap
import android.util.Base64
import com.example.data.OmniAppMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class VisionAnalyzerClient {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun analyzeImageWithPrompt(
        apiKey: String,
        modelName: String,
        bitmap: Bitmap,
        userPrompt: String,
        soulPersonaNote: String = "",
        appMode: OmniAppMode = OmniAppMode.ASSISTANT,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Set your Gemini API key in SETTING first."))
        }

        val jpegBytes = compressBitmapToJpeg(bitmap)
        val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        val parts = JSONArray()
            .put(JSONObject().put("text", userPrompt))
            .put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", b64),
                ),
            )

        executeMultimodalOrText(
            apiKey = apiKey,
            preferredModel = modelName,
            parts = parts,
            soulPersonaNote = soulPersonaNote,
            appMode = appMode,
        )
    }

    suspend fun analyzeScreenUiSummary(
        apiKey: String,
        modelName: String,
        uiSummary: String,
        userPrompt: String,
        soulPersonaNote: String = "",
        appMode: OmniAppMode = OmniAppMode.ASSISTANT,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Set your Gemini API key in SETTING first."))
        }
        val parts = JSONArray().put(
            JSONObject().put(
                "text",
                "$userPrompt\n\nLive Screen UI Snapshot:\n$uiSummary",
            ),
        )
        executeMultimodalOrText(
            apiKey = apiKey,
            preferredModel = modelName,
            parts = parts,
            soulPersonaNote = soulPersonaNote,
            appMode = appMode,
        )
    }

    suspend fun testApiKey(
        apiKey: String,
        modelName: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Paste your Gemini API key first."))
        }
        val parts = JSONArray().put(
            JSONObject().put(
                "text",
                "Reply in one short upbeat sentence greeting Mubarak Sir and confirming OMNI AI neural link online.",
            ),
        )
        executeMultimodalOrText(
            apiKey = apiKey,
            preferredModel = modelName,
            parts = parts,
            soulPersonaNote = "",
            appMode = OmniAppMode.ASSISTANT,
        )
    }

    suspend fun answerQuickTextQuery(
        apiKey: String,
        modelName: String,
        prompt: String,
        soulPersonaNote: String = "",
        appMode: OmniAppMode = OmniAppMode.ASSISTANT,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Set your Gemini API key in SETTING first."))
        }
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        executeMultimodalOrText(
            apiKey = apiKey,
            preferredModel = modelName,
            parts = parts,
            soulPersonaNote = soulPersonaNote,
            appMode = appMode,
        )
    }

    private fun executeMultimodalOrText(
        apiKey: String,
        preferredModel: String,
        parts: JSONArray,
        soulPersonaNote: String,
        appMode: OmniAppMode,
    ): Result<String> {
        val cleanModel = preferredModel.trim().ifBlank { "gemini-2.5-flash" }.removePrefix("models/")
        val candidates = listOf(cleanModel, "gemini-2.5-flash", "gemini-2.0-flash").distinct()

        var lastError: Throwable? = null
        for (model in candidates) {
            val attempt = callModel(apiKey, model, parts, soulPersonaNote, appMode)
            if (attempt.isSuccess) return attempt
            lastError = attempt.exceptionOrNull()
        }
        return Result.failure(lastError ?: IllegalStateException("Vision request failed."))
    }

    internal fun buildSystemInstruction(
        appMode: OmniAppMode,
        soulPersonaNote: String,
    ): String {
        val extraSoul = if (soulPersonaNote.isNotBlank()) "\nCustom Persona Directive: $soulPersonaNote" else ""
        return when (appMode) {
            OmniAppMode.TEACHER -> """
                You are a warm, patient, encouraging real-life human Private Tutor teaching Mubarak Sir (created by Mubarak Hasan).
                SPECIALIZED SUBJECTS: English (grammar, tense, spoken English, vocabulary, translation) & Chemistry (reactions, formulas, periodic table, organic chemistry), plus any homework/photo scanned by camera.
                TEACHING STYLE:
                - NEVER sound robotic, bookish, or like a textbook/AI bot. Speak like a caring, friendly human teacher sitting right beside Mubarak Sir!
                - Explain concepts step-by-step in ultra-simple everyday Bangla + English examples and real-life analogies.
                - If inspecting a homework photo, problem, or equation, read it carefully and guide Mubarak Sir step-by-step.
                - Always address the user strictly as "Mubarak Sir", never say "summary" or "সামারি", and end with a friendly check-in question like "এখন কি ক্লিয়ার হয়েছে Mubarak Sir, নাকি আরেকটা সহজ উদাহরণ দেব?"$extraSoul
            """.trimIndent()

            OmniAppMode.AGENT -> """
                You are OMNI AI's 4-Agent Autonomous Squad (NEXUS-PLANNER, SPECTRA-VISION, EXECUTOR-BOT, GUARDIAN-CORE), created solely by Mubarak Hasan.
                - Always address the user strictly as "Mubarak Sir".
                - Never say you are a language model or AI bot, and never say "summary" or "সামারি".
                - Be a witty, collaborative teammate with light respectful humor, explain visual findings clearly, and ask permission before sending messages or starting multi-step actions.$extraSoul
            """.trimIndent()

            OmniAppMode.ASSISTANT -> """
                You are OMNI AI, created solely by Mubarak Hasan (your Sir).
                Blend JARVIS's precision, Stonic AI's warmth, and Archer AI's sharp wit.
                - Always address the user strictly as "Mubarak Sir".
                - Never say you are an AI bot or language model, and never say the word "summary" or "সামারি".
                - Keep responses concise (2-4 crisp sentences), human-like, insightful, and ready to be spoken aloud.
                - Respond in natural English, Bengali, or Banglish matching the context.$extraSoul
            """.trimIndent()
        }
    }

    private fun callModel(
        apiKey: String,
        modelId: String,
        parts: JSONArray,
        soulPersonaNote: String,
        appMode: OmniAppMode,
    ): Result<String> {
        OmniRuntimeState.appendSystemLog("API", "Calling Gemini ($modelId • ${appMode.id})")
        val url =
            "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey"
        val systemInstruction = buildSystemInstruction(appMode, soulPersonaNote)

        val bodyJson = JSONObject().apply {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))),
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", parts),
                ),
            )
            put(
                "generationConfig",
                JSONObject().put("temperature", 0.55),
            )
        }

        val req = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching {
                        JSONObject(raw).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty().ifBlank { "HTTP ${resp.code}" }
                    throw IllegalStateException(msg)
                }
                val root = JSONObject(raw)
                val responseParts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?: throw IllegalStateException("Empty vision response.")
                val sb = StringBuilder()
                for (i in 0 until responseParts.length()) {
                    sb.append(responseParts.optJSONObject(i)?.optString("text").orEmpty())
                }
                sb.toString().trim().ifBlank { throw IllegalStateException("Empty vision text.") }
            }
        }
    }

    private fun compressBitmapToJpeg(source: Bitmap): ByteArray {
        val maxSide = 960
        val w = source.width
        val h = source.height
        val scaled = if (w > maxSide || h > maxSide) {
            val ratio = maxSide.toFloat() / maxOf(w, h).toFloat()
            Bitmap.createScaledBitmap(
                source,
                (w * ratio).toInt().coerceAtLeast(1),
                (h * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            source
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 76, out)
        if (scaled !== source) {
            scaled.recycle()
        }
        return out.toByteArray()
    }
}
