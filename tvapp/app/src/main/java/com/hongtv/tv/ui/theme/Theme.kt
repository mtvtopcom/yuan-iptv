package com.hongtv.tv.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.hongtv.tv.data.AppSettings

val LocalAppSettings = staticCompositionLocalOf { AppSettings() }

private val LightColors = lightColorScheme(
    primary = Color(0xFF2B62D9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE5FF),
    onPrimaryContainer = Color(0xFF0B2A6B),
    secondary = Color(0xFF5B6178),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E0EE),
    onSecondaryContainer = Color(0xFF33313D),
    background = Color(0xFFF3F1FA),
    onBackground = Color(0xFF1B1B21),
    surface = Color(0xFFFDFCFF),
    onSurface = Color(0xFF1B1B21),
    surfaceVariant = Color(0xFFE8E5F1),
    onSurfaceVariant = Color(0xFF66646F),
    outline = Color(0xFFD6D2E1),
    outlineVariant = Color(0xFFE6E2EF),
    error = Color(0xFFBA1A1A)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAEC6FF),
    onPrimary = Color(0xFF00306B),
    primaryContainer = Color(0xFF2A3F6E),
    onPrimaryContainer = Color(0xFFDCE5FF),
    secondary = Color(0xFFC3C5DC),
    onSecondary = Color(0xFF2D3042),
    secondaryContainer = Color(0xFF2D2B38),
    onSecondaryContainer = Color(0xFFE4E0EE),
    background = Color(0xFF131218),
    onBackground = Color(0xFFE6E3EC),
    surface = Color(0xFF1C1B22),
    onSurface = Color(0xFFE6E3EC),
    surfaceVariant = Color(0xFF2A2833),
    onSurfaceVariant = Color(0xFFB9B6C3),
    outline = Color(0xFF403D4C),
    outlineVariant = Color(0xFF2E2C38),
    error = Color(0xFFFFB4AB)
)

@Composable
fun TvTheme(
    darkOverride: Boolean?,
    scale: Float = 1f,
    settings: AppSettings = AppSettings(),
    content: @Composable () -> Unit
) {
    val dark = darkOverride ?: isSystemInDarkTheme()
    val colors = if (dark) DarkColors else LightColors
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale, fontScale = 1f),
        LocalAppSettings provides settings
    ) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
