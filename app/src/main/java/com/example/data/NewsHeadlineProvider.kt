package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class NewsHeadline(
    val id: Long,
    val title: String,
    val source: String,
    val url: String,
    val score: Int,
)

data class HeadlineFeedState(
    val isLoading: Boolean = false,
    val headlines: List<NewsHeadline> = emptyList(),
    val errorMessage: String? = null,
    val lastUpdatedMillis: Long = 0L,
)

object NewsHeadlineProvider {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val _feedState = MutableStateFlow(HeadlineFeedState())
    val feedState: StateFlow<HeadlineFeedState> = _feedState.asStateFlow()

    suspend fun refreshHeadlines(force: Boolean = false) = withContext(Dispatchers.IO) {
        val current = _feedState.value
        val now = System.currentTimeMillis()
        if (!force && current.headlines.isNotEmpty() && (now - current.lastUpdatedMillis) < CACHE_TTL_MS) {
            return@withContext
        }

        _feedState.update { it.copy(isLoading = true, errorMessage = null) }

        val result = runCatching { fetchLiveTechHeadlines() }
        result.fold(
            onSuccess = { items ->
                _feedState.value = HeadlineFeedState(
                    isLoading = false,
                    headlines = items,
                    errorMessage = if (items.isEmpty()) "No live headlines returned right now." else null,
                    lastUpdatedMillis = System.currentTimeMillis(),
                )
            },
            onFailure = { err ->
                _feedState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Unable to fetch live tech headlines.",
                    )
                }
            },
        )
    }

    private suspend fun fetchLiveTechHeadlines(): List<NewsHeadline> {
        val topIdsReq = Request.Builder()
            .url("https://hacker-news.firebaseio.com/v0/topstories.json")
            .get()
            .build()

        val idList = client.newCall(topIdsReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Feed HTTP ${resp.code}")
            val arr = JSONArray(resp.body?.string().orEmpty())
            List(minOf(14, arr.length())) { idx -> arr.optLong(idx, -1L) }
                .filter { it > 0L }
        }

        val fetched = coroutineScope {
            idList.map { storyId ->
                async(Dispatchers.IO) { fetchStoryItem(storyId) }
            }.awaitAll().filterNotNull()
        }

        // Prioritize AI / Tech stories near the top while preserving fresh top tech items
        val aiKeywords = listOf("ai", "llm", "gemini", "google", "model", "robot", "chip", "gpu", "tech", "android", "cloud", "agent", "neural", "quantum")
        val sorted = fetched.sortedByDescending { item ->
            val lower = item.title.lowercase()
            val aiBoost = if (aiKeywords.any { kw -> lower.contains(kw) }) 100_000 else 0
            aiBoost + item.score
        }
        return sorted.take(10)
    }

    private fun fetchStoryItem(id: Long): NewsHeadline? {
        val req = Request.Builder()
            .url("https://hacker-news.firebaseio.com/v0/item/$id.json")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = JSONObject(resp.body?.string().orEmpty())
                val title = obj.optString("title").trim()
                if (title.isBlank()) return@use null
                val url = obj.optString("url").trim()
                val host = runCatching {
                    if (url.isBlank()) "news.ycombinator.com" else android.net.Uri.parse(url).host.orEmpty().removePrefix("www.")
                }.getOrDefault("Tech")
                NewsHeadline(
                    id = id,
                    title = title,
                    source = host.ifBlank { "Tech" },
                    url = url,
                    score = obj.optInt("score", 0),
                )
            }
        }.getOrNull()
    }

    private const val CACHE_TTL_MS = 5 * 60 * 1000L
}
