package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightWarColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBlack,
    primaryContainer = CyanDim,
    onPrimaryContainer = CrispWhite,
    secondary = PlasmaMagenta,
    onSecondary = CrispWhite,
    secondaryContainer = ColorTokens.SecondaryContainer,
    onSecondaryContainer = CrispWhite,
    tertiary = IonViolet,
    onTertiary = CrispWhite,
    background = ObsidianBlack,
    onBackground = CrispWhite,
    surface = DeepVoid,
    onSurface = CrispWhite,
    surfaceVariant = TacticalSlate,
    onSurfaceVariant = MistGray,
    outline = GlassBorder,
    outlineVariant = SteelMuted,
    error = DangerRed,
    onError = CrispWhite
)

private object ColorTokens {
    val SecondaryContainer = androidx.compose.ui.graphics.Color(0xFF471225)
}

val LightWarShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun LightWarTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LightWarColorScheme,
        typography = Typography,
        shapes = LightWarShapes,
        content = content
    )
}
