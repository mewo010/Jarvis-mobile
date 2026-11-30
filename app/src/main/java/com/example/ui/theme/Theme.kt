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
    secondary = TealHud,
    onSecondary = DeepSpaceBlack,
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
    outlineVariant = CyanHairline,
    error = CrimsonAlert,
    onError = IceWhite
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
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
