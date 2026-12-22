package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.InfoBarKind
import com.example.model.InfoBarMessage
import com.example.ui.theme.LocalBrowserChrome
import kotlinx.coroutines.delay

/**
 * Formats a blocked/actionable URL into a short human-scannable preview
 * (e.g. "https://sub.example.com/landing/promo?a=1" -> "sub.example.com/landing/promo").
 */
private fun formatUrlPreview(rawUrl: String): Pair<Boolean, String> {
    val trimmed = rawUrl.trim()
    val isHttps = trimmed.startsWith("https://", ignoreCase = true)
    val withoutScheme = trimmed.substringAfter("://", trimmed)
    val hostAndPath = withoutScheme.substringBefore('#')
    val clean = if (hostAndPath.length > 52) {
        hostAndPath.take(49) + "…"
    } else {
        hostAndPath
    }
    return isHttps to clean
}

/**
 * Modern floating infobar / snackbar with semantic icon badge,
 * optional URL preview pill for blocked pop-ups, and an "Open" button.
 */
@Composable
fun BrowserInfoBarHost(
    message: InfoBarMessage?,
    showAtTop: Boolean,
    onActionClick: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(message?.id) {
        val current = message ?: return@LaunchedEffect
        delay(current.durationMs)
        onDismiss()
    }

    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { height ->
            if (showAtTop) -height / 2 else height / 2
        },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(170)) { height ->
            if (showAtTop) -height / 2 else height / 2
        },
        modifier = modifier
    ) {
        val current = message ?: return@AnimatedVisibility
        val chrome = LocalBrowserChrome.current
        val isDark = chrome.isDark

        val accentColor = when (current.kind) {
            InfoBarKind.POPUP_BLOCKED -> Color(0xFFF59E0B)
            InfoBarKind.SUCCESS -> chrome.success
            InfoBarKind.WARNING -> Color(0xFFF97316)
            InfoBarKind.INFO -> chrome.accent
        }
        val iconVector = when (current.kind) {
            InfoBarKind.POPUP_BLOCKED -> Icons.Outlined.Block
            InfoBarKind.SUCCESS -> Icons.Outlined.CheckCircle
            InfoBarKind.WARNING -> Icons.Outlined.WarningAmber
            InfoBarKind.INFO -> Icons.Outlined.Info
        }
        val surfaceColor = if (isDark) Color(0xFF1F242D) else Color(0xFF1C2128)
        val contentColor = Color(0xFFF3F4F6)
        val mutedColor = Color(0xFF9CA3AF)
        val borderColor = when (current.kind) {
            InfoBarKind.POPUP_BLOCKED -> accentColor.copy(alpha = 0.50f)
            else -> Color.White.copy(alpha = 0.14f)
        }

        val urlPreview = remember(current.previewUrl) {
            current.previewUrl?.takeIf { it.isNotBlank() }?.let(::formatUrlPreview)
        }
        val hasAction = !current.actionLabel.isNullOrBlank() && !current.actionUrl.isNullOrBlank()

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = surfaceColor,
            contentColor = contentColor,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .testTag(if (current.kind == InfoBarKind.POPUP_BLOCKED) "popup_infobar" else "browser_infobar")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = current.text,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.5.sp
                        ),
                        color = contentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (urlPreview != null) {
                        val (isHttps, displayHostPath) = urlPreview
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = if (isHttps) Icons.Outlined.Lock else Icons.Outlined.WarningAmber,
                                contentDescription = if (isHttps) "HTTPS" else "HTTP / Tidak terenkripsi",
                                tint = if (isHttps) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = displayHostPath,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = if (isHttps) mutedColor else Color(0xFFFDE68A),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (hasAction) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentColor,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val target = current.actionUrl!!
                                onDismiss()
                                onActionClick(target)
                            }
                            .testTag("infobar_open_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = null,
                                tint = Color(0xFF111827),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = current.actionLabel!!,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color(0xFF111827),
                                maxLines = 1
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("infobar_dismiss_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Tutup info",
                            tint = mutedColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
