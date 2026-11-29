package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.OrbState
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CobaltBlue
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOnline
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JarvisOrb(
    orbState: OrbState,
    rmsLevel: Float = 0f,
    size: Dp = 156.dp,
    showStateLabel: Boolean = true,
    modifier: Modifier = Modifier
) {
    val orbDesc = stringResource(R.string.orb_content_description)
    val transition = rememberInfiniteTransition(label = "orb_transition")

    val baseAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outer_angle"
    )

    val fastAngle by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "inner_angle"
    )

    val breath by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    val targetColor = when (orbState) {
        OrbState.IDLE -> ElectricCyan
        OrbState.LISTENING -> EmeraldOnline
        OrbState.THINKING -> CobaltBlue
        OrbState.SPEAKING -> ElectricCyan
        OrbState.WORKING -> AmberWorking
        OrbState.ERROR -> CrimsonAlert
    }
    val activeColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(350),
        label = "orb_color"
    )

    val dynamicBoost by animateFloatAsState(
        targetValue = when (orbState) {
            OrbState.LISTENING -> 0.12f + rmsLevel * 0.25f
            OrbState.SPEAKING -> 0.18f
            OrbState.WORKING, OrbState.THINKING -> 0.14f
            OrbState.ERROR -> 0.16f
            OrbState.IDLE -> 0f
        },
        animationSpec = tween(140),
        label = "orb_boost"
    )

    val ringSpeedMultiplier = when (orbState) {
        OrbState.THINKING, OrbState.WORKING -> 2.4f
        OrbState.LISTENING, OrbState.SPEAKING -> 1.6f
        OrbState.ERROR -> 0.5f
        OrbState.IDLE -> 1f
    }

    Column(
        modifier = modifier.semantics { contentDescription = "$orbDesc: ${orbState.label}" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(size)) {
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val maxR = this.size.minDimension / 2f
                val pulseR = maxR * (0.44f + dynamicBoost * 0.3f) * breath

                // Outer atmospheric glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeColor.copy(alpha = 0.34f),
                            activeColor.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR
                    ),
                    radius = maxR,
                    center = center
                )

                // Outer segmented HUD ring
                val outerRadius = maxR * 0.88f
                val outerStroke = maxR * 0.032f
                val rotOuter = (baseAngle * ringSpeedMultiplier) % 360f
                for (i in 0 until 4) {
                    drawArc(
                        color = activeColor.copy(alpha = 0.72f),
                        startAngle = rotOuter + i * 90f,
                        sweepAngle = 56f,
                        useCenter = false,
                        topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
                        size = Size(outerRadius * 2f, outerRadius * 2f),
                        style = Stroke(width = outerStroke, cap = StrokeCap.Round)
                    )
                }

                // Middle counter-rotating dashed arcs
                val midRadius = maxR * 0.71f
                val rotMid = (fastAngle * ringSpeedMultiplier) % 360f
                for (i in 0 until 6) {
                    drawArc(
                        color = activeColor.copy(alpha = 0.52f),
                        startAngle = rotMid + i * 60f,
                        sweepAngle = 34f,
                        useCenter = false,
                        topLeft = Offset(center.x - midRadius, center.y - midRadius),
                        size = Size(midRadius * 2f, midRadius * 2f),
                        style = Stroke(width = maxR * 0.025f, cap = StrokeCap.Round)
                    )
                }

                // Orbital precision ticks
                val tickInner = maxR * 0.58f
                val tickOuter = maxR * 0.63f
                for (deg in 0 until 360 step 30) {
                    val rad = Math.toRadians((deg + rotOuter * 0.4).toDouble())
                    val p1 = Offset(
                        center.x + (cos(rad) * tickInner).toFloat(),
                        center.y + (sin(rad) * tickInner).toFloat()
                    )
                    val p2 = Offset(
                        center.x + (cos(rad) * tickOuter).toFloat(),
                        center.y + (sin(rad) * tickOuter).toFloat()
                    )
                    drawLine(
                        color = activeColor.copy(alpha = 0.45f),
                        start = p1,
                        end = p2,
                        strokeWidth = 2f
                    )
                }

                // Luminous energy core
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f),
                            activeColor.copy(alpha = 0.88f),
                            activeColor.copy(alpha = 0.18f)
                        ),
                        center = center,
                        radius = pulseR
                    ),
                    radius = pulseR,
                    center = center
                )

                // Core outline
                drawCircle(
                    color = activeColor.copy(alpha = 0.9f),
                    radius = pulseR * 1.04f,
                    center = center,
                    style = Stroke(width = maxR * 0.02f)
                )
            }
        }
        if (showStateLabel) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "CORE // ${orbState.label}",
                style = MaterialTheme.typography.labelMedium,
                color = activeColor
            )
        }
    }
}
