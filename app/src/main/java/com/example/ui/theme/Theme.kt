package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val JarvisDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = DeepSpaceBlack,
    primaryContainer = DeepBlueAccent,
    onPrimaryContainer = CyanSoft,
    secondary = CobaltBlue,
    onSecondary = IceWhite,
    secondaryContainer = ElevatedNavy,
    onSecondaryContainer = CyanSoft,
    tertiary = AmberWorking,
    onTertiary = DeepSpaceBlack,
    background = DeepSpaceBlack,
    onBackground = IceWhite,
    surface = DarkNavyPanel,
    onSurface = IceWhite,
    surfaceVariant = ElevatedNavy,
    onSurfaceVariant = SlateCyan,
    outline = GlassBorderCyan,
    outlineVariant = DeepBlueAccent,
    error = CrimsonAlert,
    onError = IceWhite
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JarvisTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JarvisDarkColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
