package com.example.data

import android.content.Context
import com.example.model.AdBlockLevel
import com.example.model.AddressBarPosition
import com.example.model.BrowserSettings
import com.example.model.BrowserThemeId
import com.example.model.CustomFilterList
import com.example.model.NightMode
import com.example.model.QuickAccessGridSize
import com.example.model.SearchEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("balibrowser_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<BrowserSettings> = _settings.asStateFlow()

    private fun loadSettings(): BrowserSettings {
        val theme = runCatching {
            BrowserThemeId.valueOf(prefs.getString("theme_id", BrowserThemeId.YARU.name) ?: BrowserThemeId.YARU.name)
        }.getOrDefault(BrowserThemeId.YARU)

        val night = runCatching {
            NightMode.valueOf(prefs.getString("night_mode", NightMode.AUTO.name) ?: NightMode.AUTO.name)
        }.getOrDefault(NightMode.AUTO)

        val gridSize = runCatching {
            QuickAccessGridSize.valueOf(
                prefs.getString("quick_access_grid_size", QuickAccessGridSize.MEDIUM.name) ?: QuickAccessGridSize.MEDIUM.name
            )
        }.getOrDefault(QuickAccessGridSize.MEDIUM)

        val adBlockLevel = runCatching {
            AdBlockLevel.valueOf(prefs.getString("adblock_level", AdBlockLevel.AGGRESSIVE.name) ?: AdBlockLevel.AGGRESSIVE.name)
        }.getOrDefault(AdBlockLevel.AGGRESSIVE)

        val searchEngine = runCatching {
            SearchEngine.valueOf(prefs.getString("search_engine", SearchEngine.GOOGLE.name) ?: SearchEngine.GOOGLE.name)
        }.getOrDefault(SearchEngine.GOOGLE)

        val addressBarPosition = runCatching {
            AddressBarPosition.valueOf(prefs.getString("address_bar_position", AddressBarPosition.BOTTOM.name) ?: AddressBarPosition.BOTTOM.name)
        }.getOrDefault(AddressBarPosition.BOTTOM)

        val whitelist = prefs.getStringSet("adblock_whitelist", emptySet())?.toSet() ?: emptySet()
        val filterLists = decodeFilterLists(prefs.getString("custom_filter_lists", null))
        val manualRules = decodeStringList(prefs.getString("custom_adblock_rules", null))
        val quickOrder = decodeLongList(prefs.getString("quick_access_order", null))

        return BrowserSettings(
            themeId = theme,
            nightMode = night,
            adBlockerEnabled = prefs.getBoolean("adblock_enabled", true),
            adBlockLevel = adBlockLevel,
            popupBlockerEnabled = prefs.getBoolean("popup_blocker_enabled", true),
            customFilterLists = filterLists,
            customAdBlockRules = manualRules,
            desktopSiteDefault = prefs.getBoolean("desktop_default", false),
            javaScriptEnabled = prefs.getBoolean("js_enabled", true),
            gestureNavigationEnabled = prefs.getBoolean("gesture_nav", true),
            defaultDownloadThreads = prefs.getInt("download_threads", 8).coerceIn(1, 16),
            maxConcurrentDownloads = prefs.getInt("max_concurrent_downloads", 2).coerceIn(1, 8),
            readerFontSizeSp = prefs.getInt("reader_font_size", 18).coerceIn(13, 28),
            readerSerif = prefs.getBoolean("reader_serif", false),
            readerPaperTheme = prefs.getString("reader_paper", "AUTO") ?: "AUTO",
            searchEngine = searchEngine,
            homepage = prefs.getString("homepage", "about:start") ?: "about:start",
            adBlockWhitelist = whitelist,
            quickAccessOrder = quickOrder,
            quickAccessGridSize = gridSize,
            addressBarPosition = addressBarPosition
        )
    }

    fun update(transform: (BrowserSettings) -> BrowserSettings) {
        val updated = transform(_settings.value).let {
            it.copy(
                defaultDownloadThreads = it.defaultDownloadThreads.coerceIn(1, 16),
                maxConcurrentDownloads = it.maxConcurrentDownloads.coerceIn(1, 8),
                readerFontSizeSp = it.readerFontSizeSp.coerceIn(13, 28)
            )
        }
        _settings.value = updated
        prefs.edit()
            .putString("theme_id", updated.themeId.name)
            .putString("night_mode", updated.nightMode.name)
            .putString("quick_access_grid_size", updated.quickAccessGridSize.name)
            .putBoolean("adblock_enabled", updated.adBlockerEnabled)
            .putString("adblock_level", updated.adBlockLevel.name)
            .putBoolean("popup_blocker_enabled", updated.popupBlockerEnabled)
            .putString("custom_filter_lists", encodeFilterLists(updated.customFilterLists))
            .putString("custom_adblock_rules", encodeStringList(updated.customAdBlockRules))
            .putBoolean("desktop_default", updated.desktopSiteDefault)
            .putBoolean("js_enabled", updated.javaScriptEnabled)
            .putBoolean("gesture_nav", updated.gestureNavigationEnabled)
            .putInt("download_threads", updated.defaultDownloadThreads)
            .putInt("max_concurrent_downloads", updated.maxConcurrentDownloads)
            .putInt("reader_font_size", updated.readerFontSizeSp)
            .putBoolean("reader_serif", updated.readerSerif)
            .putString("reader_paper", updated.readerPaperTheme)
            .putString("search_engine", updated.searchEngine.name)
            .putString("homepage", updated.homepage)
            .putStringSet("adblock_whitelist", updated.adBlockWhitelist)
            .putString("quick_access_order", encodeLongList(updated.quickAccessOrder))
            .putString("address_bar_position", updated.addressBarPosition.name)
            .apply()
    }

    fun exportToJson(bookmarks: List<BookmarkEntity>): String {
        val s = _settings.value
        val root = JSONObject()
        root.put("app", "Bali Browser")
        root.put("schemaVersion", 3)
        root.put("exportedAt", System.currentTimeMillis())

        val settingsObj = JSONObject().apply {
            put("themeId", s.themeId.name)
            put("nightMode", s.nightMode.name)
            put("quickAccessGridSize", s.quickAccessGridSize.name)
            put("adBlockerEnabled", s.adBlockerEnabled)
            put("adBlockLevel", s.adBlockLevel.name)
            put("popupBlockerEnabled", s.popupBlockerEnabled)
            put("customFilterLists", JSONArray(encodeFilterLists(s.customFilterLists)))
            put("customAdBlockRules", JSONArray(s.customAdBlockRules))
            put("desktopSiteDefault", s.desktopSiteDefault)
            put("javaScriptEnabled", s.javaScriptEnabled)
            put("gestureNavigationEnabled", s.gestureNavigationEnabled)
            put("defaultDownloadThreads", s.defaultDownloadThreads)
            put("maxConcurrentDownloads", s.maxConcurrentDownloads)
            put("readerFontSizeSp", s.readerFontSizeSp)
            put("readerSerif", s.readerSerif)
            put("readerPaperTheme", s.readerPaperTheme)
            put("searchEngine", s.searchEngine.name)
            put("homepage", s.homepage)
            put("adBlockWhitelist", JSONArray(s.adBlockWhitelist.toList()))
            put("addressBarPosition", s.addressBarPosition.name)
        }
        root.put("settings", settingsObj)

        val bookmarksArr = JSONArray()
        bookmarks.forEach { bm ->
            bookmarksArr.put(
                JSONObject().apply {
                    put("title", bm.title)
                    put("url", bm.url)
                    put("folder", bm.folder)
                    put("accentColorHex", bm.accentColorHex)
                    put("isPinned", bm.isPinned)
                    put("createdAt", bm.createdAt)
                }
            )
        }
        root.put("bookmarks", bookmarksArr)
        return root.toString(2)
    }

    data class ImportResult(
        val settingsRestored: Boolean,
        val bookmarks: List<BookmarkEntity>
    )

    fun parseBackupJson(rawJson: String): ImportResult {
        val root = JSONObject(rawJson)
        val settingsObj = root.optJSONObject("settings")
        var settingsRestored = false
        if (settingsObj != null) {
            update { current ->
                val wlArr = settingsObj.optJSONArray("adBlockWhitelist")
                val wl = mutableSetOf<String>()
                if (wlArr != null) {
                    for (i in 0 until wlArr.length()) {
                        val v = wlArr.optString(i).trim()
                        if (v.isNotEmpty()) wl.add(v)
                    }
                }
                val rulesArr = settingsObj.optJSONArray("customAdBlockRules")
                val rules = if (rulesArr != null) {
                    (0 until rulesArr.length()).mapNotNull { rulesArr.optString(it).trim().takeIf(String::isNotEmpty) }
                } else current.customAdBlockRules

                val listsArr = settingsObj.optJSONArray("customFilterLists")
                val lists = if (listsArr != null) decodeFilterLists(listsArr.toString()) else current.customFilterLists

                current.copy(
                    themeId = runCatching { BrowserThemeId.valueOf(settingsObj.optString("themeId", current.themeId.name)) }.getOrDefault(current.themeId),
                    nightMode = runCatching { NightMode.valueOf(settingsObj.optString("nightMode", current.nightMode.name)) }.getOrDefault(current.nightMode),
                    quickAccessGridSize = runCatching {
                        QuickAccessGridSize.valueOf(settingsObj.optString("quickAccessGridSize", current.quickAccessGridSize.name))
                    }.getOrDefault(current.quickAccessGridSize),
                    adBlockerEnabled = settingsObj.optBoolean("adBlockerEnabled", current.adBlockerEnabled),
                    adBlockLevel = runCatching { AdBlockLevel.valueOf(settingsObj.optString("adBlockLevel", current.adBlockLevel.name)) }.getOrDefault(current.adBlockLevel),
                    popupBlockerEnabled = settingsObj.optBoolean("popupBlockerEnabled", current.popupBlockerEnabled),
                    customFilterLists = lists,
                    customAdBlockRules = rules,
                    desktopSiteDefault = settingsObj.optBoolean("desktopSiteDefault", current.desktopSiteDefault),
                    javaScriptEnabled = settingsObj.optBoolean("javaScriptEnabled", current.javaScriptEnabled),
                    gestureNavigationEnabled = settingsObj.optBoolean("gestureNavigationEnabled", current.gestureNavigationEnabled),
                    defaultDownloadThreads = settingsObj.optInt("defaultDownloadThreads", current.defaultDownloadThreads).coerceIn(1, 16),
                    maxConcurrentDownloads = settingsObj.optInt("maxConcurrentDownloads", current.maxConcurrentDownloads).coerceIn(1, 8),
                    readerFontSizeSp = settingsObj.optInt("readerFontSizeSp", current.readerFontSizeSp).coerceIn(13, 28),
                    readerSerif = settingsObj.optBoolean("readerSerif", current.readerSerif),
                    readerPaperTheme = settingsObj.optString("readerPaperTheme", current.readerPaperTheme),
                    searchEngine = runCatching { SearchEngine.valueOf(settingsObj.optString("searchEngine", current.searchEngine.name)) }.getOrDefault(current.searchEngine),
                    homepage = settingsObj.optString("homepage", current.homepage),
                    adBlockWhitelist = if (wlArr != null) wl else current.adBlockWhitelist,
                    addressBarPosition = runCatching {
                        AddressBarPosition.valueOf(settingsObj.optString("addressBarPosition", current.addressBarPosition.name))
                    }.getOrDefault(current.addressBarPosition)
                )
            }
            settingsRestored = true
        }

        val parsedBookmarks = mutableListOf<BookmarkEntity>()
        val bmArr = root.optJSONArray("bookmarks")
        if (bmArr != null) {
            for (i in 0 until bmArr.length()) {
                val obj = bmArr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                val title = obj.optString("title").trim().ifEmpty { url }
                if (url.isNotEmpty() && (url.startsWith("http://") || url.startsWith("https://"))) {
                    parsedBookmarks.add(
                        BookmarkEntity(
                            title = title,
                            url = url,
                            folder = obj.optString("folder", "Umum").ifBlank { "Umum" },
                            accentColorHex = obj.optLong("accentColorHex", 0xFFE95420),
                            isPinned = obj.optBoolean("isPinned", false),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        }
        return ImportResult(settingsRestored, parsedBookmarks)
    }

    private fun encodeFilterLists(lists: List<CustomFilterList>): String {
        val arr = JSONArray()
        lists.forEach { l ->
            arr.put(
                JSONObject().apply {
                    put("id", l.id)
                    put("name", l.name)
                    put("url", l.url)
                    put("enabled", l.enabled)
                    put("ruleCount", l.ruleCount)
                    put("lastUpdated", l.lastUpdated)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeFilterLists(raw: String?): List<CustomFilterList> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val url = obj.optString("url").trim()
                if (url.isEmpty()) return@mapNotNull null
                CustomFilterList(
                    id = obj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    name = obj.optString("name").ifBlank { url },
                    url = url,
                    enabled = obj.optBoolean("enabled", true),
                    ruleCount = obj.optInt("ruleCount", 0),
                    lastUpdated = obj.optLong("lastUpdated", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeStringList(list: List<String>): String = JSONArray(list).toString()

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf(String::isNotEmpty) }
        }.getOrDefault(emptyList())
    }

    private fun encodeLongList(list: List<Long>): String = JSONArray(list).toString()

    private fun decodeLongList(raw: String?): List<Long> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optLong(it) }
        }.getOrDefault(emptyList())
    }
}
