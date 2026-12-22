package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.GrabbedMedia
import com.example.model.formatBytes
import com.example.ui.theme.LocalBrowserChrome

@Composable
fun VideoGrabberScreen(
    detectedMedia: List<GrabbedMedia>,
    activePageUrl: String,
    defaultThreads: Int,
    onRescanPage: () -> Unit,
    onClearList: () -> Unit,
    onDownloadMedia: (url: String, fileName: String, mimeType: String, threads: Int, referer: String?) -> Unit,
    onPlayMedia: (Uri, String) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val chrome = LocalBrowserChrome.current
    var manualUrl by remember { mutableStateOf("") }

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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Action header bar
            Surface(
                shape = RoundedCornerShape(chrome.cornerRadius),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Video Utuh Terdeteksi (${detectedMedia.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (activePageUrl.startsWith("http")) {
                                    "Video utuh & terpecah (HLS/DASH) • $activePageUrl"
                                } else {
                                    "Buka situs video untuk menangkap HLS, DASH, atau MP4 otomatis"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onRescanPage,
                            colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                            shape = RoundedCornerShape(chrome.cornerRadius),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("grabber_scan_button")
                        ) {
                            Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Pindai Halaman")
                        }
                        OutlinedButton(
                            onClick = {
                                onClearList()
                                onNotify("Daftar Video Grabber direset")
                            },
                            enabled = detectedMedia.isNotEmpty(),
                            shape = RoundedCornerShape(chrome.cornerRadius),
                            modifier = Modifier.testTag("grabber_reset_button")
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Reset List")
                        }
                    }

                    // Manual URL grab input
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = manualUrl,
                            onValueChange = { manualUrl = it },
                            singleLine = true,
                            placeholder = { Text("Tempel URL video / .m3u8 / .mpd langsung...") },
                            shape = RoundedCornerShape(chrome.cornerRadius),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("grabber_manual_url_input")
                        )
                        Button(
                            onClick = {
                                val trimmed = manualUrl.trim()
                                if (trimmed.isNotEmpty()) {
                                    val fixed = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
                                        trimmed
                                    } else "https://$trimmed"
                                    val isHls = fixed.contains(".m3u8", ignoreCase = true)
                                    val isDash = fixed.contains(".mpd", ignoreCase = true)
                                    val rawName = fixed.substringAfterLast('/').substringBefore('?').substringBefore('#')
                                        .ifBlank { "video_${System.currentTimeMillis()}.mp4" }
                                    val safeName = if (isHls || isDash) rawName.substringBeforeLast('.') + ".mp4" else rawName
                                    val mime = when {
                                        isHls -> "application/vnd.apple.mpegurl"
                                        isDash -> "application/dash+xml"
                                        else -> "video/*"
                                    }
                                    val ref = activePageUrl.takeIf { it.startsWith("http", true) }
                                    onDownloadMedia(fixed, safeName, mime, defaultThreads, ref)
                                    manualUrl = ""
                                } else {
                                    onNotify("Masukkan URL video terlebih dahulu.")
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                            shape = RoundedCornerShape(chrome.cornerRadius),
                            modifier = Modifier.testTag("grabber_manual_download_button")
                        ) {
                            Icon(Icons.Outlined.Download, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ambil")
                        }
                    }
                }
            }

            if (detectedMedia.isEmpty()) {
                EmptyStateBox(
                    icon = Icons.Outlined.VideoLibrary,
                    title = "Belum ada video tertangkap",
                    subtitle = "Mendukung video utuh (MP4/WebM) dan stream terpecah (HLS .m3u8 / DASH .mpd) yang otomatis digabung jadi MP4 siap putar."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(detectedMedia, key = { it.url }) { item ->
                        val resLabel = item.resolution.ifBlank {
                            if (item.isAudioOnly) "AUDIO" else item.format
                        }
                        Surface(
                            shape = RoundedCornerShape(chrome.cornerRadius),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(chrome.cornerRadius))
                                            .background(chrome.accentSoft),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (item.isAudioOnly) Icons.Outlined.AudioFile else Icons.Outlined.VideoLibrary,
                                            contentDescription = null,
                                            tint = chrome.accent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            item.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sizeText = if (item.sizeBytes > 0L) " • ${formatBytes(item.sizeBytes)}" else ""
                                        Text(
                                            "${item.format}$sizeText • ${item.url}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    // Resolution badge on the RIGHT side of each video card
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (resLabel in setOf("4K", "1440p", "1080p", "720p")) chrome.accent else chrome.accentSoft
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            if (!item.isAudioOnly) {
                                                Icon(
                                                    Icons.Outlined.HighQuality,
                                                    contentDescription = null,
                                                    tint = if (resLabel in setOf("4K", "1440p", "1080p", "720p")) {
                                                        androidx.compose.ui.graphics.Color.White
                                                    } else chrome.accent,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                            Text(
                                                resLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (resLabel in setOf("4K", "1440p", "1080p", "720p")) {
                                                    androidx.compose.ui.graphics.Color.White
                                                } else chrome.accent,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = {
                                            val exactReferer = item.sourcePageUrl.takeIf { it.startsWith("http", true) }
                                                ?: activePageUrl.takeIf { it.startsWith("http", true) }
                                            onDownloadMedia(item.url, item.title, item.mimeType, defaultThreads, exactReferer)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                                        shape = RoundedCornerShape(chrome.cornerRadius),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.Download, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Unduh")
                                    }
                                    OutlinedButton(
                                        onClick = { onPlayMedia(Uri.parse(item.url), item.title) },
                                        shape = RoundedCornerShape(chrome.cornerRadius),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Putar")
                                    }
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("Video URL", item.url))
                                            onNotify("URL video disalin ke clipboard")
                                        }
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, "Salin URL")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
