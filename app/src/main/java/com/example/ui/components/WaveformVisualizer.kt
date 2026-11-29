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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOnline
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun WaveformVisualizer(
    isListening: Boolean,
    isSpeaking: Boolean,
    rmsLevel: Float,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val activeColor: Color = when {
        isListening -> EmeraldOnline
        isSpeaking -> ElectricCyan
        else -> ElectricCyan.copy(alpha = 0.35f)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        val barCount = 28
        val spacing = size.width / barCount
        val barWidth = spacing * 0.48f
        val midY = size.height / 2f

        for (i in 0 until barCount) {
            val factor = when {
                isListening -> (0.2f + rmsLevel * 0.8f) * abs(sin(phase + i * 0.45f))
                isSpeaking -> 0.25f + 0.65f * abs(sin(phase * 1.4f + i * 0.55f))
                else -> 0.1f + 0.08f * abs(sin(phase * 0.4f + i * 0.35f))
            }
            val barHeight = (size.height * factor).coerceIn(6f, size.height)
            val x = i * spacing + (spacing - barWidth) / 2f
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(x, midY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
