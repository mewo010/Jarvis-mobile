package com.example.ui.components

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CobaltBlue
import com.example.ui.theme.CyanHairline
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.TealHud

/**
 * Respects Android's accessibility "Remove animations" / animator scale = 0f setting
 * as well as Power Saver mode so animations never drain battery or overwhelm motion-sensitive users.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val animatorDisabled = try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
        val powerSave = try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isPowerSaveMode == true
        } catch (_: Exception) {
            false
        }
        animatorDisabled || powerSave
    }
}

/**
 * Subtle tactile press feedback scaling for HUD interactive cards and action pills.
 */
fun Modifier.hudPressScale(
    interactionSource: MutableInteractionSource,
    reducedMotion: Boolean = false
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "hud_press_scale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Lightweight, GPU-friendly background grid and ambient HUD glow.
 */
@Composable
fun HudAmbientBackdrop(
    reducedMotion: Boolean = rememberReducedMotion(),
    modifier: Modifier = Modifier
) {
    val scanProgress = if (reducedMotion) {
        0.35f
    } else {
        val transition = rememberInfiniteTransition(label = "hud_backdrop_scan")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 11000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "hud_scan_y"
        )
        anim
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = DeepSpaceBlack)

        // Top ambient atmospheric cyan/cobalt wash
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    ElectricCyan.copy(alpha = 0.08f),
                    CobaltBlue.copy(alpha = 0.04f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, size.height * 0.14f),
                radius = size.maxDimension * 0.55f
            ),
            radius = size.maxDimension * 0.55f,
            center = Offset(size.width * 0.5f, size.height * 0.14f)
        )

        // Subtle technical coordinate grid (36dp spacing)
        val stepPx = 36.dp.toPx().coerceAtLeast(32f)
        val gridColor = CyanHairline.copy(alpha = 0.24f)
        var x = 0f
        while (x <= size.width) {
            drawLine(
                color = gridColor,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1f
            )
            x += stepPx
        }
        var y = 0f
        while (y <= size.height) {
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += stepPx
        }

        // Ultra-subtle sweeping scan line
        if (!reducedMotion) {
            val scanY = size.height * scanProgress
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        ElectricCyan.copy(alpha = 0.045f),
                        Color.Transparent
                    ),
                    startY = scanY - 48f,
                    endY = scanY + 48f
                ),
                topLeft = Offset(0f, (scanY - 48f).coerceAtLeast(0f)),
                size = Size(size.width, 96f)
            )
        }
    }
}

/**
 * Compact holographic arc loader for thinking, loading, and processing states.
 */
@Composable
fun HolographicLoader(
    label: String? = null,
    accentColor: Color = ElectricCyan,
    size: Dp = 26.dp,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val angle = if (reducedMotion) {
        35f
    } else {
        val transition = rememberInfiniteTransition(label = "holo_loader")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "holo_angle"
        )
        value
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(size)) {
                val stroke = this.size.minDimension * 0.11f
                drawCircle(
                    color = accentColor.copy(alpha = 0.18f),
                    style = Stroke(width = stroke)
                )
                drawArc(
                    color = accentColor,
                    startAngle = angle,
                    sweepAngle = 110f,
                    useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    color = TealHud,
                    startAngle = -angle * 1.3f,
                    sweepAngle = 70f,
                    useCenter = false,
                    topLeft = Offset(this.size.width * 0.22f, this.size.height * 0.22f),
                    size = Size(this.size.width * 0.56f, this.size.height * 0.56f),
                    style = Stroke(width = stroke * 0.8f, cap = StrokeCap.Round)
                )
            }
        }
        if (!label.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = accentColor
            )
        }
    }
}
