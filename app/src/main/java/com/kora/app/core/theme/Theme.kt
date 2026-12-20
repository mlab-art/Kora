package com.kora.app.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val KoraDarkColors = darkColorScheme(
    primary = AccentCrimson,
    onPrimary = TextPrimary,
    secondary = AccentAmber,
    tertiary = AccentCyan,
    background = BackgroundDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextSecondary
)

@Composable
fun KoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KoraDarkColors,
        typography = KoraTypography,
        content = content
    )
}
