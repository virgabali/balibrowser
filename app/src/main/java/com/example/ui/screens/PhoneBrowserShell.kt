package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BookmarkEntity
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.model.AddressBarPosition
import com.example.model.AppSection
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.model.DownloadSpeedInfo
import com.example.model.DownloadStatus
import com.example.model.GrabbedMedia
import com.example.engine.SearchSuggestion
import com.example.engine.SearchSuggestionEngine
import com.example.model.NightMode
import com.example.model.QuickAccessGridSize
import com.example.model.ReaderArticle
import com.example.model.SearchEngine
import com.example.ui.components.ReaderModeOverlay
import com.example.ui.components.SearchEngineSwitcherButton
import com.example.ui.components.StartPage
import com.example.ui.components.SuggestionsDropdownCard
import com.example.ui.components.GeckoViewPane
import com.example.ui.components.TabSwitcherView
import com.example.ui.theme.LocalBrowserChrome
import kotlinx.coroutines.delay
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PhoneBrowserShell(
    settings: BrowserSettings,
    isDarkActive: Boolean,
    tabs: List<BrowserTab>,
    activeTab: BrowserTab,
    activeSection: AppSection,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    downloads: List<DownloadEntity>,
    speedMap: Map<Long, DownloadSpeedInfo>,
    grabbedMedia: List<GrabbedMedia>,
    totalBlockedAds: Int,
    totalBlockedPopups: Int,
    busyFilterListId: String?,
    readerArticle: ReaderArticle?,
    viewerDoc: Pair<Uri, String>?,
    mediaItem: Pair<Uri, String>?,
    geckoRuntime: GeckoRuntime,
    getSession: (BrowserTab) -> GeckoSession,
    onPageStarted: (String, String) -> Unit,
    onPageProgress: (String, Int) -> Unit,
    onPageFinished: (String, String, String?, Boolean, Boolean) -> Unit,
    onTitleChanged: (String, String) -> Unit,
    onPopupBlocked: (String, String) -> Unit,
    onSessionCrashed: (String) -> Unit,
    onEnsureInitialLoad: (String, String) -> Unit,
    onExitFullscreen: () -> Unit,
    onScanPageMedia: () -> Unit,
    onClearGrabbedMedia: () -> Unit,
    onDownloadRequested: (String, String, String, String, Long) -> Unit,
    onNavigateUrl: (String) -> Unit,
    onNavigateSection: (AppSection) -> Unit,
    onNavigateBack: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onSwitchAdjacentTab: (Int) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleDesktop: () -> Unit,
    onReaderMode: () -> Unit,
    onDismissReader: () -> Unit,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onReorderQuickAccess: (List<Long>) -> Unit,
    onChangeGridSize: (QuickAccessGridSize) -> Unit,
    onAddFilterList: (String, String) -> Unit,
    onToggleFilterList: (String) -> Unit,
    onRefreshFilterList: (String) -> Unit,
    onDeleteFilterList: (String) -> Unit,
    onAddManualRule: (String) -> Unit,
    onRemoveManualRule: (String) -> Unit,
    onAddBookmark: (String, String, String, Boolean) -> Unit,
    onTogglePinBookmark: (BookmarkEntity) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onDeleteHistory: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onStartDownload: (String, String?, String?, Int, String?) -> Unit,
    onPauseDownload: (Long) -> Unit,
    onResumeDownload: (Long) -> Unit,
    onDeleteDownload: (Long) -> Unit,
    onOpenFileSmart: (File) -> Unit,
    onSelectDoc: (Uri, String) -> Unit,
    onSelectMedia: (Uri, String) -> Unit,
    onExportBackupJson: suspend () -> String,
    onImportBackup: (String, Boolean) -> Unit,
    onNotify: (String) -> Unit
) {
    val chrome = LocalBrowserChrome.current
    val focusManager = LocalFocusManager.current
    var showMenuSheet by remember { mutableStateOf(false) }
    var isVideoFullscreen by remember { mutableStateOf(false) }
    var addressField by remember(activeTab.id) {
        val initial = if (activeTab.url == "about:start") "" else activeTab.url
        mutableStateOf(TextFieldValue(text = initial, selection = TextRange(initial.length)))
    }
    var addressFocused by remember { mutableStateOf(false) }
    var editedSinceFocus by remember { mutableStateOf(false) }
    var selectAllToken by remember { mutableIntStateOf(0) }
    var omniboxSuggestions by remember { mutableStateOf<List<SearchSuggestion>>(emptyList()) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    val isBookmarked = remember(bookmarks, activeTab.url) {
        bookmarks.any { it.url == activeTab.url }
    }
    val activeDownloadsCount = remember(downloads) {
        downloads.count { it.status == DownloadStatus.DOWNLOADING.name || it.status == DownloadStatus.QUEUED.name }
    }

    LaunchedEffect(activeTab.url, activeTab.id) {
        if (!addressFocused) {
            val display = if (activeTab.url == "about:start") "" else activeTab.url
            addressField = TextFieldValue(text = display, selection = TextRange(display.length))
        }
        omniboxSuggestions = emptyList()
    }

    // Re-apply select-all one frame after initial focus so Compose's tap handler cannot reset the cursor
    LaunchedEffect(selectAllToken) {
        if (selectAllToken == 0) return@LaunchedEffect
        delay(24L)
        if (addressFocused && !editedSinceFocus && addressField.text.isNotEmpty()) {
            addressField = addressField.copy(selection = TextRange(0, addressField.text.length))
        }
    }

    LaunchedEffect(addressField.text, addressFocused, bookmarks, history) {
        val query = addressField.text
        if (!addressFocused || query.isBlank() || query == activeTab.url) {
            omniboxSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(180L)
        omniboxSuggestions = SearchSuggestionEngine.getSuggestions(query, bookmarks, history)
    }

    BackHandler(
        enabled = isVideoFullscreen ||
            showMenuSheet ||
            readerArticle != null ||
            activeSection != AppSection.BROWSER ||
            activeTab.url != "about:start"
    ) {
        when {
            isVideoFullscreen -> {
                onExitFullscreen()
                isVideoFullscreen = false
            }
            showMenuSheet -> showMenuSheet = false
            readerArticle != null -> onDismissReader()
            activeSection != AppSection.BROWSER -> onNavigateBack()
            else -> onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .imePadding()
    ) {
        // Full-window sub-screen top header
        if (activeSection != AppSection.BROWSER) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(chrome.titleBarBrush)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Kembali", tint = chrome.titleBarContent)
                }
                Text(
                    text = activeSection.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = chrome.titleBarContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Reusable Address Bar composable for Top or Bottom placement
        val addressBarContent: @Composable () -> Unit = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(chrome.cornerRadius + 2.dp),
                    color = chrome.omniboxColor,
                    border = BorderStroke(chrome.borderWidth, chrome.omniboxBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 6.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SearchEngineSwitcherButton(
                            currentEngine = settings.searchEngine,
                            onSelectEngine = onSelectSearchEngine,
                            size = 28.dp
                        )
                        BasicTextField(
                            value = addressField,
                            onValueChange = { next ->
                                if (next.text != addressField.text) {
                                    editedSinceFocus = true
                                }
                                addressField = next
                                addressFocused = true
                            },
                            singleLine = true,
                            textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                            cursorBrush = SolidColor(chrome.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = {
                                // Baca teks SEBELUM clearFocus, karena kehilangan fokus me-reset kolom
                                val typed = addressField.text
                                focusManager.clearFocus()
                                addressFocused = false
                                editedSinceFocus = false
                                omniboxSuggestions = emptyList()
                                onNavigateUrl(typed.ifBlank { "about:start" })
                            }),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (addressField.text.isEmpty()) {
                                        Text(
                                            "Cari di ${settings.searchEngine.label} atau URL",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 13.sp,
                                            maxLines = 1
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { state ->
                                    val gainedFocus = state.isFocused && !addressFocused
                                    addressFocused = state.isFocused
                                    if (gainedFocus) {
                                        editedSinceFocus = false
                                        if (addressField.text.isNotEmpty()) {
                                            addressField = addressField.copy(
                                                selection = TextRange(0, addressField.text.length)
                                            )
                                            selectAllToken++
                                        }
                                    } else if (!state.isFocused) {
                                        editedSinceFocus = false
                                        val display = if (activeTab.url == "about:start") "" else activeTab.url
                                        if (addressField.text != display) {
                                            addressField = TextFieldValue(
                                                text = display,
                                                selection = TextRange(display.length)
                                            )
                                        }
                                    }
                                }
                                .testTag("phone_address_input")
                        )
                        if (settings.adBlockerEnabled && activeTab.blockedAdsCount > 0) {
                            Surface(shape = RoundedCornerShape(4.dp), color = chrome.accentSoft) {
                                Text(
                                    "${activeTab.blockedAdsCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = chrome.accent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = { onNewTab(false) },
                    modifier = Modifier.testTag("phone_new_tab_button")
                ) {
                    Icon(Icons.Outlined.Add, "Tab baru", modifier = Modifier.size(22.dp))
                }
                IconButton(
                    onClick = onReloadOrStop,
                    modifier = Modifier.testTag("phone_refresh_button")
                ) {
                    Icon(if (activeTab.isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh, "Muat ulang", modifier = Modifier.size(22.dp))
                }
            }
        }

        // Optional TOP Phone Omnibox + Suggestions (when user selects "Atas" in Settings)
        val urlBarAtTop = settings.addressBarPosition == AddressBarPosition.TOP
        if (activeSection == AppSection.BROWSER && urlBarAtTop) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(chrome.toolbarColor)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                addressBarContent()
            }
            HorizontalDivider(color = chrome.borderColor, thickness = chrome.borderWidth)
            if (omniboxSuggestions.isNotEmpty()) {
                SuggestionsDropdownCard(
                    suggestions = omniboxSuggestions,
                    onPick = { item ->
                        focusManager.clearFocus()
                        addressFocused = false
                        omniboxSuggestions = emptyList()
                        onNavigateUrl(item.url ?: item.text)
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Full-window Content Area: keep GeckoView alive underneath to prevent flashing/reload when opening menus
        Box(modifier = Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
            if (activeTab.url != "about:start") {
                val activeSession = getSession(activeTab)
                GeckoViewPane(
                    tab = activeTab,
                    session = activeSession,
                    runtime = geckoRuntime,
                    settings = settings,
                    isDarkActive = isDarkActive,
                    isVisible = activeSection == AppSection.BROWSER,
                    onPageStarted = onPageStarted,
                    onPageProgress = onPageProgress,
                    onPageFinished = onPageFinished,
                    onTitleChanged = onTitleChanged,
                    onPopupBlocked = onPopupBlocked,
                    onDownloadRequested = onDownloadRequested,
                    onFullscreenChanged = { fs -> isVideoFullscreen = fs },
                    onSessionCrashed = onSessionCrashed,
                    onEnsureInitialLoad = onEnsureInitialLoad,
                    onGestureBack = onBack,
                    onGestureForward = onForward
                )
            }

            if (activeSection == AppSection.BROWSER) {
                if (activeTab.url == "about:start") {
                    StartPage(
                        settings = settings,
                        bookmarks = bookmarks,
                        history = history,
                        totalBlockedAds = totalBlockedAds,
                        onNavigateUrl = onNavigateUrl,
                        onSelectSearchEngine = onSelectSearchEngine,
                        onReorderQuickAccess = onReorderQuickAccess,
                        onDeleteBookmark = onDeleteBookmark,
                        onChangeGridSize = onChangeGridSize
                    )
                } else if (activeTab.isLoading && activeTab.progress in 5..95) {
                    LinearProgressIndicator(
                        progress = { activeTab.progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .align(Alignment.TopCenter),
                        color = chrome.accent,
                        trackColor = Color.Transparent
                    )
                }

                // Floating Grabber button shown automatically whenever video(s) are detected
                androidx.compose.animation.AnimatedVisibility(
                    visible = grabbedMedia.isNotEmpty() && readerArticle == null && !showMenuSheet,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
                    exit = fadeOut(tween(140)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 14.dp)
                ) {
                    Surface(
                        onClick = { onNavigateSection(AppSection.GRABBER) },
                        shape = RoundedCornerShape(26.dp),
                        color = chrome.accent,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        modifier = Modifier.testTag("floating_grabber_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.VideoLibrary,
                                contentDescription = "Buka Video Grabber",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "${grabbedMedia.size} Video",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (readerArticle != null) {
                    ReaderModeOverlay(
                        article = readerArticle,
                        settings = settings,
                        isSystemDark = isDarkActive,
                        onUpdateSettings = onUpdateSettings,
                        onClose = onDismissReader
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    when (activeSection) {
                        AppSection.BROWSER -> Unit

                AppSection.TABS -> TabSwitcherView(
                    tabs = tabs,
                    activeTabId = activeTab.id,
                    onSelectTab = onSelectTab,
                    onCloseTab = onCloseTab,
                    onNewTab = onNewTab
                )

                AppSection.GRABBER -> VideoGrabberScreen(
                    detectedMedia = grabbedMedia,
                    activePageUrl = activeTab.url,
                    defaultThreads = settings.defaultDownloadThreads,
                    onRescanPage = onScanPageMedia,
                    onClearList = onClearGrabbedMedia,
                    onDownloadMedia = { url, name, mime, threads, referer ->
                        onStartDownload(url, name, mime, threads, referer)
                    },
                    onPlayMedia = onSelectMedia,
                    onNotify = onNotify
                )

                AppSection.BOOKMARKS -> BookmarksScreen(
                    bookmarks = bookmarks,
                    history = history,
                    currentUrl = activeTab.url,
                    currentTitle = activeTab.title,
                    onOpenUrl = onNavigateUrl,
                    onAddBookmark = onAddBookmark,
                    onTogglePin = onTogglePinBookmark,
                    onDeleteBookmark = onDeleteBookmark,
                    onDeleteHistory = onDeleteHistory,
                    onClearHistory = onClearHistory
                )

                AppSection.DOWNLOADS -> DownloadsScreen(
                    downloads = downloads,
                    speedMap = speedMap,
                    defaultThreads = settings.defaultDownloadThreads,
                    onAddDownload = { url, name, threads ->
                        val ref = activeTab.url.takeIf { it.startsWith("http", ignoreCase = true) }
                        onStartDownload(url, name, null, threads, ref)
                    },
                    onPause = onPauseDownload,
                    onResume = onResumeDownload,
                    onDelete = onDeleteDownload,
                    onOpenFile = onOpenFileSmart
                )

                AppSection.VIEWER -> DocumentViewerScreen(
                    selectedDoc = viewerDoc,
                    isDarkTheme = isDarkActive,
                    onSelectDoc = onSelectDoc,
                    onNavigateBack = onNavigateBack
                )

                AppSection.MEDIA -> MediaPlayerScreen(
                    selectedMedia = mediaItem,
                    onSelectMedia = onSelectMedia,
                    onNavigateBack = onNavigateBack
                )

                AppSection.SETTINGS -> SettingsScreen(
                    settings = settings,
                    totalBlockedAds = totalBlockedAds,
                    totalBlockedPopups = totalBlockedPopups,
                    busyFilterListId = busyFilterListId,
                    onUpdateSettings = onUpdateSettings,
                    onAddFilterList = onAddFilterList,
                    onToggleFilterList = onToggleFilterList,
                    onRefreshFilterList = onRefreshFilterList,
                    onDeleteFilterList = onDeleteFilterList,
                    onAddManualRule = onAddManualRule,
                    onRemoveManualRule = onRemoveManualRule,
                    onExportJsonProvider = onExportBackupJson,
                    onImportBackup = onImportBackup,
                    onNotify = onNotify
                )
                    }
                }
            }
        }

        // Bottom Phone Omnibox (when default BOTTOM) + Suggestions + Thumb Navigation Bar
        if (activeSection == AppSection.BROWSER) {
            if (!urlBarAtTop && omniboxSuggestions.isNotEmpty()) {
                SuggestionsDropdownCard(
                    suggestions = omniboxSuggestions,
                    onPick = { item ->
                        focusManager.clearFocus()
                        addressFocused = false
                        omniboxSuggestions = emptyList()
                        onNavigateUrl(item.url ?: item.text)
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            HorizontalDivider(color = chrome.borderColor, thickness = chrome.borderWidth)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(chrome.toolbarColor)
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = if (urlBarAtTop) 4.dp else 6.dp)
                    .pointerInput(settings.gestureNavigationEnabled) {
                        if (!settings.gestureNavigationEnabled) return@pointerInput
                        detectDragGestures(
                            onDragEnd = {
                                if (dragAccumY < -85f) onNavigateSection(AppSection.TABS)
                                else if (dragAccumX > 70f) onSwitchAdjacentTab(-1)
                                else if (dragAccumX < -70f) onSwitchAdjacentTab(1)
                                dragAccumX = 0f
                                dragAccumY = 0f
                            },
                            onDragCancel = { dragAccumX = 0f; dragAccumY = 0f },
                            onDrag = { _, dragAmount -> dragAccumX += dragAmount.x; dragAccumY += dragAmount.y }
                        )
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!urlBarAtTop) {
                    addressBarContent()
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("phone_back_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Kembali", modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = { onNavigateUrl("about:start") }, modifier = Modifier.testTag("phone_home_button")) {
                        Icon(Icons.Outlined.Home, "Beranda", modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = onToggleBookmark, modifier = Modifier.testTag("phone_bookmark_star")) {
                        Icon(
                            if (isBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                            "Bookmark",
                            tint = if (isBookmarked) chrome.accent else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = { onNavigateSection(AppSection.DOWNLOADS) },
                        modifier = Modifier.testTag("phone_downloads_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Download,
                                contentDescription = "Download Manager",
                                tint = if (activeDownloadsCount > 0) chrome.accent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                            if (activeDownloadsCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(chrome.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (activeDownloadsCount > 9) "9+" else "$activeDownloadsCount",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = { onNavigateSection(AppSection.TABS) }, modifier = Modifier.testTag("phone_tabs_button")) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .border(BorderStroke(1.8.dp, MaterialTheme.colorScheme.onSurface), RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${tabs.size}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = { showMenuSheet = true }, modifier = Modifier.testTag("phone_menu_button")) {
                        Icon(Icons.Outlined.MoreVert, "Menu", modifier = Modifier.size(22.dp))
                    }
                }
            }
        } else {
            Spacer(modifier = Modifier.navigationBarsPadding())
        }
    }

    // Smooth in-place menu sheet overlay (no separate Dialog window flash!)
    AnimatedVisibility(
        visible = showMenuSheet,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(120))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { showMenuSheet = false }
        )
    }

    AnimatedVisibility(
        visible = showMenuSheet,
        enter = slideInVertically(tween(190)) { it } + fadeIn(tween(130)),
        exit = slideOutVertically(tween(150)) { it } + fadeOut(tween(110)),
        modifier = Modifier.align(Alignment.BottomCenter)
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(chrome.borderWidth, chrome.borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Bali Browser", style = MaterialTheme.typography.titleLarge)
                    Text(settings.themeId.displayName, style = MaterialTheme.typography.labelMedium, color = chrome.accent)
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickToggleTile(
                        label = if (settings.adBlockerEnabled) "AdBlock ON" else "AdBlock OFF",
                        icon = Icons.Outlined.Shield,
                        active = settings.adBlockerEnabled,
                        onClick = { onUpdateSettings { it.copy(adBlockerEnabled = !it.adBlockerEnabled) } }
                    )
                    QuickToggleTile(
                        label = if (settings.popupBlockerEnabled) "Pop-up Blokir" else "Pop-up Izinkan",
                        icon = Icons.Outlined.Block,
                        active = settings.popupBlockerEnabled,
                        onClick = {
                            val next = !settings.popupBlockerEnabled
                            onUpdateSettings { it.copy(popupBlockerEnabled = next) }
                            onNotify(if (next) "Pemblokir pop-up aktif" else "Pemblokir pop-up dinonaktifkan")
                        }
                    )
                    QuickToggleTile(
                        label = "Mode ${settings.nightMode.label}",
                        icon = Icons.Outlined.DarkMode,
                        active = isDarkActive,
                        onClick = {
                            val next = when (settings.nightMode) {
                                NightMode.AUTO -> NightMode.DARK
                                NightMode.DARK -> NightMode.LIGHT
                                NightMode.LIGHT -> NightMode.AUTO
                            }
                            onUpdateSettings { it.copy(nightMode = next) }
                        }
                    )
                    QuickToggleTile(
                        label = if (activeTab.isDesktopMode) "Desktop ON" else "Mobile",
                        icon = Icons.Outlined.DesktopWindows,
                        active = activeTab.isDesktopMode,
                        onClick = { showMenuSheet = false; onToggleDesktop() }
                    )
                    QuickToggleTile(
                        label = "Mode Baca",
                        icon = Icons.AutoMirrored.Outlined.MenuBook,
                        active = readerArticle != null,
                        onClick = { showMenuSheet = false; onReaderMode() }
                    )
                }

                HorizontalDivider(color = chrome.borderColor)

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuGridItem(
                        if (grabbedMedia.isNotEmpty()) "Grabber (${grabbedMedia.size})" else "Grabber",
                        Icons.Outlined.VideoLibrary
                    ) { showMenuSheet = false; onNavigateSection(AppSection.GRABBER) }
                    MenuGridItem("Bookmark", Icons.Outlined.Bookmark) { showMenuSheet = false; onNavigateSection(AppSection.BOOKMARKS) }
                    MenuGridItem("Pengaturan", Icons.Outlined.Settings) { showMenuSheet = false; onNavigateSection(AppSection.SETTINGS) }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    // Fullscreen video overlay for YouTube & HTML5 video players
    }
}

@Composable
private fun QuickToggleTile(label: String, icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    val chrome = LocalBrowserChrome.current
    Surface(
        shape = RoundedCornerShape(chrome.cornerRadius),
        color = if (active) chrome.accentSoft else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (active) chrome.accent else chrome.borderColor),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, null, tint = if (active) chrome.accent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (active) chrome.accent else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun MenuGridItem(label: String, icon: ImageVector, onClick: () -> Unit) {
    val chrome = LocalBrowserChrome.current
    Surface(
        shape = RoundedCornerShape(chrome.cornerRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(chrome.borderWidth, chrome.borderColor),
        modifier = Modifier
            .width(102.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(chrome.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = chrome.accent, modifier = Modifier.size(18.dp))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
