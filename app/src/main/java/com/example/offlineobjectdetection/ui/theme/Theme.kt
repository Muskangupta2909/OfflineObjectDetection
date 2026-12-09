package com.example.offlineobjectdetection.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The app always uses its dark brand scheme (no dynamic or light colours).
 *
 * Contrast: Primary Blue (#243EAA) on the background (#101827) is about 2:1, too low for text,
 * icons or spinners, so it is used for FILLS (selected indicators, containers, gradients) with
 * white content. Electric Blue (#3987FF, about 5.4:1) is `primary`, used for accents, icons,
 * progress and buttons.
 */
private val BrandColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = PrimaryBlue,
    onPrimaryContainer = Color.White,
    secondary = AccentCyan,
    onSecondary = BrandBackground,
    secondaryContainer = PrimaryBlue,      // navigation selected indicator
    onSecondaryContainer = Color.White,
    tertiary = AccentViolet,
    onTertiary = Color.White,
    background = BrandBackground,
    onBackground = TextPrimary,
    surface = Navy900,
    onSurface = TextPrimary,
    surfaceVariant = Navy800,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = BrandBackground,
    surfaceContainerLow = Navy900,
    surfaceContainer = Navy800,
    surfaceContainerHigh = Navy700,
    surfaceContainerHighest = Navy600,
    outline = Navy600,
    outlineVariant = Navy700,
    error = ErrorRed,
    onError = Color.White,
)

/** Rounded corners used consistently across the app. */
private val BrandShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OfflineObjectDetectionTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = BrandColorScheme,
        typography = Typography,
        shapes = BrandShapes,
        content = content,
    )
}
