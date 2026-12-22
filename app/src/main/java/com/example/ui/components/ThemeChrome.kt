package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalBrowserChrome
import com.example.ui.theme.WindowControlStyle

/**
 * Renders OS-authentic window control buttons according to the selected theme
 * (Ubuntu Yaru dots, Windows 11/7/XP buttons, macOS traffic lights, Klasik 2D flat squares).
 */
@Composable
fun ThemeWindowControls(
    onMinimize: () -> Unit,
    onMaximize: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chrome = LocalBrowserChrome.current
    when (chrome.windowControlStyle) {
        WindowControlStyle.MACOS -> {
            Row(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MacTrafficDot(Color(0xFFFF5F57), "Tutup", onClose)
                MacTrafficDot(Color(0xFFFEBC2E), "Kecilkan", onMinimize)
                MacTrafficDot(Color(0xFF28C840), "Perbesar", onMaximize)
            }
        }

        WindowControlStyle.YARU -> {
            Row(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                YaruWindowButton(Icons.Outlined.Remove, "Kecilkan", Color.White.copy(alpha = 0.14f), Color.White, onMinimize)
                YaruWindowButton(Icons.Outlined.CropSquare, "Perbesar", Color.White.copy(alpha = 0.14f), Color.White, onMaximize)
                YaruWindowButton(Icons.Outlined.Close, "Tutup", chrome.accent, Color.White, onClose)
            }
        }

        WindowControlStyle.WINDOWS_XP -> {
            Row(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                XpWindowButton(Icons.Outlined.Remove, "Kecilkan", false, onMinimize)
                XpWindowButton(Icons.Outlined.CropSquare, "Perbesar", false, onMaximize)
                XpWindowButton(Icons.Outlined.Close, "Tutup", true, onClose)
            }
        }

        WindowControlStyle.WINDOWS_7 -> {
            Row(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AeroWindowButton(Icons.Outlined.Remove, "Kecilkan", false, onMinimize)
                AeroWindowButton(Icons.Outlined.CropSquare, "Perbesar", false, onMaximize)
                AeroWindowButton(Icons.Outlined.Close, "Tutup", true, onClose)
            }
        }

        WindowControlStyle.WINDOWS_11 -> {
            Row(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Win11WindowButton(Icons.Outlined.Remove, "Kecilkan", false, onMinimize)
                Win11WindowButton(Icons.Outlined.CropSquare, "Perbesar", false, onMaximize)
                Win11WindowButton(Icons.Outlined.Close, "Tutup", true, onClose)
            }
        }

        WindowControlStyle.CLASSIC_2D -> {
            Row(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Classic2DWindowButton(Icons.Outlined.Remove, "Kecilkan", false, onMinimize)
                Classic2DWindowButton(Icons.Outlined.CropSquare, "Perbesar", false, onMaximize)
                Classic2DWindowButton(Icons.Outlined.Close, "Tutup", true, onClose)
            }
        }
    }
}

@Composable
private fun MacTrafficDot(color: Color, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(14.dp)
            .clip(CircleShape)
            .background(color)
            .border(0.5.dp, Color.Black.copy(alpha = 0.2f), CircleShape)
            .semantics { contentDescription = label }
            .clickable(onClick = onClick)
    )
}

@Composable
private fun YaruWindowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    bg: Color,
    tint: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(26.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun XpWindowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isClose: Boolean,
    onClick: () -> Unit
) {
    val brush = if (isClose) {
        Brush.verticalGradient(listOf(Color(0xFFEA7A59), Color(0xFFD23E1B)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF4F8FF5), Color(0xFF1F58C9)))
    }
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(24.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(brush)
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)), RoundedCornerShape(3.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun AeroWindowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isClose: Boolean,
    onClick: () -> Unit
) {
    val chrome = LocalBrowserChrome.current
    val bg = if (isClose) Color(0xFFC94435) else Color.White.copy(alpha = 0.35f)
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(width = if (isClose) 34.dp else 28.dp, height = 22.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(bg)
            .border(BorderStroke(1.dp, Color.Black.copy(alpha = 0.25f)), RoundedCornerShape(3.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (isClose) Color.White else chrome.titleBarContent,
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun Win11WindowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isClose: Boolean,
    onClick: () -> Unit
) {
    val chrome = LocalBrowserChrome.current
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(width = 34.dp, height = 28.dp)
            .background(if (isClose) Color(0xFFC42B1C).copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (isClose) Color(0xFFC42B1C) else chrome.titleBarContent,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun Classic2DWindowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isClose: Boolean,
    onClick: () -> Unit
) {
    val chrome = LocalBrowserChrome.current
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(25.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (isClose) chrome.danger else MaterialTheme.colorScheme.surface)
            .border(BorderStroke(1.5.dp, chrome.borderColor), RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (isClose) Color.White else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(13.dp)
        )
    }
}
