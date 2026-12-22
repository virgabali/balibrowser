package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.DownloadEntity
import com.example.engine.MultiThreadDownloadManager
import com.example.model.DownloadSpeedInfo
import com.example.model.DownloadStatus
import com.example.model.formatBytes
import com.example.model.formatDurationSeconds
import com.example.ui.theme.LocalBrowserChrome
import com.example.util.PermissionHelper
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadsScreen(
    downloads: List<DownloadEntity>,
    speedMap: Map<Long, DownloadSpeedInfo>,
    defaultThreads: Int,
    onAddDownload: (url: String, fileName: String?, threads: Int) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onOpenFile: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val chrome = LocalBrowserChrome.current
    var showAddDialog by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("SEMUA") }

    var hasAllFiles by remember { mutableStateOf(PermissionHelper.hasAllFilesAccess(context)) }
    var hasNotif by remember { mutableStateOf(PermissionHelper.hasNotificationAccess(context)) }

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
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        hasNotif = PermissionHelper.hasNotificationAccess(context)
    }

    val filtered = remember(downloads, filter) {
        when (filter) {
            "AKTIF" -> downloads.filter {
                it.status == DownloadStatus.DOWNLOADING.name ||
                    it.status == DownloadStatus.QUEUED.name ||
                    it.status == DownloadStatus.MERGING.name
            }
            "SELESAI" -> downloads.filter { it.status == DownloadStatus.COMPLETED.name }
            "DIJEDA" -> downloads.filter { it.status == DownloadStatus.PAUSED.name || it.status == DownloadStatus.FAILED.name }
            else -> downloads
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 920.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Clean minimal top row (no redundant multi-thread settings card!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasAllFiles) "Download/BaliBrowser" else "Penyimpanan Internal",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (hasAllFiles) chrome.success else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${downloads.size} file dalam antrean",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { showAddDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                    shape = RoundedCornerShape(chrome.cornerRadius),
                    modifier = Modifier.testTag("add_download_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Tambah URL")
                }
            }

            if (!hasAllFiles || !hasNotif) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!hasAllFiles) {
                        OutlinedButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    runCatching { context.startActivity(PermissionHelper.createAllFilesAccessIntent(context)) }
                                } else {
                                    legacyStorageLauncher.launch(PermissionHelper.legacyStoragePermissions())
                                }
                            },
                            shape = RoundedCornerShape(chrome.cornerRadius),
                            modifier = Modifier.testTag("downloads_grant_storage_button")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Izinkan Semua File")
                        }
                    }
                    if (!hasNotif) {
                        OutlinedButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    runCatching { context.startActivity(PermissionHelper.createNotificationSettingsIntent(context)) }
                                }
                            },
                            shape = RoundedCornerShape(chrome.cornerRadius),
                            modifier = Modifier.testTag("downloads_grant_notif_button")
                        ) {
                            Icon(Icons.Outlined.NotificationsActive, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Izinkan Notifikasi")
                        }
                    }
                }
            }

            // Filter Chips
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("SEMUA" to "Semua", "AKTIF" to "Aktif", "DIJEDA" to "Dijeda", "SELESAI" to "Selesai").forEach { (key, label) ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filter = key },
                        label = { Text(label) }
                    )
                }
            }

            if (filtered.isEmpty()) {
                EmptyStateBox(
                    icon = Icons.Outlined.Download,
                    title = "Belum ada unduhan",
                    subtitle = "Ketuk Tambah URL atau klik tautan file/video saat browsing."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { dl ->
                        DownloadItemCard(
                            entity = dl,
                            speedInfo = speedMap[dl.id],
                            onPause = { onPause(dl.id) },
                            onResume = { onResume(dl.id) },
                            onDelete = { onDelete(dl.id) },
                            onOpen = { onOpenFile(File(dl.localPath)) }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var url by remember { mutableStateOf("") }
        var fileName by remember { mutableStateOf("") }
        var validationError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Unduhan Baru") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it; validationError = null },
                        label = { Text("URL File") },
                        placeholder = { Text("https://example.com/file.pdf") },
                        singleLine = true,
                        isError = validationError != null,
                        supportingText = validationError?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("Nama File (opsional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = url.trim()
                        val normalized = when {
                            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
                            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
                            else -> null
                        }
                        if (normalized == null) {
                            validationError = "Masukkan URL yang valid (contoh: https://...)"
                        } else {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !PermissionHelper.hasNotificationAccess(context)) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            onAddDownload(normalized, fileName.ifBlank { null }, defaultThreads)
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = chrome.accent)
                ) {
                    Text("Mulai Unduh")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun DownloadItemCard(
    entity: DownloadEntity,
    speedInfo: DownloadSpeedInfo?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit
) {
    val chrome = LocalBrowserChrome.current
    val status = runCatching { DownloadStatus.valueOf(entity.status) }.getOrDefault(DownloadStatus.QUEUED)
    val slices = remember(entity.threadsJson) { MultiThreadDownloadManager.decodeSlices(entity.threadsJson) }
    val overallProgress = if (entity.totalBytes > 0L) {
        (entity.downloadedBytes.toFloat() / entity.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val statusColor = when (status) {
        DownloadStatus.COMPLETED -> chrome.success
        DownloadStatus.FAILED -> chrome.danger
        DownloadStatus.PAUSED -> chrome.warning
        else -> chrome.accent
    }

    Surface(
        shape = RoundedCornerShape(chrome.cornerRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(chrome.borderWidth, chrome.borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        entity.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            append(status.label)
                            if (status == DownloadStatus.DOWNLOADING && speedInfo != null && speedInfo.bytesPerSecond > 0) {
                                append(" • ${formatBytes(speedInfo.bytesPerSecond)}/s")
                                if (speedInfo.etaSeconds >= 0) {
                                    append(" • ETA ${formatDurationSeconds(speedInfo.etaSeconds)}")
                                }
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor
                    )
                }
                Text(
                    if (entity.totalBytes > 0L) {
                        "${formatBytes(entity.downloadedBytes)} / ${formatBytes(entity.totalBytes)}"
                    } else {
                        formatBytes(entity.downloadedBytes)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (slices.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    slices.forEach { slice ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(slice.fraction)
                                    .fillMaxSize()
                                    .background(statusColor)
                            )
                        }
                    }
                }
            } else if (status == DownloadStatus.DOWNLOADING && entity.totalBytes <= 0L) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = statusColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            } else {
                LinearProgressIndicator(
                    progress = { overallProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = statusColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            if (!entity.errorMessage.isNullOrBlank()) {
                Text(
                    entity.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = chrome.danger
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        OutlinedButton(onClick = onPause, shape = RoundedCornerShape(chrome.cornerRadius)) {
                            Icon(Icons.Outlined.Pause, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Jeda")
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        Button(
                            onClick = onResume,
                            colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                            shape = RoundedCornerShape(chrome.cornerRadius)
                        ) {
                            Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Lanjutkan")
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        Button(
                            onClick = onOpen,
                            colors = ButtonDefaults.buttonColors(containerColor = chrome.success),
                            shape = RoundedCornerShape(chrome.cornerRadius)
                        ) {
                            Icon(Icons.Outlined.Description, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Buka")
                        }
                    }
                    DownloadStatus.MERGING -> {
                        Text("Menyelesaikan...", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "Hapus unduhan",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
