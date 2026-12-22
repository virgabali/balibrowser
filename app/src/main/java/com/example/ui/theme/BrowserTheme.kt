package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.BrowserThemeId

val UbuntuFontFamily = FontFamily(
    Font(R.font.ubuntu, FontWeight.Normal),
    Font(R.font.ubuntu, FontWeight.Medium),
    Font(R.font.ubuntu, FontWeight.Bold)
)

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium)
)

val PacificoFontFamily = FontFamily(
    Font(R.font.pacifico, FontWeight.Normal)
)

enum class WindowControlStyle {
    YARU,       // Circular flat ubuntu dots on right
    WINDOWS_11, // Clean thin glyphs on right
    WINDOWS_XP, // Bold glossy square Luna buttons on right
    WINDOWS_7,  // Aero rounded glass rectangles on right
    MACOS,      // Traffic light circles on left
    CLASSIC_2D  // Crisp bordered monochrome flat squares on right
}

@Immutable
data class BrowserChromeStyle(
    val themeId: BrowserThemeId,
    val isDark: Boolean,
    val titleBarBrush: Brush,
    val titleBarContent: Color,
    val toolbarColor: Color,
    val railColor: Color,
    val borderColor: Color,
    val activeTabColor: Color,
    val inactiveTabColor: Color,
    val omniboxColor: Color,
    val omniboxBorder: Color,
    val accent: Color,
    val accentSoft: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
    val cornerRadius: Dp,
    val tabRadius: Dp,
    val borderWidth: Dp,
    val windowControlStyle: WindowControlStyle
)

val LocalBrowserChrome = staticCompositionLocalOf {
    buildChromeStyle(BrowserThemeId.YARU, isDark = false)
}

fun buildChromeStyle(themeId: BrowserThemeId, isDark: Boolean): BrowserChromeStyle {
    return when (themeId) {
        BrowserThemeId.YARU -> if (isDark) {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = true,
                titleBarBrush = Brush.horizontalGradient(listOf(Color(0xFF2C001E), Color(0xFF3A112D))),
                titleBarContent = Color(0xFFF7F7F7),
                toolbarColor = Color(0xFF2B2B2B),
                railColor = Color(0xFF1F1F1F),
                borderColor = Color(0xFF424242),
                activeTabColor = Color(0xFF363636),
                inactiveTabColor = Color(0xFF24101E),
                omniboxColor = Color(0xFF1E1E1E),
                omniboxBorder = Color(0xFF4D4D4D),
                accent = Color(0xFFE95420),
                accentSoft = Color(0xFF4A2518),
                danger = Color(0xFFC7162B),
                success = Color(0xFF0E8420),
                warning = Color(0xFFF99B11),
                cornerRadius = 8.dp,
                tabRadius = 8.dp,
                borderWidth = 1.dp,
                windowControlStyle = WindowControlStyle.YARU
            )
        } else {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = false,
                titleBarBrush = Brush.horizontalGradient(listOf(Color(0xFF2C001E), Color(0xFF4C1C3D))),
                titleBarContent = Color(0xFFFFFFFF),
                toolbarColor = Color(0xFFF7F7F7),
                railColor = Color(0xFF2C2C2C),
                borderColor = Color(0xFFDCDCDC),
                activeTabColor = Color(0xFFF7F7F7),
                inactiveTabColor = Color(0xFF3D1A32),
                omniboxColor = Color(0xFFFFFFFF),
                omniboxBorder = Color(0xFFCFCFCF),
                accent = Color(0xFFE95420),
                accentSoft = Color(0xFFFDECE6),
                danger = Color(0xFFC7162B),
                success = Color(0xFF0E8420),
                warning = Color(0xFFE98A00),
                cornerRadius = 8.dp,
                tabRadius = 8.dp,
                borderWidth = 1.dp,
                windowControlStyle = WindowControlStyle.YARU
            )
        }

        BrowserThemeId.WINDOWS_11 -> if (isDark) {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = true,
                titleBarBrush = Brush.horizontalGradient(listOf(Color(0xFF202020), Color(0xFF24292E))),
                titleBarContent = Color(0xFFF3F3F3),
                toolbarColor = Color(0xFF2B2B2B),
                railColor = Color(0xFF1C1C1C),
                borderColor = Color(0xFF3D3D3D),
                activeTabColor = Color(0xFF333333),
                inactiveTabColor = Color(0xFF202020),
                omniboxColor = Color(0xFF1F1F1F),
                omniboxBorder = Color(0xFF454545),
                accent = Color(0xFF60CDFF),
                accentSoft = Color(0xFF1C3A49),
                danger = Color(0xFFFF6B6B),
                success = Color(0xFF6CCB5F),
                warning = Color(0xFFFCE100),
                cornerRadius = 8.dp,
                tabRadius = 8.dp,
                borderWidth = 1.dp,
                windowControlStyle = WindowControlStyle.WINDOWS_11
            )
        } else {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = false,
                titleBarBrush = Brush.horizontalGradient(listOf(Color(0xFFE5EDF5), Color(0xFFF0F4F8))),
                titleBarContent = Color(0xFF1A1A1A),
                toolbarColor = Color(0xFFF9F9F9),
                railColor = Color(0xFFEDF2F7),
                borderColor = Color(0xFFD9DFE6),
                activeTabColor = Color(0xFFFFFFFF),
                inactiveTabColor = Color(0xFFE2E8F0),
                omniboxColor = Color(0xFFFFFFFF),
                omniboxBorder = Color(0xFFD0D7DE),
                accent = Color(0xFF0067C0),
                accentSoft = Color(0xFFE0F0FF),
                danger = Color(0xFFC42B1C),
                success = Color(0xFF0F7B0F),
                warning = Color(0xFF9D5D00),
                cornerRadius = 8.dp,
                tabRadius = 8.dp,
                borderWidth = 1.dp,
                windowControlStyle = WindowControlStyle.WINDOWS_11
            )
        }

        BrowserThemeId.WINDOWS_XP -> if (isDark) {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = true,
                titleBarBrush = Brush.verticalGradient(listOf(Color(0xFF0D44B8), Color(0xFF002D8A), Color(0xFF0A3999))),
                titleBarContent = Color(0xFFFFFFFF),
                toolbarColor = Color(0xFF2D2B24),
                railColor = Color(0xFF22211C),
                borderColor = Color(0xFF4F4C40),
                activeTabColor = Color(0xFF3E3B32),
                inactiveTabColor = Color(0xFF193C8C),
                omniboxColor = Color(0xFF1E1D18),
                omniboxBorder = Color(0xFF5D76A8),
                accent = Color(0xFF4EB840),
                accentSoft = Color(0xFF1E3E19),
                danger = Color(0xFFE0483E),
                success = Color(0xFF4EB840),
                warning = Color(0xFFE5B43B),
                cornerRadius = 3.dp,
                tabRadius = 4.dp,
                borderWidth = 1.dp,
                windowControlStyle = WindowControlStyle.WINDOWS_XP
            )
        } else {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = false,
                titleBarBrush = Brush.verticalGradient(listOf(Color(0xFF3D95FF), Color(0xFF0054E3), Color(0xFF0041B3))),
                titleBarContent = Color(0xFFFFFFFF),
                toolbarColor = Color(0xFFECE9D8),
                railColor = Color(0xFFD6DFF7),
                borderColor = Color(0xFFABA798),
                activeTabColor = Color(0xFFECE9D8),
                inactiveTabColor = Color(0xFF245EDC),
                omniboxColor = Color(0xFFFFFFFF),
                omniboxBorder = Color(0xFF7F9DB9),
                accent = Color(0xFF3A9F2A),
                accentSoft = Color(0xFFDFF4D9),
                danger = Color(0xFFD83B01),
                success = Color(0xFF2C8A1F),
                warning = Color(0xFFD98200),
                cornerRadius = 3.dp,
                tabRadius = 4.dp,
                borderWidth = 1.dp,
                windowControlStyle = WindowControlStyle.WINDOWS_XP
            )
        }

        BrowserThemeId.WINDOWS_7 -> if (isDark) {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = true,
                titleBarBrush = Brush.verticalGradient(listOf(Color(0xFF244566), Color(0xFF13273B))),
                titleBarContent = Color(0xFFE8F3FF),
                toolbarColor = Color(0xFF1E2B38),
                railColor = Color(0xFF141E28),
                borderColor = Color(0xFF3B5A7A),
                activeTabColor = Color(0xFF283D52),
                inactiveTabColor = Color(0xFF182A3D),
                omniboxColor = Color(0xFF121C26),
                omniboxBorder = Color(0xFF476D94),
                accent = Color(0xFF5AB1F5),
                accentSoft = Color(0xFF1A3A57),
                danger = Color(0xFFE85A5A),
                success = Color(0xFF4AC97E),
                warning = Color(0xFFF2C94C),
                cornerRadius = 5.dp,
                tabRadius = 5.dp,
                borderWidth = 1.dp,
                windowControlStyle = WindowControlStyle.WINDOWS_7
            )
        } else {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = false,
                titleBarBrush = Brush.verticalGradient(listOf(Color(0xFFE8F4FF), Color(0xFFBFDDF7), Color(0xFFA6CEF2))),
                titleBarContent = Color(0xFF13293D),
                toolbarColor = Color(0xFFF1F6FB),
                railColor = Color(0xFFD9ECFA),
                borderColor = Color(0xFF9CBCD9),
                activeTabColor = Color(0xFFFFFFFF),
                inactiveTabColor = Color(0xFFCCE3F6),
                omniboxColor = Color(0xFFFFFFFF),
                omniboxBorder = Color(0xFF8BB2D6),
                accent = Color(0xFF2B78C5),
                accentSoft = Color(0xFFDCEEFF),
                danger = Color(0xFFC82829),
                success = Color(0xFF2E8540),
                warning = Color(0xFFC27803),
                cornerRadius = 5.dp,
                tabRadius = 5.dp,
                borderWidth = 1.dp,
                windowControlStyle = WindowControlStyle.WINDOWS_7
            )
        }

        BrowserThemeId.MACOS -> if (isDark) {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = true,
                titleBarBrush = Brush.verticalGradient(listOf(Color(0xFF323234), Color(0xFF262628))),
                titleBarContent = Color(0xFFF2F2F7),
                toolbarColor = Color(0xFF2A2A2D),
                railColor = Color(0xFF202022),
                borderColor = Color(0xFF454549),
                activeTabColor = Color(0xFF3A3A3E),
                inactiveTabColor = Color(0xFF252527),
                omniboxColor = Color(0xFF1C1C1E),
                omniboxBorder = Color(0xFF48484A),
                accent = Color(0xFF0A84FF),
                accentSoft = Color(0xFF163554),
                danger = Color(0xFFFF453A),
                success = Color(0xFF30D158),
                warning = Color(0xFFFFD60A),
                cornerRadius = 10.dp,
                tabRadius = 9.dp,
                borderWidth = 0.75.dp,
                windowControlStyle = WindowControlStyle.MACOS
            )
        } else {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = false,
                titleBarBrush = Brush.verticalGradient(listOf(Color(0xFFF0F0F2), Color(0xFFE3E3E6))),
                titleBarContent = Color(0xFF1D1D1F),
                toolbarColor = Color(0xFFF5F5F7),
                railColor = Color(0xFFEAEAEF),
                borderColor = Color(0xFFD2D2D7),
                activeTabColor = Color(0xFFFFFFFF),
                inactiveTabColor = Color(0xFFE2E2E7),
                omniboxColor = Color(0xFFFFFFFF),
                omniboxBorder = Color(0xFFC8C8CE),
                accent = Color(0xFF007AFF),
                accentSoft = Color(0xFFE3F0FF),
                danger = Color(0xFFFF3B30),
                success = Color(0xFF34C759),
                warning = Color(0xFFFF9500),
                cornerRadius = 10.dp,
                tabRadius = 9.dp,
                borderWidth = 0.75.dp,
                windowControlStyle = WindowControlStyle.MACOS
            )
        }

        BrowserThemeId.CLASSIC_2D -> if (isDark) {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = true,
                titleBarBrush = Brush.horizontalGradient(listOf(Color(0xFF14181F), Color(0xFF1B222C))),
                titleBarContent = Color(0xFFF5F5F5),
                toolbarColor = Color(0xFF1A1E24),
                railColor = Color(0xFF111419),
                borderColor = Color(0xFF525D6D),
                activeTabColor = Color(0xFF262C36),
                inactiveTabColor = Color(0xFF14181F),
                omniboxColor = Color(0xFF101318),
                omniboxBorder = Color(0xFF6B788A),
                accent = Color(0xFF2DD4BF),
                accentSoft = Color(0xFF134E4A),
                danger = Color(0xFFF87171),
                success = Color(0xFF4ADE80),
                warning = Color(0xFFFACC15),
                cornerRadius = 10.dp,
                tabRadius = 8.dp,
                borderWidth = 1.5.dp,
                windowControlStyle = WindowControlStyle.CLASSIC_2D
            )
        } else {
            BrowserChromeStyle(
                themeId = themeId,
                isDark = false,
                titleBarBrush = Brush.horizontalGradient(listOf(Color(0xFFE5E9F0), Color(0xFFECEFF4))),
                titleBarContent = Color(0xFF111827),
                toolbarColor = Color(0xFFFFFFFF),
                railColor = Color(0xFFF3F4F6),
                borderColor = Color(0xFF4B5563),
                activeTabColor = Color(0xFFFFFFFF),
                inactiveTabColor = Color(0xFFD6DCE5),
                omniboxColor = Color(0xFFFFFFFF),
                omniboxBorder = Color(0xFF6B7280),
                accent = Color(0xFF0F766E),
                accentSoft = Color(0xFFCCFBF1),
                danger = Color(0xFFB91C1C),
                success = Color(0xFF15803D),
                warning = Color(0xFFA16207),
                cornerRadius = 10.dp,
                tabRadius = 8.dp,
                borderWidth = 1.5.dp,
                windowControlStyle = WindowControlStyle.CLASSIC_2D
            )
        }
    }
}

private fun buildColorScheme(chrome: BrowserChromeStyle): ColorScheme {
    return if (chrome.isDark) {
        darkColorScheme(
            primary = chrome.accent,
            onPrimary = if (chrome.themeId == BrowserThemeId.CLASSIC_2D || chrome.themeId == BrowserThemeId.WINDOWS_11) Color(0xFF0B1418) else Color.White,
            primaryContainer = chrome.accentSoft,
            onPrimaryContainer = Color(0xFFF5F5F5),
            secondary = chrome.accent,
            onSecondary = Color.White,
            secondaryContainer = chrome.activeTabColor,
            onSecondaryContainer = Color(0xFFECECEC),
            background = Color(0xFF141414),
            onBackground = Color(0xFFF2F2F2),
            surface = chrome.toolbarColor,
            onSurface = Color(0xFFF2F2F2),
            surfaceVariant = chrome.activeTabColor,
            onSurfaceVariant = Color(0xFFC4C4C4),
            surfaceContainerLowest = Color(0xFF101010),
            surfaceContainerLow = Color(0xFF1A1A1A),
            surfaceContainer = chrome.toolbarColor,
            surfaceContainerHigh = chrome.activeTabColor,
            surfaceContainerHighest = chrome.borderColor,
            outline = chrome.borderColor,
            outlineVariant = chrome.omniboxBorder,
            error = chrome.danger
        )
    } else {
        lightColorScheme(
            primary = chrome.accent,
            onPrimary = Color.White,
            primaryContainer = chrome.accentSoft,
            onPrimaryContainer = Color(0xFF1B1B1B),
            secondary = chrome.accent,
            onSecondary = Color.White,
            secondaryContainer = chrome.activeTabColor,
            onSecondaryContainer = Color(0xFF202020),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF1C1C1C),
            surface = chrome.toolbarColor,
            onSurface = Color(0xFF1C1C1C),
            surfaceVariant = Color(0xFFECECEC),
            onSurfaceVariant = Color(0xFF525252),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFAFAFA),
            surfaceContainer = chrome.toolbarColor,
            surfaceContainerHigh = Color(0xFFEDEDED),
            surfaceContainerHighest = Color(0xFFE0E0E0),
            outline = chrome.borderColor,
            outlineVariant = chrome.omniboxBorder,
            error = chrome.danger
        )
    }
}

private fun buildTypography(themeId: BrowserThemeId): Typography {
    val displayFamily = if (themeId == BrowserThemeId.YARU) UbuntuFontFamily else InterFontFamily
    return Typography(
        displaySmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 34.sp
        ),
        headlineMedium = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp
        ),
        headlineSmall = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp
        ),
        titleLarge = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp
        ),
        titleMedium = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            lineHeight = 20.sp
        ),
        titleSmall = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        bodySmall = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp
        ),
        labelLarge = TextStyle(
            fontFamily = displayFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp
        ),
        labelMedium = TextStyle(
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 14.sp
        ),
        labelSmall = TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            lineHeight = 13.sp
        )
    )
}

@Composable
fun YaruBrowseTheme(
    themeId: BrowserThemeId = BrowserThemeId.YARU,
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val chrome = buildChromeStyle(themeId, darkTheme)
    val colorScheme = buildColorScheme(chrome)
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(chrome.cornerRadius / 2),
        small = RoundedCornerShape(chrome.cornerRadius),
        medium = RoundedCornerShape(chrome.cornerRadius),
        large = RoundedCornerShape((chrome.cornerRadius + 4.dp).coerceAtMost(14.dp)),
        extraLarge = RoundedCornerShape((chrome.cornerRadius + 8.dp).coerceAtMost(18.dp))
    )

    CompositionLocalProvider(LocalBrowserChrome provides chrome) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildTypography(themeId),
            shapes = shapes,
            content = content
        )
    }
}
