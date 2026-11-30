package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanHairline
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.TealHud
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun WaveformVisualizer(
    isListening: Boolean,
    isSpeaking: Boolean,
    rmsLevel: Float,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val phase = if (reducedMotion) {
        0.8f
    } else {
        val transition = rememberInfiniteTransition(label = "waveform")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        anim
    }

    val primaryColor: Color = when {
        isListening -> EmeraldOnline
        isSpeaking -> ElectricCyan
        else -> ElectricCyan.copy(alpha = 0.45f)
    }
    val secondaryColor: Color = when {
        isListening -> ElectricCyan
        isSpeaking -> TealHud
        else -> TealHud.copy(alpha = 0.28f)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
    ) {
        val midY = size.height / 2f
        // Center horizon reticle line
        drawLine(
            color = CyanHairline.copy(alpha = 0.65f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 1.5f
        )

        val barCount = 32
        val spacing = size.width / barCount
        val barWidth = spacing * 0.48f

        for (i in 0 until barCount) {
            val edgeEnvelope = 1f - abs((i - (barCount - 1) / 2f) / (barCount / 2f)) * 0.45f
            val factor = when {
                isListening -> (0.22f + rmsLevel.coerceIn(0f, 1f) * 0.78f) *
                    (0.35f + 0.65f * abs(sin(phase + i * 0.45f)))
                isSpeaking -> (0.22f + rmsLevel.coerceIn(0f, 1f) * 0.78f) *
                    (0.42f + 0.58f * abs(sin(phase * 1.4f + i * 0.55f)))
                else -> 0.10f + 0.08f * abs(sin(phase * 0.4f + i * 0.35f))
            } * edgeEnvelope
            val barHeight = (size.height * factor).coerceIn(6f, size.height * 0.94f)
            val x = i * spacing + (spacing - barWidth) / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(primaryColor, secondaryColor, primaryColor),
                    startY = midY - barHeight / 2f,
                    endY = midY + barHeight / 2f
                ),
                topLeft = Offset(x, midY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
