package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val StreamTubeDarkColorScheme = darkColorScheme(
    primary = YtRed,
    onPrimary = Color.White,
    primaryContainer = YtRedDark,
    onPrimaryContainer = Color.White,
    secondary = YtBlueAccent,
    onSecondary = Color(0xFF002447),
    secondaryContainer = YtSurfaceVariant,
    onSecondaryContainer = YtTextPrimary,
    tertiary = TaraGold,
    onTertiary = Color(0xFF251A00),
    tertiaryContainer = TaraGoldContainer,
    onTertiaryContainer = TaraGold,
    background = YtBackground,
    onBackground = YtTextPrimary,
    surface = YtBackground,
    onSurface = YtTextPrimary,
    surfaceVariant = YtSurfaceVariant,
    onSurfaceVariant = YtTextSecondary,
    surfaceContainer = YtSurface,
    surfaceContainerHigh = YtSurfaceVariant,
    surfaceContainerHighest = YtSurfaceElevated,
    outline = YtDivider,
    error = Color(0xFFFF5252),
    onError = Color.White
)

private val StreamTubeLightColorScheme = lightColorScheme(
    primary = YtRed,
    onPrimary = Color.White,
    secondary = Color(0xFF065FD4),
    onSecondary = Color.White,
    tertiary = Color(0xFFE69500),
    onTertiary = Color.White,
    background = YtLightBackground,
    onBackground = YtLightTextPrimary,
    surface = YtLightSurface,
    onSurface = YtLightTextPrimary,
    surfaceVariant = YtLightSurfaceVariant,
    onSurfaceVariant = YtLightTextSecondary,
    outline = Color(0xFFE0E0E0)
)

@Composable
fun StreamTubeTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StreamTubeDarkColorScheme else StreamTubeLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    StreamTubeTheme(darkTheme = darkTheme, content = content)
}
