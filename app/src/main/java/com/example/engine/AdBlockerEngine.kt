package com.example.engine

import android.content.Context
import android.webkit.WebResourceResponse
import com.example.model.AdBlockLevel
import com.example.model.CustomFilterList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

data class FilterListPreset(
    val name: String,
    val description: String,
    val url: String
)

data class FilterListFetchResult(
    val ruleCount: Int,
    val updatedAt: Long,
    val error: String? = null
)

object AdBlockerEngine {

    val PRESETS = listOf(
        FilterListPreset(
            name = "EasyList",
            description = "Daftar blokir iklan global paling populer",
            url = "https://easylist.to/easylist/easylist.txt"
        ),
        FilterListPreset(
            name = "EasyPrivacy",
            description = "Blokir pelacak, piksel & analitik lintas situs",
            url = "https://easylist.to/easylist/easyprivacy.txt"
        ),
        FilterListPreset(
            name = "Peter Lowe's List",
            description = "Daftar ringan domain iklan & tracking server",
            url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext"
        ),
        FilterListPreset(
            name = "HaGeZi Multi Lite",
            description = "Proteksi iklan, popunder & malware ringan",
            url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/light.txt"
        ),
        FilterListPreset(
            name = "AdGuard Mobile Ads",
            description = "Khusus iklan banner & pop-up situs mobile",
            url = "https://raw.githubusercontent.com/AdguardTeam/FiltersRegistry/master/filters/filter_11_Mobile/filter.txt"
        )
    )

    private val standardHosts: HashSet<String> = hashSetOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "adnxs.com",
        "adsrvr.org",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "criteo.com",
        "criteo.net",
        "taboola.com",
        "outbrain.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "exoclick.com",
        "mgid.com",
        "revcontent.com",
        "amazon-adsystem.com",
        "zedo.com",
        "serving-sys.com",
        "moatads.com",
        "advertising.com",
        "yieldmo.com",
        "sharethrough.com",
        "smartadserver.com",
        "adform.net",
        "media.net",
        "inmobi.com",
        "unityads.unity3d.com",
        "applovin.com",
        "vungle.com",
        "ironsrc.com",
        "coinhive.com",
        "coin-hive.com",
        "cryptoloot.pro",
        "adskeeper.com",
        "adskeeper.co.uk",
        "juicyads.com",
        "trafficjunky.com",
        "trafficjunky.net",
        "plugrush.com",
        "clickadu.com",
        "hilltopads.net",
        "bidvertiser.com",
        "richads.com",
        "evadav.com",
        "galaksion.com",
        "monetag.com",
        "tsyndicate.com",
        "realsrv.com",
        "magsrv.com",
        "bidgear.com",
        "highperformanceformat.com",
        "profitabledisplaynetwork.com",
        "profitableratecpm.com",
        "onclickalgo.com",
        "dolohen.com",
        "alwingulla.com",
        "syndication.exoclick.com",
        "a.magsrv.com",
        "syndication.realsrv.com"
    )

    private val aggressiveExtraHosts: HashSet<String> = hashSetOf(
        "googletagmanager.com",
        "googletagservices.com",
        "google-analytics.com",
        "analytics.google.com",
        "scorecardresearch.com",
        "quantserve.com",
        "hotjar.com",
        "bat.bing.com",
        "histats.com",
        "statcounter.com",
        "mc.yandex.ru",
        "an.yandex.ru",
        "yadro.ru",
        "top-fwz1.mail.ru",
        "teads.tv",
        "onetag-sys.com",
        "3lift.com",
        "indexww.com",
        "lijit.com",
        "sovrn.com",
        "bidswitch.net",
        "gumgum.com",
        "triplelift.com",
        "sonobi.com",
        "rhythmone.com",
        "spotxchange.com",
        "springserve.com",
        "adpushup.com",
        "ezoic.net",
        "ezojs.com",
        "mediavine.com",
        "freestar.com",
        "publift.com",
        "snigelweb.com",
        "setupad.com",
        "playwire.com",
        "adthrive.com",
        "innity.net",
        "innity.com",
        "admicro.vn",
        "adtrue.com",
        "genieesspv.jp",
        "microad.jp",
        "fluct.jp",
        "pushwoosh.com",
        "onesignal.com",
        "pushengage.com",
        "izooto.com",
        "webpushs.com",
        "pushwelcome.com",
        "notifpush.com",
        "newrelic.com",
        "nr-data.net",
        "sentry.io",
        "bugsnag.com",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "branch.io",
        "adjust.com",
        "appsflyer.com",
        "kochava.com",
        "omtrdc.net",
        "demdex.net",
        "krxd.net",
        "bluekai.com",
        "rlcdn.com",
        "tapad.com",
        "agkn.com",
        "exelator.com",
        "mathtag.com",
        "adsafeprotected.com",
        "doubleverify.com",
        "iasds01.com",
        "chartbeat.com",
        "chartbeat.net",
        "parse.ly",
        "parsely.com",
        "crazyegg.com",
        "mouseflow.com",
        "luckyorange.com",
        "fullstory.com",
        "clarity.ms",
        "heapanalytics.com",
        "kissmetrics.com",
        "adcolony.com",
        "fyber.com",
        "chartboost.com",
        "tapjoy.com",
        "smaato.net",
        "verve.com",
        "adcash.com",
        "yllix.com",
        "adf.ly",
        "ouo.io",
        "linkvertise.com"
    )

    private val strictExtraHosts: HashSet<String> = hashSetOf(
        "connect.facebook.net",
        "pixel.facebook.com",
        "ads.twitter.com",
        "analytics.twitter.com",
        "static.ads-twitter.com",
        "analytics.tiktok.com",
        "ads.tiktok.com",
        "ads.linkedin.com",
        "px.ads.linkedin.com",
        "snap.licdn.com",
        "ct.pinterest.com",
        "ads.pinterest.com",
        "events.reddit.com",
        "alb.reddit.com",
        "pixel.reddit.com",
        "sc-static.net",
        "tr.snapchat.com",
        "cookielaw.org",
        "onetrust.com",
        "cookiebot.com",
        "consensu.org",
        "privacy-mgmt.com",
        "quantcast.mgr.consensu.org",
        "cdn.privacy-mgmt.com",
        "fundingchoicesmessages.google.com",
        "browser-intake-datadoghq.com",
        "logrocket.com",
        "smartlook.com",
        "inspectlet.com",
        "sessioncam.com",
        "optimizely.com",
        "vwo.com",
        "visualwebsiteoptimizer.com",
        "usefathom.com",
        "plausible.io",
        "matomo.cloud",
        "piwik.pro"
    )

    private val standardPathPatterns = arrayOf(
        "/pagead/",
        "/adsbygoogle",
        "/adserver",
        "/popunder",
        "/doubleclick/",
        "/banner_ad"
    )

    private val aggressivePathPatterns = arrayOf(
        "/sponsored-content",
        "/ad-banner",
        "/ad_banner",
        "/ads/banner",
        "/vast.xml",
        "/preroll",
        "/pop.js",
        "/pops.js",
        "/pu.js",
        "analytics.js",
        "gtm.js",
        "fbevents.js",
        "prebid.js",
        "gpt.js",
        "show_ads.js",
        "adview.php"
    )

    private val strictPathPatterns = arrayOf(
        "/telemetry",
        "/tracking/",
        "/collect?",
        "/pixel.gif",
        "/beacon?",
        "/metrics/",
        "/cookielaw",
        "/cookie-consent"
    )

    private val benchmarkHosts = hashSetOf(
        "browserbench.org",
        "speedometer.app"
    )

    private val challengeAllowHosts = hashSetOf(
        "challenges.cloudflare.com",
        "turnstile.cloudflare.com",
        "hcaptcha.com",
        "assets.hcaptcha.com",
        "newassets.hcaptcha.com",
        "recaptcha.net",
        "arkoselabs.com",
        "funcaptcha.com"
    )

    private val challengePathPatterns = arrayOf(
        "/cdn-cgi/challenge-platform/",
        "/cdn-cgi/scripts/",
        "/cdn-cgi/rum",
        "/cdn-cgi/l/chk_jschl",
        "/turnstile/",
        "/recaptcha/"
    )

    private val googleMediaAllowHosts = hashSetOf(
        "googlevideo.com",
        "ytimg.com",
        "ggpht.com",
        "gstatic.com",
        "googleapis.com",
        "youtube.com",
        "youtu.be",
        "accounts.google.com",
        "myaccount.google.com",
        "consent.google.com",
        "ogs.google.com",
        "gds.google.com",
        "accounts.youtube.com",
        "googleusercontent.com"
    )

    private val authAllowHosts = hashSetOf(
        "accounts.google.com",
        "myaccount.google.com",
        "consent.google.com",
        "ogs.google.com",
        "gds.google.com",
        "accounts.youtube.com",
        "apis.google.com",
        "ssl.gstatic.com",
        "www.gstatic.com",
        "fonts.gstatic.com",
        "gstatic.com",
        "googleusercontent.com",
        "auth.meta.com",
        "accountscenter.facebook.com",
        "accountscenter.meta.com",
        "facebook.com",
        "fbcdn.net",
        "fbsbx.com",
        "meta.com",
        "login.live.com",
        "login.microsoftonline.com",
        "appleid.apple.com"
    )

    private val listHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private data class CompiledCustomRules(
        val blockedDomains: HashSet<String> = hashSetOf(),
        val allowedDomains: HashSet<String> = hashSetOf(),
        val urlPatterns: List<String> = emptyList(),
        val cssSelectors: List<String> = emptyList()
    )

    @Volatile
    private var compiledCustom: CompiledCustomRules = CompiledCustomRules()

    private val emptyResponseBytes = ByteArray(0)

    fun listsDir(context: Context): File = File(context.filesDir, "adblock_lists").apply { mkdirs() }

    fun listFile(context: Context, listId: String): File = File(listsDir(context), "$listId.txt")

    fun customRuleCount(): Int {
        val c = compiledCustom
        return c.blockedDomains.size + c.urlPatterns.size + c.cssSelectors.size
    }

    fun totalBuiltInRuleCount(level: AdBlockLevel): Int {
        return when (level) {
            AdBlockLevel.STANDARD -> standardHosts.size + standardPathPatterns.size
            AdBlockLevel.AGGRESSIVE -> standardHosts.size + aggressiveExtraHosts.size + standardPathPatterns.size + aggressivePathPatterns.size
            AdBlockLevel.STRICT -> standardHosts.size + aggressiveExtraHosts.size + strictExtraHosts.size +
                standardPathPatterns.size + aggressivePathPatterns.size + strictPathPatterns.size
        }
    }

    fun isBenchmarkHost(host: String): Boolean {
        if (host.isEmpty()) return false
        return matchesDomainSet(host, benchmarkHosts)
    }

    fun isChallengeHostOrUrl(host: String, url: String?): Boolean {
        if (host.isNotEmpty() && matchesDomainSet(host, challengeAllowHosts)) return true
        if (!url.isNullOrBlank()) {
            val lower = url.lowercase(Locale.ROOT)
            for (p in challengePathPatterns) {
                if (lower.contains(p)) return true
            }
            if (lower.contains("challenges.cloudflare.com") || lower.contains("__cf_chl_")) return true
        }
        return false
    }

    fun isChallengePageTitle(title: String?): Boolean {
        if (title.isNullOrBlank()) return false
        val t = title.lowercase(Locale.ROOT)
        return t.contains("just a moment") ||
            t.contains("attention required") ||
            t.contains("checking your browser") ||
            t.contains("verifying you are human") ||
            t.contains("security check")
    }

    /**
     * Ultra-fast host extraction without allocating android.net.Uri objects on the WebView IO thread.
     */
    fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val startIdx = url.indexOf("://")
        val afterScheme = if (startIdx >= 0) startIdx + 3 else 0
        var endIdx = url.length
        for (i in afterScheme until url.length) {
            val ch = url[i]
            if (ch == '/' || ch == '?' || ch == '#' || ch == ':') {
                endIdx = i
                break
            }
        }
        if (endIdx <= afterScheme) return ""
        var host = url.substring(afterScheme, endIdx).lowercase(Locale.ROOT)
        val atIdx = host.lastIndexOf('@')
        if (atIdx >= 0 && atIdx + 1 < host.length) host = host.substring(atIdx + 1)
        if (host.startsWith("www.")) host = host.substring(4)
        return host
    }

    /**
     * O(labels) suffix lookup against a HashSet instead of O(N) linear scan.
     */
    private fun matchesDomainSet(host: String, set: HashSet<String>): Boolean {
        if (host.isEmpty() || set.isEmpty()) return false
        if (set.contains(host)) return true
        var dot = host.indexOf('.')
        while (dot != -1 && dot + 1 < host.length) {
            val parent = host.substring(dot + 1)
            if (set.contains(parent)) return true
            dot = host.indexOf('.', dot + 1)
        }
        return false
    }

    fun isAdOrPopupHost(host: String): Boolean {
        if (host.isEmpty()) return false
        if (matchesDomainSet(host, challengeAllowHosts)) return false
        return matchesDomainSet(host, standardHosts) ||
            matchesDomainSet(host, aggressiveExtraHosts) ||
            matchesDomainSet(host, compiledCustom.blockedDomains)
    }

    fun shouldBlock(
        requestUrl: String?,
        pageHost: String,
        whitelist: Set<String>,
        level: AdBlockLevel = AdBlockLevel.AGGRESSIVE
    ): Boolean {
        if (requestUrl.isNullOrBlank()) return false
        if (pageHost.isNotEmpty() && whitelist.isNotEmpty()) {
            if (whitelist.any { pageHost == it || pageHost.endsWith(".$it") }) return false
        }
        val lower = requestUrl.lowercase(Locale.ROOT)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false

        val host = extractHost(lower)
        // Always exempt Cloudflare / Turnstile / CAPTCHA verification traffic so sites load cleanly
        if (isChallengeHostOrUrl(host, lower)) return false

        val isYouTubePage = SiteEnhancerEngine.isYouTubeHost(pageHost)
        val isFacebookPage = SiteEnhancerEngine.isFacebookHost(pageHost) || SiteEnhancerEngine.isMetaAuthHost(pageHost)
        val isGoogleAuthPage = SiteEnhancerEngine.isGoogleAuthHost(pageHost) || SiteEnhancerEngine.isGoogleAuthHost(host)
        val isAuthRequest = (host.isNotEmpty() && matchesDomainSet(host, authAllowHosts)) &&
            (isGoogleAuthPage || isFacebookPage || isYouTubePage || SiteEnhancerEngine.isAuthUrlOrHost(host, lower))

        // Never block Google/YouTube/Meta/Facebook authentication, consent, BotGuard, or login SDK resources
        if (isGoogleAuthPage) {
            if (!lower.contains("/pagead/") && !lower.contains("/api/stats/ads")) {
                return false
            }
        }
        if (isAuthRequest) {
            return false
        }
        // On Facebook/Meta pages, allow connect.facebook.net (login/SDK) while still blocking unrelated ad networks
        if (isFacebookPage && (host == "connect.facebook.net" || host.endsWith(".facebook.net"))) {
            return false
        }

        // On YouTube & YouTube Music, never block Google media/CDN/API hosts required for rendering & playback
        if (isYouTubePage && host.isNotEmpty() && matchesDomainSet(host, googleMediaAllowHosts)) {
            if (!lower.contains("/pagead/") && !lower.contains("/api/stats/ads") && !lower.contains("/ptracking")) {
                return false
            }
        }

        val custom = compiledCustom

        // 1. Check custom exception rules (@@||domain.com^)
        if (host.isNotEmpty() && matchesDomainSet(host, custom.allowedDomains)) {
            return false
        }

        // 2. Check custom blocked domains (O(1) label walk)
        if (host.isNotEmpty() && matchesDomainSet(host, custom.blockedDomains)) {
            return true
        }

        // 3. Check tiered built-in host sets (O(1) label walk)
        if (host.isNotEmpty()) {
            if (matchesDomainSet(host, standardHosts)) return true
            if (level != AdBlockLevel.STANDARD && matchesDomainSet(host, aggressiveExtraHosts)) return true
            if (level == AdBlockLevel.STRICT && matchesDomainSet(host, strictExtraHosts)) return true
        }

        // 4. Fast path substring checks
        for (p in standardPathPatterns) {
            if (lower.contains(p)) return true
        }
        if (level != AdBlockLevel.STANDARD && !isYouTubePage && !isFacebookPage && !isGoogleAuthPage) {
            for (p in aggressivePathPatterns) {
                if (lower.contains(p)) return true
            }
        }
        if (level == AdBlockLevel.STRICT && !isYouTubePage && !isFacebookPage && !isGoogleAuthPage) {
            for (p in strictPathPatterns) {
                if (lower.contains(p)) return true
            }
        }
        for (p in custom.urlPatterns) {
            if (lower.contains(p)) return true
        }
        return false
    }

    fun createEmptyResponse(): WebResourceResponse {
        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(emptyResponseBytes))
    }

    fun reloadCustomRules(
        context: Context,
        lists: List<CustomFilterList>,
        manualRules: List<String>
    ) {
        val blocked = HashSet<String>(4096)
        val allowed = HashSet<String>(64)
        val patterns = ArrayList<String>(128)
        val selectors = ArrayList<String>(64)

        manualRules.forEach { parseRuleLine(it, blocked, allowed, patterns, selectors) }

        lists.filter { it.enabled }.forEach { list ->
            val file = listFile(context, list.id)
            if (file.exists()) {
                runCatching {
                    file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                        var count = 0
                        lines.forEach { line ->
                            if (count < 40_000) {
                                if (parseRuleLine(line, blocked, allowed, patterns, selectors)) {
                                    count++
                                }
                            }
                        }
                    }
                }
            }
        }

        compiledCustom = CompiledCustomRules(
            blockedDomains = blocked,
            allowedDomains = allowed,
            urlPatterns = patterns.take(600),
            cssSelectors = selectors.take(200)
        )
    }

    suspend fun downloadAndSaveFilterList(
        context: Context,
        listId: String,
        url: String
    ): FilterListFetchResult = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "BaliBrowser/2.0 AdBlockFilterFetcher")
                .build()
            listHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext FilterListFetchResult(0, 0L, "HTTP ${resp.code}")
                }
                val body = resp.body?.string() ?: return@withContext FilterListFetchResult(0, 0L, "Respons kosong")
                val file = listFile(context, listId)
                val kept = ArrayList<String>()
                var ruleCount = 0
                body.lineSequence().forEach { rawLine ->
                    val line = rawLine.trim()
                    if (isUsefulRuleLine(line) && ruleCount < 40_000) {
                        kept.add(line)
                        ruleCount++
                    }
                }
                file.writeText(kept.joinToString("\n"), Charsets.UTF_8)
                FilterListFetchResult(ruleCount, System.currentTimeMillis(), null)
            }
        }.getOrElse {
            FilterListFetchResult(0, 0L, it.localizedMessage ?: "Gagal mengunduh filter list")
        }
    }

    fun deleteFilterListCache(context: Context, listId: String) {
        runCatching { listFile(context, listId).delete() }
    }

    private fun isUsefulRuleLine(line: String): Boolean {
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("[") || line.startsWith("# ")) return false
        return line.startsWith("||") ||
            line.startsWith("@@||") ||
            line.startsWith("0.0.0.0 ") ||
            line.startsWith("127.0.0.1 ") ||
            line.startsWith("##") ||
            line.startsWith("/") ||
            (!line.contains(' ') && line.contains('.') && !line.contains('#'))
    }

    private fun parseRuleLine(
        raw: String,
        blocked: HashSet<String>,
        allowed: HashSet<String>,
        patterns: MutableList<String>,
        selectors: MutableList<String>
    ): Boolean {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("[") || line.startsWith("#")) {
            if (line.startsWith("##") && line.length > 3) {
                val sel = line.substring(2).trim()
                if (sel.isNotEmpty() && !sel.contains(":has(") && selectors.size < 200) {
                    selectors.add(sel)
                    return true
                }
            }
            return false
        }

        // Exception rule: @@||domain.com^
        if (line.startsWith("@@||")) {
            val dom = extractRuleDomain(line.substring(4))
            if (dom.isNotEmpty()) {
                allowed.add(dom)
                return true
            }
            return false
        }

        // ABP domain anchor: ||domain.com^
        if (line.startsWith("||")) {
            val dom = extractRuleDomain(line.substring(2))
            if (dom.isNotEmpty()) {
                blocked.add(dom)
                return true
            }
            return false
        }

        // Hosts format: 0.0.0.0 ads.example.com or 127.0.0.1 ads.example.com
        if (line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ")) {
            val dom = line.substringAfter(' ').trim().substringBefore(' ').lowercase(Locale.ROOT).removePrefix("www.")
            if (dom.isNotEmpty() && dom != "localhost" && dom.contains('.')) {
                blocked.add(dom)
                return true
            }
            return false
        }

        // Cosmetic rule containing ##
        val hashIdx = line.indexOf("##")
        if (hashIdx >= 0 && hashIdx + 2 < line.length) {
            val sel = line.substring(hashIdx + 2).trim()
            if (sel.isNotEmpty() && !sel.contains(":has(") && selectors.size < 200) {
                selectors.add(sel)
                return true
            }
            return false
        }

        // URL substring pattern
        if (line.startsWith("/") && line.length >= 4) {
            val pat = line.substringBefore('$').trimEnd('*').lowercase(Locale.ROOT)
            if (pat.length >= 4 && patterns.size < 600) {
                patterns.add(pat)
                return true
            }
            return false
        }

        // Plain domain rule
        val candidate = line.substringBefore('$').substringBefore('^').lowercase(Locale.ROOT).removePrefix("www.")
        if (isPlainDomain(candidate)) {
            blocked.add(candidate)
            return true
        }
        return false
    }

    private fun extractRuleDomain(afterAnchor: String): String {
        val raw = afterAnchor
            .substringBefore('^')
            .substringBefore('$')
            .substringBefore('/')
            .trim()
            .lowercase(Locale.ROOT)
            .removePrefix("www.")
        return if (isPlainDomain(raw)) raw else ""
    }

    private fun isPlainDomain(s: String): Boolean {
        if (s.length < 4 || s.length > 180 || !s.contains('.') || s.contains(' ') || s.contains('*')) return false
        for (ch in s) {
            val ok = (ch in 'a'..'z') || (ch in '0'..'9') || ch == '.' || ch == '-'
            if (!ok) return false
        }
        return !s.startsWith('.') && !s.endsWith('.')
    }

    fun cosmeticFilterJs(level: AdBlockLevel): String {
        val baseSelectors = arrayListOf(
            "ins.adsbygoogle",
            "[id^=\"google_ads_iframe\"]",
            "[id^=\"div-gpt-ad\"]",
            ".ad-container",
            ".ad-banner",
            ".ad-slot",
            ".adsbox",
            ".taboola-widget",
            ".outbrain-widget",
            "iframe[src*=\"doubleclick.net\"]",
            "iframe[src*=\"googlesyndication.com\"]",
            ".sponsored-ad",
            "[data-ad-slot]",
            "[aria-label=\"advertisement\"]"
        )
        if (level != AdBlockLevel.STANDARD) {
            baseSelectors.addAll(
                listOf(
                    ".mgbox",
                    "[id^=\"MarketGid\"]",
                    "[class*=\"popunder\"]",
                    ".ad-sticky",
                    ".floating-ad",
                    ".adsbygoogle-noablate",
                    "iframe[src*=\"adsterra\"]",
                    "iframe[src*=\"exoclick\"]",
                    "iframe[src*=\"popads\"]"
                )
            )
        }
        if (level == AdBlockLevel.STRICT) {
            baseSelectors.addAll(
                listOf(
                    "#onetrust-banner-sdk",
                    ".cc-window",
                    ".cookie-banner",
                    "[id*=\"cookie-consent\"]",
                    ".fb-like",
                    ".twitter-share-button"
                )
            )
        }
        compiledCustom.cssSelectors.take(120).forEach { baseSelectors.add(it) }
        val jsonCss = JSONArray(baseSelectors).toString()
        return """
            (function() {
                if (document.getElementById('__balibrowse_adblock_css')) return;
                var style = document.createElement('style');
                style.id = '__balibrowse_adblock_css';
                style.textContent = $jsonCss.join(',') + ' { display:none!important; visibility:hidden!important; height:0!important; }';
                (document.head || document.documentElement).appendChild(style);
            })();
        """.trimIndent()
    }

    /**
     * Lightweight anti-popup guard injected when Pop-up Blocker is active.
     */
    fun popupShieldJs(): String = """
        (function() {
            if (window.__balibrowse_popup_guard) return;
            window.__balibrowse_popup_guard = true;
            var origOpen = window.open;
            window.open = function(url, target, features) {
                var raw = String(url || '');
                var u = raw.toLowerCase();
                var isAuthOrChallenge =
                    raw === '' ||
                    u === 'about:blank' ||
                    /challenges\.cloudflare\.com|turnstile|hcaptcha\.com|recaptcha\.net|\/cdn-cgi\//.test(u) ||
                    /accounts\.google\.|myaccount\.google\.|accounts\.youtube\.|consent\.google\.|facebook\.com|auth\.meta\.com|accountscenter\.|appleid\.apple\.com|login\.live\.com|login\.microsoftonline\.com|\/oauth|\/dialog\/oauth|\/signin|\/login/.test(u);
                if (isAuthOrChallenge) {
                    return origOpen ? origOpen.call(window, url, target, features) : null;
                }
                var blocked = /popads|popcash|propeller|adsterra|exoclick|clickadu|doubleclick|googlesyndication|onclickalgo|tsyndicate/.test(u);
                if (blocked || (features && /width=|height=|popup/i.test(String(features)))) {
                    if (window.BaliPopupBridge && window.BaliPopupBridge.reportBlocked) {
                        var absUrl = raw;
                        try { if (raw) absUrl = new URL(raw, location.href).href; } catch (e) {}
                        window.BaliPopupBridge.reportBlocked(absUrl);
                    }
                    return null;
                }
                if (window.BaliPopupBridge && window.BaliPopupBridge.shouldBlockOpen) {
                    var checkUrl = raw;
                    try { if (raw) checkUrl = new URL(raw, location.href).href; } catch (e) {}
                    if (window.BaliPopupBridge.shouldBlockOpen(checkUrl)) return null;
                }
                return origOpen ? origOpen.call(window, url, target, features) : null;
            };
        })();
    """.trimIndent()

    data class ExtensionRuleSnapshot(
        val blockedDomains: List<String>,
        val allowedDomains: List<String>,
        val urlPatterns: List<String>,
        val cssSelectors: List<String>
    )

    fun exportExtensionSnapshot(level: AdBlockLevel): ExtensionRuleSnapshot {
        val blocked = LinkedHashSet<String>(standardHosts.size + aggressiveExtraHosts.size + 512)
        blocked.addAll(standardHosts)
        if (level != AdBlockLevel.STANDARD) {
            blocked.addAll(aggressiveExtraHosts)
        }
        if (level == AdBlockLevel.STRICT) {
            blocked.addAll(strictExtraHosts)
        }
        val custom = compiledCustom
        // Cap custom rules pushed over JSON IPC so extension memory stays lean and responsive
        val customIter = custom.blockedDomains.iterator()
        var addedCustom = 0
        while (customIter.hasNext() && addedCustom < 6000) {
            blocked.add(customIter.next())
            addedCustom++
        }

        val patterns = ArrayList<String>(64)
        patterns.addAll(standardPathPatterns)
        if (level != AdBlockLevel.STANDARD) patterns.addAll(aggressivePathPatterns)
        if (level == AdBlockLevel.STRICT) patterns.addAll(strictPathPatterns)
        patterns.addAll(custom.urlPatterns.take(250))

        val selectors = ArrayList<String>(48)
        selectors.addAll(
            listOf(
                "ins.adsbygoogle",
                "[id^=\"google_ads_iframe\"]",
                "[id^=\"div-gpt-ad\"]",
                ".ad-container",
                ".ad-banner",
                ".ad-slot",
                ".adsbox",
                ".taboola-widget",
                ".outbrain-widget",
                "iframe[src*=\"doubleclick.net\"]",
                "iframe[src*=\"googlesyndication.com\"]",
                ".sponsored-ad",
                "[data-ad-slot]",
                "[aria-label=\"advertisement\"]"
            )
        )
        if (level != AdBlockLevel.STANDARD) {
            selectors.addAll(
                listOf(
                    ".mgbox",
                    "[id^=\"MarketGid\"]",
                    "[class*=\"popunder\"]",
                    ".ad-sticky",
                    ".floating-ad",
                    ".adsbygoogle-noablate",
                    "iframe[src*=\"adsterra\"]",
                    "iframe[src*=\"exoclick\"]",
                    "iframe[src*=\"popads\"]"
                )
            )
        }
        if (level == AdBlockLevel.STRICT) {
            selectors.addAll(
                listOf(
                    "#onetrust-banner-sdk",
                    ".cc-window",
                    ".cookie-banner",
                    "[id*=\"cookie-consent\"]",
                    ".fb-like",
                    ".twitter-share-button"
                )
            )
        }
        selectors.addAll(custom.cssSelectors.take(100))

        return ExtensionRuleSnapshot(
            blockedDomains = blocked.toList(),
            allowedDomains = custom.allowedDomains.take(500),
            urlPatterns = patterns,
            cssSelectors = selectors
        )
    }
}
