package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ai.FirebaseBootstrap
import com.example.ai.FirebaseInitState
import com.example.ai.getAppCheckDebugToken
import com.example.ui.SensitivePromptWarning
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DarkNavyPanel
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.GlassBorderCyan
import com.example.ui.theme.GlassSurfaceFill

@Composable
fun GlassHudCard(
    modifier: Modifier = Modifier,
    borderColor: Color = GlassBorderCyan,
    containerColor: Color = GlassSurfaceFill,
    showCornerTicks: Boolean = true,
    animateSize: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val sizeMod = if (animateSize && !reducedMotion) {
        modifier.animateContentSize(animationSpec = tween(durationMillis = 220))
    } else {
        modifier
    }

    Surface(
        modifier = sizeMod.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    borderColor.copy(alpha = 0.85f),
                    borderColor.copy(alpha = 0.22f),
                    borderColor.copy(alpha = 0.55f)
                )
            )
        ),
        tonalElevation = 4.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            borderColor.copy(alpha = 0.06f),
                            Color.Transparent
                        )
                    )
                )
                .then(
                    if (showCornerTicks) {
                        Modifier.drawBehind {
                            val tickLen = 10.dp.toPx()
                            val inset = 6.dp.toPx()
                            val stroke = 1.4.dp.toPx()
                            val tickColor = borderColor.copy(alpha = 0.7f)
                            // Top-left L-bracket
                            drawLine(tickColor, Offset(inset, inset), Offset(inset + tickLen, inset), stroke)
                            drawLine(tickColor, Offset(inset, inset), Offset(inset, inset + tickLen), stroke)
                            // Bottom-right L-bracket
                            drawLine(
                                tickColor,
                                Offset(size.width - inset, size.height - inset),
                                Offset(size.width - inset - tickLen, size.height - inset),
                                stroke
                            )
                            drawLine(
                                tickColor,
                                Offset(size.width - inset, size.height - inset),
                                Offset(size.width - inset, size.height - inset - tickLen),
                                stroke
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                content = content
            )
        }
    }
}

@Composable
fun HudSectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailingBadge: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            if (icon != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ElectricCyan.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (trailingBadge != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailingBadge()
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    accentColor: Color = ElectricCyan,
    showPulseDot: Boolean = false,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val dotAlpha = if (showPulseDot && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "pill_pulse")
        val alpha by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pill_dot_alpha"
        )
        alpha
    } else {
        1f
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accentColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.48f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showPulseDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(accentColor.copy(alpha = dotAlpha), CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor
            )
        }
    }
}

@Composable
fun EmptyStateHudCard(
    icon: ImageVector,
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    accentColor: Color = ElectricCyan,
    modifier: Modifier = Modifier
) {
    GlassHudCard(
        modifier = modifier,
        borderColor = accentColor.copy(alpha = 0.55f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = accentColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = DeepSpaceBlack
                    )
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ErrorRetryBanner(
    message: String,
    isQuotaExceeded: Boolean,
    onRetry: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val accent = if (isQuotaExceeded) AmberWorking else CrimsonAlert
    val isAppCheckError = !isQuotaExceeded &&
        (message.contains("App Check", ignoreCase = true) ||
            message.contains("token is invalid", ignoreCase = true))
    val debugToken = remember(isAppCheckError) {
        if (isAppCheckError && BuildConfig.DEBUG) getAppCheckDebugToken(context) else null
    }
    val projectId = remember(isAppCheckError) {
        (FirebaseBootstrap.state.value as? FirebaseInitState.Ready)?.projectId
    }

    GlassHudCard(
        modifier = modifier,
        borderColor = accent
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Error indicator",
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when {
                    isQuotaExceeded -> "Free-Tier Quota Reached ($0 Mode)"
                    isAppCheckError -> "App Check Verification Required"
                    else -> "Operation Notice"
                },
                style = MaterialTheme.typography.titleSmall,
                color = accent
            )
        }
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (!debugToken.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElevatedNavy,
                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                Text(
                    text = "Device Debug Token:\n$debugToken",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = ElectricCyan,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!debugToken.isNullOrBlank()) {
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(debugToken))
                        Toast.makeText(context, "Debug token copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("copy_appcheck_token_banner")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Copy Token")
                }
                if (!projectId.isNullOrBlank() && projectId != "configured") {
                    OutlinedButton(
                        onClick = {
                            try {
                                val url = "https://console.firebase.google.com/project/$projectId/appcheck/apps"
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            } catch (_: Exception) {
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Firebase Console")
                    }
                }
            }
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
            if (onRetry != null) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = DeepSpaceBlack),
                    modifier = Modifier.testTag("retry_ai_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Retry")
                }
            }
        }
    }
}

@Composable
fun SensitivePromptDialog(
    warning: SensitivePromptWarning,
    onRedactAndSend: () -> Unit,
    onSendAnyway: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = DarkNavyPanel,
        icon = {
            Icon(Icons.Filled.Security, contentDescription = null, tint = AmberWorking)
        },
        title = {
            Text("Credential Safety Guard", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Your message appears to contain sensitive data (${warning.reasons.joinToString(", ")}). Never send API keys or passwords to cloud AI.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onRedactAndSend,
                modifier = Modifier.testTag("redact_and_send_button")
            ) {
                Text("Redact & Send")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
                OutlinedButton(onClick = onSendAnyway) {
                    Text("Send Anyway")
                }
            }
        }
    )
}
