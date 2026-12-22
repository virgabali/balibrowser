package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BrowserSettings
import com.example.model.ReaderArticle
import com.example.ui.theme.InterFontFamily

@Composable
fun ReaderModeOverlay(
    article: ReaderArticle,
    settings: BrowserSettings,
    isSystemDark: Boolean,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg: Color
    val fg: Color
    val secondary: Color
    when (settings.readerPaperTheme) {
        "SEPIA" -> {
            bg = Color(0xFFF6EFE0)
            fg = Color(0xFF3E3222)
            secondary = Color(0xFF6E5C46)
        }
        "DARK" -> {
            bg = Color(0xFF141414)
            fg = Color(0xFFEAEAEA)
            secondary = Color(0xFF9E9E9E)
        }
        "LIGHT" -> {
            bg = Color(0xFFFFFFFF)
            fg = Color(0xFF1A1A1A)
            secondary = Color(0xFF5E5E5E)
        }
        else -> {
            bg = if (isSystemDark) Color(0xFF141414) else Color(0xFFFAF9F6)
            fg = if (isSystemDark) Color(0xFFEAEAEA) else Color(0xFF1C1C1C)
            secondary = if (isSystemDark) Color(0xFFA0A0A0) else Color(0xFF5E5E5E)
        }
    }

    val bodyFont = if (settings.readerSerif) FontFamily.Serif else InterFontFamily

    Surface(modifier = modifier.fillMaxSize(), color = bg, contentColor = fg) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Controls header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bg)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Mode Baca", style = MaterialTheme.typography.titleMedium, color = fg)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = {
                        onUpdateSettings { it.copy(readerFontSizeSp = (it.readerFontSizeSp - 2).coerceAtLeast(13)) }
                    }) {
                        Icon(Icons.Outlined.TextDecrease, "Perkecil huruf", tint = fg)
                    }
                    IconButton(onClick = {
                        onUpdateSettings { it.copy(readerFontSizeSp = (it.readerFontSizeSp + 2).coerceAtMost(28)) }
                    }) {
                        Icon(Icons.Outlined.TextIncrease, "Perbesar huruf", tint = fg)
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Outlined.Close, "Tutup mode baca", tint = fg)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !settings.readerSerif,
                    onClick = { onUpdateSettings { it.copy(readerSerif = false) } },
                    label = { Text("Sans") }
                )
                FilterChip(
                    selected = settings.readerSerif,
                    onClick = { onUpdateSettings { it.copy(readerSerif = true) } },
                    label = { Text("Serif") }
                )
                listOf("LIGHT" to "Terang", "SEPIA" to "Sepia", "DARK" to "Gelap").forEach { (key, label) ->
                    FilterChip(
                        selected = settings.readerPaperTheme == key,
                        onClick = { onUpdateSettings { it.copy(readerPaperTheme = key) } },
                        label = { Text(label) }
                    )
                }
            }

            HorizontalDivider(color = fg.copy(alpha = 0.14f))

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(modifier = Modifier.widthIn(max = 720.dp)) {
                    Text(
                        text = article.title,
                        fontFamily = bodyFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = (settings.readerFontSizeSp + 8).sp,
                        lineHeight = (settings.readerFontSizeSp + 14).sp,
                        color = fg
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = article.byline,
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary
                    )
                    Spacer(Modifier.height(18.dp))
                    article.paragraphs.forEach { para ->
                        Text(
                            text = para,
                            fontFamily = bodyFont,
                            fontSize = settings.readerFontSizeSp.sp,
                            lineHeight = (settings.readerFontSizeSp * 1.55f).sp,
                            color = fg,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}
