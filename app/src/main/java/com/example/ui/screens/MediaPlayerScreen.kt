package com.example.ui.screens

import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.formatDurationSeconds
import com.example.ui.theme.LocalBrowserChrome
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "flac", "wav", "opus", "wma")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaPlayerScreen(
    selectedMedia: Pair<Uri, String>?,
    onSelectMedia: (Uri, String) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val chrome = LocalBrowserChrome.current

    var showUrlDialog by remember { mutableStateOf(false) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    fun seek(ms: Long) {
        val mp = mediaPlayerRef
        // SEEK_CLOSEST: tidak melompat ke keyframe sebelumnya (bisa jadi awal video)
        val done = Build.VERSION.SDK_INT >= 26 && mp != null &&
            runCatching { mp.seekTo(ms, MediaPlayer.SEEK_CLOSEST) }.isSuccess
        if (!done) videoViewRef?.seekTo(ms.toInt())
    }
    var isPlaying by remember { mutableStateOf(false) }
    var isPreparing by remember(selectedMedia) { mutableStateOf(selectedMedia != null) }
    var isMuted by remember { mutableStateOf(false) }
    var isLooping by remember { mutableStateOf(false) }
    var positionMs by remember(selectedMedia) { mutableLongStateOf(0L) }
    var durationMs by remember(selectedMedia) { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var eqTick by remember { mutableIntStateOf(0) }
    var playerError by remember(selectedMedia) { mutableStateOf<String?>(null) }
    var retryToken by remember(selectedMedia) { mutableIntStateOf(0) }

    // Ensure hardware/gesture Back cleanly stops media and returns to previous browser screen
    BackHandler {
        runCatching { videoViewRef?.stopPlayback() }
        mediaPlayerRef = null
        isPlaying = false
        onNavigateBack()
    }

    val openMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var name = "media"
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) name = c.getString(0) ?: "media"
                }
            }
            onSelectMedia(uri, name)
        }
    }

    val extBadge = remember(selectedMedia) {
        val raw = selectedMedia?.second?.substringAfterLast('.', "")?.uppercase(Locale.ROOT) ?: ""
        when {
            raw.length in 2..5 -> raw
            selectedMedia?.first?.toString()?.contains(".m3u8", ignoreCase = true) == true -> "HLS"
            selectedMedia != null -> "MEDIA"
            else -> "PLAY"
        }
    }

    val isAudioOnly = remember(selectedMedia) {
        val ext = selectedMedia?.second?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) ?: ""
        ext in audioExtensions
    }

    val isRemoteStream = remember(selectedMedia) {
        val s = selectedMedia?.first?.scheme?.lowercase(Locale.ROOT) ?: ""
        s == "http" || s == "https"
    }

    // Apply live playback speed without resetting/reloading video
    val applySpeed: (Float) -> Unit = { speed ->
        playbackSpeed = speed
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            mediaPlayerRef?.let { mp ->
                runCatching {
                    val wasPlaying = mp.isPlaying
                    mp.playbackParams = PlaybackParams().setSpeed(speed)
                    if (!wasPlaying) mp.pause()
                }
            }
        }
    }

    val applyMute: (Boolean) -> Unit = { mute ->
        isMuted = mute
        mediaPlayerRef?.let { mp ->
            runCatching {
                val vol = if (mute) 0f else 1f
                mp.setVolume(vol, vol)
            }
        }
    }

    val applyLoop: (Boolean) -> Unit = { loop ->
        isLooping = loop
        mediaPlayerRef?.let { mp -> runCatching { mp.isLooping = loop } }
    }

    LaunchedEffect(isPlaying, videoViewRef) {
        while (isPlaying) {
            val vv = videoViewRef
            if (vv != null) {
                runCatching {
                    positionMs = vv.currentPosition.toLong().coerceAtLeast(0L)
                    durationMs = vv.duration.toLong().coerceAtLeast(0L)
                }
            }
            eqTick++
            delay(180L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            mediaPlayerRef = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Modern Header Bar
        Surface(
            color = chrome.toolbarColor,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = chrome.accentSoft,
                    border = BorderStroke(1.dp, chrome.accent.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = extBadge,
                        color = chrome.accent,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        selectedMedia?.second ?: "Pemutar Media",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        when {
                            selectedMedia == null -> "Video & Audio Multi-Format"
                            isRemoteStream -> "Streaming Langsung • $extBadge"
                            else -> "File Lokal • $extBadge"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = { showUrlDialog = true },
                    shape = RoundedCornerShape(chrome.cornerRadius + 2.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Outlined.Link, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("URL")
                }
                Button(
                    onClick = { openMediaLauncher.launch(arrayOf("video/*", "audio/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                    shape = RoundedCornerShape(chrome.cornerRadius + 2.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("open_media_button")
                ) {
                    Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Buka")
                }
            }
        }
        HorizontalDivider(color = chrome.borderColor, thickness = chrome.borderWidth)

        if (selectedMedia == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                    tonalElevation = 2.dp,
                    modifier = Modifier.widthIn(max = 460.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(chrome.accent, Color(0xFF7C3AED))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.PlayCircle, null, tint = Color.White, modifier = Modifier.size(38.dp))
                        }
                        Text(
                            "Pemutar Media Terintegrasi",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            "Putar video lokal, musik, atau stream HLS langsung dengan kontrol kecepatan halus tanpa pindah aplikasi.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("MP4", "MKV", "WebM", "MOV", "HLS", "MP3", "FLAC", "WAV", "M4A").forEach { fmt ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = chrome.accentSoft
                                ) {
                                    Text(
                                        fmt,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = chrome.accent,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showUrlDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.Link, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stream URL")
                            }
                            Button(
                                onClick = { openMediaLauncher.launch(arrayOf("video/*", "audio/*")) },
                                colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pilih File")
                            }
                        }
                    }
                }
            }
        } else {
            val (uri, title) = selectedMedia
            val mediaKey = "$uri#$retryToken"

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Modern Rounded Theater Stage
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF0C0D12),
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, chrome.borderColor.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 880.dp)
                        .aspectRatio(16f / 9f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(18.dp)),
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    // Prevent native SurfaceView from swallowing hardware Back key events
                                    isFocusable = false
                                    isFocusableInTouchMode = false
                                    videoViewRef = this
                                    tag = mediaKey
                                    setOnPreparedListener { mp ->
                                        mediaPlayerRef = mp
                                        durationMs = mp.duration.toLong().coerceAtLeast(0L)
                                        playerError = null
                                        isPreparing = false
                                        val vol = if (isMuted) 0f else 1f
                                        runCatching { mp.setVolume(vol, vol) }
                                        runCatching { mp.isLooping = isLooping }
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && playbackSpeed != 1.0f) {
                                            runCatching {
                                                mp.playbackParams = PlaybackParams().setSpeed(playbackSpeed)
                                            }
                                        }
                                        start()
                                        isPlaying = true
                                    }
                                    setOnInfoListener { _, what, _ ->
                                        when (what) {
                                            MediaPlayer.MEDIA_INFO_BUFFERING_START -> isPreparing = true
                                            MediaPlayer.MEDIA_INFO_BUFFERING_END -> isPreparing = false
                                        }
                                        false
                                    }
                                    setOnCompletionListener {
                                        if (!isLooping) {
                                            isPlaying = false
                                            positionMs = durationMs
                                        }
                                    }
                                    setOnErrorListener { _, what, extra ->
                                        isPreparing = false
                                        playerError = "Format atau stream tidak didukung (err $what/$extra)"
                                        isPlaying = false
                                        true
                                    }
                                    setVideoURI(uri)
                                }
                            },
                            update = { vv ->
                                if (vv.tag != mediaKey) {
                                    vv.tag = mediaKey
                                    isPreparing = true
                                    playerError = null
                                    vv.setVideoURI(uri)
                                }
                                videoViewRef = vv
                            }
                        )

                        if (isAudioOnly) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.radialGradient(
                                            listOf(
                                                chrome.accent.copy(alpha = 0.28f),
                                                Color(0xFF14111E),
                                                Color(0xFF0A0A10)
                                            )
                                        )
                                    )
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(62.dp)
                                            .clip(CircleShape)
                                            .background(chrome.accent.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Outlined.AudioFile,
                                            contentDescription = null,
                                            tint = chrome.accent,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                    Text(
                                        title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth(0.68f)
                                            .height(42.dp)
                                    ) {
                                        val bars = 20
                                        val barW = size.width / (bars * 1.65f)
                                        val gap = (size.width - barW * bars) / (bars - 1)
                                        for (i in 0 until bars) {
                                            val wave = if (isPlaying) {
                                                0.22f + 0.72f * abs(sin((eqTick * 0.45f) + i * 0.55f))
                                            } else 0.16f
                                            val bh = size.height * wave
                                            drawRoundRect(
                                                color = chrome.accent,
                                                topLeft = Offset(i * (barW + gap), size.height - bh),
                                                size = Size(barW, bh),
                                                cornerRadius = CornerRadius(6f, 6f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (isPreparing && playerError == null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Black.copy(alpha = 0.65f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = chrome.accent,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text("Memuat media...", color = Color.White, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }

                        if (playerError != null) {
                            Surface(
                                color = Color(0xFF1A1014).copy(alpha = 0.94f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, chrome.danger.copy(alpha = 0.5f)),
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        playerError ?: "",
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = { retryToken++ },
                                        colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Coba Lagi")
                                    }
                                }
                            }
                        }
                    }
                }

                // Modern Player Control Deck Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 880.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Title + Source Tag
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                if (isAudioOnly) Icons.Outlined.GraphicEq else Icons.Outlined.PlayCircle,
                                contentDescription = null,
                                tint = chrome.accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Scrub Slider + Time Labels
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Slider(
                                value = if (durationMs > 0L) ((scrubMs ?: positionMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                                onValueChange = { frac -> scrubMs = (frac * durationMs).toLong() },
                                onValueChangeFinished = {
                                    scrubMs?.let { positionMs = it; seek(it) }
                                    scrubMs = null
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = chrome.accent,
                                    activeTrackColor = chrome.accent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    formatDurationSeconds((scrubMs ?: positionMs) / 1000L),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = chrome.accent,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    formatDurationSeconds(durationMs / 1000L),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Transport Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            IconButton(onClick = { applyMute(!isMuted) }) {
                                Icon(
                                    if (isMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                                    contentDescription = if (isMuted) "Aktifkan suara" else "Bisukan",
                                    tint = if (isMuted) chrome.danger else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                val target = (positionMs - 10_000L).coerceAtLeast(0L)
                                positionMs = target
                                seek(target)
                            }) {
                                Icon(Icons.Outlined.Replay10, "Mundur 10 detik", modifier = Modifier.size(30.dp))
                            }
                            Surface(
                                shape = CircleShape,
                                color = chrome.accent,
                                shadowElevation = 6.dp,
                                modifier = Modifier.size(62.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        val vv = videoViewRef ?: return@IconButton
                                        if (vv.isPlaying) {
                                            vv.pause()
                                            isPlaying = false
                                        } else {
                                            vv.start()
                                            isPlaying = true
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Icon(
                                        if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                        contentDescription = if (isPlaying) "Jeda" else "Putar",
                                        tint = Color.White,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            IconButton(onClick = {
                                val target = (positionMs + 10_000L).coerceAtMost(durationMs.coerceAtLeast(10_000L))
                                positionMs = target
                                seek(target)
                            }) {
                                Icon(Icons.Outlined.Forward10, "Maju 10 detik", modifier = Modifier.size(30.dp))
                            }
                            IconButton(onClick = { applyLoop(!isLooping) }) {
                                Icon(
                                    Icons.Outlined.Repeat,
                                    contentDescription = if (isLooping) "Matikan ulangi" else "Ulangi otomatis",
                                    tint = if (isLooping) chrome.accent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        HorizontalDivider(color = chrome.borderColor.copy(alpha = 0.7f))

                        // Live Playback Speed Pills (FlowRow avoids overflow on narrow phones)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Kecepatan Putar (${playbackSpeed}x)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                    FilterChip(
                                        selected = playbackSpeed == speed,
                                        onClick = { applySpeed(speed) },
                                        label = { Text("${speed}x") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = chrome.accentSoft,
                                            selectedLabelColor = chrome.accent
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        var streamUrl by remember { mutableStateOf("https://") }
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Putar Stream URL") },
            text = {
                OutlinedTextField(
                    value = streamUrl,
                    onValueChange = { streamUrl = it },
                    label = { Text("URL Video / Audio (MP4, M3U8, MP3)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (streamUrl.startsWith("http://") || streamUrl.startsWith("https://")) {
                            val title = streamUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Stream Media" }
                            onSelectMedia(Uri.parse(streamUrl.trim()), title)
                            showUrlDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = chrome.accent)
                ) { Text("Putar") }
            },
            dismissButton = { TextButton(onClick = { showUrlDialog = false }) { Text("Batal") } }
        )
    }
}
