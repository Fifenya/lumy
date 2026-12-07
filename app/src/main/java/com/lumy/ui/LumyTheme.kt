package com.lumy.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.lumy.data.ExtraSettings
import com.lumy.data.Settings
import com.lumy.data.ThemeMode

/** Палитра приложения. */
data class LumyPalette(
    val Bg: Color,
    val Panel: Color,
    val Text: Color,
    val Dim: Color,
    val Line: Color,
    val AccentStart: Color,
    val AccentEnd: Color,
    val Warning: Color = Color(0xFFFFC857),
    val Error: Color = Color(0xFFFF5A6E),
    val Success: Color = Color(0xFF4ECB8A)
) {
    val AccentGradient: Brush
        get() = Brush.horizontalGradient(colors = listOf(AccentStart, AccentEnd))

    val AccentGradientVertical: Brush
        get() = Brush.verticalGradient(colors = listOf(AccentStart, AccentEnd))
}

object LumyPalettes {
    val Dark = LumyPalette(
        Bg = Color(0xFF0A0A0F),
        Panel = Color(0xFF14141C),
        Text = Color(0xFFE8E8F0),
        Dim = Color(0xFF6A6A80),
        Line = Color(0xFF1E1E2A),
        AccentStart = Color(0xFF7C5CFF),
        AccentEnd = Color(0xFF4ECBFF)
    )
    val Light = LumyPalette(
        Bg = Color(0xFFF5F6FA),
        Panel = Color(0xFFFFFFFF),
        Text = Color(0xFF1A1A22),
        Dim = Color(0xFF7A7A88),
        Line = Color(0xFFE0E2EA),
        AccentStart = Color(0xFF6A48F0),
        AccentEnd = Color(0xFF2AA7E0)
    )
    val Ocean = LumyPalette(
        Bg = Color(0xFF06141C),
        Panel = Color(0xFF0D2028),
        Text = Color(0xFFD8F0F5),
        Dim = Color(0xFF5A8894),
        Line = Color(0xFF173240),
        AccentStart = Color(0xFF00B4D8),
        AccentEnd = Color(0xFF90E0EF)
    )
    val Sunset = LumyPalette(
        Bg = Color(0xFF150A0A),
        Panel = Color(0xFF211010),
        Text = Color(0xFFF5E0D8),
        Dim = Color(0xFF8A625A),
        Line = Color(0xFF3A1A1A),
        AccentStart = Color(0xFFFF6B35),
        AccentEnd = Color(0xFFFFB627)
    )
    val Forest = LumyPalette(
        Bg = Color(0xFF0A120A),
        Panel = Color(0xFF131E13),
        Text = Color(0xFFE0F0DC),
        Dim = Color(0xFF6A8060),
        Line = Color(0xFF1E2E1E),
        AccentStart = Color(0xFF4CAF50),
        AccentEnd = Color(0xFF8BC34A)
    )
}

val LocalLumyPalette = staticCompositionLocalOf { LumyPalettes.Dark }

/** Обратная совместимость со старым кодом, который обращался к LumyColors.X. */
object LumyColors {
    private val current: LumyPalette
        @Composable get() = LocalLumyPalette.current

    val Bg: Color @Composable get() = current.Bg
    val Panel: Color @Composable get() = current.Panel
    val Text: Color @Composable get() = current.Text
    val Dim: Color @Composable get() = current.Dim
    val Line: Color @Composable get() = current.Line
    val AccentStart: Color @Composable get() = current.AccentStart
    val AccentEnd: Color @Composable get() = current.AccentEnd

    val AccentGradient: Brush @Composable get() = current.AccentGradient
    val AccentGradientVertical: Brush @Composable get() = current.AccentGradientVertical
}

@Composable
fun LumyTheme(
    mode: ThemeMode = Settings.state.value.ui.theme,
    content: @Composable () -> Unit
) {
    val ex by ExtraSettings.state.collectAsState()
    val base = when (mode) {
        ThemeMode.Dark -> LumyPalettes.Dark
        ThemeMode.Light -> LumyPalettes.Light
        ThemeMode.System -> if (isSystemInDarkTheme()) LumyPalettes.Dark else LumyPalettes.Light
        ThemeMode.Ocean -> LumyPalettes.Ocean
        ThemeMode.Sunset -> LumyPalettes.Sunset
        ThemeMode.Forest -> LumyPalettes.Forest
    }
    val isLight = base == LumyPalettes.Light
    // свои цвета акцента из настроек дизайна (0 = оставить цвет темы)
    val palette = base.copy(
        AccentStart = if (ex.accentStart != 0L) Color(ex.accentStart) else base.AccentStart,
        AccentEnd = if (ex.accentEnd != 0L) Color(ex.accentEnd) else base.AccentEnd
    )

    val scheme = if (isLight) {
        lightColorScheme(
            primary = palette.AccentStart,
            onPrimary = palette.Panel,
            secondary = palette.AccentEnd,
            background = palette.Bg,
            onBackground = palette.Text,
            surface = palette.Panel,
            onSurface = palette.Text,
            surfaceVariant = palette.Panel,
            onSurfaceVariant = palette.Dim,
            outline = palette.Line
        )
    } else {
        darkColorScheme(
            primary = palette.AccentStart,
            onPrimary = palette.Bg,
            secondary = palette.AccentEnd,
            background = palette.Bg,
            onBackground = palette.Text,
            surface = palette.Panel,
            onSurface = palette.Text,
            surfaceVariant = palette.Panel,
            onSurfaceVariant = palette.Dim,
            outline = palette.Line
        )
    }

    CompositionLocalProvider(LocalLumyPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
