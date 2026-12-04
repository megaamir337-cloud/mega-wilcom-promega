package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val WilcomDarkColorScheme = darkColorScheme(
    primary = StudioCobalt,
    onPrimary = Color.White,
    primaryContainer = StudioCobaltContainer,
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = StudioAmber,
    onSecondary = Color(0xFF1A1100),
    secondaryContainer = StudioAmberContainer,
    onSecondaryContainer = Color(0xFFFFE1AD),
    tertiary = StudioCyan,
    onTertiary = Color(0xFF002026),
    background = StudioBackgroundDark,
    onBackground = StudioOnSurfaceDark,
    surface = StudioSurfaceDark,
    onSurface = StudioOnSurfaceDark,
    surfaceVariant = StudioSurfaceVariantDark,
    onSurfaceVariant = StudioOnSurfaceMutedDark,
    outline = StudioOutlineDark,
    surfaceContainerHigh = StudioSurfaceElevatedDark
)

private val WilcomLightColorScheme = lightColorScheme(
    primary = StudioCobalt,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E6FF),
    onPrimaryContainer = Color(0xFF0A244D),
    secondary = StudioAmber,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFECC7),
    onSecondaryContainer = Color(0xFF3E2600),
    tertiary = Color(0xFF0891B2),
    onTertiary = Color.White,
    background = StudioBackgroundLight,
    onBackground = StudioOnSurfaceLight,
    surface = StudioSurfaceLight,
    onSurface = StudioOnSurfaceLight,
    surfaceVariant = StudioSurfaceVariantLight,
    onSurfaceVariant = StudioOnSurfaceMutedLight,
    outline = StudioOutlineLight,
    surfaceContainerHigh = Color.White
)

private val WilcomShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

@Composable
fun WilcomStudioTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) WilcomDarkColorScheme else WilcomLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = WilcomTypography,
        shapes = WilcomShapes,
        content = content
    )
}
