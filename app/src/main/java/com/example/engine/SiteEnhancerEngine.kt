package com.example.engine

import android.content.Context
import android.net.Uri
import android.webkit.WebSettings
import java.util.Locale

data class BrowserUserAgents(
    val mobileUa: String,
    val desktopUa: String
)

/**
 * Provides targeted web-app compatibility, clean User-Agent switching, mobile/desktop URL
 * conversion, auth-flow detection, and a modern visual layer for Facebook Mobile.
 */
object SiteEnhancerEngine {

    @Volatile
    private var cachedUserAgents: BrowserUserAgents? = null

    /**
     * Builds and caches clean Mobile & Desktop Chrome User-Agent strings shared between
     * WebViewPane and BrowserViewModel so Desktop Mode toggles never race Compose recomposition.
     */
    fun getUserAgents(context: Context): BrowserUserAgents {
        cachedUserAgents?.let { return it }
        synchronized(this) {
            cachedUserAgents?.let { return it }
            val rawDefault = runCatching { WebSettings.getDefaultUserAgent(context) }
                .getOrDefault(VideoGrabberEngine.FALLBACK_CHROME_UA)
            // Strip WebView markers ("; wv" and "Version/X.X ") so UA matches mobile Chrome
            // without breaking Cloudflare or Google/Meta login flows.
            val cleanMobile = rawDefault
                .replace("; wv)", ")")
                .replace("; wv;", ";")
                .replace(Regex("Version/\\d+\\.\\d+(?:\\.\\d+)?\\s+"), "")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
                .ifBlank { VideoGrabberEngine.FALLBACK_CHROME_UA }

            val chromeMajor = Regex("Chrome/(\\d+)").find(cleanMobile)?.groupValues?.getOrNull(1) ?: "131"
            val cleanDesktop =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeMajor.0.0.0 Safari/537.36"

            VideoGrabberEngine.userAgent = cleanMobile
            return BrowserUserAgents(mobileUa = cleanMobile, desktopUa = cleanDesktop).also {
                cachedUserAgents = it
            }
        }
    }

    fun isYouTubeHost(host: String): Boolean {
        if (host.isEmpty()) return false
        return host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtu.be"
    }

    fun isYouTubeMusicHost(host: String): Boolean {
        if (host.isEmpty()) return false
        return host == "music.youtube.com"
    }

    fun isFacebookHost(host: String): Boolean {
        if (host.isEmpty()) return false
        return host == "facebook.com" ||
            host.endsWith(".facebook.com") ||
            host == "fb.com" ||
            host.endsWith(".fb.com")
    }

    fun isGoogleAuthHost(host: String): Boolean {
        if (host.isEmpty()) return false
        return host == "accounts.google.com" ||
            host.startsWith("accounts.google.") ||
            host == "myaccount.google.com" ||
            host == "consent.google.com" ||
            host == "ogs.google.com" ||
            host == "gds.google.com" ||
            host == "accounts.youtube.com" ||
            host == "apis.google.com"
    }

    fun isMetaAuthHost(host: String): Boolean {
        if (host.isEmpty()) return false
        return host == "auth.meta.com" ||
            host == "accountscenter.facebook.com" ||
            host == "accountscenter.meta.com" ||
            host == "meta.com" ||
            host.endsWith(".meta.com")
    }

    fun isNativeDarkAwareHost(host: String): Boolean {
        return isYouTubeHost(host) ||
            isFacebookHost(host) ||
            isGoogleAuthHost(host) ||
            isMetaAuthHost(host)
    }

    fun isFacebookLoginOrFlowUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase(Locale.ROOT)
        val host = AdBlockerEngine.extractHost(lower)
        if (isMetaAuthHost(host)) return true
        if (!isFacebookHost(host)) return false
        return lower.contains("/login") ||
            lower.contains("/reg/") ||
            lower.contains("/reg?") ||
            lower.contains("/r.php") ||
            lower.contains("/checkpoint") ||
            lower.contains("/two_step_verification") ||
            lower.contains("/twofactor") ||
            lower.contains("/recover") ||
            lower.contains("/device-based") ||
            lower.contains("/dialog/oauth") ||
            lower.contains("/v2/dialog/oauth") ||
            lower.contains("/privacy/consent") ||
            lower.contains("/cookie/consent") ||
            lower.contains("/confirmemail") ||
            lower.contains("/login_identify") ||
            lower.contains("/auth/") ||
            lower.contains("/reauth")
    }

    /**
     * Detects login, OAuth, consent, 2FA, and account chooser pages where injected scripts,
     * adblock JS patches, pop-up shields, fetch wrappers, and dark CSS must NEVER run.
     */
    fun isAuthUrlOrHost(host: String, url: String?): Boolean {
        if (isGoogleAuthHost(host) || isMetaAuthHost(host)) return true
        if (host == "login.live.com" ||
            host == "login.microsoftonline.com" ||
            host == "appleid.apple.com" ||
            host == "id.apple.com"
        ) {
            return true
        }
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase(Locale.ROOT)
        if (isFacebookLoginOrFlowUrl(lower)) return true
        if (isYouTubeHost(host) && (
                lower.contains("/signin") ||
                    lower.contains("/account") ||
                    lower.contains("/logout") ||
                    lower.contains("/consent")
                )
        ) {
            return true
        }
        return lower.contains("accounts.google.") ||
            lower.contains("/servicelogin") ||
            lower.contains("/interactivelogin") ||
            lower.contains("/signinchooser") ||
            lower.contains("/accountchooser") ||
            lower.contains("/addsession") ||
            lower.contains("/v3/signin") ||
            lower.contains("/oauth") ||
            lower.contains("/dialog/oauth") ||
            lower.contains("/checkpoint") ||
            lower.contains("/two_step_verification") ||
            lower.contains("/login.php") ||
            lower.contains("github.com/login") ||
            lower.contains("/sso/")
    }

    /**
     * Converts well-known mobile subdomains (m./mbasic./touch.) to their desktop counterparts
     * when the user activates Desktop Mode.
     */
    fun toDesktopUrl(rawUrl: String): String {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return rawUrl
        val host = uri.host?.lowercase(Locale.ROOT) ?: return rawUrl
        val newHost = when {
            host == "m.youtube.com" -> "www.youtube.com"
            host == "m.facebook.com" || host == "mbasic.facebook.com" || host == "touch.facebook.com" -> "www.facebook.com"
            host == "mobile.twitter.com" -> "x.com"
            host == "mobile.x.com" -> "x.com"
            host == "m.reddit.com" -> "www.reddit.com"
            host == "m.twitch.tv" -> "www.twitch.tv"
            host == "m.soundcloud.com" -> "soundcloud.com"
            host == "m.tokopedia.com" -> "www.tokopedia.com"
            host == "m.bilibili.com" -> "www.bilibili.com"
            host.endsWith(".m.wikipedia.org") -> host.replace(".m.wikipedia.org", ".wikipedia.org")
            host == "m.wikipedia.org" -> "en.wikipedia.org"
            else -> return rawUrl
        }
        return uri.buildUpon().authority(newHost).build().toString()
    }

    /**
     * Converts desktop URLs back to mobile subdomains when the user switches off Desktop Mode.
     */
    fun toMobileUrl(rawUrl: String): String {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return rawUrl
        val host = uri.host?.lowercase(Locale.ROOT) ?: return rawUrl
        if (host == "music.youtube.com") return rawUrl
        val newHost = when {
            host == "www.youtube.com" || host == "youtube.com" -> "m.youtube.com"
            host == "www.facebook.com" || host == "facebook.com" -> "m.facebook.com"
            host == "www.reddit.com" || host == "reddit.com" -> "m.reddit.com"
            host == "www.twitch.tv" || host == "twitch.tv" -> "m.twitch.tv"
            host == "www.tokopedia.com" || host == "tokopedia.com" -> "m.tokopedia.com"
            host == "www.bilibili.com" || host == "bilibili.com" -> "m.bilibili.com"
            else -> return rawUrl
        }
        return uri.buildUpon().authority(newHost).build().toString()
    }

    /**
     * Gentle responsive fit tweaks for YouTube Music desktop player running inside a mobile WebView.
     */
    fun youtubeMusicMobileFitJs(): String = """
        (function() {
            var id = '__balibrowse_ytm_fit';
            if (document.getElementById(id)) return;
            var style = document.createElement('style');
            style.id = id;
            style.textContent =
                'html, body { background: #030303 !important; overscroll-behavior-y: contain; } ' +
                'ytmusic-app-layout { --ytmusic-nav-bar-height: 56px !important; } ' +
                'ytmusic-mealbar-promo-renderer, tp-yt-paper-dialog.ytmusic-popup-container[aria-label*="app"] { display: none !important; }';
            (document.head || document.documentElement).appendChild(style);
        })();
    """.trimIndent()

    fun removeFacebookEnhancerJs(): String = """
        (function() {
            var el = document.getElementById('__balibrowse_fb_ui_css');
            if (el) el.remove();
            if (window.__balibrowse_fb_observer) {
                try { window.__balibrowse_fb_observer.disconnect(); } catch (e) {}
                window.__balibrowse_fb_observer = null;
            }
        })();
    """.trimIndent()

    /**
     * Injects a clean, modern card UI layer for Facebook Mobile feed (Light & Dark aware).
     * Strictly skips login, signup, recovery, 2FA, checkpoint, consent, and OAuth screens so
     * Facebook Mobile authentication remains 100% native and unobstructed.
     */
    fun facebookEnhancerJs(isDark: Boolean): String {
        val bg = if (isDark) "#0F1115" else "#F0F2F5"
        val surface = if (isDark) "#181B22" else "#FFFFFF"
        val surfaceMuted = if (isDark) "#222630" else "#F2F4F7"
        val headerBg = if (isDark) "#181B22" else "#FFFFFF"
        val text = if (isDark) "#E4E6EB" else "#1C1E21"
        val textMuted = if (isDark) "#9AA3B2" else "#65676B"
        val accent = if (isDark) "#4599FF" else "#1877F2"
        val border = if (isDark) "rgba(255, 255, 255, 0.08)" else "rgba(15, 23, 42, 0.08)"
        val shadow = if (isDark) "0 2px 10px rgba(0,0,0,0.34)" else "0 2px 8px rgba(15,23,42,0.06)"

        return """
            (function() {
                var cssId = '__balibrowse_fb_ui_css';
                var path = (location.pathname || '').toLowerCase();
                var host = (location.hostname || '').toLowerCase();
                var isAuthPage =
                    host.indexOf('auth.meta.com') !== -1 ||
                    host.indexOf('accountscenter.') !== -1 ||
                    path.indexOf('/login') !== -1 ||
                    path.indexOf('/reg') === 0 ||
                    path.indexOf('/r.php') !== -1 ||
                    path.indexOf('/checkpoint') !== -1 ||
                    path.indexOf('/two_step_verification') !== -1 ||
                    path.indexOf('/twofactor') !== -1 ||
                    path.indexOf('/recover') !== -1 ||
                    path.indexOf('/device-based') !== -1 ||
                    path.indexOf('/dialog/oauth') !== -1 ||
                    path.indexOf('/privacy/consent') !== -1 ||
                    path.indexOf('/cookie/consent') !== -1 ||
                    path.indexOf('/confirmemail') !== -1 ||
                    path.indexOf('/reauth') !== -1 ||
                    !!document.querySelector('input[type="password"], form[action*="login"]');

                if (isAuthPage) {
                    var stale = document.getElementById(cssId);
                    if (stale) stale.remove();
                    if (window.__balibrowse_fb_observer) {
                        try { window.__balibrowse_fb_observer.disconnect(); } catch (e) {}
                        window.__balibrowse_fb_observer = null;
                    }
                    return;
                }

                var existing = document.getElementById(cssId);
                var css =
                    ':root {' +
                    '  --fb-bg: $bg;' +
                    '  --fb-surface: $surface;' +
                    '  --fb-muted: $surfaceMuted;' +
                    '  --fb-text: $text;' +
                    '  --fb-text-muted: $textMuted;' +
                    '  --fb-accent: $accent;' +
                    '  --fb-border: $border;' +
                    '}' +
                    'html, body, #root, #viewport, #MRoot, #m_home_notice {' +
                    '  background-color: var(--fb-bg) !important;' +
                    '  color: var(--fb-text) !important;' +
                    '  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif !important;' +
                    '  -webkit-font-smoothing: antialiased;' +
                    '}' +
                    '#objects_container, #MRoot, #m_newsfeed_stream, main, [role="main"] {' +
                    '  max-width: 680px !important;' +
                    '  margin-left: auto !important;' +
                    '  margin-right: auto !important;' +
                    '}' +
                    '#header, [data-sigil="MTopBlueBarHeader"] {' +
                    '  background-color: $headerBg !important;' +
                    '  border-bottom: 1px solid var(--fb-border) !important;' +
                    '  box-shadow: 0 1px 6px rgba(0,0,0,0.06) !important;' +
                    '}' +
                    'article, [role="article"], #m_newsfeed_stream > div > section > article, .story_body_container {' +
                    '  background-color: var(--fb-surface) !important;' +
                    '  color: var(--fb-text) !important;' +
                    '  border-radius: 16px !important;' +
                    '  border: 1px solid var(--fb-border) !important;' +
                    '  box-shadow: $shadow !important;' +
                    '  margin: 10px 8px !important;' +
                    '  overflow: hidden;' +
                    '}' +
                    'article article, article .story_body_container {' +
                    '  border: none !important;' +
                    '  box-shadow: none !important;' +
                    '  margin: 0 !important;' +
                    '  border-radius: 0 !important;' +
                    '}' +
                    'article h1, article h2, article h3, article strong, [role="article"] a {' +
                    '  color: var(--fb-text);' +
                    '}' +
                    'article abbr, article [data-sigil="m-feed-voice-subtitle"] *, .fcg {' +
                    '  color: var(--fb-text-muted) !important;' +
                    '}' +
                    'article img, article video, [role="article"] img, [role="article"] video {' +
                    '  border-radius: 10px;' +
                    '}' +
                    'article footer, [data-sigil="feedback_inline_composer"] {' +
                    '  border-top: 1px solid var(--fb-border) !important;' +
                    '  background-color: var(--fb-surface) !important;' +
                    '}' +
                    'html, body { -webkit-overflow-scrolling: touch; }' +
                    '#m_app_upsell_banner, .mAppUpsellBanner, [data-testid="open_in_app_banner"], .openInAppBanner, .fb-app-banner {' +
                    '  display: none !important; visibility: hidden !important; height: 0 !important; pointer-events: none !important;' +
                    '}';

                if (!existing) {
                    var style = document.createElement('style');
                    style.id = cssId;
                    style.textContent = css;
                    (document.head || document.documentElement).appendChild(style);
                } else if (existing.textContent !== css) {
                    existing.textContent = css;
                }

                // Hide strictly app-install banners without ever touching login forms or dialogs
                var hideUpsells = function() {
                    try {
                        var nodes = document.querySelectorAll('a, div, button');
                        var limit = Math.min(nodes.length, 200);
                        for (var i = 0; i < limit; i++) {
                            var el = nodes[i];
                            if (!el || el.dataset.__bbChecked) continue;
                            el.dataset.__bbChecked = '1';
                            if (el.closest('form, [role="dialog"], [role="alertdialog"]')) continue;
                            var txt = (el.innerText || '').trim().toLowerCase();
                            if (txt === 'open app' || txt === 'get the app' || txt === 'use app' ||
                                txt === 'buka aplikasi' || txt === 'dapatkan aplikasi' ||
                                txt === 'open in facebook app' || txt === 'open in app') {
                                var bar = el.closest('[data-sigil*="banner"], [style*="position: fixed"], [style*="position: sticky"]');
                                if (bar && bar.offsetHeight < 96 && !bar.querySelector('input, form, textarea, video, iframe, button[type="submit"]')) {
                                    bar.style.setProperty('display', 'none', 'important');
                                }
                            }
                        }
                    } catch (e) {}
                };

                hideUpsells();
                if (!window.__balibrowse_fb_observer) {
                    var timer = null;
                    window.__balibrowse_fb_observer = new MutationObserver(function() {
                        if (timer) return;
                        timer = setTimeout(function() { timer = null; hideUpsells(); }, 500);
                    });
                    if (document.body) {
                        window.__balibrowse_fb_observer.observe(document.body, { childList: true, subtree: true });
                    }
                }
            })();
        """.trimIndent()
    }
}
