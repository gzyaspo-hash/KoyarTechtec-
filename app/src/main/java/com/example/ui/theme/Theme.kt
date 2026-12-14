package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val LensightDarkColorScheme = darkColorScheme(
    primary = OpticCyan,
    onPrimary = OnOpticCyan,
    primaryContainer = OpticCyanContainer,
    onPrimaryContainer = OpticCyan,
    secondary = OpticLime,
    onSecondary = OnOpticLime,
    secondaryContainer = OpticLimeContainer,
    onSecondaryContainer = OpticLime,
    tertiary = OpticAmber,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianOutline,
    error = OpticCoral,
    onError = TextPrimary,
    errorContainer = OpticCoralContainer,
    onErrorContainer = TextPrimary
)

@Composable
fun LensightTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LensightDarkColorScheme,
        typography = AppTypography,
        content = content
    )
}
