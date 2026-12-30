package com.scarletia.feiyuefanlu.ui.theme

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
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
    val meshA: Color,
    val meshB: Color,
    val meshC: Color,
    val glassSubtle: Color,
    val rimStart: Color,
    val rimEnd: Color,
)

val LightFeiyueColors = FeiyueColors(
    background = Color(0xFFF6F1F3),
    surface = Color(0xCCFFFFFF),
    surfaceElevated = Color(0xE6FFFFFF),
    cardBorder = Color(0xCCFFFFFF),
    textPrimary = Color(0xFF1C1416),
    textSecondary = Color(0xFF5E5356),
    textMuted = Color(0xFF8A7C80),
    accent = Color(0xFFB4233A),
    accentSoft = Color(0x1AB4233A),
    accentSecondary = Color(0xFFB76E79),
    isDark = false,
    isOled = false,
    meshA = Color(0x66E8B4BE),
    meshB = Color(0x55C9D7F2),
    meshC = Color(0x44F0D2C4),
    glassSubtle = Color(0xB3F7EEF1),
    rimStart = Color(0xCCFFFFFF),
    rimEnd = Color(0x66C9A27A),
)

val DarkFeiyueColors = FeiyueColors(
    background = Color(0xFF0B070A),
    surface = Color(0xB31C1418),
    surfaceElevated = Color(0xD9241A20),
    cardBorder = Color(0x66FFFFFF),
    textPrimary = Color(0xFFF6F1F2),
    textSecondary = Color(0xFFC2B4B8),
    textMuted = Color(0xFF8A7C80),
    accent = Color(0xFFE85A6B),
    accentSoft = Color(0x29E85A6B),
    accentSecondary = Color(0xFFE0B089),
    isDark = true,
    isOled = false,
    meshA = Color(0x55B4233A),
    meshB = Color(0x333D2A55),
    meshC = Color(0x33C9A27A),
    glassSubtle = Color(0x99241C22),
    rimStart = Color(0x66FFFFFF),
    rimEnd = Color(0x55E0B089),
)

val OledFeiyueColors = DarkFeiyueColors.copy(
    background = Color(0xFF000000),
    surface = Color(0xC2141014),
    surfaceElevated = Color(0xE0181216),
    glassSubtle = Color(0xB3100C10),
    isOled = true,
)

val LocalFeiyueColors = staticCompositionLocalOf { LightFeiyueColors }

@Composable
fun FeiyueTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val c = when (mode) {
        ThemeMode.LIGHT -> LightFeiyueColors
        ThemeMode.DARK -> DarkFeiyueColors
        ThemeMode.OLED -> OledFeiyueColors
        ThemeMode.SYSTEM -> if (systemDark) DarkFeiyueColors else LightFeiyueColors
    }
    val scheme = if (c.isDark) {
        darkColorScheme(
            primary = c.accent, onPrimary = Color.White,
            background = c.background, onBackground = c.textPrimary,
            surface = c.surfaceElevated, onSurface = c.textPrimary,
            surfaceTint = c.accent,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = Color.White,
            background = c.background, onBackground = c.textPrimary,
            surface = c.surfaceElevated, onSurface = c.textPrimary,
            surfaceTint = c.accent,
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            var context = view.context
            while (context is ContextWrapper && context !is Activity) {
                context = context.baseContext
            }
            val window = (context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !c.isDark
            controller.isAppearanceLightNavigationBars = !c.isDark
        }
    }
    CompositionLocalProvider(LocalFeiyueColors provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
