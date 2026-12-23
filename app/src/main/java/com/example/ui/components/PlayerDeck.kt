package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun PlayerDeck(
    title: String, positionMs: Long, durationMs: Long,
    isPlaying: Boolean, isMuted: Boolean, isLooping: Boolean, speed: Float, accent: Color,
    onSeek: (Long) -> Unit, onToggle: () -> Unit, onMute: () -> Unit, onLoop: () -> Unit, onSpeed: (Float) -> Unit
) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val total = durationMs.coerceAtLeast(1L)
    val shown = scrub?.let { (it * total).toLong() } ?: positionMs
    Column(Modifier.fillMaxWidth().widthIn(max = 880.dp).padding(horizontal = 8.dp)) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Slider(
            value = (shown.toFloat() / total).coerceIn(0f, 1f),
            onValueChange = { scrub = it },
            onValueChangeFinished = { scrub?.let { onSeek((it * total).toLong()) }; scrub = null },
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock(shown), style = MaterialTheme.typography.labelSmall)
            Text(clock(durationMs), style = MaterialTheme.typography.labelSmall)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            TextButton(onClick = {
                val rates = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)
                onSpeed(rates[(rates.indexOf(speed) + 1) % rates.size])
            }) { Text("${speed}x", color = accent) }
            IconButton(onClick = { onSeek((positionMs - 10_000).coerceAtLeast(0)) }) {
                Icon(Icons.Outlined.Replay10, "Mundur 10 detik")
            }
            FilledIconButton(
                onClick = onToggle, modifier = Modifier.size(60.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent)
            ) {
                Icon(if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Putar/Jeda", Modifier.size(32.dp))
            }
            IconButton(onClick = { onSeek((positionMs + 10_000).coerceAtMost(total)) }) {
                Icon(Icons.Outlined.Forward10, "Maju 10 detik")
            }
            IconButton(onClick = onMute) {
                Icon(if (isMuted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp, "Suara")
            }
            IconButton(onClick = onLoop) {
                Icon(Icons.Outlined.Repeat, "Ulangi", tint = if (isLooping) accent else LocalContentColor.current)
            }
        }
    }
}
