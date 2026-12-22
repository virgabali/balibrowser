package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VerticalAlignBottom
import androidx.compose.material.icons.outlined.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.AdBlockerEngine
import com.example.model.AdBlockLevel
import com.example.model.AddressBarPosition
import com.example.model.BrowserSettings
import com.example.model.BrowserThemeId
import com.example.model.CustomFilterList
import com.example.model.NightMode
import com.example.model.SearchEngine
import com.example.ui.components.SearchEngineBadge
import com.example.ui.components.VirgabaliFooterBanner
import com.example.ui.theme.LocalBrowserChrome
import com.example.ui.theme.buildChromeStyle
import com.example.util.PermissionHelper
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class SettingsTab(val label: String, val icon: ImageVector) {
    APPEARANCE("Tampilan", Icons.Outlined.Palette),
    PRIVACY("Privasi & Iklan", Icons.Outlined.Shield),
    DOWNLOAD("Download", Icons.Outlined.Download),
    BROWSER("Browser", Icons.Outlined.Language),
    BACKUP("Backup", Icons.Outlined.Backup)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    totalBlockedAds: Int,
    totalBlockedPopups: Int,
    busyFilterListId: String?,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onAddFilterList: (name: String, url: String) -> Unit,
    onToggleFilterList: (id: String) -> Unit,
    onRefreshFilterList: (id: String) -> Unit,
    onDeleteFilterList: (id: String) -> Unit,
    onAddManualRule: (rule: String) -> Unit,
    onRemoveManualRule: (rule: String) -> Unit,
    onExportJsonProvider: suspend () -> String,
    onImportBackup: (rawJson: String, replaceBookmarks: Boolean) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val chrome = LocalBrowserChrome.current
    val scope = rememberCoroutineScope()
    val tabs = SettingsTab.entries
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { tabs.size })

    var hasAllFiles by remember { mutableStateOf(PermissionHelper.hasAllFilesAccess(context)) }
    var hasNotif by remember { mutableStateOf(PermissionHelper.hasNotificationAccess(context)) }
    var showAddFilterDialog by remember { mutableStateOf(false) }
    var manualRuleInput by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAllFiles = PermissionHelper.hasAllFilesAccess(context)
                hasNotif = PermissionHelper.hasNotificationAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasAllFiles = PermissionHelper.hasAllFilesAccess(context)
        onNotify(if (hasAllFiles) "Akses penyimpanan diizinkan" else "Akses penyimpanan belum diberikan")
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotif = PermissionHelper.hasNotificationAccess(context)
        onNotify(if (granted) "Notifikasi unduhan aktif" else "Aktifkan notifikasi di Pengaturan Aplikasi")
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = onExportJsonProvider()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                    onNotify("Backup berhasil diekspor!")
                }.onFailure {
                    onNotify("Gagal ekspor: ${it.localizedMessage}")
                }
            }
        }
    }

    val importMergeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
                if (!text.isNullOrBlank()) onImportBackup(text, false)
            }.onFailure { onNotify("Gagal membaca file backup") }
        }
    }

    val importReplaceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
                if (!text.isNullOrBlank()) onImportBackup(text, true)
            }.onFailure { onNotify("Gagal membaca file backup") }
        }
    }

    val activeBuiltInCount = remember(settings.adBlockLevel) {
        AdBlockerEngine.totalBuiltInRuleCount(settings.adBlockLevel)
    }
    val totalCustomListRules = remember(settings.customFilterLists) {
        settings.customFilterLists.filter { it.enabled }.sumOf { it.ruleCount }
    }
    val themePreviews = remember(chrome.isDark) {
        BrowserThemeId.entries.associateWith { buildChromeStyle(it, isDark = chrome.isDark) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Modern swipeable tab strip
        ScrollableTabRow(
            selectedTabIndex = pagerState.currentPage,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = chrome.accent,
            edgePadding = 12.dp,
            indicator = { tabPositions ->
                if (pagerState.currentPage < tabPositions.size) {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[pagerState.currentPage]),
                        color = chrome.accent,
                        height = 3.dp
                    )
                }
            },
            divider = { HorizontalDivider(color = chrome.borderColor) }
        ) {
            tabs.forEachIndexed { index, tab ->
                val selected = pagerState.currentPage == index
                Tab(
                    selected = selected,
                    onClick = {
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = index,
                                animationSpec = tween(durationMillis = 220)
                            )
                        }
                    },
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = null,
                                tint = if (selected) chrome.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                tab.label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) chrome.accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    modifier = Modifier.testTag("settings_tab_${tab.name.lowercase()}")
                )
            }
        }

        // Pre-compose all lightweight tabs so horizontal swipe gestures stay silky-smooth at 60/120fps
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = tabs.size,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapPositionalThreshold = 0.28f
            ),
            key = { index -> tabs[index].name },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { pageIndex ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 900.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (tabs[pageIndex]) {
                        SettingsTab.APPEARANCE -> {
                            item {
                                ModernSection(title = "Tampilan & Tema", subtitle = "6 tema desktop & klasik", icon = Icons.Outlined.Palette) {
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        BrowserThemeId.entries.forEach { theme ->
                                            val selected = settings.themeId == theme
                                            val preview = themePreviews.getValue(theme)
                                            Surface(
                                                shape = RoundedCornerShape(preview.cornerRadius),
                                                color = if (selected) chrome.accentSoft else MaterialTheme.colorScheme.background,
                                                border = BorderStroke(
                                                    width = if (selected) 2.dp else 1.2.dp,
                                                    color = if (selected) chrome.accent else chrome.borderColor
                                                ),
                                                modifier = Modifier
                                                    .width(156.dp)
                                                    .clickable { onUpdateSettings { it.copy(themeId = theme) } }
                                                    .testTag("theme_${theme.name.lowercase()}")
                                            ) {
                                                Column {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(26.dp)
                                                            .background(preview.titleBarBrush)
                                                            .padding(horizontal = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                            Box(Modifier.size(7.dp).clip(CircleShape).background(preview.accent))
                                                            Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.45f)))
                                                        }
                                                        if (selected) {
                                                            Icon(Icons.Outlined.Check, null, tint = preview.titleBarContent, modifier = Modifier.size(14.dp))
                                                        }
                                                    }
                                                    Column(
                                                        modifier = Modifier.padding(10.dp),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Text(
                                                            theme.displayName,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            theme.subtitle,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    HorizontalDivider(color = chrome.borderColor.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))

                                    PreferenceChipRow(label = "Mode Malam") {
                                        NightMode.entries.forEach { mode ->
                                            FilterChip(
                                                selected = settings.nightMode == mode,
                                                onClick = { onUpdateSettings { it.copy(nightMode = mode) } },
                                                leadingIcon = {
                                                    if (mode == NightMode.DARK) Icon(Icons.Outlined.DarkMode, null, modifier = Modifier.size(14.dp))
                                                },
                                                label = { Text(mode.label) }
                                            )
                                        }
                                    }

                                    PreferenceChipRow(label = "Posisi URL Bar") {
                                        AddressBarPosition.entries.forEach { pos ->
                                            FilterChip(
                                                selected = settings.addressBarPosition == pos,
                                                onClick = { onUpdateSettings { it.copy(addressBarPosition = pos) } },
                                                leadingIcon = {
                                                    Icon(
                                                        if (pos == AddressBarPosition.TOP) Icons.Outlined.VerticalAlignTop
                                                        else Icons.Outlined.VerticalAlignBottom,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                },
                                                label = { Text(pos.label) },
                                                modifier = Modifier.testTag("address_bar_pos_${pos.name.lowercase()}")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        SettingsTab.PRIVACY -> {
                            item {
                                ModernSection(
                                    title = "Ad Blocker & Pop-up",
                                    subtitle = "${activeBuiltInCount + totalCustomListRules + settings.customAdBlockRules.size} aturan aktif • $totalBlockedAds iklan diblokir",
                                    icon = Icons.Outlined.Shield
                                ) {
                                    SettingToggleRow(
                                        title = "Ad Blocker Internal",
                                        subtitle = "O(1) domain engine + kosmetik CSS anti-iklan & pelacak",
                                        checked = settings.adBlockerEnabled,
                                        onCheckedChange = { c -> onUpdateSettings { it.copy(adBlockerEnabled = c) } }
                                    )
                                    SettingToggleRow(
                                        title = "Pemblokir Pop-up",
                                        subtitle = "Blokir window.open otomatis & pop-under • $totalBlockedPopups diblokir",
                                        checked = settings.popupBlockerEnabled,
                                        onCheckedChange = { c -> onUpdateSettings { it.copy(popupBlockerEnabled = c) } }
                                    )

                                    HorizontalDivider(color = chrome.borderColor.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 2.dp))

                                    PreferenceChipRow(label = "Tingkat Perlindungan") {
                                        AdBlockLevel.entries.forEach { level ->
                                            FilterChip(
                                                selected = settings.adBlockLevel == level,
                                                onClick = { onUpdateSettings { it.copy(adBlockLevel = level) } },
                                                label = { Text(level.label) },
                                                modifier = Modifier.testTag("adblock_level_${level.name.lowercase()}")
                                            )
                                        }
                                    }
                                    Text(
                                        text = settings.adBlockLevel.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            item {
                                ModernSection(
                                    title = "Daftar Filter Kustom",
                                    subtitle = "EasyList/ABP, AdGuard, atau hosts",
                                    icon = Icons.Outlined.FilterList
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Preset Populer:",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = { showAddFilterDialog = true },
                                            colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                                            shape = RoundedCornerShape(chrome.cornerRadius),
                                            modifier = Modifier.testTag("add_filter_list_button")
                                        ) {
                                            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Tambah URL")
                                        }
                                    }

                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        AdBlockerEngine.PRESETS.forEach { preset ->
                                            val alreadyAdded = settings.customFilterLists.any { it.url.equals(preset.url, ignoreCase = true) }
                                            AssistChip(
                                                onClick = {
                                                    if (!alreadyAdded) onAddFilterList(preset.name, preset.url)
                                                    else onNotify("${preset.name} sudah ditambahkan")
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        if (alreadyAdded) Icons.Outlined.Check else Icons.Outlined.FilterList,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                },
                                                label = { Text(preset.name) },
                                                enabled = busyFilterListId == null
                                            )
                                        }
                                    }

                                    if (settings.customFilterLists.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            settings.customFilterLists.forEach { list ->
                                                FilterListItemCard(
                                                    item = list,
                                                    isRefreshing = busyFilterListId == list.id,
                                                    onToggle = { onToggleFilterList(list.id) },
                                                    onRefresh = { onRefreshFilterList(list.id) },
                                                    onDelete = { onDeleteFilterList(list.id) }
                                                )
                                            }
                                        }
                                    }

                                    HorizontalDivider(color = chrome.borderColor.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 2.dp))

                                    Text("Aturan Filter Manual", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Contoh: ||ads.example.com^ • @@||situsaman.com^ • ##.iklan-baris",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = manualRuleInput,
                                            onValueChange = { manualRuleInput = it },
                                            placeholder = { Text("||domain.com^") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("manual_adblock_rule_input")
                                        )
                                        Button(
                                            onClick = {
                                                if (manualRuleInput.isNotBlank()) {
                                                    onAddManualRule(manualRuleInput)
                                                    manualRuleInput = ""
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                                            shape = RoundedCornerShape(chrome.cornerRadius),
                                            modifier = Modifier.testTag("add_manual_rule_button")
                                        ) {
                                            Text("Tambah")
                                        }
                                    }
                                    if (settings.customAdBlockRules.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            settings.customAdBlockRules.forEach { rule ->
                                                InputChip(
                                                    selected = false,
                                                    onClick = { onRemoveManualRule(rule) },
                                                    label = { Text(rule, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                                    trailingIcon = {
                                                        Icon(Icons.Outlined.Close, "Hapus aturan", modifier = Modifier.size(14.dp))
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingsTab.DOWNLOAD -> {
                            item {
                                ModernSection(title = "Download Manager", subtitle = "Konfigurasi multi-thread (1–16) & HLS", icon = Icons.Outlined.Download) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Jumlah Thread Unduhan", style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "Default 8 thread • Retry otomatis • Mendukung segmen HLS paralel",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(chrome.cornerRadius),
                                            color = chrome.accentSoft
                                        ) {
                                            Text(
                                                "${settings.defaultDownloadThreads} thread",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = chrome.accent,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                    Slider(
                                        value = settings.defaultDownloadThreads.toFloat(),
                                        onValueChange = { v -> onUpdateSettings { it.copy(defaultDownloadThreads = v.roundToInt().coerceIn(1, 16)) } },
                                        valueRange = 1f..16f,
                                        steps = 14,
                                        modifier = Modifier.testTag("settings_download_threads_slider")
                                    )

                                    HorizontalDivider(color = chrome.borderColor.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))

                                    PreferenceChipRow(label = "Download Aktif Bersamaan") {
                                        listOf(2, 4, 6, 8).forEach { count ->
                                            FilterChip(
                                                selected = settings.maxConcurrentDownloads == count,
                                                onClick = { onUpdateSettings { it.copy(maxConcurrentDownloads = count) } },
                                                label = { Text("$count") },
                                                modifier = Modifier.testTag("max_concurrent_dl_$count")
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Default 2 unduhan aktif sekaligus. Unduhan berikutnya otomatis antre dan berjalan bergantian.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            item {
                                ModernSection(title = "Izin Sistem", subtitle = "Penyimpanan & notifikasi", icon = Icons.Outlined.Security) {
                                    PermissionRow(
                                        icon = Icons.Outlined.FolderOpen,
                                        title = "Storage & Semua File",
                                        subtitle = if (hasAllFiles) "Aktif — simpan ke Download/BaliBrowser" else "Izinkan agar unduhan masuk ke folder Download",
                                        granted = hasAllFiles,
                                        actionLabel = if (hasAllFiles) "Kelola" else "Izinkan",
                                        testTag = "grant_all_files_button",
                                        onAction = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                                runCatching { context.startActivity(PermissionHelper.createAllFilesAccessIntent(context)) }
                                            } else {
                                                legacyStorageLauncher.launch(PermissionHelper.legacyStoragePermissions())
                                            }
                                        }
                                    )
                                    PermissionRow(
                                        icon = Icons.Outlined.NotificationsActive,
                                        title = "Notifikasi Download",
                                        subtitle = if (hasNotif) "Aktif — progres & tombol jeda tampil di bilah status" else "Izinkan agar progres unduhan muncul di notifikasi",
                                        granted = hasNotif,
                                        actionLabel = if (hasNotif) "Atur" else "Izinkan",
                                        testTag = "grant_notif_button",
                                        onAction = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotif) {
                                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                runCatching { context.startActivity(PermissionHelper.createNotificationSettingsIntent(context)) }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        SettingsTab.BROWSER -> {
                            item {
                                ModernSection(title = "Mesin Pencari Bawaan", subtitle = "Ketuk logo di kiri URL bar untuk ganti cepat", icon = Icons.Outlined.Language) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        SearchEngine.entries.forEach { se ->
                                            FilterChip(
                                                selected = settings.searchEngine == se,
                                                onClick = { onUpdateSettings { it.copy(searchEngine = se) } },
                                                leadingIcon = { SearchEngineBadge(engine = se, size = 18.dp) },
                                                label = { Text(se.label) }
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                ModernSection(title = "Perilaku Browser", subtitle = "Gesture, desktop & JavaScript", icon = Icons.Outlined.Language) {
                                    SettingToggleRow(
                                        title = "Navigasi Gesture",
                                        subtitle = "Usap tepi layar (Kembali/Maju) & bilah bawah (Ganti Tab)",
                                        checked = settings.gestureNavigationEnabled,
                                        onCheckedChange = { c -> onUpdateSettings { it.copy(gestureNavigationEnabled = c) } }
                                    )
                                    SettingToggleRow(
                                        title = "Situs Desktop Default",
                                        subtitle = "User-Agent desktop ARM pada tab baru",
                                        checked = settings.desktopSiteDefault,
                                        onCheckedChange = { c -> onUpdateSettings { it.copy(desktopSiteDefault = c) } }
                                    )
                                    SettingToggleRow(
                                        title = "JavaScript",
                                        subtitle = "Nonaktifkan sementara untuk halaman ultra ringan",
                                        checked = settings.javaScriptEnabled,
                                        onCheckedChange = { c -> onUpdateSettings { it.copy(javaScriptEnabled = c) } }
                                    )
                                }
                            }
                        }

                        SettingsTab.BACKUP -> {
                            item {
                                ModernSection(title = "Backup & Pemulihan", subtitle = "Ekspor & impor pengaturan + filter + bookmark", icon = Icons.Outlined.Backup) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                                exportLauncher.launch("balibrowser_backup_$stamp.json")
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                                            shape = RoundedCornerShape(chrome.cornerRadius),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("export_backup_button")
                                        ) {
                                            Icon(Icons.Outlined.FileUpload, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Ekspor JSON")
                                        }
                                        OutlinedButton(
                                            onClick = { importMergeLauncher.launch(arrayOf("application/json", "text/*")) },
                                            shape = RoundedCornerShape(chrome.cornerRadius),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("import_merge_button")
                                        ) {
                                            Icon(Icons.Outlined.FileDownload, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Impor Gabung")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { importReplaceLauncher.launch(arrayOf("application/json", "text/*")) },
                                        shape = RoundedCornerShape(chrome.cornerRadius),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("import_replace_button")
                                    ) {
                                        Icon(Icons.Outlined.FileDownload, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Impor & Ganti Semua Bookmark")
                                    }
                                }
                            }

                            item {
                                VirgabaliFooterBanner()
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddFilterDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showAddFilterDialog = false },
            title = { Text("Tambah Filter List Kustom") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nama Daftar") },
                        placeholder = { Text("Contoh: Filter Indonesia") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it; error = null },
                        label = { Text("URL Filter List (.txt)") },
                        placeholder = { Text("https://easylist.to/easylist/easylist.txt") },
                        singleLine = true,
                        isError = error != null,
                        supportingText = error?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = url.trim()
                        if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) {
                            error = "Gunakan URL valid dengan https://"
                        } else {
                            onAddFilterList(name, trimmed)
                            showAddFilterDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = chrome.accent)
                ) {
                    Text("Unduh & Aktifkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddFilterDialog = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun FilterListItemCard(
    item: CustomFilterList,
    isRefreshing: Boolean,
    onToggle: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    val chrome = LocalBrowserChrome.current
    Surface(
        shape = RoundedCornerShape(chrome.cornerRadius),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, if (item.enabled) chrome.accent.copy(alpha = 0.45f) else chrome.borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isRefreshing) "Mengunduh aturan..." else "${item.ruleCount} aturan • ${item.url}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isRefreshing) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = chrome.accent)
            } else {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Perbarui filter list", modifier = Modifier.size(18.dp))
                }
            }
            Switch(checked = item.enabled, onCheckedChange = { onToggle() })
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.Delete, contentDescription = "Hapus filter list", tint = chrome.danger, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ModernSection(
    title: String,
    subtitle: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    val chrome = LocalBrowserChrome.current
    Surface(
        shape = RoundedCornerShape(chrome.cornerRadius + 2.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(chrome.borderWidth, chrome.borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(chrome.cornerRadius))
                        .background(chrome.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = chrome.accent, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreferenceChipRow(
    label: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    val chrome = LocalBrowserChrome.current
    Surface(
        shape = RoundedCornerShape(chrome.cornerRadius),
        color = if (granted) chrome.success.copy(alpha = 0.08f) else chrome.warning.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, if (granted) chrome.success.copy(alpha = 0.45f) else chrome.warning.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (granted) chrome.success else chrome.warning,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (granted) {
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(chrome.cornerRadius),
                    modifier = Modifier.testTag(testTag)
                ) { Text(actionLabel) }
            } else {
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                    shape = RoundedCornerShape(chrome.cornerRadius),
                    modifier = Modifier.testTag(testTag)
                ) { Text(actionLabel) }
            }
        }
    }
}
