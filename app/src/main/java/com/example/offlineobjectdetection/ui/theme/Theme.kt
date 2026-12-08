package com.example.offlineobjectdetection.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The app always uses its dark navy brand scheme (no dynamic or light colors). */
private val NavyColorScheme = darkColorScheme(
    primary = AccentBlue,
    onPrimary = Color.White,
    primaryContainer = Navy700,
    onPrimaryContainer = TextPrimary,
    secondary = AccentCyan,
    onSecondary = Navy950,
    secondaryContainer = Navy700,
    onSecondaryContainer = TextPrimary,
    tertiary = AccentViolet,
    onTertiary = Color.White,
    background = Navy950,
    onBackground = TextPrimary,
    surface = Navy900,
    onSurface = TextPrimary,
    surfaceVariant = Navy800,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = Navy950,
    surfaceContainerLow = Navy900,
    surfaceContainer = Navy800,
    surfaceContainerHigh = Navy700,
    surfaceContainerHighest = Navy600,
    outline = Navy600,
    outlineVariant = Navy700,
    error = ErrorRed,
    onError = Color.White,
)

@Composable
fun OfflineObjectDetectionTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = NavyColorScheme,
        typography = Typography,
        content = content,
    )
}
