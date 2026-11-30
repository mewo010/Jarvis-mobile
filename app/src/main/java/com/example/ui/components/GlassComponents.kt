package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.OpenInNew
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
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

@Composable
fun GlassHudCard(
    modifier: Modifier = Modifier,
    borderColor: Color = GlassBorderCyan,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = DarkNavyPanel.copy(alpha = 0.88f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(borderColor.copy(alpha = 0.85f), borderColor.copy(alpha = 0.28f))
            )
        ),
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun HudSectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElectricCyan,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    accentColor: Color = ElectricCyan,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = accentColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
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
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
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
        containerColor = ElevatedNavy,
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
