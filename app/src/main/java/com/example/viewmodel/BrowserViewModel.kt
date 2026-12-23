package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.BookmarkEntity
import com.example.data.BrowserRepository
import com.example.data.DownloadEntity
import com.example.data.HistoryEntity
import com.example.data.SettingsStore
import com.example.engine.AdBlockerEngine
import com.example.engine.DownloadManagerHolder
import com.example.engine.GeckoEngineManager
import com.example.engine.MultiThreadDownloadManager
import com.example.engine.SiteEnhancerEngine
import com.example.engine.VideoGrabberEngine
import com.example.model.AppSection
import com.example.model.BrowserSettings
import com.example.model.BrowserTab
import com.example.model.CustomFilterList
import com.example.model.DownloadSpeedInfo
import com.example.model.GrabbedMedia
import com.example.model.InfoBarKind
import com.example.model.InfoBarMessage
import com.example.model.NightMode
import com.example.model.PendingDownloadRequest
import com.example.model.ReaderArticle
import com.example.model.SearchEngine
import com.example.model.extractWebsiteName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val settingsStore = SettingsStore(application)
    val repository = BrowserRepository(database, settingsStore)
    val downloadManager = MultiThreadDownloadManager(application, repository).also {
        DownloadManagerHolder.instance = it
    }

    val settings: StateFlow<BrowserSettings> = repository.settings
    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val history: StateFlow<List<HistoryEntity>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val downloads: StateFlow<List<DownloadEntity>> = repository.downloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val speedMap: StateFlow<Map<Long, DownloadSpeedInfo>> = downloadManager.speedMap

    private val _tabs = MutableStateFlow(
        listOf(
            BrowserTab(
                url = settingsStore.settings.value.homepage,
                title = "Beranda",
                isDesktopMode = settingsStore.settings.value.desktopSiteDefault
            )
        )
    )
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(_tabs.value.first().id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _activeSection = MutableStateFlow(AppSection.BROWSER)
    val activeSection: StateFlow<AppSection> = _activeSection.asStateFlow()

    private val sectionHistory = ArrayDeque<AppSection>()

    private val _grabbedMedia = MutableStateFlow<List<GrabbedMedia>>(emptyList())
    val grabbedMedia: StateFlow<List<GrabbedMedia>> = _grabbedMedia.asStateFlow()
    private val probedMediaUrls = ConcurrentHashMap.newKeySet<String>()

    private val _totalBlockedAds = MutableStateFlow(0)
    val totalBlockedAds: StateFlow<Int> = _totalBlockedAds.asStateFlow()

    private val _totalBlockedPopups = MutableStateFlow(0)
    val totalBlockedPopups: StateFlow<Int> = _totalBlockedPopups.asStateFlow()

    private val _busyFilterListId = MutableStateFlow<String?>(null)
    val busyFilterListId: StateFlow<String?> = _busyFilterListId.asStateFlow()

    private val _readerArticle = MutableStateFlow<ReaderArticle?>(null)
    val readerArticle: StateFlow<ReaderArticle?> = _readerArticle.asStateFlow()

    private val _viewerUri = MutableStateFlow<Pair<Uri, String>?>(null)
    val viewerUri: StateFlow<Pair<Uri, String>?> = _viewerUri.asStateFlow()

    private val _mediaUri = MutableStateFlow<Pair<Uri, String>?>(null)
    val mediaUri: StateFlow<Pair<Uri, String>?> = _mediaUri.asStateFlow()

    private val _pendingDownload = MutableStateFlow<PendingDownloadRequest?>(null)
    val pendingDownload: StateFlow<PendingDownloadRequest?> = _pendingDownload.asStateFlow()

    private val _infoBarMessage = MutableStateFlow<InfoBarMessage?>(null)
    val infoBarMessage: StateFlow<InfoBarMessage?> = _infoBarMessage.asStateFlow()

    private val geckoSessions = mutableMapOf<String, GeckoSession>()
    private val loadedSessionIds = mutableSetOf<String>()
    private val pendingAdCounts = ConcurrentHashMap<String, AtomicInteger>()
    private val pendingTotalAds = AtomicInteger(0)
    private var adFlushJob: Job? = null
    private var lastPopupUrl: String = ""
    private var lastHistory = ""
    private var grabberPage = ""
    private var lastPopupTimeMs: Long = 0L

    val geckoRuntime: GeckoRuntime by lazy {
        val initial = settingsStore.settings.value
        val dark = initial.nightMode == NightMode.DARK
        GeckoEngineManager.getOrCreateRuntime(application, initial, dark)
    }

    init {
        val initialSettings = settingsStore.settings.value
        downloadManager.updateMaxConcurrentDownloads(initialSettings.maxConcurrentDownloads)
        GeckoEngineManager.activeTabIdProvider = { _activeTabId.value }
        GeckoEngineManager.onAdBlocked = { tabId -> onAdBlocked(tabId) }
        GeckoEngineManager.onPopupBlocked = { blockedUrl -> onPopupBlocked(_activeTabId.value, blockedUrl) }
        GeckoEngineManager.onMediaDetected = { media -> onMediaDetected(media) }
        GeckoEngineManager.onScanDone = { count ->
            notify(if (count > 0) "$count media ditemukan!" else "Pemindaian selesai (${_grabbedMedia.value.size} media)")
        }
        GeckoEngineManager.onNavigated = { tabId, url ->
            val page = url.substringBefore('#')
            if (tabId == _activeTabId.value && url.startsWith("http") && page != grabberPage) {
                grabberPage = page
                clearGrabbedMedia()
            }
        }
        GeckoEngineManager.onReaderExtracted = { article ->
            if (article == null) {
                notify("Teks artikel tidak ditemukan di halaman ini.")
            } else {
                _readerArticle.value = article
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            AdBlockerEngine.reloadCustomRules(application, initialSettings.customFilterLists, initialSettings.customAdBlockRules)
            GeckoEngineManager.pushConfigToExtension()
        }
    }

    fun getOrCreateSession(tab: BrowserTab): GeckoSession {
        geckoSessions[tab.id]?.let { existing ->
            if (!existing.isOpen) {
                // Proses halaman dimatikan sistem: buka lagi DAN muat ulang isinya
                existing.open(geckoRuntime)
                if (tab.url.startsWith("http")) existing.loadUri(tab.url)
            }
            return existing
        }
        val host = AdBlockerEngine.extractHost(tab.url)
        val wantDesktop = tab.isDesktopMode || SiteEnhancerEngine.isYouTubeMusicHost(host)
        val sessionSettings = GeckoSessionSettings.Builder()
            .usePrivateMode(tab.isIncognito)
            .userAgentMode(
                if (wantDesktop) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            )
            .viewportMode(
                if (wantDesktop) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            )
            .allowJavascript(settings.value.javaScriptEnabled)
            .fullAccessibilityTree(false)
            .build()
        val session = GeckoSession(sessionSettings)
        session.open(geckoRuntime)
        geckoSessions[tab.id] = session
        return session
    }

    fun recreateSessionForTab(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        geckoSessions.remove(tabId)?.let { old -> runCatching { old.close() } }
        loadedSessionIds.remove(tabId)
        val fresh = getOrCreateSession(tab)
        _tabs.update { list -> list.map { if (it.id == tabId) it.copy(lastUpdated = System.currentTimeMillis()) else it } }
        if (tab.url.startsWith("http")) {
            loadedSessionIds.add(tabId)
            fresh.loadUri(tab.url)
        }
        notify("Halaman dimuat ulang setelah pemulihan engine.")
    }

    fun loadInitialUrlIfNeeded(tabId: String, url: String) {
        if (!url.startsWith("http")) return
        if (loadedSessionIds.add(tabId)) {
            geckoSessions[tabId]?.loadUri(url)
        }
    }

    fun exitFullscreenOnActiveTab() {
        geckoSessions[_activeTabId.value]?.exitFullScreen()
    }

    fun activeTab(): BrowserTab {
        val current = _tabs.value
        return current.firstOrNull { it.id == _activeTabId.value } ?: current.first()
    }

    fun notify(message: String, kind: InfoBarKind? = null) {
        val inferredKind = kind ?: when {
            message.startsWith("Gagal", true) ||
                message.contains("tidak valid", true) ||
                message.contains("belum", true) -> InfoBarKind.WARNING
            message.contains("disimpan", true) ||
                message.contains("berhasil", true) ||
                message.contains("dipulihkan", true) ||
                message.contains("diperbarui", true) ||
                message.contains("ditambahkan", true) ||
                message.contains("aktif", true) -> InfoBarKind.SUCCESS
            else -> InfoBarKind.INFO
        }
        _infoBarMessage.value = InfoBarMessage(text = message, kind = inferredKind)
    }

    fun dismissInfoBar() {
        _infoBarMessage.value = null
    }

    fun openBlockedPopupUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) return
        newTab(url = trimmed, switchToIt = true)
    }

    fun trimMemory(level: Int) {
        if (probedMediaUrls.size > 80) {
            probedMediaUrls.clear()
        }
        VideoGrabberEngine.trimIdleConnections()
        downloadManager.trimIdleResources()
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            if (_activeSection.value != AppSection.BROWSER) {
                _readerArticle.value = null
            }
        }
    }

    fun navigateSection(section: AppSection) {
        val current = _activeSection.value
        if (section == AppSection.BROWSER) {
            sectionHistory.clear()
            _activeSection.value = AppSection.BROWSER
            return
        }
        if (current != section) {
            if (sectionHistory.lastOrNull() != current) {
                sectionHistory.addLast(current)
                while (sectionHistory.size > 12) sectionHistory.removeFirst()
            }
            _activeSection.value = section
        }
    }

    fun navigateBackFromSection(): Boolean {
        if (_readerArticle.value != null) {
            _readerArticle.value = null
            return true
        }
        val current = _activeSection.value
        if (current != AppSection.BROWSER) {
            val previous = if (sectionHistory.isNotEmpty()) {
                sectionHistory.removeLast()
            } else {
                AppSection.BROWSER
            }
            _activeSection.value = if (previous == current) AppSection.BROWSER else previous
            return true
        }
        return false
    }

    fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        repository.updateSettings(transform)
        val updated = settings.value
        downloadManager.updateMaxConcurrentDownloads(updated.maxConcurrentDownloads)
        GeckoEngineManager.syncConfig(updated, updated.nightMode == NightMode.DARK)
    }

    fun selectSearchEngine(engine: SearchEngine) {
        repository.updateSettings { it.copy(searchEngine = engine) }
        notify("Mesin pencari: ${engine.label}")
    }

    fun reorderQuickAccess(newOrder: List<Long>) {
        repository.updateSettings { it.copy(quickAccessOrder = newOrder) }
    }

    fun newTab(url: String = "about:start", incognito: Boolean = false, switchToIt: Boolean = true) {
        val tab = BrowserTab(
            url = url,
            title = if (url == "about:start") "Beranda" else "Memuat...",
            isDesktopMode = settings.value.desktopSiteDefault,
            isIncognito = incognito
        )
        _tabs.value = _tabs.value + tab
        if (switchToIt) {
            _activeTabId.value = tab.id
            sectionHistory.clear()
            _activeSection.value = AppSection.BROWSER
            _readerArticle.value = null
        }
    }

    fun selectTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) {
            _activeTabId.value = tabId
            sectionHistory.clear()
            _activeSection.value = AppSection.BROWSER
            _readerArticle.value = null
        }
    }

    fun switchAdjacentTab(step: Int) {
        val list = _tabs.value
        if (list.size <= 1) return
        val idx = list.indexOfFirst { it.id == _activeTabId.value }.takeIf { it >= 0 } ?: 0
        val nextIdx = (idx + step + list.size) % list.size
        _activeTabId.value = list[nextIdx].id
        _readerArticle.value = null
    }

    fun closeTab(tabId: String) {
        val list = _tabs.value
        val idx = list.indexOfFirst { it.id == tabId }
        if (idx == -1) return
        geckoSessions.remove(tabId)?.let { runCatching { it.close() } }
        loadedSessionIds.remove(tabId)
        pendingAdCounts.remove(tabId)
        val remaining = list.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = BrowserTab(
                url = "about:start",
                title = "Beranda",
                isDesktopMode = settings.value.desktopSiteDefault
            )
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val target = remaining[(idx - 1).coerceIn(0, remaining.lastIndex)]
                _activeTabId.value = target.id
            }
        }
    }

    fun resolveInputToUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed == "about:start") return "about:start"
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
        if (trimmed.startsWith("www.")) return "https://$trimmed"
        val looksLikeDomain = !trimmed.contains(' ') && trimmed.contains('.') && trimmed.length >= 4
        return if (looksLikeDomain) {
            "https://$trimmed"
        } else {
            settings.value.searchEngine.searchUrlPrefix + Uri.encode(trimmed)
        }
    }

    fun loadUrlInActiveTab(rawInput: String) {
        val resolved = resolveInputToUrl(rawInput)
        val id = _activeTabId.value
        val currentTab = _tabs.value.firstOrNull { it.id == id }
        val url = if (resolved.startsWith("http") && currentTab?.isDesktopMode == true) {
            SiteEnhancerEngine.toDesktopUrl(resolved)
        } else {
            resolved
        }
        _readerArticle.value = null
        _tabs.value = _tabs.value.map { tab ->
            if (tab.id == id) {
                tab.copy(
                    url = url,
                    title = if (url == "about:start") "Beranda" else tab.title,
                    isLoading = url != "about:start",
                    progress = if (url == "about:start") 0 else 8,
                    lastUpdated = System.currentTimeMillis()
                )
            } else tab
        }
        if (url != "about:start" && currentTab != null) {
            val session = getOrCreateSession(currentTab.copy(url = url))
            val host = AdBlockerEngine.extractHost(url)
            val wantDesktop = currentTab.isDesktopMode || SiteEnhancerEngine.isYouTubeMusicHost(host)
            session.settings.userAgentMode = if (wantDesktop) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            session.settings.viewportMode = if (wantDesktop) {
                GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            }
            session.stop()
            loadedSessionIds.add(id)
            session.loadUri(url)
        }
        sectionHistory.clear()
        _activeSection.value = AppSection.BROWSER
    }

    fun onPageStarted(tabId: String, url: String) {
        _tabs.update { list ->
            list.map {
                if (it.id == tabId) it.copy(url = url, isLoading = true, progress = 15, lastUpdated = System.currentTimeMillis())
                else it
            }
        }
    }

    fun onPageProgress(tabId: String, progress: Int) {
        val target = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val nextLoading = progress < 100
        if (target.progress == progress && target.isLoading == nextLoading) return
        _tabs.update { list ->
            list.map { if (it.id == tabId) it.copy(progress = progress, isLoading = nextLoading) else it }
        }
    }

    fun onTitleChanged(tabId: String, title: String) {
        _tabs.update { list ->
            list.map { if (it.id == tabId) it.copy(title = title) else it }
        }
    }

    fun onPageFinished(tabId: String, url: String, title: String?, canBack: Boolean, canForward: Boolean) {
        flushPendingAdCounts()
        val cleanTitle = title?.takeIf { it.isNotBlank() } ?: AdBlockerEngine.extractHost(url).ifBlank { url }
        var isIncognito = false
        _tabs.update { list ->
            list.map {
                if (it.id == tabId) {
                    isIncognito = it.isIncognito
                    it.copy(
                        url = url,
                        title = cleanTitle,
                        isLoading = false,
                        progress = 100,
                        canGoBack = canBack,
                        canGoForward = canForward,
                        lastUpdated = System.currentTimeMillis()
                    )
                } else it
            }
        }
        if (!isIncognito && url.startsWith("http") && lastHistory != "$tabId $url") {
            lastHistory = "$tabId $url"
            viewModelScope.launch { repository.addHistory(cleanTitle, url) }
        }
    }

    fun onAdBlocked(tabId: String) {
        pendingTotalAds.incrementAndGet()
        pendingAdCounts.getOrPut(tabId) { AtomicInteger(0) }.incrementAndGet()
        if (adFlushJob?.isActive != true) {
            adFlushJob = viewModelScope.launch {
                delay(350L)
                flushPendingAdCounts()
            }
        }
    }

    private fun flushPendingAdCounts() {
        val totalDelta = pendingTotalAds.getAndSet(0)
        if (totalDelta > 0) {
            _totalBlockedAds.update { it + totalDelta }
        }
        if (pendingAdCounts.isEmpty()) return
        val deltas = HashMap<String, Int>()
        pendingAdCounts.forEach { (id, counter) ->
            val d = counter.getAndSet(0)
            if (d > 0) deltas[id] = d
        }
        if (deltas.isNotEmpty()) {
            _tabs.update { list ->
                list.map { tab ->
                    val d = deltas[tab.id] ?: 0
                    if (d > 0) tab.copy(blockedAdsCount = tab.blockedAdsCount + d) else tab
                }
            }
        }
    }

    fun onPopupBlocked(tabId: String, blockedUrl: String = "") {
        _totalBlockedPopups.update { it + 1 }
        _tabs.update { list ->
            list.map {
                if (it.id == tabId) it.copy(blockedPopupsCount = it.blockedPopupsCount + 1) else it
            }
        }
        val cleanUrl = blockedUrl.trim().takeIf {
            it.startsWith("http://", true) || it.startsWith("https://", true)
        }
        val now = System.currentTimeMillis()
        if (cleanUrl != null && cleanUrl == lastPopupUrl && now - lastPopupTimeMs < 1500L) {
            return
        }
        lastPopupUrl = cleanUrl.orEmpty()
        lastPopupTimeMs = now
        _infoBarMessage.value = InfoBarMessage(
            text = "Pop-up diblokir",
            kind = InfoBarKind.POPUP_BLOCKED,
            previewUrl = cleanUrl,
            actionLabel = if (cleanUrl != null) "Buka" else null,
            actionUrl = cleanUrl,
            durationMs = 6500L
        )
    }

    fun addCustomFilterList(name: String, rawUrl: String) {
        val url = rawUrl.trim()
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            notify("URL filter list harus dimulai dengan https://")
            return
        }
        val current = settings.value.customFilterLists
        if (current.any { it.url.equals(url, ignoreCase = true) }) {
            notify("Filter list tersebut sudah ada.")
            return
        }
        val newList = CustomFilterList(
            name = name.trim().ifBlank { AdBlockerEngine.extractHost(url).ifBlank { "Filter Kustom" } },
            url = url,
            enabled = true
        )
        repository.updateSettings { it.copy(customFilterLists = it.customFilterLists + newList) }
        refreshCustomFilterList(newList.id)
    }

    fun toggleCustomFilterList(listId: String) {
        repository.updateSettings { s ->
            s.copy(customFilterLists = s.customFilterLists.map {
                if (it.id == listId) it.copy(enabled = !it.enabled) else it
            })
        }
        viewModelScope.launch(Dispatchers.IO) {
            val s = settings.value
            AdBlockerEngine.reloadCustomRules(getApplication(), s.customFilterLists, s.customAdBlockRules)
            GeckoEngineManager.pushConfigToExtension()
        }
    }

    fun refreshCustomFilterList(listId: String) {
        val target = settings.value.customFilterLists.firstOrNull { it.id == listId } ?: return
        if (_busyFilterListId.value != null) return
        _busyFilterListId.value = listId
        viewModelScope.launch {
            val result = AdBlockerEngine.downloadAndSaveFilterList(getApplication(), target.id, target.url)
            if (result.error != null) {
                notify("Gagal memuat ${target.name}: ${result.error}")
            } else {
                repository.updateSettings { s ->
                    s.copy(customFilterLists = s.customFilterLists.map {
                        if (it.id == listId) it.copy(ruleCount = result.ruleCount, lastUpdated = result.updatedAt) else it
                    })
                }
                val s = settings.value
                AdBlockerEngine.reloadCustomRules(getApplication(), s.customFilterLists, s.customAdBlockRules)
                GeckoEngineManager.pushConfigToExtension()
                notify("${target.name} diperbarui (${result.ruleCount} aturan)")
            }
            _busyFilterListId.value = null
        }
    }

    fun deleteCustomFilterList(listId: String) {
        AdBlockerEngine.deleteFilterListCache(getApplication(), listId)
        repository.updateSettings { s ->
            s.copy(customFilterLists = s.customFilterLists.filterNot { it.id == listId })
        }
        viewModelScope.launch(Dispatchers.IO) {
            val s = settings.value
            AdBlockerEngine.reloadCustomRules(getApplication(), s.customFilterLists, s.customAdBlockRules)
            GeckoEngineManager.pushConfigToExtension()
        }
        notify("Filter list dihapus")
    }

    fun addCustomAdBlockRule(rawRule: String) {
        val rule = rawRule.trim()
        if (rule.isEmpty()) return
        if (settings.value.customAdBlockRules.contains(rule)) {
            notify("Aturan sudah ada.")
            return
        }
        repository.updateSettings { s -> s.copy(customAdBlockRules = s.customAdBlockRules + rule) }
        viewModelScope.launch(Dispatchers.IO) {
            val s = settings.value
            AdBlockerEngine.reloadCustomRules(getApplication(), s.customFilterLists, s.customAdBlockRules)
            GeckoEngineManager.pushConfigToExtension()
        }
        notify("Aturan filter ditambahkan")
    }

    fun removeCustomAdBlockRule(rule: String) {
        repository.updateSettings { s -> s.copy(customAdBlockRules = s.customAdBlockRules.filterNot { it == rule }) }
        viewModelScope.launch(Dispatchers.IO) {
            val s = settings.value
            AdBlockerEngine.reloadCustomRules(getApplication(), s.customFilterLists, s.customAdBlockRules)
            GeckoEngineManager.pushConfigToExtension()
        }
    }

    fun requestDownloadConfirmation(
        url: String,
        fileName: String,
        mimeType: String = "",
        sizeBytes: Long = -1L,
        referer: String? = null,
        threads: Int? = null
    ) {
        val count = (threads ?: settings.value.defaultDownloadThreads).coerceIn(1, 16)
        val safeName = fileName.trim().ifBlank { "unduhan_${System.currentTimeMillis()}" }
        _pendingDownload.value = PendingDownloadRequest(
            url = url,
            fileName = safeName,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            referer = referer?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) },
            defaultThreads = count
        )
    }

    fun confirmPendingDownload(finalFileName: String, threads: Int) {
        val req = _pendingDownload.value ?: return
        _pendingDownload.value = null
        val blob = req.blobBytes
        if (blob != null) {
            downloadManager.saveBytesDirectly(blob, finalFileName, req.mimeType.ifBlank { "application/octet-stream" })
            notify("Unduhan disimpan: $finalFileName")
        } else {
            startDownload(
                url = req.url,
                fileName = finalFileName,
                mimeType = req.mimeType.ifBlank { null },
                threads = threads,
                referer = req.referer
            )
        }
    }

    fun dismissPendingDownload() {
        _pendingDownload.value = null
    }

    fun onMediaDetected(media: GrabbedMedia) {
        var addedNew = false
        _grabbedMedia.update { current ->
            val existingIdx = current.indexOfFirst { it.url == media.url }
            if (existingIdx == -1) {
                addedNew = true
                listOf(media) + current.take(39)
            } else if (media.resolution.isNotBlank() && current[existingIdx].resolution.isBlank()) {
                current.toMutableList().apply { set(existingIdx, current[existingIdx].copy(resolution = media.resolution)) }
            } else {
                current
            }
        }
        if (addedNew && probedMediaUrls.add(media.url)) {
            viewModelScope.launch(Dispatchers.IO) {
                when (val result = VideoGrabberEngine.verifyAndProbeMedia(media)) {
                    is VideoGrabberEngine.VideoProbeResult.Reject -> {
                        _grabbedMedia.update { list -> list.filterNot { it.url == media.url } }
                    }
                    is VideoGrabberEngine.VideoProbeResult.ValidDirect -> {
                        if (result.sizeBytes > 0L) {
                            _grabbedMedia.update { list ->
                                list.map { if (it.url == media.url) it.copy(sizeBytes = result.sizeBytes) else it }
                            }
                        }
                    }
                    is VideoGrabberEngine.VideoProbeResult.ValidHlsVariants -> {
                        _grabbedMedia.update { list ->
                            val withoutMaster = list.filterNot { it.url == media.url }.toMutableList()
                            result.variants.reversed().forEach { v ->
                                probedMediaUrls.add(v.url)
                                if (withoutMaster.none { it.url == v.url }) {
                                    withoutMaster.add(0, v)
                                }
                            }
                            withoutMaster.take(40)
                        }
                    }
                    is VideoGrabberEngine.VideoProbeResult.ValidDashVariants -> {
                        _grabbedMedia.update { list ->
                            val withoutMaster = list.filterNot { it.url == media.url }.toMutableList()
                            result.variants.reversed().forEach { v ->
                                probedMediaUrls.add(v.url)
                                if (withoutMaster.none { it.url == v.url }) {
                                    withoutMaster.add(0, v)
                                }
                            }
                            withoutMaster.take(40)
                        }
                    }
                    is VideoGrabberEngine.VideoProbeResult.ValidHlsSingle,
                    is VideoGrabberEngine.VideoProbeResult.Indeterminate -> Unit
                }
            }
        }
    }

    fun clearGrabbedMedia() {
        probedMediaUrls.clear()
        _grabbedMedia.value = emptyList()
    }

    fun scanActivePageMedia() {
        val tab = activeTab()
        if (!tab.url.startsWith("http")) {
            notify("Buka halaman video terlebih dahulu untuk memindai.")
            return
        }
        GeckoEngineManager.requestMediaScan()
    }

    fun goBack() {
        val tab = activeTab()
        val session = geckoSessions[tab.id]
        if (session != null && tab.canGoBack) {
            session.goBack()
        } else if (tab.url != "about:start") {
            loadUrlInActiveTab("about:start")
        }
    }

    fun goForward() {
        val tab = activeTab()
        if (tab.canGoForward) {
            geckoSessions[tab.id]?.goForward()
        }
    }

    fun reloadOrStop() {
        val tab = activeTab()
        val session = geckoSessions[tab.id] ?: return
        if (tab.isLoading) session.stop() else session.reload()
    }

    fun toggleDesktopModeForActiveTab() {
        val id = _activeTabId.value
        val current = _tabs.value.firstOrNull { it.id == id } ?: return
        val nextDesktop = !current.isDesktopMode
        val liveUrl = current.url.takeIf { it.startsWith("http") }
        val targetUrl = when {
            liveUrl == null -> current.url
            nextDesktop -> SiteEnhancerEngine.toDesktopUrl(liveUrl)
            else -> SiteEnhancerEngine.toMobileUrl(liveUrl)
        }

        _tabs.value = _tabs.value.map {
            if (it.id == id) {
                it.copy(
                    isDesktopMode = nextDesktop,
                    url = targetUrl,
                    isLoading = targetUrl.startsWith("http"),
                    progress = if (targetUrl.startsWith("http")) 8 else 0,
                    lastUpdated = System.currentTimeMillis()
                )
            } else it
        }
        notify(if (nextDesktop) "Mode Desktop aktif" else "Mode Mobile aktif")

        if (targetUrl.startsWith("http")) {
            val session = getOrCreateSession(current.copy(isDesktopMode = nextDesktop, url = targetUrl))
            val targetHost = AdBlockerEngine.extractHost(targetUrl)
            val useDesktop = nextDesktop || SiteEnhancerEngine.isYouTubeMusicHost(targetHost)
            session.settings.userAgentMode = if (useDesktop) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            session.settings.viewportMode = if (useDesktop) {
                GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            }
            session.stop()
            loadedSessionIds.add(id)
            session.loadUri(targetUrl)
        }
    }

    fun toggleBookmarkActiveTab() {
        val tab = activeTab()
        if (!tab.url.startsWith("http")) {
            notify("Buka halaman web terlebih dahulu untuk menambah bookmark.")
            return
        }
        val siteName = extractWebsiteName(tab.url, tab.title)
        viewModelScope.launch {
            val saved = repository.toggleBookmark(siteName, tab.url)
            notify(if (saved) "Bookmark disimpan: $siteName" else "Bookmark dihapus")
        }
    }

    fun addBookmark(title: String, url: String, folder: String, isPinned: Boolean) {
        val cleanName = title.trim().ifBlank { extractWebsiteName(url, url) }
        viewModelScope.launch {
            repository.addBookmark(cleanName, url, folder, isPinned)
            notify("Bookmark disimpan: $cleanName")
        }
    }

    fun updateBookmark(entity: BookmarkEntity) {
        viewModelScope.launch { repository.updateBookmark(entity) }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { repository.deleteBookmark(id) }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { repository.deleteHistoryItem(id) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            lastHistory = ""
            notify("Riwayat penjelajahan dibersihkan")
        }
    }

    fun startDownload(
        url: String,
        fileName: String? = null,
        mimeType: String? = null,
        threads: Int? = null,
        referer: String? = null
    ) {
        val count = (threads ?: settings.value.defaultDownloadThreads).coerceIn(1, 16)
        val safeReferer = referer?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
        val ok = downloadManager.enqueueDownload(url, fileName, mimeType, count, safeReferer)
        notify(if (ok) "Unduhan ditambahkan ($count thread)" else "URL unduhan tidak valid")
    }

    fun pauseDownload(id: Long) = downloadManager.pause(id)
    fun resumeDownload(id: Long) = downloadManager.startOrResume(id)
    fun deleteDownload(id: Long) = downloadManager.delete(id, deleteFile = true)

    fun extractReaderMode() {
        val tab = activeTab()
        if (!tab.url.startsWith("http")) {
            notify("Buka artikel web terlebih dahulu untuk Mode Baca.")
            return
        }
        GeckoEngineManager.requestReaderExtract()
    }

    fun dismissReaderMode() {
        _readerArticle.value = null
    }

    fun openDocumentInViewer(uri: Uri, fileName: String) {
        _viewerUri.value = uri to fileName
        navigateSection(AppSection.VIEWER)
    }

    fun openFileInViewer(file: File) {
        openDocumentInViewer(Uri.fromFile(file), file.name)
    }

    fun openMedia(uri: Uri, title: String) {
        _mediaUri.value = uri to title
        navigateSection(AppSection.MEDIA)
    }

    fun openFileInMedia(file: File) {
        openMedia(Uri.fromFile(file), file.name)
    }

    suspend fun buildBackupJson(): String = repository.exportBackupJson()

    fun importBackup(rawJson: String, replaceBookmarks: Boolean) {
        viewModelScope.launch {
            runCatching {
                val count = repository.importBackupJson(rawJson, replaceBookmarks)
                notify("Cadangan dipulihkan (${count.second} bookmark)")
            }.onFailure {
                notify("File cadangan tidak valid.")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        geckoSessions.values.forEach { runCatching { it.close() } }
        geckoSessions.clear()
        loadedSessionIds.clear()
        downloadManager.trimIdleResources()
    }
}
