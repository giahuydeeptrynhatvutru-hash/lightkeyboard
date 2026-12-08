package com.example

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

object BrowserStore {

    private const val PREFS_NAME = "lightkeyboard_browser_prefs"
    private const val KEY_SEARCH_HISTORY = "search_history_json"
    private const val KEY_VISITED_PAGES = "visited_pages_json"
    private const val KEY_REMEMBER_SESSION = "remember_session"
    private const val KEY_LAST_URL = "last_url"
    private const val KEY_LAST_TITLE = "last_title"
    private const val KEY_LAST_SCROLL_Y = "last_scroll_y"
    private const val KEY_LAST_WAS_WEB = "last_was_web"
    private const val KEY_TEXT_ZOOM_PCT = "text_zoom_pct"
    const val MIN_TEXT_ZOOM_PCT = 50
    const val MAX_TEXT_ZOOM_PCT = 200
    const val DEFAULT_TEXT_ZOOM_PCT = 100
    private const val MAX_SEARCH_HISTORY = 40
    private const val MAX_VISITED_PAGES = 30

    data class VisitedPage(
        val url: String,
        val title: String,
        val timestampMs: Long
    )

    data class SessionState(
        val rememberEnabled: Boolean,
        val lastUrl: String,
        val lastTitle: String,
        val lastScrollY: Int,
        val lastWasWebView: Boolean
    )

    private val suggestExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var activeSuggestSeq: Int = 0

    private val adTrackerHostSuffixes = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "googletagmanager.com",
        "google-analytics.com",
        "analytics.google.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "adnxs.com",
        "moatads.com",
        "scorecardresearch.com"
    )

    private fun prefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun isRememberSessionEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_REMEMBER_SESSION, true)
    }

    fun setRememberSessionEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_REMEMBER_SESSION, enabled).apply()
    }

    fun getTextZoomPct(context: Context): Int {
        return prefs(context).getInt(KEY_TEXT_ZOOM_PCT, DEFAULT_TEXT_ZOOM_PCT)
            .coerceIn(MIN_TEXT_ZOOM_PCT, MAX_TEXT_ZOOM_PCT)
    }

    fun setTextZoomPct(context: Context, zoomPct: Int): Int {
        val clamped = zoomPct.coerceIn(MIN_TEXT_ZOOM_PCT, MAX_TEXT_ZOOM_PCT)
        prefs(context).edit().putInt(KEY_TEXT_ZOOM_PCT, clamped).apply()
        return clamped
    }

    fun getSessionState(context: Context): SessionState {
        val p = prefs(context)
        return SessionState(
            rememberEnabled = p.getBoolean(KEY_REMEMBER_SESSION, true),
            lastUrl = p.getString(KEY_LAST_URL, "") ?: "",
            lastTitle = p.getString(KEY_LAST_TITLE, "") ?: "",
            lastScrollY = p.getInt(KEY_LAST_SCROLL_Y, 0).coerceAtLeast(0),
            lastWasWebView = p.getBoolean(KEY_LAST_WAS_WEB, false)
        )
    }

    fun saveSessionState(
        context: Context,
        url: String,
        title: String,
        scrollY: Int,
        isWebViewActive: Boolean
    ) {
        if (!isRememberSessionEnabled(context)) return
        prefs(context).edit()
            .putString(KEY_LAST_URL, url)
            .putString(KEY_LAST_TITLE, title)
            .putInt(KEY_LAST_SCROLL_Y, scrollY.coerceAtLeast(0))
            .putBoolean(KEY_LAST_WAS_WEB, isWebViewActive)
            .apply()
    }

    fun clearSessionState(context: Context) {
        prefs(context).edit()
            .remove(KEY_LAST_URL)
            .remove(KEY_LAST_TITLE)
            .putInt(KEY_LAST_SCROLL_Y, 0)
            .putBoolean(KEY_LAST_WAS_WEB, false)
            .apply()
    }

    fun getSearchHistory(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val q = arr.optString(i, "").trim()
                if (q.isNotEmpty()) list.add(q)
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun recordSearch(context: Context, query: String) {
        if (!isRememberSessionEnabled(context)) return
        val clean = query.trim()
        if (clean.isEmpty()) return
        val current = getSearchHistory(context).toMutableList()
        current.removeAll { it.equals(clean, ignoreCase = true) }
        current.add(0, clean)
        val trimmed = current.take(MAX_SEARCH_HISTORY)
        val arr = JSONArray()
        for (item in trimmed) arr.put(item)
        prefs(context).edit().putString(KEY_SEARCH_HISTORY, arr.toString()).apply()
    }

    fun removeSearchQuery(context: Context, query: String) {
        val clean = query.trim()
        val current = getSearchHistory(context).toMutableList()
        if (current.removeAll { it.equals(clean, ignoreCase = true) }) {
            val arr = JSONArray()
            for (item in current) arr.put(item)
            prefs(context).edit().putString(KEY_SEARCH_HISTORY, arr.toString()).apply()
        }
    }

    fun clearSearchHistory(context: Context) {
        prefs(context).edit().remove(KEY_SEARCH_HISTORY).apply()
    }

    fun getVisitedPages(context: Context): List<VisitedPage> {
        val raw = prefs(context).getString(KEY_VISITED_PAGES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<VisitedPage>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url", "").trim()
                val title = obj.optString("title", "").trim()
                val ts = obj.optLong("ts", 0L)
                if (url.isNotEmpty()) {
                    list.add(VisitedPage(url = url, title = title.ifEmpty { displayHost(url) }, timestampMs = ts))
                }
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun recordVisitedPage(context: Context, url: String, title: String) {
        if (!isRememberSessionEnabled(context)) return
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) return
        val cleanTitle = title.trim().ifEmpty { displayHost(cleanUrl) }
        val current = getVisitedPages(context).toMutableList()
        current.removeAll { it.url == cleanUrl }
        current.add(0, VisitedPage(cleanUrl, cleanTitle, System.currentTimeMillis()))
        val trimmed = current.take(MAX_VISITED_PAGES)
        val arr = JSONArray()
        for (page in trimmed) {
            arr.put(
                JSONObject()
                    .put("url", page.url)
                    .put("title", page.title)
                    .put("ts", page.timestampMs)
            )
        }
        prefs(context).edit().putString(KEY_VISITED_PAGES, arr.toString()).apply()
    }

    fun removeVisitedPage(context: Context, url: String) {
        val current = getVisitedPages(context).toMutableList()
        if (current.removeAll { it.url == url }) {
            val arr = JSONArray()
            for (page in current) {
                arr.put(
                    JSONObject()
                        .put("url", page.url)
                        .put("title", page.title)
                        .put("ts", page.timestampMs)
                )
            }
            prefs(context).edit().putString(KEY_VISITED_PAGES, arr.toString()).apply()
        }
    }

    fun clearAllBrowserMemory(context: Context) {
        prefs(context).edit()
            .remove(KEY_SEARCH_HISTORY)
            .remove(KEY_VISITED_PAGES)
            .remove(KEY_LAST_URL)
            .remove(KEY_LAST_TITLE)
            .putInt(KEY_LAST_SCROLL_Y, 0)
            .putBoolean(KEY_LAST_WAS_WEB, false)
            .apply()
    }

    fun isLikelyUrl(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) return false
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return true
        }
        val dotIdx = trimmed.indexOf('.')
        if (dotIdx <= 0 || dotIdx >= trimmed.length - 1) return false
        val hostPart = trimmed.substringBefore('/')
        return hostPart.length >= 3 && !hostPart.startsWith('.') && !hostPart.endsWith('.')
    }

    fun normalizeInputToUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return "https://www.google.com/?hl=vi"
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        if (isLikelyUrl(trimmed)) {
            return "https://$trimmed"
        }
        val encoded = try {
            URLEncoder.encode(trimmed, "UTF-8")
        } catch (_: Throwable) {
            trimmed.replace(" ", "+")
        }
        return "https://www.google.com/search?q=$encoded&hl=vi"
    }

    fun displayHost(url: String): String {
        return try {
            val host = Uri.parse(url).host?.removePrefix("www.") ?: ""
            host.ifEmpty { url.take(40) }
        } catch (_: Throwable) {
            url.take(40)
        }
    }

    fun isGoogleTranslateUrl(url: String): Boolean {
        return try {
            val parsed = Uri.parse(url)
            val host = parsed.host?.lowercase() ?: ""
            host.contains("translate.goog") ||
                (host.contains("translate.google.") && !parsed.getQueryParameter("u").isNullOrEmpty())
        } catch (_: Throwable) {
            false
        }
    }

    fun toGoogleTranslateUrl(originalUrl: String): String {
        val encoded = try {
            URLEncoder.encode(originalUrl, "UTF-8")
        } catch (_: Throwable) {
            originalUrl
        }
        return "https://translate.google.com/translate?sl=auto&tl=vi&hl=vi&u=$encoded"
    }

    fun isAdOrTrackerHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val lower = host.lowercase()
        for (suffix in adTrackerHostSuffixes) {
            if (lower == suffix || lower.endsWith(".$suffix")) {
                return true
            }
        }
        return false
    }

    fun cancelPendingSuggestions() {
        activeSuggestSeq++
    }

    fun fetchGoogleSuggestionsAsync(query: String, onResult: (List<String>) -> Unit) {
        val clean = query.trim()
        val seq = ++activeSuggestSeq
        if (clean.length < 2 || isLikelyUrl(clean)) {
            onResult(emptyList())
            return
        }
        suggestExecutor.execute {
            if (seq != activeSuggestSeq) return@execute
            val results = queryGoogleSuggestSync(clean)
            if (seq == activeSuggestSeq) {
                mainHandler.post {
                    if (seq == activeSuggestSeq) {
                        onResult(results)
                    }
                }
            }
        }
    }

    private fun queryGoogleSuggestSync(query: String): List<String> {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://suggestqueries.google.com/complete/search?client=firefox&hl=vi&q=$encoded")
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 2200
                readTimeout = 2200
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return emptyList()
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONArray(body)
            val arr = root.optJSONArray(1) ?: return emptyList()
            val out = ArrayList<String>(arr.length().coerceAtMost(6))
            for (i in 0 until arr.length().coerceAtMost(6)) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty() && !s.equals(query, ignoreCase = true)) {
                    out.add(s)
                }
            }
            out
        } catch (_: Throwable) {
            emptyList()
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
