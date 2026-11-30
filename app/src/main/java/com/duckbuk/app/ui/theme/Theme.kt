package com.duckbuk.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DuckBukColorScheme = darkColorScheme(
    primary = DuckPrimary,
    onPrimary = DuckTextPrimary,
    primaryContainer = DuckPrimaryDark,
    onPrimaryContainer = DuckTextPrimary,
    secondary = DuckAccent,
    onSecondary = DuckBg,
    secondaryContainer = DuckCardHighlight,
    onSecondaryContainer = DuckAccent,
    tertiary = DuckSuccess,
    onTertiary = DuckTextPrimary,
    background = DuckBg,
    onBackground = DuckTextPrimary,
    surface = DuckSurface,
    onSurface = DuckTextPrimary,
    surfaceVariant = DuckCardHighlight,
    onSurfaceVariant = DuckTextSecondary,
    outline = DuckBorder,
    outlineVariant = DuckBorderBright,
    error = DuckError,
    onError = DuckTextPrimary
)

private val DuckBukShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun DuckBukTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DuckBukColorScheme,
        typography = DuckBukTypography,
        shapes = DuckBukShapes,
        content = content
    )
}
