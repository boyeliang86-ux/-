package com.scarletia.feiyuefanlu.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.scarletia.feiyuefanlu.domain.ThemeMode

@Immutable
data class FeiyueColors(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val cardBorder: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentSecondary: Color,
    val isDark: Boolean,
    val isOled: Boolean,
)

val LightFeiyueColors = FeiyueColors(
    background = Color(0xFFF4F0F2),
    surface = Color(0xCCFFFFFF),
    surfaceElevated = Color(0xE6FFFFFF),
    cardBorder = Color(0x66C43B4A),
    textPrimary = Color(0xFF1C1516),
    textSecondary = Color(0xFF5E4E56),
    textMuted = Color(0xFF8A7A80),
    accent = Color(0xFFB43B4A),
    accentSoft = Color(0x1AB43B4A),
    accentSecondary = Color(0xFFB77B79),
    isDark = false,
    isOled = false,
)

val DarkFeiyueColors = FeiyueColors(
    background = Color(0xFF0B070A),
    surface = Color(0xB3191018),
    surfaceElevated = Color(0xD9241820),
    cardBorder = Color(0x55E85D6B),
    textPrimary = Color(0xFFF4F0F2),
    textSecondary = Color(0xFFC0B1B8),
    textMuted = Color(0xFF8A7A80),
    accent = Color(0xFFE85D6B),
    accentSoft = Color(0x29E85D6B),
    accentSecondary = Color(0xFFE0A3A9),
    isDark = true,
    isOled = false,
)

val OledFeiyueColors = DarkFeiyueColors.copy(
    background = Color(0xFF000000),
    surface = Color(0xC20E0A0C),
    surfaceElevated = Color(0xE0161014),
    isOled = true,
)

val LocalFeiyueColors = staticCompositionLocalOf { LightFeiyueColors }

@Composable
fun FeiyueTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val colors = when (mode) {
        ThemeMode.LIGHT -> LightFeiyueColors
        ThemeMode.DARK -> DarkFeiyueColors
        ThemeMode.OLED -> OledFeiyueColors
        ThemeMode.SYSTEM -> if (systemDark) DarkFeiyueColors else LightFeiyueColors
    }
    val m3Scheme = if (colors.isDark) {
        darkColorScheme(
            primary = colors.accent,
            secondary = colors.accentSecondary,
            background = colors.background,
            surface = colors.surfaceElevated,
            onPrimary = Color.White,
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary,
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            secondary = colors.accentSecondary,
            background = colors.background,
            surface = colors.surfaceElevated,
            onPrimary = Color.White,
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary,
        )
    }
    CompositionLocalProvider(LocalFeiyueColors provides colors) {
        MaterialTheme(
            colorScheme = m3Scheme,
            content = content,
        )
    }
}
