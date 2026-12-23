package com.example.engine

import android.net.Uri
import android.webkit.CookieManager
import com.example.model.GrabbedMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

object VideoGrabberEngine {

    private const val REP_FRAGMENT_KEY = "bali_rep="

    // Full playable video container & adaptive manifest formats (HLS + DASH + progressive)
    // Raw individual fragments (.ts/.m4s/.cmfv/chunk/init) are NEVER exposed directly to the user.
    private val fullVideoExtensions = setOf("mp4", "m3u8", "mpd", "webm", "mkv", "mov", "avi", "flv", "3gp", "m4v")
    private val ignoredExtensions = setOf(
        "js", "mjs", "css", "png", "jpg", "jpeg", "gif", "webp", "svg", "avif", "bmp",
        "woff", "woff2", "ttf", "otf", "ico", "json", "xml", "vtt", "srt", "ass", "ssa", "sub",
        "ts", "m2ts", "m4s", "cmfv", "cmfa", "f4f",
        "mp3", "m4a", "aac", "ogg", "flac", "wav", "opus", "wma"
    )

    // Strictly anchored segment/init filename patterns so normal video names are NEVER blocked
    private val strictInitFilenameRegex = Regex(
        "^(?:init|header)(?:[-_.]|$)",
        RegexOption.IGNORE_CASE
    )
    private val strictChunkFilenameRegex = Regex(
        "^(?:seg|segment|chunk|frag|fragment)[-_]?\\d+\\.(?:ts|m4s|mp4|webm|m4v)$",
        RegexOption.IGNORE_CASE
    )
    private val numericChunkFilenameRegex = Regex(
        "^\\d{3,6}\\.(?:ts|m4s)$",
        RegexOption.IGNORE_CASE
    )
    private val nonVideoKeywordRegex = Regex(
        "(?:storyboard|sprite|doubleclick|googlesyndication|/beacon|/analytics|/cdn-cgi/)",
        RegexOption.IGNORE_CASE
    )
    private val partialQueryRegex = Regex(
        "[?&](?:bytestart|byteend|sq)=|[?&]range=\\d+-\\d+",
        RegexOption.IGNORE_CASE
    )
    private val audioOnlyRegex = Regex(
        "(?:mime=audio|/audio/|audio[-_]?only|[_\\-.]audio\\.(?:mp4|webm|m3u8|mpd)|type=audio)",
        RegexOption.IGNORE_CASE
    )

    private val drmSchemeIds = listOf(
        "edef8ba9-79d6-4ace-a3c8-27dcd51d21ed", // Widevine
        "9a04f079-9840-4286-ab92-e65be0885f95", // PlayReady
        "94ce86fb-07ff-4f43-adb8-93d2fa968ca2", // FairPlay
        "1077efec-c0b2-4d02-ace3-3c1e52e2fb4b", // ClearKey CENC
        "e2719d58-a985-b3c9-781a-b030af78d30e"  // ClearKey
    )

    // 64 KB floor kills tiny ad pixels / broken headers without rejecting real short MP4 clips
    private const val MIN_FULL_VIDEO_BYTES = 64_000L

    private val probeClient by lazy {
        OkHttpClient.Builder()
        .addInterceptor(GeckoFetchInterceptor)
            .connectionPool(okhttp3.ConnectionPool(4, 60, TimeUnit.SECONDS))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun trimIdleConnections() {
        runCatching { probeClient.connectionPool.evictAll() }
    }

    const val FALLBACK_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /**
     * Dynamically kept in sync with the cleaned WebView Chromium User-Agent (without "; wv")
     * so background probes and downloads match the browser fingerprint.
     */
    @Volatile
    var userAgent: String = FALLBACK_CHROME_UA

    sealed interface VideoProbeResult {
        data class ValidDirect(val sizeBytes: Long) : VideoProbeResult
        data class ValidHlsVariants(val variants: List<GrabbedMedia>) : VideoProbeResult
        data object ValidHlsSingle : VideoProbeResult
        data class ValidDashVariants(val variants: List<GrabbedMedia>) : VideoProbeResult
        data object Reject : VideoProbeResult
        data object Indeterminate : VideoProbeResult
    }

    data class DashTrack(
        val id: String,
        val isVideo: Boolean,
        val mimeType: String,
        val codecs: String,
        val bandwidth: Long,
        val width: Int,
        val height: Int,
        val initUrl: String?,
        val segmentUrls: List<String>
    ) {
        val allUrls: List<String>
            get() = buildList {
                if (!initUrl.isNullOrBlank()) add(initUrl)
                addAll(segmentUrls)
            }
    }

    data class DashManifest(
        val baseUrl: String,
        val hasDrm: Boolean,
        val videoTracks: List<DashTrack>,
        val audioTracks: List<DashTrack>
    )

    data class HlsKeySpec(
        val method: String,
        val keyUrl: String,
        val ivHex: String?
    )

    data class HlsSegment(
        val url: String,
        val mediaSequence: Long,
        val key: HlsKeySpec?
    )

    data class HlsParsedPlaylist(
        val initMapUrl: String?,
        val segments: List<HlsSegment>,
        val hasUnsupportedDrm: Boolean,
        val audioPlaylistUrl: String?
    )

    fun stripRepFragment(rawUrl: String): String {
        val idx = rawUrl.indexOf("#$REP_FRAGMENT_KEY")
        return if (idx >= 0) rawUrl.substring(0, idx) else rawUrl
    }

    fun extractRepId(rawUrl: String): String? {
        val idx = rawUrl.indexOf("#$REP_FRAGMENT_KEY")
        if (idx < 0) return null
        return rawUrl.substring(idx + 1 + REP_FRAGMENT_KEY.length)
            .substringBefore('&')
            .substringBefore('#')
            .takeIf { it.isNotBlank() }
    }

    fun inferResolution(rawUrl: String, explicitLabel: String = "", width: Int = 0, height: Int = 0): String {
        val cleanExplicit = explicitLabel.trim()
        if (cleanExplicit.matches(Regex("(?i)(4k|2k|\\d{3,4}p)"))) {
            return cleanExplicit.uppercase(Locale.ROOT).replace("P", "p")
        }
        if (height > 0) {
            return when {
                height >= 2000 -> "4K"
                height >= 1400 -> "1440p"
                height >= 1000 -> "1080p"
                height >= 700 -> "720p"
                height >= 460 -> "480p"
                height >= 340 -> "360p"
                height >= 220 -> "240p"
                else -> "${height}p"
            }
        }
        if (width >= 3800) return "4K"
        if (width >= 1900) return "1080p"
        if (width >= 1200) return "720p"

        val lower = rawUrl.lowercase(Locale.ROOT)
        Regex("(2160|1440|1080|720|540|480|360|240|144)p").find(lower)?.let {
            return it.groupValues[1] + "p"
        }
        Regex("(\\d{3,4})x(\\d{3,4})").find(lower)?.let { m ->
            val h = m.groupValues[2].toIntOrNull() ?: 0
            if (h in 144..2160) return inferResolution("", "", 0, h)
        }
        if (Regex("[/_\\-.]4k([/_\\-.?&]|$)").containsMatchIn(lower)) return "4K"
        if (Regex("[/_\\-.](fhd|fullhd)([/_\\-.?&]|$)").containsMatchIn(lower)) return "1080p"
        if (Regex("[/_\\-.]hd([/_\\-.?&]|$)").containsMatchIn(lower)) return "720p"
        if (Regex("[/_\\-.]sd([/_\\-.?&]|$)").containsMatchIn(lower)) return "480p"

        Regex("[?&]itag=(\\d+)").find(lower)?.groupValues?.getOrNull(1)?.let { itag ->
            when (itag) {
                "313", "315", "401" -> return "4K"
                "271", "308", "400" -> return "1440p"
                "37", "137", "248", "299", "303", "399" -> return "1080p"
                "22", "136", "247", "298", "302", "398" -> return "720p"
                "135", "244", "397" -> return "480p"
                "18", "134", "243", "396" -> return "360p"
                "133", "242", "395" -> return "240p"
            }
        }
        return ""
    }

    /**
     * Filters out raw segments (.ts/.m4s/chunk/init), byte-range fragments, audio-only tracks,
     * ad beacons, and storyboard sprites while keeping ALL full downloadable videos and adaptive manifests (HLS/DASH).
     */
    fun isFullDownloadableVideoUrl(rawUrl: String): Boolean {
        val cleanUrl = stripRepFragment(rawUrl)
        val lower = cleanUrl.lowercase(Locale.ROOT).trim()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

        val host = AdBlockerEngine.extractHost(lower)
        if (host.isNotEmpty() && AdBlockerEngine.isAdOrPopupHost(host)) return false

        val path = runCatching { Uri.parse(lower).path ?: "" }.getOrDefault("")
        val ext = path.substringAfterLast('.', "").substringBefore('?').substringBefore('#')
        if (ext in ignoredExtensions) return false

        if (partialQueryRegex.containsMatchIn(lower)) return false
        if (audioOnlyRegex.containsMatchIn(lower)) return false
        if (nonVideoKeywordRegex.containsMatchIn(lower)) return false

        val isManifest = ext == "m3u8" || ext == "mpd" || lower.contains(".m3u8") || lower.contains(".mpd")
        if (!isManifest) {
            val fileName = path.substringAfterLast('/')
            if (strictInitFilenameRegex.containsMatchIn(fileName)) return false
            if (strictChunkFilenameRegex.containsMatchIn(fileName)) return false
            if (numericChunkFilenameRegex.containsMatchIn(fileName)) return false
        }
        return true
    }

    fun detectFromUrl(
        rawUrl: String?,
        pageTitle: String,
        pageUrl: String,
        resolutionHint: String = "",
        width: Int = 0,
        height: Int = 0
    ): GrabbedMedia? {
        if (rawUrl.isNullOrBlank()) return null
        val cleaned = rawUrl.trim()
            .replace("\\u002F", "/")
            .replace("\\u002f", "/")
            .replace("\\/", "/")
        val lower = cleaned.lowercase(Locale.ROOT)
        if (!isFullDownloadableVideoUrl(lower)) return null

        // Skip micro UI icon videos if DOM reported tiny dimensions
        if ((width in 1..99) && (height in 1..99)) return null

        val path = runCatching { Uri.parse(lower).path ?: "" }.getOrDefault("")
        val ext = path.substringAfterLast('.', "").substringBefore('?').substringBefore('#')
        val isVideoExt = ext in fullVideoExtensions
        val isHls = ext == "m3u8" || lower.contains(".m3u8") || lower.contains("/hls/")
        val isDash = ext == "mpd" || lower.contains(".mpd") || lower.contains("/dash/")
        val looksLikeFullVideoStream =
            isHls || isDash ||
                lower.contains("videoplayback") ||
                lower.contains("mime=video") ||
                lower.contains("get_video")

        if (!isVideoExt && !looksLikeFullVideoStream) return null

        val formatLabel = when {
            isHls -> "HLS"
            isDash -> "DASH"
            isVideoExt -> ext.uppercase(Locale.ROOT)
            else -> "MP4"
        }

        val resolvedRes = inferResolution(cleaned, resolutionHint, width, height)

        val cleanPageTitle = pageTitle.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .take(64)
            .trim('_')

        val guessedName = runCatching {
            val seg = Uri.parse(cleaned).lastPathSegment?.substringBefore('?')
            val targetExt = when {
                isHls || isDash -> "mp4"
                isVideoExt -> ext
                else -> "mp4"
            }
            val isGenericManifest = seg.isNullOrBlank() ||
                seg.endsWith(".m3u8", true) ||
                seg.endsWith(".mpd", true) ||
                seg.startsWith("index.", true) ||
                seg.startsWith("master.", true) ||
                seg.startsWith("manifest", true) ||
                seg.startsWith("playlist", true)
            when {
                !isGenericManifest && seg.contains('.') && seg.length > 4 -> seg
                cleanPageTitle.isNotBlank() && cleanPageTitle != "Beranda" -> {
                    val resTag = if (resolvedRes.isNotBlank()) "_$resolvedRes" else ""
                    "$cleanPageTitle$resTag.$targetExt"
                }
                else -> "video_${System.currentTimeMillis()}.$targetExt"
            }
        }.getOrDefault("video.mp4")

        val mime = when {
            isHls -> "application/vnd.apple.mpegurl"
            isDash -> "application/dash+xml"
            else -> "video/*"
        }

        return GrabbedMedia(
            url = cleaned,
            title = guessedName,
            format = formatLabel,
            resolution = resolvedRes,
            isAudioOnly = false,
            mimeType = mime,
            sourcePageUrl = pageUrl
        )
    }

    /**
     * Background probe:
     * - HLS (.m3u8): verifies segments or expands quality variants from master playlist.
     * - DASH (.mpd): parses MPD XML, filters DRM, expands video resolution variants.
     * - Direct video: HEAD check for size + rejects dead 404/410, non-video types, or tiny <64 KB files.
     */
    suspend fun verifyAndProbeMedia(media: GrabbedMedia): VideoProbeResult = withContext(Dispatchers.IO) {
        val realUrl = stripRepFragment(media.url)
        val cookies = runCatching { CookieManager.getInstance().getCookie(realUrl) }.getOrNull()
        return@withContext when {
            media.format == "HLS" || realUrl.contains(".m3u8", ignoreCase = true) -> probeHls(media, realUrl, cookies)
            media.format == "DASH" || realUrl.contains(".mpd", ignoreCase = true) -> probeDash(media, realUrl, cookies)
            else -> probeDirectVideo(media, realUrl, cookies)
        }
    }

    private fun probeDirectVideo(media: GrabbedMedia, realUrl: String, cookies: String?): VideoProbeResult {
        return runCatching {
            val req = Request.Builder()
                .url(realUrl)
                .head()
                .header("User-Agent", userAgent)
                .header("Accept", "*/*")
                .apply {
                    if (!cookies.isNullOrBlank()) header("Cookie", cookies)
                    if (media.sourcePageUrl.startsWith("http")) header("Referer", media.sourcePageUrl)
                }
                .build()

            probeClient.newCall(req).execute().use { resp ->
                if (resp.code == 404 || resp.code == 410) return VideoProbeResult.Reject
                if (!resp.isSuccessful) return VideoProbeResult.Indeterminate

                val ct = resp.header("Content-Type")?.lowercase(Locale.ROOT).orEmpty()
                if (ct.contains("mpegurl")) return probeHls(media.copy(format = "HLS"), realUrl, cookies)
                if (ct.contains("dash+xml")) return probeDash(media.copy(format = "DASH"), realUrl, cookies)
                if (ct.startsWith("text/") || ct.startsWith("image/") || ct.startsWith("audio/") || ct.contains("json")) {
                    return VideoProbeResult.Reject
                }

                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                if (len in 1 until MIN_FULL_VIDEO_BYTES) {
                    return VideoProbeResult.Reject
                }
                VideoProbeResult.ValidDirect(len)
            }
        }.getOrDefault(VideoProbeResult.Indeterminate)
    }

    private fun probeHls(master: GrabbedMedia, realUrl: String, cookies: String?): VideoProbeResult {
        return runCatching {
            val req = Request.Builder()
                .url(realUrl)
                .header("User-Agent", userAgent)
                .header("Accept", "*/*")
                .apply {
                    if (!cookies.isNullOrBlank()) header("Cookie", cookies)
                    if (master.sourcePageUrl.startsWith("http")) header("Referer", master.sourcePageUrl)
                }
                .build()
            probeClient.newCall(req).execute().use { resp ->
                if (resp.code == 404 || resp.code == 410) return VideoProbeResult.Reject
                if (!resp.isSuccessful) return VideoProbeResult.Indeterminate
                val text = resp.body?.string() ?: return VideoProbeResult.Indeterminate
                if (!text.contains("#EXTM3U")) return VideoProbeResult.Indeterminate

                if (text.contains("#EXT-X-STREAM-INF")) {
                    val baseUri = URI(resp.request.url.toString())
                    val lines = text.lineSequence().map { it.trim() }.toList()
                    val variants = mutableListOf<Pair<Long, GrabbedMedia>>()
                    var pendingRes = ""
                    var pendingBw = 0L
                    var pendingIsAudioOnly = false

                    for (line in lines) {
                        if (line.startsWith("#EXT-X-STREAM-INF:")) {
                            pendingBw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                            pendingIsAudioOnly = line.contains("CODECS=\"mp4a", ignoreCase = true) &&
                                !line.contains("avc", ignoreCase = true) &&
                                !line.contains("hev", ignoreCase = true) &&
                                !line.contains("hvc", ignoreCase = true) &&
                                !line.contains("vp09", ignoreCase = true) &&
                                !line.contains("av01", ignoreCase = true)
                            val resMatch = Regex("RESOLUTION=(\\d+)x(\\d+)").find(line)
                            pendingRes = if (resMatch != null) {
                                val w = resMatch.groupValues[1].toIntOrNull() ?: 0
                                val h = resMatch.groupValues[2].toIntOrNull() ?: 0
                                if (h in 1..99) {
                                    pendingIsAudioOnly = true
                                    ""
                                } else {
                                    inferResolution("", "", w, h)
                                }
                            } else ""
                        } else if (line.isNotEmpty() && !line.startsWith("#")) {
                            if (!pendingIsAudioOnly) {
                                val absUrl = runCatching { baseUri.resolve(line).toString() }.getOrDefault(line)
                                if (!audioOnlyRegex.containsMatchIn(absUrl)) {
                                    val baseName = master.title.substringBeforeLast('.').ifBlank { "video" }
                                    val resLabel = pendingRes.ifBlank { inferResolution(absUrl) }.ifBlank { "HLS" }
                                    variants.add(
                                        pendingBw to master.copy(
                                            url = absUrl,
                                            title = "${baseName}_${resLabel}.mp4",
                                            resolution = resLabel,
                                            format = "HLS",
                                            mimeType = "application/vnd.apple.mpegurl",
                                            isAudioOnly = false
                                        )
                                    )
                                }
                            }
                            pendingRes = ""
                            pendingBw = 0L
                            pendingIsAudioOnly = false
                        }
                    }
                    val sortedUnique = variants
                        .sortedByDescending { it.first }
                        .map { it.second }
                        .distinctBy { it.url }
                    return if (sortedUnique.isNotEmpty()) {
                        VideoProbeResult.ValidHlsVariants(sortedUnique)
                    } else VideoProbeResult.Indeterminate
                }

                // Media playlist: reject only if it has zero real segments
                val segCount = Regex("#EXTINF:").findAll(text).count()
                if (segCount == 0) VideoProbeResult.Reject else VideoProbeResult.ValidHlsSingle
            }
        }.getOrDefault(VideoProbeResult.Indeterminate)
    }

    private fun probeDash(master: GrabbedMedia, realUrl: String, cookies: String?): VideoProbeResult {
        return runCatching {
            val req = Request.Builder()
                .url(realUrl)
                .header("User-Agent", userAgent)
                .header("Accept", "application/dash+xml, */*")
                .apply {
                    if (!cookies.isNullOrBlank()) header("Cookie", cookies)
                    if (master.sourcePageUrl.startsWith("http")) header("Referer", master.sourcePageUrl)
                }
                .build()
            probeClient.newCall(req).execute().use { resp ->
                if (resp.code == 404 || resp.code == 410) return VideoProbeResult.Reject
                if (!resp.isSuccessful) return VideoProbeResult.Indeterminate
                val xml = resp.body?.string() ?: return VideoProbeResult.Indeterminate
                if (!xml.contains("<MPD", ignoreCase = true)) return VideoProbeResult.Reject

                val parsed = parseDashMpd(resp.request.url.toString(), xml)
                if (parsed.hasDrm || parsed.videoTracks.isEmpty()) return VideoProbeResult.Reject

                val baseName = master.title.substringBeforeLast('.').ifBlank { "video" }
                val variants = parsed.videoTracks
                    .sortedByDescending { it.height * 100_000L + it.bandwidth }
                    .distinctBy { "${it.height}_${it.width}" }
                    .take(6)
                    .map { track ->
                        val resLabel = inferResolution("", "", track.width, track.height).ifBlank {
                            if (track.bandwidth > 0L) "${(track.bandwidth / 1000L)}kbps" else "DASH"
                        }
                        val variantUrl = if (track.id.isNotBlank()) {
                            "${stripRepFragment(master.url)}#$REP_FRAGMENT_KEY${Uri.encode(track.id)}"
                        } else stripRepFragment(master.url)
                        master.copy(
                            url = variantUrl,
                            title = "${baseName}_${resLabel}.mp4",
                            format = "DASH",
                            resolution = resLabel,
                            mimeType = "application/dash+xml",
                            isAudioOnly = false
                        )
                    }
                if (variants.isNotEmpty()) VideoProbeResult.ValidDashVariants(variants) else VideoProbeResult.Reject
            }
        }.getOrDefault(VideoProbeResult.Indeterminate)
    }

    /**
     * Parses an HLS media playlist including `#EXT-X-MAP` (fMP4/CMAF init segment) and
     * standard RFC 8216 `METHOD=AES-128` key metadata while flagging unsupported DRM schemes.
     */
    fun parseHlsMediaPlaylist(playlistUrl: String, text: String): HlsParsedPlaylist {
        val baseUri = URI(playlistUrl)
        var initMapUrl: String? = null
        var hasUnsupportedDrm = false
        var currentKey: HlsKeySpec? = null
        var mediaSequence = Regex("#EXT-X-MEDIA-SEQUENCE:(\\d+)")
            .find(text)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L

        val segments = mutableListOf<HlsSegment>()
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("#EXT-X-MAP:") -> {
                    Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)?.let { u ->
                        initMapUrl = resolveUrl(baseUri, u)
                    }
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = Regex("METHOD=([^,\\s]+)").find(line)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT) ?: "NONE"
                    when (method) {
                        "NONE" -> currentKey = null
                        "AES-128" -> {
                            val keyUri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                            val ivHex = Regex("IV=0[xX]([0-9a-fA-F]+)").find(line)?.groupValues?.getOrNull(1)
                            if (!keyUri.isNullOrBlank()) {
                                val resolvedKey = resolveUrl(baseUri, keyUri)
                                currentKey = if (resolvedKey.startsWith("http://", true) || resolvedKey.startsWith("https://", true)) {
                                    HlsKeySpec(method = "AES-128", keyUrl = resolvedKey, ivHex = ivHex)
                                } else {
                                    hasUnsupportedDrm = true
                                    null
                                }
                            } else {
                                hasUnsupportedDrm = true
                            }
                        }
                        else -> {
                            // SAMPLE-AES / Widevine / FairPlay / PlayReady etc.
                            hasUnsupportedDrm = true
                        }
                    }
                }
                line.isNotEmpty() && !line.startsWith("#") -> {
                    segments.add(
                        HlsSegment(
                            url = resolveUrl(baseUri, line),
                            mediaSequence = mediaSequence,
                            key = currentKey
                        )
                    )
                    mediaSequence++
                }
            }
        }
        return HlsParsedPlaylist(
            initMapUrl = initMapUrl,
            segments = segments,
            hasUnsupportedDrm = hasUnsupportedDrm,
            audioPlaylistUrl = null
        )
    }

    /**
     * Extracts best video variant URL + optional separate audio rendition URL from an HLS master playlist.
     */
    fun pickBestHlsMasterVariant(masterUrl: String, masterText: String): Pair<String?, String?> {
        val baseUri = URI(masterUrl)
        val lines = masterText.lineSequence().map { it.trim() }.toList()

        // Map audio GROUP-ID -> preferred audio playlist URI
        val audioGroups = mutableMapOf<String, String>()
        for (line in lines) {
            if (line.startsWith("#EXT-X-MEDIA:") && line.contains("TYPE=AUDIO", ignoreCase = true)) {
                val groupId = Regex("GROUP-ID=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1) ?: continue
                val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1) ?: continue
                val isDefault = line.contains("DEFAULT=YES", ignoreCase = true)
                if (isDefault || !audioGroups.containsKey(groupId)) {
                    audioGroups[groupId] = resolveUrl(baseUri, uri)
                }
            }
        }

        var bestBw = -1L
        var bestVideoUrl: String? = null
        var bestAudioUrl: String? = null
        var curBw = 0L
        var curAudioGroup: String? = null
        var curAudioOnly = false

        for (line in lines) {
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                curBw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                curAudioGroup = Regex("AUDIO=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                curAudioOnly = line.contains("CODECS=\"mp4a", ignoreCase = true) &&
                    !line.contains("avc", ignoreCase = true) &&
                    !line.contains("hev", ignoreCase = true) &&
                    !line.contains("hvc", ignoreCase = true) &&
                    !line.contains("vp09", ignoreCase = true) &&
                    !line.contains("av01", ignoreCase = true)
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                if (!curAudioOnly && curBw >= bestBw) {
                    bestBw = curBw
                    bestVideoUrl = resolveUrl(baseUri, line)
                    bestAudioUrl = curAudioGroup?.let { audioGroups[it] }
                }
                curAudioOnly = false
                curAudioGroup = null
            }
        }
        return bestVideoUrl to bestAudioUrl
    }

    /**
     * Parses MPEG-DASH (.mpd) manifests with full support for:
     * - BaseURL inheritance (MPD -> Period -> AdaptationSet -> Representation)
     * - SegmentTemplate + SegmentTimeline (including r="-1" repeats)
     * - SegmentTemplate + fixed duration/timescale/startNumber
     * - SegmentList (Initialization + SegmentURL)
     * - Progressive single-file BaseURL representations
     * - DRM detection via ContentProtection schemeIdUri
     */
    fun parseDashMpd(mpdUrl: String, xmlText: String): DashManifest {
        val videoTracks = mutableListOf<DashTrack>()
        val audioTracks = mutableListOf<DashTrack>()
        var hasDrm = false

        // Quick DRM check before deep XML parsing
        val lowerXml = xmlText.lowercase(Locale.ROOT)
        if (lowerXml.contains("contentprotection") && drmSchemeIds.any { lowerXml.contains(it) }) {
            hasDrm = true
        }

        var mpdBase = mpdUrl
        var periodDurationSec = 0.0
        var periodBase: String? = null

        var inAdaptationSet = false
        var adMime = ""
        var adContentType = ""
        var adCodecs = ""
        var adBase: String? = null
        var adTemplate: TemplateSpec? = null
        var adList: SegmentListSpec? = null

        var inRepresentation = false
        var repId = ""
        var repMime = ""
        var repCodecs = ""
        var repBw = 0L
        var repWidth = 0
        var repHeight = 0
        var repBase: String? = null
        var repTemplate: TemplateSpec? = null
        var repList: SegmentListSpec? = null

        var inTimeline = false
        var activeTemplate: TemplateSpec? = null
        var activeList: SegmentListSpec? = null
        var timelineTime = 0L

        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser().apply { setInput(StringReader(xmlText)) }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "MPD" -> {
                            val dur = parser.getAttributeValue(null, "mediaPresentationDuration")
                            if (!dur.isNullOrBlank()) periodDurationSec = parseIsoDurationSeconds(dur)
                        }
                        "Period" -> {
                            periodBase = null
                            val dur = parser.getAttributeValue(null, "duration")
                            if (!dur.isNullOrBlank()) periodDurationSec = parseIsoDurationSeconds(dur)
                        }
                        "BaseURL" -> {
                            val text = runCatching { parser.nextText().trim() }.getOrDefault("")
                            if (text.isNotEmpty()) {
                                when {
                                    inRepresentation -> repBase = resolveUrl(URI(adBase ?: periodBase ?: mpdBase), text)
                                    inAdaptationSet -> adBase = resolveUrl(URI(periodBase ?: mpdBase), text)
                                    else -> {
                                        if (periodBase == null && mpdBase == mpdUrl) {
                                            mpdBase = resolveUrl(URI(mpdUrl), text)
                                        } else {
                                            periodBase = resolveUrl(URI(mpdBase), text)
                                        }
                                    }
                                }
                            }
                        }
                        "AdaptationSet" -> {
                            inAdaptationSet = true
                            adMime = parser.getAttributeValue(null, "mimeType").orEmpty()
                            adContentType = parser.getAttributeValue(null, "contentType").orEmpty()
                            adCodecs = parser.getAttributeValue(null, "codecs").orEmpty()
                            adBase = null
                            adTemplate = null
                            adList = null
                        }
                        "Representation" -> {
                            inRepresentation = true
                            repId = parser.getAttributeValue(null, "id").orEmpty()
                            repMime = parser.getAttributeValue(null, "mimeType").orEmpty()
                            repCodecs = parser.getAttributeValue(null, "codecs").orEmpty()
                            repBw = parser.getAttributeValue(null, "bandwidth")?.toLongOrNull() ?: 0L
                            repWidth = parser.getAttributeValue(null, "width")?.toIntOrNull() ?: 0
                            repHeight = parser.getAttributeValue(null, "height")?.toIntOrNull() ?: 0
                            repBase = null
                            repTemplate = null
                            repList = null
                        }
                        "SegmentTemplate" -> {
                            val spec = TemplateSpec(
                                initialization = parser.getAttributeValue(null, "initialization"),
                                media = parser.getAttributeValue(null, "media"),
                                timescale = parser.getAttributeValue(null, "timescale")?.toLongOrNull()?.coerceAtLeast(1L) ?: 1L,
                                duration = parser.getAttributeValue(null, "duration")?.toLongOrNull() ?: 0L,
                                startNumber = parser.getAttributeValue(null, "startNumber")?.toLongOrNull() ?: 1L
                            )
                            if (inRepresentation) repTemplate = spec else if (inAdaptationSet) adTemplate = spec
                            activeTemplate = spec
                            timelineTime = 0L
                        }
                        "SegmentTimeline" -> inTimeline = true
                        "S" -> if (inTimeline && activeTemplate != null) {
                            val t = parser.getAttributeValue(null, "t")?.toLongOrNull()
                            val d = parser.getAttributeValue(null, "d")?.toLongOrNull() ?: 0L
                            val r = parser.getAttributeValue(null, "r")?.toIntOrNull() ?: 0
                            if (t != null) timelineTime = t
                            val repeatCount = when {
                                r >= 0 -> r
                                r == -1 && d > 0L && periodDurationSec > 0.0 -> {
                                    val totalTicks = (periodDurationSec * activeTemplate.timescale).toLong()
                                    val rem = (totalTicks - timelineTime).coerceAtLeast(d)
                                    ((rem / d).toInt() - 1).coerceIn(0, 5000)
                                }
                                else -> 0
                            }
                            if (d > 0L) {
                                for (i in 0..repeatCount) {
                                    activeTemplate.timelineEntries.add(timelineTime to d)
                                    timelineTime += d
                                    if (activeTemplate.timelineEntries.size >= 5000) break
                                }
                            }
                        }
                        "SegmentList" -> {
                            val spec = SegmentListSpec()
                            if (inRepresentation) repList = spec else if (inAdaptationSet) adList = spec
                            activeList = spec
                        }
                        "Initialization" -> {
                            val src = parser.getAttributeValue(null, "sourceURL")
                            if (!src.isNullOrBlank()) activeList?.initUrl = src
                        }
                        "SegmentURL" -> {
                            val m = parser.getAttributeValue(null, "media")
                            if (!m.isNullOrBlank()) activeList?.segments?.add(m)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name.substringAfter(':')) {
                        "SegmentTimeline" -> inTimeline = false
                        "SegmentTemplate" -> activeTemplate = null
                        "SegmentList" -> activeList = null
                        "Representation" -> {
                            val effMime = repMime.ifBlank { adMime }.lowercase(Locale.ROOT)
                            val effType = adContentType.lowercase(Locale.ROOT)
                            val effCodecs = repCodecs.ifBlank { adCodecs }.lowercase(Locale.ROOT)
                            val isVideo = effType == "video" || effMime.startsWith("video/") || repHeight > 0 ||
                                effCodecs.startsWith("avc") || effCodecs.startsWith("hvc") || effCodecs.startsWith("hev") ||
                                effCodecs.startsWith("vp9") || effCodecs.startsWith("vp09") || effCodecs.startsWith("av01")
                            val isAudio = !isVideo && (effType == "audio" || effMime.startsWith("audio/") ||
                                effCodecs.startsWith("mp4a") || effCodecs.startsWith("opus") || effCodecs.startsWith("ec-3"))

                            val baseUri = URI(repBase ?: adBase ?: periodBase ?: mpdBase)
                            val tpl = repTemplate ?: adTemplate
                            val slist = repList ?: adList

                            val (initUrl, segUrls) = buildDashTrackUrls(
                                baseUri = baseUri,
                                repBase = repBase,
                                template = tpl,
                                segmentList = slist,
                                repId = repId,
                                bandwidth = repBw,
                                durationSec = periodDurationSec
                            )

                            if (segUrls.isNotEmpty() || !initUrl.isNullOrBlank()) {
                                val track = DashTrack(
                                    id = repId,
                                    isVideo = isVideo,
                                    mimeType = effMime,
                                    codecs = effCodecs,
                                    bandwidth = repBw,
                                    width = repWidth,
                                    height = repHeight,
                                    initUrl = initUrl,
                                    segmentUrls = segUrls
                                )
                                if (isVideo) videoTracks.add(track)
                                else if (isAudio) audioTracks.add(track)
                            }
                            inRepresentation = false
                            repTemplate = null
                            repList = null
                            repBase = null
                        }
                        "AdaptationSet" -> {
                            inAdaptationSet = false
                            adTemplate = null
                            adList = null
                            adBase = null
                        }
                    }
                }
            }
            event = parser.next()
        }

        return DashManifest(
            baseUrl = mpdBase,
            hasDrm = hasDrm,
            videoTracks = videoTracks,
            audioTracks = audioTracks
        )
    }

    private data class TemplateSpec(
        val initialization: String?,
        val media: String?,
        val timescale: Long,
        val duration: Long,
        val startNumber: Long,
        val timelineEntries: MutableList<Pair<Long, Long>> = mutableListOf()
    )

    private data class SegmentListSpec(
        var initUrl: String? = null,
        val segments: MutableList<String> = mutableListOf()
    )

    private fun buildDashTrackUrls(
        baseUri: URI,
        repBase: String?,
        template: TemplateSpec?,
        segmentList: SegmentListSpec?,
        repId: String,
        bandwidth: Long,
        durationSec: Double
    ): Pair<String?, List<String>> {
        if (template != null && !template.media.isNullOrBlank()) {
            val initUrl = template.initialization?.let {
                resolveUrl(baseUri, substituteDashTemplate(it, repId, bandwidth, 0L, 0L))
            }
            val segs = mutableListOf<String>()
            if (template.timelineEntries.isNotEmpty()) {
                template.timelineEntries.forEachIndexed { idx, (time, _) ->
                    val num = template.startNumber + idx
                    segs.add(resolveUrl(baseUri, substituteDashTemplate(template.media, repId, bandwidth, num, time)))
                }
            } else if (template.duration > 0L && durationSec > 0.0) {
                val segDurationSec = template.duration.toDouble() / template.timescale.toDouble()
                val totalSegs = ceil(durationSec / segDurationSec).toInt().coerceIn(1, 5000)
                for (idx in 0 until totalSegs) {
                    val num = template.startNumber + idx
                    val time = idx * template.duration
                    segs.add(resolveUrl(baseUri, substituteDashTemplate(template.media, repId, bandwidth, num, time)))
                }
            }
            return initUrl to segs
        }
        if (segmentList != null && segmentList.segments.isNotEmpty()) {
            val initUrl = segmentList.initUrl?.let { resolveUrl(baseUri, it) }
            val segs = segmentList.segments.map { resolveUrl(baseUri, it) }
            return initUrl to segs
        }
        if (!repBase.isNullOrBlank()) {
            return null to listOf(repBase)
        }
        return null to emptyList()
    }

    private fun substituteDashTemplate(
        raw: String,
        repId: String,
        bandwidth: Long,
        number: Long,
        time: Long
    ): String {
        var result = raw
            .replace("\$RepresentationID\$", repId)
            .replace("\$Bandwidth\$", bandwidth.toString())
            .replace("\$\$", "$")

        result = Regex("\\\$Number(%0\\d+d)?\\\$").replace(result) { match ->
            val fmt = match.groupValues.getOrNull(1).orEmpty()
            if (fmt.isNotEmpty()) String.format(Locale.US, fmt, number) else number.toString()
        }
        result = Regex("\\\$Time(%0\\d+d)?\\\$").replace(result) { match ->
            val fmt = match.groupValues.getOrNull(1).orEmpty()
            if (fmt.isNotEmpty()) String.format(Locale.US, fmt, time) else time.toString()
        }
        return result
    }

    private fun parseIsoDurationSeconds(iso: String): Double {
        val m = Regex("P(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?(?:([\\d.]+)S)?", RegexOption.IGNORE_CASE).find(iso)
            ?: return 0.0
        val days = m.groupValues[1].toDoubleOrNull() ?: 0.0
        val hours = m.groupValues[2].toDoubleOrNull() ?: 0.0
        val mins = m.groupValues[3].toDoubleOrNull() ?: 0.0
        val secs = m.groupValues[4].toDoubleOrNull() ?: 0.0
        return days * 86400.0 + hours * 3600.0 + mins * 60.0 + secs
    }

    private fun resolveUrl(baseUri: URI, relative: String): String =
        runCatching { baseUri.resolve(relative.trim()).toString() }.getOrDefault(relative.trim())

    /**
     * Real-time passive network sniffer injected on regular pages (never on benchmarks or Cloudflare challenge pages).
     * Hooks fetch(), XMLHttpRequest.open(), and video play events to capture HLS (.m3u8), DASH (.mpd),
     * and progressive video streams the instant modern JS players request them.
     */
    fun mediaSnifferJs(): String = """
        (function() {
            if (window.__balibrowse_media_sniffer) return;
            window.__balibrowse_media_sniffer = true;
            var seen = {};
            var report = function(rawUrl, res, w, h) {
                try {
                    if (!rawUrl || typeof rawUrl !== 'string') return;
                    var u = rawUrl.trim().replace(/\\u002[fF]/g, '/').replace(/\\\//g, '/');
                    if (u.indexOf('//') === 0) u = location.protocol + u;
                    if (u.indexOf('http://') !== 0 && u.indexOf('https://') !== 0) return;
                    if (seen[u]) return;
                    var l = u.toLowerCase();
                    if (/\.(ts|m2ts|m4s|cmfv|cmfa|js|mjs|css|png|jpg|jpeg|webp|gif|svg|woff2?|json|vtt|srt)(\?|#|$)/i.test(l)) return;
                    if (/[?&](bytestart|byteend|sq)=/i.test(l) || /[?&]range=\d+-\d+/i.test(l)) return;
                    if (/(storyboard|sprite|doubleclick|googlesyndication|\/cdn-cgi\/|\/beacon|\/analytics|mime=audio|\/audio\/)/i.test(l)) return;
                    var isHit = /\.(mp4|m3u8|mpd|webm|mkv|mov|m4v)(\?|#|$)/i.test(l) ||
                        l.indexOf('.m3u8') !== -1 ||
                        l.indexOf('.mpd') !== -1 ||
                        l.indexOf('/hls/') !== -1 ||
                        l.indexOf('/dash/') !== -1 ||
                        l.indexOf('videoplayback') !== -1 ||
                        l.indexOf('mime=video') !== -1 ||
                        l.indexOf('get_video') !== -1;
                    if (!isHit) return;
                    seen[u] = true;
                    if (window.BaliMediaBridge && window.BaliMediaBridge.onMediaFound) {
                        window.BaliMediaBridge.onMediaFound(u, document.title || 'Video', res || '', w || 0, h || 0);
                    }
                } catch(e) {}
            };
            if (window.fetch) {
                var origFetch = window.fetch;
                window.fetch = function(input, init) {
                    try {
                        var u = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                        report(u, '', 0, 0);
                    } catch(e) {}
                    return origFetch.apply(this, arguments);
                };
            }
            if (window.XMLHttpRequest && XMLHttpRequest.prototype.open) {
                var origOpen = XMLHttpRequest.prototype.open;
                XMLHttpRequest.prototype.open = function(method, url) {
                    try { report(String(url || ''), '', 0, 0); } catch(e) {}
                    return origOpen.apply(this, arguments);
                };
            }
            document.addEventListener('play', function(e) {
                try {
                    var el = e.target;
                    if (el && el.tagName === 'VIDEO') {
                        report(el.currentSrc || el.src, el.getAttribute('data-res') || '', el.videoWidth || 0, el.videoHeight || 0);
                    }
                } catch(err) {}
            }, true);
        })();
    """.trimIndent()

    /**
     * Deep DOM + iframe + Metadata + Script (with \/ and \u002F unescape) + PerformanceResourceTiming scanner.
     * Reliably captures full progressive videos AND adaptive HLS (.m3u8) / DASH (.mpd) manifests.
     */
    fun scanPageMediaJs(): String = """
        (function() {
            var found = [];
            var seen = {};
            var isBad = function(u) {
                var l = u.toLowerCase();
                if (/\.(ts|m2ts|m4s|cmfv|cmfa|mp3|m4a|aac|ogg|flac|wav|opus|wma|vtt|srt|jpg|jpeg|png|webp|gif|svg)(\?|#|$)/i.test(l)) return true;
                if (/[?&](bytestart|byteend|sq)=/i.test(l) || /[?&]range=\d+-\d+/i.test(l)) return true;
                if (/(storyboard|sprite|doubleclick|googlesyndication|\/cdn-cgi\/|\/beacon|\/analytics)/i.test(l)) return true;
                if (/(mime=audio|\/audio\/|audio[-_]?only)/i.test(l)) return true;
                if (l.indexOf('.m3u8') === -1 && l.indexOf('.mpd') === -1) {
                    var fname = (l.split('?')[0].split('#')[0].split('/').pop() || '');
                    if (/^(init|header)([-_.]|$)/i.test(fname)) return true;
                    if (/^(seg|segment|chunk|frag|fragment)[-_]?\d+\.(ts|m4s|mp4|webm|m4v)$/i.test(fname)) return true;
                }
                return false;
            };
            var pushUrl = function(u, label, res, w, h) {
                if (!u || typeof u !== 'string') return;
                u = u.trim().replace(/\\u002[fF]/g, '/').replace(/\\\//g, '/');
                if (u.indexOf('//') === 0) u = location.protocol + u;
                if (u.indexOf('http://') !== 0 && u.indexOf('https://') !== 0) return;
                if (seen[u] || isBad(u)) return;
                seen[u] = true;
                found.push({ url: u, title: label || document.title || 'Video', res: res || '', w: w || 0, h: h || 0 });
            };
            var scanDoc = function(doc) {
                try {
                    doc.querySelectorAll('video').forEach(function(el) {
                        if (el.duration && isFinite(el.duration) && el.duration > 0 && el.duration < 2.5) return;
                        var vw = el.videoWidth || 0;
                        var vh = el.videoHeight || 0;
                        if (vw > 0 && vw < 100 && vh > 0 && vh < 100) return;
                        var t = el.getAttribute('title') || doc.title || document.title;
                        pushUrl(el.currentSrc || el.src, t, el.getAttribute('data-res') || el.getAttribute('label') || '', vw, vh);
                        el.querySelectorAll('source').forEach(function(s) {
                            var lbl = s.getAttribute('label') || s.getAttribute('res') || (s.getAttribute('size') ? s.getAttribute('size') + 'p' : '');
                            pushUrl(s.src, t, lbl, vw, vh);
                        });
                    });
                    doc.querySelectorAll('a[href]').forEach(function(a) {
                        var h = a.href || '';
                        if (/\.(mp4|m3u8|mpd|webm|mkv|mov|m4v)(\?|#|$)/i.test(h)) {
                            pushUrl(h, a.textContent || doc.title, '', 0, 0);
                        }
                    });
                    doc.querySelectorAll('meta[property="og:video"], meta[property="og:video:secure_url"], meta[name="twitter:player:stream"]').forEach(function(m) {
                        pushUrl(m.content, doc.title, '', 0, 0);
                    });
                    doc.querySelectorAll('script[type="application/ld+json"]').forEach(function(sc) {
                        try {
                            var txt = (sc.textContent || '').replace(/\\u002[fF]/g, '/').replace(/\\\//g, '/');
                            var matches = txt.match(/https?:\/\/[^"'\s]+\.(?:mp4|m3u8|mpd|webm|mkv|mov|m4v)(?:\?[^"'\s]*)?/gi);
                            if (matches) matches.slice(0, 15).forEach(function(u) { pushUrl(u, doc.title, '', 0, 0); });
                        } catch(e) {}
                    });
                    var scripts = doc.querySelectorAll('script:not([src])');
                    for (var sIdx = 0; sIdx < scripts.length && sIdx < 35; sIdx++) {
                        var body = (scripts[sIdx].textContent || '').replace(/\\u002[fF]/g, '/').replace(/\\\//g, '/');
                        if (body.length > 300000) continue;
                        var sm = body.match(/https?:\/\/[^"'\s\\]+\.(?:mp4|m3u8|mpd|webm|mkv|mov|m4v)(?:\?[^"'\s\\]*)?/gi);
                        if (sm) {
                            for (var k = 0; k < sm.length && k < 18; k++) {
                                pushUrl(sm[k], doc.title, '', 0, 0);
                            }
                        }
                    }
                    if (doc.defaultView && doc.defaultView.performance && doc.defaultView.performance.getEntriesByType) {
                        var res = doc.defaultView.performance.getEntriesByType('resource');
                        for (var i = 0; i < res.length && i < 400; i++) {
                            var name = res[i].name || '';
                            if (/\.(mp4|m3u8|mpd|webm|mkv|mov|m4v)(\?|#|$)/i.test(name) ||
                                name.indexOf('/hls/') !== -1 ||
                                name.indexOf('/dash/') !== -1 ||
                                name.indexOf('videoplayback') !== -1 ||
                                name.indexOf('mime=video') !== -1) {
                                pushUrl(name, doc.title, '', 0, 0);
                            }
                        }
                    }
                } catch(e) {}
            };
            scanDoc(document);
            document.querySelectorAll('iframe').forEach(function(f) {
                try {
                    if (f.contentDocument) scanDoc(f.contentDocument);
                } catch(e) {}
            });
            return JSON.stringify(found.slice(0, 60));
        })();
    """.trimIndent()
}
