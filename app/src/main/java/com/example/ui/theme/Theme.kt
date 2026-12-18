package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MangelDarkColorScheme =
  darkColorScheme(
    primary = CyanPrimary,
    onPrimary = NavyDeep,
    primaryContainer = CyanContainer,
    onPrimaryContainer = OnCyanContainer,
    secondary = CyanDark,
    onSecondary = SlateWhite,
    background = NavyDeep,
    onBackground = SlateWhite,
    surface = NavySurface,
    onSurface = SlateWhite,
    surfaceVariant = NavySurfaceVariant,
    onSurfaceVariant = SlateMuted,
    outline = NavyOutline,
    error = ErrorCoral,
    onError = NavyDeep,
    errorContainer = ErrorContainerDark,
    onErrorContainer = SlateWhite,
  )

@Composable
fun MangelTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = MangelDarkColorScheme, typography = Typography, content = content)
}
