package com.example.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.model.AdBlockLevel
import com.example.model.BrowserSettings
import com.example.model.GrabbedMedia
import com.example.model.ReaderArticle
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.WebExtension

/**
 * Process-wide singleton managing the Mozilla GeckoRuntime and the built-in Bali Browser
 * WebExtension (real webRequest AdBlocker, header-based Video Grabber, Pop-up Shield,
 * Facebook Mobile custom UI, YouTube Music fit, Smart Dark Mode, and Reader Mode bridge).
 */
object GeckoEngineManager {
    private const val TAG = "GeckoEngineManager"
    private const val EXTENSION_URI = "resource://android/assets/extensions/balibrowse/"
    private const val NATIVE_APP_ID = "balibrowse"

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var runtime: GeckoRuntime? = null

    @Volatile
    private var extensionPort: WebExtension.Port? = null

    @Volatile
    private var lastSettings: BrowserSettings? = null

    @Volatile
    private var lastIsDark: Boolean = false

    @Volatile
    var onAdBlocked: ((String) -> Unit)? = null

    @Volatile
    var onPopupBlocked: ((String) -> Unit)? = null

    @Volatile
    var onMediaDetected: ((GrabbedMedia) -> Unit)? = null

    @Volatile
    var onScanDone: ((Int) -> Unit)? = null

    @Volatile
    var onReaderExtracted: ((ReaderArticle?) -> Unit)? = null

    @Volatile
    var activeTabIdProvider: (() -> String)? = null

    fun getOrCreateRuntime(context: Context, settings: BrowserSettings, isDark: Boolean): GeckoRuntime {
        runtime?.let { return it }
        synchronized(this) {
            runtime?.let { return it }
            val appCtx = context.applicationContext
            val etpLevel = when {
                !settings.adBlockerEnabled -> ContentBlocking.EtpLevel.NONE
                settings.adBlockLevel == AdBlockLevel.STRICT -> ContentBlocking.EtpLevel.STRICT
                else -> ContentBlocking.EtpLevel.DEFAULT
            }
            val cbSettings = ContentBlocking.Settings.Builder()
                .enhancedTrackingProtectionLevel(etpLevel)
                .build()

            val runtimeSettings = GeckoRuntimeSettings.Builder()
                .javaScriptEnabled(settings.javaScriptEnabled)
                .contentBlocking(cbSettings)
                .preferredColorScheme(
                    if (isDark) GeckoRuntimeSettings.COLOR_SCHEME_DARK
                    else GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                )
                .automaticFontSizeAdjustment(true)
                .consoleOutput(false)
                .aboutConfigEnabled(false)
                .build()

            val created = GeckoRuntime.create(appCtx, runtimeSettings)
            runtime = created
            lastSettings = settings
            lastIsDark = isDark
            installBuiltInExtension(created)
            installUblock(created)
            return created
        }
    }

    var onNavigated: ((String, String) -> Unit)? = null

    fun webExecutor(): org.mozilla.geckoview.GeckoWebExecutor? =
        runtime?.let { org.mozilla.geckoview.GeckoWebExecutor(it) }

    @Volatile
    private var ublock: WebExtension? = null

    private fun installUblock(rt: GeckoRuntime) {
        rt.webExtensionController
            .ensureBuiltIn("resource://android/assets/extensions/ublock/", "uBlock0@raymondhill.net")
            .accept(
                { ext ->
                    ublock = ext
                    applyUblockState()
                },
                { err -> Log.e(TAG, "Failed to install uBlock Origin", err) }
            )
    }

    // Saklar pemblokir iklan di pengaturan juga berlaku untuk uBlock Origin
    private fun applyUblockState() {
        val ext = ublock ?: return
        val controller = runtime?.webExtensionController ?: return
        val source = org.mozilla.geckoview.WebExtensionController.EnableSource.APP
        val result = if (lastSettings?.adBlockerEnabled != false) controller.enable(ext, source)
        else controller.disable(ext, source)
        result.accept({ updated -> if (updated != null) ublock = updated }, { })
    }

    private fun installBuiltInExtension(geckoRuntime: GeckoRuntime) {
        val messageDelegate = object : WebExtension.MessageDelegate {
            override fun onConnect(port: WebExtension.Port) {
                extensionPort = port
                port.setDelegate(object : WebExtension.PortDelegate {
                    override fun onPortMessage(message: Any, port: WebExtension.Port) {
                        handleExtensionMessage(message)
                    }

                    override fun onDisconnect(port: WebExtension.Port) {
                        if (extensionPort === port) {
                            extensionPort = null
                        }
                    }
                })
                pushConfigToExtension()
            }

            override fun onMessage(
                nativeApp: String,
                message: Any,
                sender: WebExtension.MessageSender
            ): GeckoResult<Any>? {
                handleExtensionMessage(message)
                return null
            }
        }

        geckoRuntime.webExtensionController
            .installBuiltIn(EXTENSION_URI)
            .accept(
                { ext ->
                    if (ext != null) {
                        ext.setMessageDelegate(messageDelegate, NATIVE_APP_ID)
                        Log.i(TAG, "Built-in extension installed: ${ext.id}")
                    }
                },
                { err ->
                    Log.e(TAG, "Failed to install built-in extension", err)
                }
            )
    }

    private fun handleExtensionMessage(raw: Any) {
        val obj = when (raw) {
            is JSONObject -> raw
            is String -> runCatching { JSONObject(raw) }.getOrNull()
            else -> null
        } ?: return

        val type = obj.optString("type")
        when (type) {
            "ready" -> pushConfigToExtension()
            "ad_blocked" -> {
                val tabId = activeTabIdProvider?.invoke().orEmpty()
                if (tabId.isNotEmpty()) {
                    mainHandler.post { onAdBlocked?.invoke(tabId) }
                }
            }
            "popup_blocked" -> {
                val blockedUrl = obj.optString("url", "")
                mainHandler.post { onPopupBlocked?.invoke(blockedUrl) }
            }
            "media_found" -> {
                val mediaUrl = obj.optString("url", "")
                if (mediaUrl.isBlank()) return
                val pageUrl = obj.optString("pageUrl", "")
                val title = obj.optString("title", "Video").ifBlank { "Video" }
                val res = obj.optString("res", "")
                val w = obj.optInt("w", 0)
                val h = obj.optInt("h", 0)
                val size = obj.optLong("size", 0L)
                mainHandler.post {
                    VideoGrabberEngine.detectFromUrl(
                        rawUrl = mediaUrl,
                        pageTitle = title,
                        pageUrl = pageUrl,
                        resolutionHint = res,
                        width = w,
                        height = h
                    )?.let { detected ->
                        val enriched = if (size > 0L && detected.sizeBytes <= 0L) {
                            detected.copy(sizeBytes = size)
                        } else detected
                        onMediaDetected?.invoke(enriched)
                    }
                }
            }
            "scan_done" -> {
                val count = obj.optInt("count", 0)
                mainHandler.post { onScanDone?.invoke(count) }
            }
            "reader_html" -> {
                val content = obj.optString("content", "").trim()
                val title = obj.optString("title", "").trim()
                val url = obj.optString("url", "").trim()
                mainHandler.post {
                    if (content.isBlank()) {
                        onReaderExtracted?.invoke(null)
                    } else {
                        val paragraphs = content
                            .split(Regex("\\n\\s*\\n"))
                            .map { it.trim() }
                            .filter { it.length > 12 }
                        if (paragraphs.isEmpty()) {
                            onReaderExtracted?.invoke(null)
                        } else {
                            onReaderExtracted?.invoke(
                                ReaderArticle(
                                    title = title.ifBlank { AdBlockerEngine.extractHost(url) },
                                    byline = AdBlockerEngine.extractHost(url),
                                    sourceUrl = url,
                                    paragraphs = paragraphs
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    fun syncConfig(settings: BrowserSettings, isDark: Boolean) {
        lastSettings = settings
        lastIsDark = isDark
        runtime?.let { rt ->
            runCatching {
                rt.settings.preferredColorScheme =
                    if (isDark) GeckoRuntimeSettings.COLOR_SCHEME_DARK
                    else GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                rt.settings.javaScriptEnabled = settings.javaScriptEnabled
                val etp = when {
                    !settings.adBlockerEnabled -> ContentBlocking.EtpLevel.NONE
                    settings.adBlockLevel == AdBlockLevel.STRICT -> ContentBlocking.EtpLevel.STRICT
                    else -> ContentBlocking.EtpLevel.DEFAULT
                }
                rt.settings.contentBlocking.setEnhancedTrackingProtectionLevel(etp)
            }
        }
        applyUblockState()
        pushConfigToExtension()
    }

    fun pushConfigToExtension() {
        val port = extensionPort ?: return
        val s = lastSettings ?: return
        val snapshot = AdBlockerEngine.exportExtensionSnapshot(s.adBlockLevel)
        val payload = JSONObject().apply {
            put("type", "update_config")
            put("adBlockerEnabled", s.adBlockerEnabled)
            put("popupBlockerEnabled", s.popupBlockerEnabled)
            put("adBlockLevel", s.adBlockLevel.name)
            put("isDark", lastIsDark)
            put("whitelist", JSONArray(s.adBlockWhitelist.toList()))
            put("blockedDomains", JSONArray(snapshot.blockedDomains))
            put("allowedDomains", JSONArray(snapshot.allowedDomains))
            put("urlPatterns", JSONArray(snapshot.urlPatterns))
            put("cssSelectors", JSONArray(snapshot.cssSelectors))
        }
        runCatching { port.postMessage(payload) }
    }

    fun requestMediaScan() {
        val port = extensionPort ?: return
        runCatching { port.postMessage(JSONObject().put("type", "scan_media")) }
    }

    fun requestReaderExtract() {
        val port = extensionPort ?: return
        runCatching { port.postMessage(JSONObject().put("type", "extract_reader")) }
    }
}
