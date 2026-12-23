package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AddressBarPosition
import com.example.model.AppSection
import com.example.model.NightMode
import com.example.ui.components.BrowserInfoBarHost
import com.example.ui.components.DownloadConfirmDialog
import com.example.ui.screens.PhoneBrowserShell
import com.example.ui.theme.YaruBrowseTheme
import com.example.viewmodel.BrowserViewModel
import java.io.File
import java.util.Calendar

class MainActivity : ComponentActivity() {
    private val browserViewModel: BrowserViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestFirstRunPermissions()
        enableEdgeToEdge()
        val initialUrl = intent?.takeIf { savedInstanceState == null && it.action == Intent.ACTION_VIEW }?.dataString

        setContent {
            LaunchedEffect(initialUrl) {
                if (!initialUrl.isNullOrBlank()) {
                    browserViewModel.loadUrlInActiveTab(initialUrl)
                }
            }
            BaliBrowserApp(browserViewModel)
        }
    }

    private fun requestFirstRunPermissions() {
        val prefs = getSharedPreferences("first_run", MODE_PRIVATE)
        if (prefs.getBoolean("asked", false)) return
        prefs.edit().putBoolean("asked", true).apply()
        val sdk = android.os.Build.VERSION.SDK_INT
        if (sdk < 30) {
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
            return
        }
        if (sdk >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        if (android.os.Environment.isExternalStorageManager()) return
        android.app.AlertDialog.Builder(this)
            .setTitle("Izin penyimpanan")
            .setMessage("Aktifkan akses file agar hasil unduhan bisa disimpan.")
            .setPositiveButton("Buka pengaturan") { _, _ ->
                runCatching {
                    startActivity(Intent(
                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        android.net.Uri.parse("package:$packageName")
                    ))
                }
            }
            .setNegativeButton("Nanti", null)
            .show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val url = intent.takeIf { it.action == Intent.ACTION_VIEW }?.dataString ?: return
        browserViewModel.newTab(url = "about:start")
        browserViewModel.loadUrlInActiveTab(url)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        browserViewModel.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        browserViewModel.trimMemory(TRIM_MEMORY_RUNNING_CRITICAL)
    }
}

@Composable
fun BaliBrowserApp(vm: BrowserViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val activeTabId by vm.activeTabId.collectAsStateWithLifecycle()
    val activeSection by vm.activeSection.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val speedMap by vm.speedMap.collectAsStateWithLifecycle()
    val grabbedMedia by vm.grabbedMedia.collectAsStateWithLifecycle()
    val totalBlockedAds by vm.totalBlockedAds.collectAsStateWithLifecycle()
    val totalBlockedPopups by vm.totalBlockedPopups.collectAsStateWithLifecycle()
    val busyFilterListId by vm.busyFilterListId.collectAsStateWithLifecycle()
    val readerArticle by vm.readerArticle.collectAsStateWithLifecycle()
    val viewerDoc by vm.viewerUri.collectAsStateWithLifecycle()
    val mediaItem by vm.mediaUri.collectAsStateWithLifecycle()
    val pendingDownload by vm.pendingDownload.collectAsStateWithLifecycle()
    val infoBarMessage by vm.infoBarMessage.collectAsStateWithLifecycle()

    val activeTab = remember(tabs, activeTabId) {
        tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    }

    val systemDark = isSystemInDarkTheme()
    val isNightHour = remember {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        h >= 18 || h < 6
    }
    val isDarkActive = when (settings.nightMode) {
        NightMode.DARK -> true
        NightMode.LIGHT -> false
        NightMode.AUTO -> systemDark || isNightHour
    }

    val mediaExtensions = remember {
        setOf("mp4", "mkv", "webm", "mov", "avi", "flv", "3gp", "m4v", "ts", "m3u8", "mp3", "m4a", "aac", "ogg", "flac", "wav", "opus", "wma")
    }

    val openFileSmart = remember(vm, mediaExtensions) {
        { file: File ->
            val ext = file.extension.lowercase()
            if (ext in mediaExtensions) vm.openFileInMedia(file)
            else vm.openFileInViewer(file)
        }
    }

    val onOpenDirectDocument = remember(vm) {
        { _: String, fileName: String ->
            vm.notify("Mengunduh $fileName untuk dibuka di Viewer internal...")
            vm.navigateSection(AppSection.DOWNLOADS)
        }
    }

    val onOpenDirectMedia = remember(vm) {
        { url: String, title: String ->
            vm.openMedia(Uri.parse(url), title)
        }
    }

    YaruBrowseTheme(themeId = settings.themeId, darkTheme = isDarkActive) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Unified responsive Phone UI for ALL screen sizes (phones, foldables, tablets)
            PhoneBrowserShell(
                settings = settings,
                isDarkActive = isDarkActive,
                tabs = tabs,
                activeTab = activeTab,
                activeSection = activeSection,
                bookmarks = bookmarks,
                history = history,
                downloads = downloads,
                speedMap = speedMap,
                grabbedMedia = grabbedMedia,
                totalBlockedAds = totalBlockedAds,
                totalBlockedPopups = totalBlockedPopups,
                busyFilterListId = busyFilterListId,
                readerArticle = readerArticle,
                viewerDoc = viewerDoc,
                mediaItem = mediaItem,
                geckoRuntime = vm.geckoRuntime,
                getSession = vm::getOrCreateSession,
                onPageStarted = vm::onPageStarted,
                onPageProgress = vm::onPageProgress,
                onPageFinished = vm::onPageFinished,
                onTitleChanged = vm::onTitleChanged,
                onPopupBlocked = vm::onPopupBlocked,
                onSessionCrashed = vm::recreateSessionForTab,
                onEnsureInitialLoad = vm::loadInitialUrlIfNeeded,
                onExitFullscreen = vm::exitFullscreenOnActiveTab,
                onScanPageMedia = vm::scanActivePageMedia,
                onClearGrabbedMedia = vm::clearGrabbedMedia,
                onDownloadRequested = { url, name, mime, referer, sizeBytes ->
                    vm.requestDownloadConfirmation(
                        url = url,
                        fileName = name,
                        mimeType = mime,
                        sizeBytes = sizeBytes,
                        referer = referer
                    )
                },
                onNavigateUrl = vm::loadUrlInActiveTab,
                onNavigateSection = vm::navigateSection,
                onNavigateBack = { vm.navigateBackFromSection() },
                onSelectTab = vm::selectTab,
                onCloseTab = vm::closeTab,
                onNewTab = { incognito -> vm.newTab(incognito = incognito) },
                onSwitchAdjacentTab = vm::switchAdjacentTab,
                onBack = vm::goBack,
                onForward = vm::goForward,
                onReloadOrStop = vm::reloadOrStop,
                onToggleBookmark = vm::toggleBookmarkActiveTab,
                onToggleDesktop = vm::toggleDesktopModeForActiveTab,
                onReaderMode = vm::extractReaderMode,
                onDismissReader = vm::dismissReaderMode,
                onUpdateSettings = vm::updateSettings,
                onSelectSearchEngine = vm::selectSearchEngine,
                onReorderQuickAccess = vm::reorderQuickAccess,
                onChangeGridSize = { size -> vm.updateSettings { it.copy(quickAccessGridSize = size) } },
                onAddFilterList = vm::addCustomFilterList,
                onToggleFilterList = vm::toggleCustomFilterList,
                onRefreshFilterList = vm::refreshCustomFilterList,
                onDeleteFilterList = vm::deleteCustomFilterList,
                onAddManualRule = vm::addCustomAdBlockRule,
                onRemoveManualRule = vm::removeCustomAdBlockRule,
                onAddBookmark = vm::addBookmark,
                onTogglePinBookmark = { bm -> vm.updateBookmark(bm.copy(isPinned = !bm.isPinned)) },
                onDeleteBookmark = vm::deleteBookmark,
                onDeleteHistory = vm::deleteHistoryItem,
                onClearHistory = vm::clearHistory,
                onStartDownload = { url, name, mime, threads, referer ->
                    val ref = referer?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?: activeTab.url.takeIf { it.startsWith("http", ignoreCase = true) }
                    vm.requestDownloadConfirmation(
                        url = url,
                        fileName = name ?: "unduhan_${System.currentTimeMillis()}",
                        mimeType = mime.orEmpty(),
                        referer = ref,
                        threads = threads
                    )
                },
                onPauseDownload = vm::pauseDownload,
                onResumeDownload = vm::resumeDownload,
                onDeleteDownload = vm::deleteDownload,
                onOpenFileSmart = openFileSmart,
                onSelectDoc = vm::openDocumentInViewer,
                onSelectMedia = vm::openMedia,
                onExportBackupJson = vm::buildBackupJson,
                onImportBackup = vm::importBackup,
                onNotify = vm::notify
            )

            // Non-obstructive modern InfoBar placement: never covers URL bar or bottom menu bar
            val showAtTop = activeSection != AppSection.BROWSER ||
                settings.addressBarPosition == AddressBarPosition.BOTTOM
            val infoBarModifier = if (showAtTop) {
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(
                        top = if (activeSection == AppSection.BROWSER) 10.dp else 58.dp,
                        start = 14.dp,
                        end = 14.dp
                    )
            } else {
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 68.dp, start = 14.dp, end = 14.dp)
            }

            BrowserInfoBarHost(
                message = infoBarMessage,
                showAtTop = showAtTop,
                onActionClick = vm::openBlockedPopupUrl,
                onDismiss = vm::dismissInfoBar,
                modifier = infoBarModifier
            )

            pendingDownload?.let { request ->
                DownloadConfirmDialog(
                    request = request,
                    onConfirm = { fileName, threads ->
                        vm.confirmPendingDownload(fileName, threads)
                    },
                    onDismiss = vm::dismissPendingDownload
                )
            }
        }
    }
}
