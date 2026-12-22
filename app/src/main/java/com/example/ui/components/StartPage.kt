package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BookmarkEntity
import com.example.data.HistoryEntity
import com.example.engine.SearchSuggestion
import com.example.engine.SearchSuggestionEngine
import com.example.model.BrowserSettings
import com.example.model.QuickAccessGridSize
import com.example.model.SearchEngine
import com.example.ui.theme.LocalBrowserChrome
import com.example.ui.theme.PacificoFontFamily
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StartPage(
    settings: BrowserSettings,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    totalBlockedAds: Int,
    onNavigateUrl: (String) -> Unit,
    onSelectSearchEngine: (SearchEngine) -> Unit,
    onReorderQuickAccess: (List<Long>) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onChangeGridSize: (QuickAccessGridSize) -> Unit,
    modifier: Modifier = Modifier
) {
    val chrome = LocalBrowserChrome.current
    val haptic = LocalHapticFeedback.current

    var editingBookmarkId by remember { mutableStateOf<Long?>(null) }

    // Display ALL bookmarked sites sorted according to custom quickAccessOrder
    val orderedBookmarks = remember(bookmarks, settings.quickAccessOrder) {
        val orderMap = settings.quickAccessOrder.withIndex().associate { it.value to it.index }
        bookmarks.sortedWith(
            compareBy<BookmarkEntity> { orderMap[it.id] ?: Int.MAX_VALUE }
                .thenByDescending { it.isPinned }
                .thenByDescending { it.createdAt }
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWide = maxWidth >= 600.dp
        val columns = remember(settings.quickAccessGridSize, maxWidth) {
            val base = settings.quickAccessGridSize.columnsBase
            when {
                maxWidth >= 840.dp -> base + 3
                maxWidth >= 600.dp -> base + 2
                else -> base
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isWide) 24.dp else 16.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Hero Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isWide) 172.dp else 160.dp)
                        .clip(RoundedCornerShape(chrome.cornerRadius + 4.dp))
                        .background(Color(0xFF0F172A))
                ) {
                Image(
                    painter = painterResource(id = R.drawable.img_start_banner),
                    contentDescription = "Banner Bali Browser",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xDD1A0B18), Color(0x881A0B18), Color(0x441A0B18))
                            )
                        )
                )
                // Signature "Made with Love, Virgabali" moved cleanly to top-right header area
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.42f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Favorite,
                            contentDescription = null,
                            tint = Color(0xFFFF6B9D),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Made with Love, Virgabali",
                            fontFamily = PacificoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 20.dp, end = 20.dp, top = 46.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Bali Browser",
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Cepat • Ad Blocker • Tema ${settings.themeId.displayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroBadge(Icons.Outlined.Shield, "$totalBlockedAds iklan diblokir")
                        HeroBadge(Icons.Outlined.Speed, "${settings.defaultDownloadThreads} thread")
                    }
                }
            }

            // Quick Access header showing ALL bookmarked sites with long-press reorder & delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Akses Cepat (${orderedBookmarks.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (editingBookmarkId != null) {
                            "Gunakan panah untuk geser posisi atau Hapus"
                        } else {
                            "Tahan situs untuk ubah posisi atau hapus"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (editingBookmarkId != null) {
                        TextButton(onClick = { editingBookmarkId = null }) {
                            Icon(Icons.Outlined.Check, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Selesai")
                        }
                    }
                    Surface(
                        onClick = { onChangeGridSize(settings.quickAccessGridSize.next()) },
                        shape = RoundedCornerShape(chrome.cornerRadius),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                        modifier = Modifier.testTag("quick_access_grid_size_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Outlined.GridView,
                                contentDescription = "Ubah ukuran grid",
                                tint = chrome.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = settings.quickAccessGridSize.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Inline reorder / delete control bar when user long-presses a site
            val activeEditItem = orderedBookmarks.firstOrNull { it.id == editingBookmarkId }
            if (activeEditItem != null) {
                val curIdx = orderedBookmarks.indexOfFirst { it.id == activeEditItem.id }
                Surface(
                    shape = RoundedCornerShape(chrome.cornerRadius),
                    color = chrome.accentSoft,
                    border = BorderStroke(1.dp, chrome.accent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = activeEditItem.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = chrome.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            enabled = curIdx > 0,
                            onClick = {
                                val list = orderedBookmarks.map { it.id }.toMutableList()
                                val item = list.removeAt(curIdx)
                                list.add(curIdx - 1, item)
                                onReorderQuickAccess(list)
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Geser ke kiri")
                        }
                        IconButton(
                            enabled = curIdx in 0 until orderedBookmarks.lastIndex,
                            onClick = {
                                val list = orderedBookmarks.map { it.id }.toMutableList()
                                val item = list.removeAt(curIdx)
                                list.add(curIdx + 1, item)
                                onReorderQuickAccess(list)
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Geser ke kanan")
                        }
                        OutlinedButton(
                            onClick = {
                                onDeleteBookmark(activeEditItem.id)
                                editingBookmarkId = null
                            },
                            shape = RoundedCornerShape(chrome.cornerRadius)
                        ) {
                            Icon(Icons.Outlined.Delete, null, tint = chrome.danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Hapus", color = chrome.danger)
                        }
                    }
                }
            }

            if (orderedBookmarks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(chrome.cornerRadius),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Belum ada bookmark. Ketuk ikon bintang saat membuka situs agar muncul di Akses Cepat.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                val gridSize = settings.quickAccessGridSize
                val cardPadding = when (gridSize) {
                    QuickAccessGridSize.SMALL -> 8.dp
                    QuickAccessGridSize.MEDIUM -> 11.dp
                    QuickAccessGridSize.LARGE -> 14.dp
                }
                val iconSize = gridSize.iconSizeDp.dp
                val rows = remember(orderedBookmarks, columns) { orderedBookmarks.chunked(columns) }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { bm ->
                                val isEditing = bm.id == editingBookmarkId
                                Surface(
                                    shape = RoundedCornerShape(chrome.cornerRadius),
                                    color = if (isEditing) chrome.accentSoft else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (isEditing) 2.dp else chrome.borderWidth,
                                        color = if (isEditing) chrome.accent else chrome.borderColor
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .combinedClickable(
                                            onClick = {
                                                if (editingBookmarkId != null) {
                                                    editingBookmarkId = if (isEditing) null else bm.id
                                                } else {
                                                    onNavigateUrl(bm.url)
                                                }
                                            },
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                editingBookmarkId = bm.id
                                            }
                                        )
                                ) {
                                    Box {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(cardPadding),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(if (gridSize == QuickAccessGridSize.SMALL) 5.dp else 8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(iconSize)
                                                    .clip(RoundedCornerShape(chrome.cornerRadius))
                                                    .background(Color(bm.accentColorHex)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = bm.title.take(1).uppercase(),
                                                    color = Color.White,
                                                    style = when (gridSize) {
                                                        QuickAccessGridSize.SMALL -> MaterialTheme.typography.titleSmall
                                                        QuickAccessGridSize.MEDIUM -> MaterialTheme.typography.titleMedium
                                                        QuickAccessGridSize.LARGE -> MaterialTheme.typography.titleLarge
                                                    },
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Text(
                                                text = bm.title,
                                                style = if (gridSize == QuickAccessGridSize.SMALL) {
                                                    MaterialTheme.typography.labelSmall
                                                } else MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isEditing) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(chrome.accent),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(11.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun HeroBadge(icon: ImageVector, label: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color.White.copy(alpha = 0.16f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
        }
    }
}
