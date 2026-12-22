package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.SearchSuggestion
import com.example.model.SearchEngine
import com.example.ui.theme.LocalBrowserChrome

/**
 * Crisp 2D vector-style search engine badge button placed on the left of URL/search bars.
 * Tapping lets the user switch between Google, DuckDuckGo, Bing, and Brave instantly.
 */
@Composable
fun SearchEngineSwitcherButton(
    currentEngine: SearchEngine,
    onSelectEngine: (SearchEngine) -> Unit,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val chrome = LocalBrowserChrome.current

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .clickable { expanded = true }
                .testTag("search_engine_switcher"),
            contentAlignment = Alignment.Center
        ) {
            SearchEngineBadge(engine = currentEngine, size = size - 2.dp)
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            SearchEngine.entries.forEach { engine ->
                val selected = engine == currentEngine
                DropdownMenuItem(
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SearchEngineBadge(engine = engine, size = 24.dp)
                            Text(
                                text = engine.label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) chrome.accent else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    trailingIcon = {
                        if (selected) {
                            Icon(Icons.Outlined.Check, contentDescription = null, tint = chrome.accent, modifier = Modifier.size(16.dp))
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectEngine(engine)
                    }
                )
            }
        }
    }
}

@Composable
fun SearchEngineBadge(
    engine: SearchEngine,
    size: Dp = 24.dp
) {
    val (brush, letter) = when (engine) {
        SearchEngine.GOOGLE -> Brush.sweepGradient(
            listOf(Color(0xFF4285F4), Color(0xFFEA4335), Color(0xFFFBBC05), Color(0xFF34A853), Color(0xFF4285F4))
        ) to "G"
        SearchEngine.DUCKDUCKGO -> Brush.linearGradient(
            listOf(Color(0xFFDE5833), Color(0xFFF57C00))
        ) to "D"
        SearchEngine.BING -> Brush.linearGradient(
            listOf(Color(0xFF00809D), Color(0xFF00A4EF))
        ) to "B"
        SearchEngine.BRAVE -> Brush.linearGradient(
            listOf(Color(0xFFFB542B), Color(0xFFFF2000))
        ) to "Br"
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(brush),
        contentAlignment = Alignment.Center
    ) {
        if (engine == SearchEngine.GOOGLE) {
            Box(
                modifier = Modifier
                    .size(size * 0.80f)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = letter,
                    color = Color(0xFF4285F4),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (size.value * 0.50f).sp,
                    lineHeight = (size.value * 0.52f).sp
                )
            }
        } else {
            Text(
                text = letter,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * (if (letter.length > 1) 0.36f else 0.48f)).sp,
                lineHeight = (size.value * 0.50f).sp
            )
        }
    }
}

@Composable
fun SuggestionsDropdownCard(
    suggestions: List<SearchSuggestion>,
    onPick: (SearchSuggestion) -> Unit,
    modifier: Modifier = Modifier
) {
    if (suggestions.isEmpty()) return
    val chrome = LocalBrowserChrome.current

    Surface(
        shape = RoundedCornerShape(chrome.cornerRadius + 2.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(chrome.borderWidth, chrome.borderColor),
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            suggestions.forEachIndexed { idx, item ->
                val icon = when (item.type) {
                    SearchSuggestion.Type.BOOKMARK -> Icons.Outlined.Bookmark
                    SearchSuggestion.Type.HISTORY -> Icons.Outlined.History
                    SearchSuggestion.Type.URL -> Icons.Outlined.Language
                    SearchSuggestion.Type.SEARCH -> Icons.Outlined.Search
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(item) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (item.type == SearchSuggestion.Type.BOOKMARK || item.type == SearchSuggestion.Type.URL) {
                            chrome.accent
                        } else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (item.subtitle.isNotBlank()) {
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (idx < suggestions.lastIndex) {
                    HorizontalDivider(color = chrome.borderColor.copy(alpha = 0.4f))
                }
            }
        }
    }
}
