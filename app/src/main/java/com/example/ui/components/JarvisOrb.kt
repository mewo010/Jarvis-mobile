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
import com.example.ui.theme.CyanSoft
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.TealHud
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
    val reducedMotion = rememberReducedMotion()

    val baseAngle: Float
    val fastAngle: Float
    val sweepAngle: Float
    val breath: Float

    if (reducedMotion) {
        baseAngle = 15f
        fastAngle = 210f
        sweepAngle = 45f
        breath = 0.98f
    } else {
        val transition = rememberInfiniteTransition(label = "orb_transition")
        val animBase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 11000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "outer_angle"
        )
        val animFast by transition.animateFloat(
            initialValue = 360f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "inner_angle"
        )
        val animSweep by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "scan_sweep"
        )
        val animBreath by transition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breath"
        )
        baseAngle = animBase
        fastAngle = animFast
        sweepAngle = animSweep
        breath = animBreath
    }

    val targetColor = when (orbState) {
        OrbState.IDLE -> ElectricCyan
        OrbState.LISTENING -> EmeraldOnline
        OrbState.THINKING -> CobaltBlue
        OrbState.SPEAKING -> CyanSoft
        OrbState.WORKING -> AmberWorking
        OrbState.ERROR -> CrimsonAlert
    }
    val secondaryColor = when (orbState) {
        OrbState.IDLE -> TealHud
        OrbState.LISTENING -> ElectricCyan
        OrbState.THINKING -> ElectricCyan
        OrbState.SPEAKING -> TealHud
        OrbState.WORKING -> ElectricCyan
        OrbState.ERROR -> AmberWorking
    }

    val activeColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(360),
        label = "orb_color"
    )
    val accentColor by animateColorAsState(
        targetValue = secondaryColor,
        animationSpec = tween(360),
        label = "orb_secondary_color"
    )

    val dynamicBoost by animateFloatAsState(
        targetValue = when (orbState) {
            OrbState.LISTENING -> 0.14f + rmsLevel.coerceIn(0f, 1f) * 0.28f
            OrbState.SPEAKING -> 0.14f + rmsLevel.coerceIn(0f, 1f) * 0.30f
            OrbState.WORKING, OrbState.THINKING -> 0.14f
            OrbState.ERROR -> 0.12f
            OrbState.IDLE -> 0f
        },
        animationSpec = tween(120),
        label = "orb_boost"
    )

    val ringSpeedMultiplier = when (orbState) {
        OrbState.THINKING, OrbState.WORKING -> 2.3f
        OrbState.SPEAKING -> 1.7f
        OrbState.LISTENING -> 1.4f
        OrbState.ERROR -> 0.45f
        OrbState.IDLE -> 0.9f
    }

    Column(
        modifier = modifier.semantics { contentDescription = "$orbDesc: ${orbState.label}" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(size)) {
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val maxR = this.size.minDimension / 2f
                val effectiveBreath = if (orbState == OrbState.SPEAKING && !reducedMotion) {
                    1f + (breath - 0.98f) * 1.6f
                } else {
                    breath
                }
                val pulseR = maxR * (0.37f + dynamicBoost * 0.26f) * effectiveBreath
                val rotOuter = (baseAngle * ringSpeedMultiplier) % 360f
                val rotMid = (fastAngle * ringSpeedMultiplier) % 360f

                // 1. Ambient atmospheric holographic halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeColor.copy(alpha = 0.34f),
                            accentColor.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR
                    ),
                    radius = maxR,
                    center = center
                )

                // 2. Subtle rotating holographic radar sweep cone (active states or calm idle)
                if (!reducedMotion && orbState != OrbState.ERROR) {
                    val scanR = maxR * 0.86f
                    val scanAlpha = when (orbState) {
                        OrbState.THINKING, OrbState.WORKING -> 0.18f
                        OrbState.LISTENING, OrbState.SPEAKING -> 0.14f
                        OrbState.IDLE -> 0.06f
                        OrbState.ERROR -> 0f
                    }
                    drawArc(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.18f to activeColor.copy(alpha = scanAlpha),
                            0.24f to Color.Transparent,
                            center = center
                        ),
                        startAngle = sweepAngle,
                        sweepAngle = 72f,
                        useCenter = true,
                        topLeft = Offset(center.x - scanR, center.y - scanR),
                        size = Size(scanR * 2f, scanR * 2f)
                    )
                }

                // 3. Outer thin hairline calibration ring
                val hairlineR = maxR * 0.94f
                drawCircle(
                    color = activeColor.copy(alpha = 0.22f),
                    radius = hairlineR,
                    center = center,
                    style = Stroke(width = 1.2f)
                )

                // 4. Outer segmented HUD reticle arcs
                val outerR = maxR * 0.88f
                val outerStroke = maxR * 0.028f
                for (i in 0 until 4) {
                    drawArc(
                        color = activeColor.copy(alpha = 0.78f),
                        startAngle = rotOuter + i * 90f,
                        sweepAngle = 54f,
                        useCenter = false,
                        topLeft = Offset(center.x - outerR, center.y - outerR),
                        size = Size(outerR * 2f, outerR * 2f),
                        style = Stroke(width = outerStroke, cap = StrokeCap.Round)
                    )
                }

                // 5. Mid counter-rotating segmented arcs (alternating primary/teal accents)
                val midR = maxR * 0.75f
                for (i in 0 until 6) {
                    val arcColor = if (i % 2 == 0) activeColor else accentColor
                    drawArc(
                        color = arcColor.copy(alpha = 0.56f),
                        startAngle = rotMid + i * 60f,
                        sweepAngle = 32f,
                        useCenter = false,
                        topLeft = Offset(center.x - midR, center.y - midR),
                        size = Size(midR * 2f, midR * 2f),
                        style = Stroke(width = maxR * 0.022f, cap = StrokeCap.Round)
                    )
                }

                // 6. Audio-reactive / progress inner arc ring
                val audioRingR = maxR * (0.61f + dynamicBoost * 0.14f)
                if (orbState == OrbState.THINKING || orbState == OrbState.WORKING) {
                    drawArc(
                        color = activeColor.copy(alpha = 0.9f),
                        startAngle = sweepAngle * 1.4f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(center.x - audioRingR, center.y - audioRingR),
                        size = Size(audioRingR * 2f, audioRingR * 2f),
                        style = Stroke(width = maxR * 0.026f, cap = StrokeCap.Round)
                    )
                } else {
                    drawCircle(
                        color = activeColor.copy(alpha = if (orbState == OrbState.IDLE) 0.24f else 0.52f),
                        radius = audioRingR,
                        center = center,
                        style = Stroke(width = maxR * 0.014f)
                    )
                }

                // 7. Precision degree ticks
                val tickInner = maxR * 0.65f
                val tickOuter = maxR * 0.70f
                for (deg in 0 until 360 step 30) {
                    val rad = Math.toRadians(deg + rotOuter * 0.35)
                    val isCardinal = deg % 90 == 0
                    val p1 = Offset(
                        center.x + (cos(rad) * tickInner).toFloat(),
                        center.y + (sin(rad) * tickInner).toFloat()
                    )
                    val p2 = Offset(
                        center.x + (cos(rad) * (if (isCardinal) tickOuter + 4f else tickOuter)).toFloat(),
                        center.y + (sin(rad) * (if (isCardinal) tickOuter + 4f else tickOuter)).toFloat()
                    )
                    drawLine(
                        color = activeColor.copy(alpha = if (isCardinal) 0.72f else 0.35f),
                        start = p1,
                        end = p2,
                        strokeWidth = if (isCardinal) 2.5f else 1.5f
                    )
                }

                // 8. Orbiting holographic micro-particles (lightweight, battery-friendly)
                val particleCount = 5
                for (p in 0 until particleCount) {
                    val pDeg = rotOuter * 1.25f + p * (360f / particleCount)
                    val pRad = Math.toRadians(pDeg.toDouble())
                    val orbitDist = maxR * (0.54f + (p % 2) * 0.27f)
                    val pt = Offset(
                        center.x + (cos(pRad) * orbitDist).toFloat(),
                        center.y + (sin(pRad) * orbitDist).toFloat()
                    )
                    drawCircle(
                        color = (if (p % 2 == 0) activeColor else accentColor).copy(alpha = 0.75f),
                        radius = maxR * 0.022f,
                        center = pt
                    )
                }

                // 9. Luminous Arc-Reactor energy core
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            activeColor.copy(alpha = 0.88f),
                            accentColor.copy(alpha = 0.35f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = pulseR * 1.15f
                    ),
                    radius = pulseR * 1.15f,
                    center = center
                )

                // Crisp inner geometric ring around core
                drawCircle(
                    color = Color.White.copy(alpha = 0.65f),
                    radius = pulseR * 0.68f,
                    center = center,
                    style = Stroke(width = maxR * 0.014f)
                )
                drawCircle(
                    color = activeColor.copy(alpha = 0.95f),
                    radius = pulseR * 1.04f,
                    center = center,
                    style = Stroke(width = maxR * 0.02f)
                )
            }
        }
        if (showStateLabel) {
            Spacer(modifier = Modifier.height(8.dp))
            StatusPill(
                text = "CORE // ${orbState.label}",
                accentColor = activeColor,
                showPulseDot = orbState != OrbState.IDLE
            )
        }
    }
}
