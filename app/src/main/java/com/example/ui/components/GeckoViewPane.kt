package com.example.ui.components

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.engine.AdBlockerEngine
import com.example.engine.GeckoEngineManager
import com.example.engine.SiteEnhancerEngine
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.ui.theme.LocalBrowserChrome
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebResponse
import java.util.Locale

private fun isSvgAssetUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase(Locale.ROOT)
    val pathOnly = lower.substringBefore('?').substringBefore('#')
    return pathOnly.endsWith(".svg") || pathOnly.endsWith(".svgz") || lower.startsWith("data:image/svg+xml")
}

private fun guessFileNameFromUrlAndHeaders(uri: String, disposition: String?, mime: String?): String {
    if (!disposition.isNullOrBlank()) {
        val utf8Match = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(disposition)
        if (utf8Match != null) {
            return runCatching { android.net.Uri.decode(utf8Match.groupValues[1].trim().trim('"')) }
                .getOrDefault(utf8Match.groupValues[1].trim().trim('"'))
        }
        val plainMatch = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(disposition)
        if (plainMatch != null) {
            return plainMatch.groupValues[1].trim()
        }
    }
    return android.webkit.URLUtil.guessFileName(uri, disposition, mime)
}

private sealed class JsPromptDialogState {
    data class Alert(
        val title: String,
        val message: String,
        val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        val prompt: GeckoSession.PromptDelegate.AlertPrompt
    ) : JsPromptDialogState()

    data class Confirm(
        val title: String,
        val message: String,
        val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        val prompt: GeckoSession.PromptDelegate.ButtonPrompt
    ) : JsPromptDialogState()

    data class TextInput(
        val title: String,
        val message: String,
        val defaultValue: String,
        val result: GeckoResult<GeckoSession.PromptDelegate.PromptResponse>,
        val prompt: GeckoSession.PromptDelegate.TextPrompt
    ) : JsPromptDialogState()
}

private class SessionTrackingState(
    @Volatile var pageUrl: String = "",
    @Volatile var pageHost: String = "",
    @Volatile var pageTitle: String = "",
    @Volatile var canGoBack: Boolean = false,
    @Volatile var canGoForward: Boolean = false,
    @Volatile var inAuthFlow: Boolean = false,
    @Volatile var stickyDesktopForAuth: Boolean = false,
    @Volatile var lastProgress: Int = -1
)

@Composable
fun GeckoViewPane(
    tab: BrowserTab,
    session: GeckoSession,
    runtime: GeckoRuntime,
    settings: BrowserSettings,
    isDarkActive: Boolean,
    onPageStarted: (String, String) -> Unit,
    onPageProgress: (String, Int) -> Unit,
    onPageFinished: (String, String, String?, Boolean, Boolean) -> Unit,
    onTitleChanged: (String, String) -> Unit,
    onPopupBlocked: (String, String) -> Unit,
    onDownloadRequested: (url: String, fileName: String, mimeType: String, referer: String, sizeBytes: Long) -> Unit,
    onFullscreenChanged: (Boolean) -> Unit,
    onSessionCrashed: (String) -> Unit,
    onEnsureInitialLoad: (String, String) -> Unit,
    onGestureBack: () -> Unit,
    onGestureForward: () -> Unit,
    isVisible: Boolean = true,
    modifier: Modifier = Modifier
) {
    val chrome = LocalBrowserChrome.current
    val currentSettings by rememberUpdatedState(settings)
    val currentTab by rememberUpdatedState(tab)
    val tracker = remember(tab.id) {
        SessionTrackingState(
            pageUrl = tab.url,
            pageHost = AdBlockerEngine.extractHost(tab.url),
            pageTitle = tab.title
        )
    }

    // In-place OAuth / login popup GeckoSession overlay preserving window.opener & postMessage
    var popupSession by remember(tab.id) { mutableStateOf<GeckoSession?>(null) }
    var popupTitle by remember(tab.id) { mutableStateOf("Masuk") }
    var promptDialog by remember(tab.id) { mutableStateOf<JsPromptDialogState?>(null) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val openFile = rememberFilePrompt()

    fun closeAuthPopup() {
        val p = popupSession
        popupSession = null
        popupTitle = "Masuk"
        if (p != null) {
            runCatching { p.close() }
        }
    }

    BackHandler(enabled = popupSession != null) {
        closeAuthPopup()
    }

    // Keep runtime & built-in extension synced with theme and adblock/popup settings
    LaunchedEffect(settings, isDarkActive) {
        GeckoEngineManager.syncConfig(settings, isDarkActive)
    }

    // Attach delegates cleanly per session instance
    DisposableEffect(session) {
        if (!session.isOpen) {
            session.open(runtime)
            if (tab.url.startsWith("http")) session.loadUri(tab.url)
        }
        val initialHost = AdBlockerEngine.extractHost(tab.url)
        val initialDesktop = tab.isDesktopMode || SiteEnhancerEngine.isYouTubeMusicHost(initialHost)
        session.settings.userAgentMode = if (initialDesktop) {
            GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        }
        session.settings.viewportMode = if (initialDesktop) {
            GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
        } else {
            GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        }
        session.settings.allowJavascript = currentSettings.javaScriptEnabled
        session.settings.fullAccessibilityTree = false

        runtime.webExtensionController.setTabActive(session, true)

        // Perbarui URL/tombol Back untuk navigasi tanpa muat ulang (SPA)
        fun syncNav() {
            if (tracker.lastProgress == 100 && tracker.pageUrl.startsWith("http")) {
                onPageFinished(tab.id, tracker.pageUrl, tracker.pageTitle.ifBlank { null }, tracker.canGoBack, tracker.canGoForward)
            }
        }

        session.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                val host = AdBlockerEngine.extractHost(url)
                tracker.pageUrl = url
                tracker.pageHost = host
                tracker.lastProgress = 0
                tracker.inAuthFlow = SiteEnhancerEngine.isAuthUrlOrHost(host, url)
                if (!tracker.inAuthFlow && !SiteEnhancerEngine.isYouTubeMusicHost(host)) {
                    tracker.stickyDesktopForAuth = false
                }
                onPageStarted(tab.id, url)
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                if (progress == 100 || kotlin.math.abs(progress - tracker.lastProgress) >= 6) {
                    tracker.lastProgress = progress
                    onPageProgress(tab.id, progress)
                }
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                tracker.lastProgress = 100
                onPageFinished(
                    tab.id,
                    tracker.pageUrl.ifBlank { currentTab.url },
                    tracker.pageTitle.ifBlank { null },
                    tracker.canGoBack,
                    tracker.canGoForward
                )
            }
        }

        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                if (!url.isNullOrBlank()) {
                    tracker.pageUrl = url
                    tracker.pageHost = AdBlockerEngine.extractHost(url)
                    com.example.engine.GeckoEngineManager.onNavigated?.invoke(tab.id, url)
                    syncNav()
                }
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                tracker.canGoBack = canGoBack
                syncNav()
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                tracker.canGoForward = canGoForward
                syncNav()
            }

            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny> {
                val reqUrl = request.uri
                val lower = reqUrl.lowercase(Locale.ROOT)
                if (lower == "about:blank" || lower.startsWith("about:")) {
                    return GeckoResult.allow()
                }
                if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
                    // Block external deep links (fb://, intent://, vnd.youtube:) cleanly
                    return GeckoResult.deny()
                }
                val destHost = AdBlockerEngine.extractHost(lower)
                if (isSvgAssetUrl(lower)) {
                    return GeckoResult.deny()
                }

                // Allow Cloudflare / Turnstile / CAPTCHA flows completely untouched
                if (lower.contains("/cdn-cgi/") || AdBlockerEngine.isChallengeHostOrUrl(destHost, lower)) {
                    return GeckoResult.allow()
                }

                val isAuth = SiteEnhancerEngine.isAuthUrlOrHost(destHost, lower) ||
                    SiteEnhancerEngine.isGoogleAuthHost(destHost) ||
                    SiteEnhancerEngine.isMetaAuthHost(destHost)

                // Block unrequested ad/popunder popups opened in new windows
                if (request.target == GeckoSession.NavigationDelegate.TARGET_WINDOW_NEW) {
                    if (!isAuth && currentSettings.popupBlockerEnabled &&
                        (!request.hasUserGesture || AdBlockerEngine.isAdOrPopupHost(destHost))
                    ) {
                        onPopupBlocked(tab.id, reqUrl)
                        return GeckoResult.deny()
                    }
                    // Route regular target="_blank" links seamlessly inside current tab
                    if (!isAuth) {
                        session.loadUri(reqUrl)
                        return GeckoResult.deny()
                    }
                }

                // Blokir pengalihan otomatis ke domain iklan di tab yang sama
                if (!isAuth && currentSettings.popupBlockerEnabled && !request.isDirectNavigation &&
                    AdBlockerEngine.isAdOrPopupHost(destHost)
                ) {
                    onPopupBlocked(tab.id, reqUrl)
                    return GeckoResult.deny()
                }

                // Keep User-Agent & viewport mode 100% consistent during Google/Meta OAuth redirects
                if (isAuth) {
                    tracker.inAuthFlow = true
                    if (SiteEnhancerEngine.isYouTubeMusicHost(tracker.pageHost) || currentTab.isDesktopMode) {
                        tracker.stickyDesktopForAuth = true
                    }
                    return GeckoResult.allow()
                }

                val destIsYtMusic = SiteEnhancerEngine.isYouTubeMusicHost(destHost)
                val wantDesktop = currentTab.isDesktopMode ||
                    destIsYtMusic ||
                    (tracker.inAuthFlow && tracker.stickyDesktopForAuth)
                tracker.inAuthFlow = false
                tracker.stickyDesktopForAuth = false

                val targetUaMode = if (wantDesktop) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
                val targetVpMode = if (wantDesktop) {
                    GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                }
                if (session.settings.userAgentMode != targetUaMode) {
                    session.settings.userAgentMode = targetUaMode
                }
                if (session.settings.viewportMode != targetVpMode) {
                    session.settings.viewportMode = targetVpMode
                }
                return GeckoResult.allow()
            }

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                val lower = uri.lowercase(Locale.ROOT)
                val destHost = AdBlockerEngine.extractHost(lower)
                val isChallenge = AdBlockerEngine.isChallengeHostOrUrl(destHost, lower)
                val isAuth = SiteEnhancerEngine.isAuthUrlOrHost(destHost, lower) ||
                    SiteEnhancerEngine.isGoogleAuthHost(destHost) ||
                    SiteEnhancerEngine.isMetaAuthHost(destHost) ||
                    SiteEnhancerEngine.isFacebookHost(tracker.pageHost) ||
                    SiteEnhancerEngine.isYouTubeHost(tracker.pageHost) ||
                    lower.isBlank() || lower == "about:blank"

                if (!isChallenge && !isAuth && currentSettings.popupBlockerEnabled &&
                    destHost.isNotEmpty() && AdBlockerEngine.isAdOrPopupHost(destHost)
                ) {
                    onPopupBlocked(tab.id, uri)
                    return null
                }
                if (isSvgAssetUrl(lower)) return null

                // Create a real child GeckoSession so OAuth popups preserve window.opener & postMessage
                val childSettings = GeckoSessionSettings.Builder()
                    .usePrivateMode(tab.isIncognito)
                    .userAgentMode(session.settings.userAgentMode)
                    .viewportMode(session.settings.viewportMode)
                    .allowJavascript(true)
                    .build()
                val child = GeckoSession(childSettings)
                child.contentDelegate = object : GeckoSession.ContentDelegate {
                    override fun onTitleChange(s: GeckoSession, title: String?) {
                        if (!title.isNullOrBlank()) popupTitle = title
                    }

                    override fun onCloseRequest(s: GeckoSession) {
                        closeAuthPopup()
                    }
                }
                child.navigationDelegate = object : GeckoSession.NavigationDelegate {
                    override fun onLoadRequest(
                        s: GeckoSession,
                        req: GeckoSession.NavigationDelegate.LoadRequest
                    ): GeckoResult<AllowOrDeny> {
                        val u = req.uri.lowercase(Locale.ROOT)
                        if (u == "about:blank" || u.startsWith("about:")) return GeckoResult.allow()
                        if (!u.startsWith("http://") && !u.startsWith("https://")) return GeckoResult.deny()
                        val h = AdBlockerEngine.extractHost(u)
                        if (currentSettings.popupBlockerEnabled &&
                            !AdBlockerEngine.isChallengeHostOrUrl(h, u) &&
                            !SiteEnhancerEngine.isAuthUrlOrHost(h, u) &&
                            h.isNotEmpty() && AdBlockerEngine.isAdOrPopupHost(h)
                        ) {
                            onPopupBlocked(tab.id, req.uri)
                            closeAuthPopup()
                            return GeckoResult.deny()
                        }
                        if (h.isNotEmpty() && popupTitle == "Masuk") popupTitle = h
                        return GeckoResult.allow()
                    }
                }
                child.permissionDelegate = object : GeckoSession.PermissionDelegate {
                    override fun onContentPermissionRequest(
                        s: GeckoSession,
                        perm: GeckoSession.PermissionDelegate.ContentPermission
                    ): GeckoResult<Int>? {
                        return if (perm.permission == GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS) {
                            GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                        } else {
                            GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                        }
                    }
                }
                child.promptDelegate = session.promptDelegate
                closeAuthPopup()
                popupTitle = destHost.ifBlank { "Masuk" }
                popupSession = child
                return GeckoResult.fromValue(child)
            }
        }

        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                val clean = title?.trim().orEmpty()
                if (clean.isNotEmpty()) {
                    tracker.pageTitle = clean
                    onTitleChanged(tab.id, clean)
                }
            }

            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                onFullscreenChanged(fullScreen)
            }

            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                val uri = response.uri
                if (uri.isBlank()) return
                val headers = response.headers
                val contentDisposition = headers.entries.firstOrNull { it.key.equals("content-disposition", true) }?.value
                val contentType = headers.entries.firstOrNull { it.key.equals("content-type", true) }?.value.orEmpty()
                val contentLength = headers.entries.firstOrNull { it.key.equals("content-length", true) }?.value?.toLongOrNull() ?: -1L
                val lowerMime = contentType.lowercase(Locale.ROOT)
                val isAttachment = contentDisposition?.contains("attachment", ignoreCase = true) == true
                if (!isAttachment && (isSvgAssetUrl(uri) || lowerMime.contains("image/svg") || lowerMime == "text/html")) {
                    return
                }
                val fileName = guessFileNameFromUrlAndHeaders(uri, contentDisposition, contentType)
                val referer = tracker.pageUrl.takeIf { it.startsWith("http", ignoreCase = true) } ?: uri
                onDownloadRequested(uri, fileName, contentType, referer, contentLength)
            }

            override fun onCrash(session: GeckoSession) {
                onSessionCrashed(tab.id)
            }

            override fun onKill(session: GeckoSession) {
                onSessionCrashed(tab.id)
            }
        }

        session.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int>? {
                return when (perm.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS,
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE,
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE ->
                        GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                    else -> GeckoResult.fromValue(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                }
            }
        }

        session.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onChoicePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ChoicePrompt
            ) = showChoicePrompt(context, prompt)

            override fun onFilePrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.FilePrompt
            ) = openFile(prompt)

            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                promptDialog = JsPromptDialogState.Alert(
                    title = prompt.title ?: tracker.pageHost.ifBlank { "Pesan" },
                    message = prompt.message.orEmpty(),
                    result = res,
                    prompt = prompt
                )
                return res
            }

            override fun onButtonPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.ButtonPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                promptDialog = JsPromptDialogState.Confirm(
                    title = prompt.title ?: tracker.pageHost.ifBlank { "Konfirmasi" },
                    message = prompt.message.orEmpty(),
                    result = res,
                    prompt = prompt
                )
                return res
            }

            override fun onTextPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.TextPrompt
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val res = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                promptDialog = JsPromptDialogState.TextInput(
                    title = prompt.title ?: tracker.pageHost.ifBlank { "Input" },
                    message = prompt.message.orEmpty(),
                    defaultValue = prompt.defaultValue.orEmpty(),
                    result = res,
                    prompt = prompt
                )
                return res
            }
        }

        onDispose {
            runtime.webExtensionController.setTabActive(session, false)
            closeAuthPopup()
        }
    }

    var leftSwipeAccum by remember { mutableFloatStateOf(0f) }
    var rightSwipeAccum by remember { mutableFloatStateOf(0f) }

    // Pasang ulang permukaan gambar saat kembali ke aplikasi
    var geckoView by remember { mutableStateOf<GeckoView?>(null) }
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, session) {
        var stopped = false
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) stopped = true
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && stopped) {
                stopped = false
                if (!session.isOpen) {
                    onSessionCrashed(tab.id)
                } else {
                    geckoView?.let { it.releaseSession(); it.setSession(session) }
                    session.setActive(true)
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Box(modifier = modifier.fillMaxSize()) {
        key(tab.id, session) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    GeckoView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        coverUntilFirstPaint(0)
                        setSession(session)
                        geckoView = this
                        onEnsureInitialLoad(tab.id, tab.url)
                    }
                },
                onRelease = { gv -> gv.releaseSession() },
                update = { gv ->
                    val targetVis = if (isVisible) android.view.View.VISIBLE else android.view.View.GONE
                    if (gv.visibility != targetVis) {
                        gv.visibility = targetVis
                    }
                    if (gv.session !== session) {
                        gv.releaseSession()
                        gv.setSession(session)
                    }
                    session.settings.allowJavascript = settings.javaScriptEnabled
                }
            )
        }

        // In-place OAuth/Login popup GeckoView overlay (preserves window.opener & postMessage)
        val activePopup = popupSession
        if (activePopup != null && isVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 12.dp,
                    border = BorderStroke(1.dp, chrome.borderColor),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = "Koneksi aman",
                                tint = chrome.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = popupTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { closeAuthPopup() }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Tutup jendela masuk"
                                )
                            }
                        }
                        HorizontalDivider(color = chrome.borderColor)
                        key(activePopup) {
                            AndroidView(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                factory = { ctx ->
                                    GeckoView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        setSession(activePopup)
                                    }
                                },
                                onRelease = { gv -> gv.releaseSession() }
                            )
                        }
                    }
                }
            }
        }

        // Clean Material 3 dialogs for JavaScript alert / confirm / prompt
        promptDialog?.let { dlg ->
            when (dlg) {
                is JsPromptDialogState.Alert -> {
                    AlertDialog(
                        onDismissRequest = {
                            dlg.result.complete(dlg.prompt.dismiss())
                            promptDialog = null
                        },
                        title = { Text(dlg.title) },
                        text = { Text(dlg.message) },
                        confirmButton = {
                            TextButton(onClick = {
                                dlg.result.complete(dlg.prompt.dismiss())
                                promptDialog = null
                            }) { Text("OK") }
                        }
                    )
                }
                is JsPromptDialogState.Confirm -> {
                    AlertDialog(
                        onDismissRequest = {
                            dlg.result.complete(dlg.prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE))
                            promptDialog = null
                        },
                        title = { Text(dlg.title) },
                        text = { Text(dlg.message) },
                        confirmButton = {
                            TextButton(onClick = {
                                dlg.result.complete(dlg.prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE))
                                promptDialog = null
                            }) { Text("OK") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                dlg.result.complete(dlg.prompt.confirm(GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE))
                                promptDialog = null
                            }) { Text("Batal") }
                        }
                    )
                }
                is JsPromptDialogState.TextInput -> {
                    var value by remember(dlg) { mutableStateOf(dlg.defaultValue) }
                    AlertDialog(
                        onDismissRequest = {
                            dlg.result.complete(dlg.prompt.dismiss())
                            promptDialog = null
                        },
                        title = { Text(dlg.title) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (dlg.message.isNotBlank()) Text(dlg.message)
                                OutlinedTextField(
                                    value = value,
                                    onValueChange = { value = it },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                dlg.result.complete(dlg.prompt.confirm(value))
                                promptDialog = null
                            }) { Text("OK") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                dlg.result.complete(dlg.prompt.dismiss())
                                promptDialog = null
                            }) { Text("Batal") }
                        }
                    )
                }
            }
        }

        if (isVisible && activePopup == null && settings.gestureNavigationEnabled) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(22.dp)
                    .pointerInput(tab.id) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (leftSwipeAccum > 70f) onGestureBack()
                                leftSwipeAccum = 0f
                            },
                            onDragCancel = { leftSwipeAccum = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                if (dragAmount > 0) leftSwipeAccum += dragAmount
                            }
                        )
                    }
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(22.dp)
                    .pointerInput(tab.id) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (rightSwipeAccum < -70f) onGestureForward()
                                rightSwipeAccum = 0f
                            },
                            onDragCancel = { rightSwipeAccum = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                if (dragAmount < 0) rightSwipeAccum += dragAmount
                            }
                        )
                    }
            )

            AnimatedVisibility(
                visible = leftSwipeAccum > 25f,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp)
            ) {
                Surface(shape = CircleShape, color = chrome.accent, shadowElevation = 4.dp) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali",
                        tint = Color.White,
                        modifier = Modifier.padding(10.dp).size(22.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = rightSwipeAccum < -25f,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp)
            ) {
                Surface(shape = CircleShape, color = chrome.accent, shadowElevation = 4.dp) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = "Maju",
                        tint = Color.White,
                        modifier = Modifier.padding(10.dp).size(22.dp)
                    )
                }
            }
        }
    }
}
