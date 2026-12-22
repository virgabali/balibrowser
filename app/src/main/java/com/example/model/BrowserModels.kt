package com.example.model

import androidx.compose.runtime.Immutable
import java.util.UUID

enum class BrowserThemeId(
    val displayName: String,
    val subtitle: String,
    val badgeColorHex: Long
) {
    YARU("Ubuntu Yaru", "Tegas, hangat, aubergine & oranye", 0xFFE95420),
    WINDOWS_11("Windows 11", "Fluent modern, biru kobalt lembut", 0xFF0067C0),
    WINDOWS_XP("Windows XP", "Luna klasik, biru cerah & krem hangat", 0xFF0054E3),
    WINDOWS_7("Windows 7", "Aero glass biru langit & kilau halus", 0xFF2B78C5),
    MACOS("macOS", "Aqua bersih dengan tombol traffic light", 0xFF007AFF),
    CLASSIC_2D("Klasik 2D", "Ringan, datar, garis tegas sudut rounded", 0xFF0F766E)
}

enum class NightMode(val label: String) {
    AUTO("Otomatis"),
    LIGHT("Terang"),
    DARK("Gelap")
}

enum class QuickAccessGridSize(
    val label: String,
    val columnsBase: Int,
    val iconSizeDp: Int
) {
    SMALL("Kecil", columnsBase = 5, iconSizeDp = 32),
    MEDIUM("Sedang", columnsBase = 4, iconSizeDp = 40),
    LARGE("Besar", columnsBase = 3, iconSizeDp = 48);

    fun next(): QuickAccessGridSize = when (this) {
        SMALL -> MEDIUM
        MEDIUM -> LARGE
        LARGE -> SMALL
    }
}

enum class InfoBarKind {
    INFO,
    SUCCESS,
    WARNING,
    POPUP_BLOCKED
}

@Immutable
data class InfoBarMessage(
    val id: Long = System.nanoTime(),
    val text: String,
    val kind: InfoBarKind = InfoBarKind.INFO,
    val previewUrl: String? = null,
    val actionLabel: String? = null,
    val actionUrl: String? = null,
    val durationMs: Long = if (kind == InfoBarKind.POPUP_BLOCKED) 6000L else 2800L
)

enum class AddressBarPosition(val label: String) {
    BOTTOM("Bawah"),
    TOP("Atas")
}

enum class AdBlockLevel(val label: String, val subtitle: String) {
    STANDARD("Standar", "Blokir iklan & pelacak utama, paling aman untuk situs"),
    AGGRESSIVE("Agresif", "Blokir iklan, popunder, analitik, push spam & overlay"),
    STRICT("Ekstrem", "Maksimum: tambah widget sosial, cookie banner & telemetri")
}

enum class SearchEngine(val label: String, val searchUrlPrefix: String, val homeDomain: String) {
    GOOGLE("Google", "https://www.google.com/search?q=", "google.com"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=", "duckduckgo.com"),
    BING("Bing", "https://www.bing.com/search?q=", "bing.com"),
    BRAVE("Brave", "https://search.brave.com/search?q=", "search.brave.com")
}

enum class AppSection(val label: String) {
    BROWSER("Browser"),
    TABS("Tab"),
    GRABBER("Video Grabber"),
    BOOKMARKS("Bookmark"),
    DOWNLOADS("Unduhan"),
    VIEWER("Dokumen"),
    MEDIA("Media"),
    SETTINGS("Pengaturan")
}

@Immutable
data class CustomFilterList(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val ruleCount: Int = 0,
    val lastUpdated: Long = 0L
)

@Immutable
data class BrowserSettings(
    val themeId: BrowserThemeId = BrowserThemeId.YARU,
    val nightMode: NightMode = NightMode.AUTO,
    val adBlockerEnabled: Boolean = true,
    val adBlockLevel: AdBlockLevel = AdBlockLevel.AGGRESSIVE,
    val popupBlockerEnabled: Boolean = true,
    val customFilterLists: List<CustomFilterList> = emptyList(),
    val customAdBlockRules: List<String> = emptyList(),
    val desktopSiteDefault: Boolean = false,
    val javaScriptEnabled: Boolean = true,
    val gestureNavigationEnabled: Boolean = true,
    val defaultDownloadThreads: Int = 8,
    val maxConcurrentDownloads: Int = 2,
    val readerFontSizeSp: Int = 18,
    val readerSerif: Boolean = false,
    val readerPaperTheme: String = "AUTO",
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val homepage: String = "about:start",
    val adBlockWhitelist: Set<String> = emptySet(),
    val quickAccessOrder: List<Long> = emptyList(),
    val quickAccessGridSize: QuickAccessGridSize = QuickAccessGridSize.MEDIUM,
    val addressBarPosition: AddressBarPosition = AddressBarPosition.BOTTOM
)

@Immutable
data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "about:start",
    val title: String = "Tab Baru",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isIncognito: Boolean = false,
    val blockedAdsCount: Int = 0,
    val blockedPopupsCount: Int = 0,
    val lastUpdated: Long = System.currentTimeMillis()
)

@Immutable
data class GrabbedMedia(
    val url: String,
    val title: String,
    val format: String,
    val resolution: String = "",
    val isAudioOnly: Boolean = false,
    val mimeType: String = "video/mp4",
    val sourcePageUrl: String = "",
    val sizeBytes: Long = -1L,
    val detectedAt: Long = System.currentTimeMillis()
)

@Immutable
data class ReaderArticle(
    val title: String,
    val byline: String,
    val sourceUrl: String,
    val paragraphs: List<String>
)

enum class DownloadStatus(val label: String) {
    QUEUED("Antre"),
    DOWNLOADING("Mengunduh"),
    PAUSED("Dijeda"),
    MERGING("Menggabungkan"),
    COMPLETED("Selesai"),
    FAILED("Gagal")
}

@Immutable
data class ThreadSlice(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long
) {
    val totalBytes: Long get() = (endByte - startByte + 1).coerceAtLeast(1L)
    val fraction: Float get() = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    val isDone: Boolean get() = endByte >= startByte && downloadedBytes >= (endByte - startByte + 1)
}

@Immutable
data class DownloadSpeedInfo(
    val bytesPerSecond: Long = 0L,
    val activeThreads: Int = 0,
    val etaSeconds: Long = -1L
)

sealed interface OfficeDocument {
    val fileName: String

    data class TextDoc(
        override val fileName: String,
        val paragraphs: List<Paragraph>
    ) : OfficeDocument {
        data class Paragraph(val text: String, val isHeading: Boolean = false, val isBold: Boolean = false)
    }

    data class SpreadsheetDoc(
        override val fileName: String,
        val sheetNames: List<String>,
        val activeSheetIndex: Int,
        val rows: List<List<String>>
    ) : OfficeDocument

    data class PresentationDoc(
        override val fileName: String,
        val slides: List<Slide>
    ) : OfficeDocument {
        data class Slide(val number: Int, val title: String, val bullets: List<String>)
    }

    data class ErrorDoc(
        override val fileName: String,
        val message: String
    ) : OfficeDocument
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unitIdx = 0
    while (value >= 1024.0 && unitIdx < units.lastIndex) {
        value /= 1024.0
        unitIdx++
    }
    return if (unitIdx == 0) "$bytes B" else String.format("%.1f %s", value, units[unitIdx])
}

@Immutable
data class PendingDownloadRequest(
    val url: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long = -1L,
    val referer: String? = null,
    val defaultThreads: Int = 8,
    val blobBytes: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PendingDownloadRequest) return false
        return url == other.url &&
            fileName == other.fileName &&
            mimeType == other.mimeType &&
            sizeBytes == other.sizeBytes &&
            referer == other.referer &&
            defaultThreads == other.defaultThreads &&
            (blobBytes === other.blobBytes)
    }

    override fun hashCode(): Int {
        var result = url.hashCode()
        result = 31 * result + fileName.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + sizeBytes.hashCode()
        result = 31 * result + (referer?.hashCode() ?: 0)
        result = 31 * result + defaultThreads
        return result
    }
}

private val knownWebsiteNames = mapOf(
    "youtube" to "YouTube",
    "youtu" to "YouTube",
    "github" to "GitHub",
    "tiktok" to "TikTok",
    "linkedin" to "LinkedIn",
    "facebook" to "Facebook",
    "instagram" to "Instagram",
    "reddit" to "Reddit",
    "whatsapp" to "WhatsApp",
    "stackoverflow" to "Stack Overflow",
    "wikipedia" to "Wikipedia",
    "tokopedia" to "Tokopedia",
    "shopee" to "Shopee",
    "google" to "Google",
    "netflix" to "Netflix",
    "bilibili" to "Bilibili",
    "vimeo" to "Vimeo",
    "dailymotion" to "Dailymotion",
    "twitch" to "Twitch",
    "soundcloud" to "SoundCloud",
    "spotify" to "Spotify",
    "telegram" to "Telegram",
    "twitter" to "Twitter",
    "x" to "X",
    "kompas" to "Kompas",
    "detik" to "Detik",
    "tribunnews" to "Tribunnews",
    "liputan6" to "Liputan6",
    "megaup" to "MegaUp",
    "mediafire" to "MediaFire",
    "cloudflare" to "Cloudflare",
    "duckduckgo" to "DuckDuckGo",
    "bing" to "Bing",
    "brave" to "Brave"
)

private val secondLevelTlds = setOf("co", "com", "net", "org", "go", "ac", "sch", "or", "web", "my", "biz", "gov", "edu")

/**
 * Extracts a clean, human-friendly website brand name from a URL
 * (e.g. "https://m.kompas.com/read/..." -> "Kompas", "https://github.com/..." -> "GitHub").
 */
fun extractWebsiteName(url: String, fallbackTitle: String = ""): String {
    val host = runCatching {
        val afterScheme = url.substringAfter("://", url)
        afterScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
            .lowercase()
            .removePrefix("www.")
            .removePrefix("m.")
            .removePrefix("mobile.")
            .removePrefix("en.")
            .removePrefix("id.")
    }.getOrDefault("")

    if (host.isNotBlank() && host.contains('.')) {
        val parts = host.split('.').filter { it.isNotBlank() }
        val coreLabel = when {
            parts.size >= 3 && parts[parts.size - 2] in secondLevelTlds && parts.last().length == 2 -> {
                parts[parts.size - 3]
            }
            parts.size >= 2 -> parts[parts.size - 2]
            else -> parts.firstOrNull().orEmpty()
        }
        if (coreLabel.isNotBlank()) {
            knownWebsiteNames[coreLabel]?.let { return it }
            return coreLabel.split('-', '_')
                .filter { it.isNotBlank() }
                .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        }
    }
    return fallbackTitle.trim().ifBlank { url }
}

fun formatDurationSeconds(sec: Long): String {
    if (sec < 0L) return "--:--"
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}
