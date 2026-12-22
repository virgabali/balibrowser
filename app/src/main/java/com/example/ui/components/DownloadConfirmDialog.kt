package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.AdBlockerEngine
import com.example.model.PendingDownloadRequest
import com.example.model.formatBytes
import com.example.ui.theme.LocalBrowserChrome

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DownloadConfirmDialog(
    request: PendingDownloadRequest,
    onConfirm: (fileName: String, threads: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val chrome = LocalBrowserChrome.current
    var fileName by remember(request) { mutableStateOf(request.fileName) }
    var selectedThreads by remember(request) { mutableIntStateOf(request.defaultThreads.coerceIn(1, 16)) }

    val isBlob = request.blobBytes != null
    val sourceHost = if (isBlob) "File Lokal / Blob" else AdBlockerEngine.extractHost(request.url).ifBlank { request.url }
    val sizeText = when {
        request.blobBytes != null -> formatBytes(request.blobBytes.size.toLong())
        request.sizeBytes > 0L -> formatBytes(request.sizeBytes)
        else -> "Ukuran otomatis"
    }
    val formatLabel = remember(request.fileName, request.mimeType) {
        val ext = request.fileName.substringAfterLast('.', "").uppercase()
        when {
            request.mimeType.contains("mpegurl", ignoreCase = true) -> "HLS"
            request.mimeType.contains("dash+xml", ignoreCase = true) -> "DASH"
            ext.isNotBlank() && ext.length <= 6 -> ext
            else -> "FILE"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(chrome.cornerRadius + 6.dp),
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(chrome.cornerRadius))
                    .background(chrome.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Download,
                    contentDescription = null,
                    tint = chrome.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        title = {
            Text(
                text = "Konfirmasi Unduhan",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Nama File") },
                    leadingIcon = { Icon(Icons.Outlined.InsertDriveFile, null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(chrome.cornerRadius),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("download_confirm_filename_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    InfoPill(Icons.Outlined.Public, sourceHost)
                    InfoPill(Icons.Outlined.Storage, "$sizeText • $formatLabel")
                }

                if (!isBlob) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Speed, null, tint = chrome.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Jumlah Thread",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(1, 4, 8, 12, 16).forEach { t ->
                                FilterChip(
                                    selected = selectedThreads == t,
                                    onClick = { selectedThreads = t },
                                    label = { Text("${t}x") }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = fileName.trim().ifBlank { request.fileName }
                    onConfirm(clean, selectedThreads)
                },
                colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                shape = RoundedCornerShape(chrome.cornerRadius),
                modifier = Modifier.testTag("download_confirm_button")
            ) {
                Icon(Icons.Outlined.Download, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Unduh", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("download_cancel_button")
            ) {
                Text("Batal")
            }
        }
    )
}

@Composable
private fun InfoPill(icon: ImageVector, label: String) {
    val chrome = LocalBrowserChrome.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(chrome.borderWidth, chrome.borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
