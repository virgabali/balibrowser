package com.example.engine

import android.net.Uri
import com.example.data.BookmarkEntity
import com.example.data.HistoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

data class SearchSuggestion(
    val text: String,
    val subtitle: String = "",
    val url: String? = null,
    val type: Type = Type.SEARCH
) {
    enum class Type { SEARCH, BOOKMARK, HISTORY, URL }
}

object SearchSuggestionEngine {
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build()
    }

    suspend fun getSuggestions(
        query: String,
        bookmarks: List<BookmarkEntity>,
        history: List<HistoryEntity>
    ): List<SearchSuggestion> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val lower = trimmed.lowercase()

        val results = mutableListOf<SearchSuggestion>()

        // 1. Direct URL hint if user is typing a domain
        if (!trimmed.contains(' ') && trimmed.contains('.') && trimmed.length >= 3) {
            val target = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                trimmed
            } else "https://$trimmed"
            results.add(
                SearchSuggestion(
                    text = trimmed,
                    subtitle = "Buka situs langsung",
                    url = target,
                    type = SearchSuggestion.Type.URL
                )
            )
        }

        // 2. Local bookmark matches
        bookmarks.filter {
            it.title.lowercase().contains(lower) || it.url.lowercase().contains(lower)
        }.take(3).forEach { bm ->
            results.add(
                SearchSuggestion(
                    text = bm.title,
                    subtitle = bm.url,
                    url = bm.url,
                    type = SearchSuggestion.Type.BOOKMARK
                )
            )
        }

        // 3. Local history matches (deduplicated)
        val seenUrls = results.mapNotNull { it.url }.toMutableSet()
        history.filter {
            (it.title.lowercase().contains(lower) || it.url.lowercase().contains(lower)) && !seenUrls.contains(it.url)
        }.take(2).forEach { h ->
            seenUrls.add(h.url)
            results.add(
                SearchSuggestion(
                    text = h.title,
                    subtitle = h.url,
                    url = h.url,
                    type = SearchSuggestion.Type.HISTORY
                )
            )
        }

        // 4. Online search suggestions (Google Suggest API — graceful fallback when offline)
        val seenTexts = results.map { it.text.lowercase() }.toMutableSet()
        val remote = runCatching {
            val encoded = Uri.encode(trimmed)
            val req = Request.Builder()
                .url("https://suggestqueries.google.com/complete/search?client=firefox&hl=id&q=$encoded")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/128.0.0.0 Mobile Safari/537.36")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList<String>()
                val body = resp.body?.string() ?: return@use emptyList<String>()
                val root = JSONArray(body)
                val arr = root.optJSONArray(1) ?: return@use emptyList<String>()
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            }
        }.getOrDefault(emptyList())

        remote.forEach { text ->
            if (seenTexts.add(text.lowercase()) && results.size < 8) {
                results.add(SearchSuggestion(text = text, type = SearchSuggestion.Type.SEARCH))
            }
        }

        results.take(8)
    }
}
