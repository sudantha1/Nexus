package io.github.sudantha1.nexus.ui.browser

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sudantha1.nexus.core.player.NextPlayerRequest
import io.github.sudantha1.nexus.core.webview.ExternalAppPrompt
import io.github.sudantha1.nexus.core.webview.HttpFallbackWarning
import io.github.sudantha1.nexus.core.webview.SitePermissionPrompt
import io.github.sudantha1.nexus.core.webview.SslCertificateWarning

@Composable
fun SslWarningDialog(
    warning: SslCertificateWarning,
    onCancelSafe: () -> Unit,
    onProceedExplicit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancelSafe,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "TLS / SSL Certificate Warning",
                color = MaterialTheme.colorScheme.error,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Nexus blocked an untrusted certificate. Attackers may be trying to intercept your connection.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Reason: ${warning.errorSummary}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = "URL: ${warning.url}",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (warning.issuedTo.isNotBlank()) {
                    Text(
                        text = "Issued To: ${warning.issuedTo}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (warning.issuedBy.isNotBlank()) {
                    Text(
                        text = "Issued By: ${warning.issuedBy}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = onCancelSafe) {
                Text("Go Back (Recommended)")
            }
        },
        dismissButton = {
            TextButton(onClick = onProceedExplicit) {
                Text("Proceed Unsafe", color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

@Composable
fun HttpFallbackWarningDialog(
    warning: HttpFallbackWarning,
    onCancel: () -> Unit,
    onAllowSession: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("HTTPS-Only Mode: Unencrypted Site") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${warning.host} does not support an encrypted HTTPS connection.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = warning.insecureUrl,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = onCancel) {
                Text("Stay Protected")
            }
        },
        dismissButton = {
            TextButton(onClick = onAllowSession) {
                Text("Allow HTTP (This Session)", color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

@Composable
fun RedirectPreviewDialog(
    state: RedirectPreviewDialogState,
    onOpenDestination: (String) -> Unit,
    onCopyDestination: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Redirect & Shortener Inspector") },
        text = {
            if (state.isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text("Tracing redirect hops safely…")
                }
            } else {
                val res = state.result
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    res?.hops?.forEach { hop ->
                        Text(
                            text = "#${hop.step} [${hop.statusCode}] ${hop.url}",
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Cleaned Destination:", style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = res?.finalCleanedUrl ?: state.targetUrl,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    )
                    if (!res?.errorMessage.isNullOrBlank()) {
                        Text(
                            text = "Note: ${res?.errorMessage}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (!state.isLoading) {
                val dest = state.result?.finalCleanedUrl ?: state.targetUrl
                FilledTonalButton(onClick = { onOpenDestination(dest) }) {
                    Text("Open Clean URL")
                }
            }
        },
        dismissButton = {
            Row {
                if (!state.isLoading) {
                    val dest = state.result?.finalCleanedUrl ?: state.targetUrl
                    TextButton(onClick = { onCopyDestination(dest) }) {
                        Text("Copy")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

@Composable
fun ExternalAppPromptDialog(
    prompt: ExternalAppPrompt,
    onLaunchExternal: (ExternalAppPrompt) -> Unit,
    onOpenFallbackUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Open External Application?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("This page wants to open an external app link (${prompt.sanitized.targetScheme}:).")
                Text(
                    text = prompt.rawUrl,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            if (prompt.sanitized.intent != null) {
                FilledTonalButton(onClick = { onLaunchExternal(prompt) }) {
                    Text("Open App")
                }
            }
        },
        dismissButton = {
            Row {
                val fb = prompt.sanitized.fallbackUrl
                if (!fb.isNullOrBlank()) {
                    TextButton(onClick = { onOpenFallbackUrl(fb) }) {
                        Text("Open Web Fallback")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Block")
                }
            }
        },
    )
}

@Composable
fun SitePermissionPromptDialog(
    prompt: SitePermissionPrompt,
    onDecision: (granted: Boolean, remember: Boolean) -> Unit,
) {
    var rememberChoice by remember { mutableStateOf(true) }
    val capabilityLabels = remember(prompt.resources, prompt.isGeolocation) {
        if (prompt.isGeolocation) {
            "Device Location"
        } else {
            prompt.resources.map {
                when {
                    it.contains("VIDEO_CAPTURE") -> "Camera"
                    it.contains("AUDIO_CAPTURE") -> "Microphone"
                    else -> it
                }
            }.joinToString(" & ")
        }
    }

    AlertDialog(
        onDismissRequest = { onDecision(false, false) },
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Site Permission Request") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${prompt.host.ifBlank { "This page" }} is requesting access to: $capabilityLabels.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = rememberChoice,
                        onCheckedChange = { rememberChoice = it },
                    )
                    Text("Remember decision for ${prompt.host}", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = { onDecision(true, rememberChoice) }) {
                Text("Allow")
            }
        },
        dismissButton = {
            TextButton(onClick = { onDecision(false, rememberChoice) }) {
                Text("Block")
            }
        },
    )
}

@Composable
fun StreamHandoffDialog(
    request: NextPlayerRequest,
    onPlayInNextPlayer: () -> Unit,
    onDownloadInstead: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Direct Video / Stream Detected") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Open this media stream in Next Player with session headers or download it locally?")
                Text(
                    text = request.streamUrl,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = onPlayInNextPlayer) {
                Text("Play in Next Player")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDownloadInstead) {
                    Text("Download")
                }
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
        },
    )
}

@Composable
fun LinkContextDialog(
    state: LinkContextMenuState,
    onOpenNewTab: (String) -> Unit,
    onOpenBackgroundTab: (String) -> Unit,
    onOpenSplitPreview: (String) -> Unit,
    onInspectRedirects: (String) -> Unit,
    onOpenInNextPlayer: (String) -> Unit,
    onCopyCleanUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = state.url,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        onOpenNewTab(state.url)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open in New Tab")
                }
                OutlinedButton(
                    onClick = {
                        onOpenBackgroundTab(state.url)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Open in Background Tab")
                }
                OutlinedButton(
                    onClick = {
                        onOpenSplitPreview(state.url)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Preview in Dual-Pane Split View")
                }
                OutlinedButton(
                    onClick = {
                        onInspectRedirects(state.url)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Inspect Redirect Target")
                }
                if (state.isMediaStream) {
                    FilledTonalButton(
                        onClick = {
                            onOpenInNextPlayer(state.url)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Play Stream in Next Player")
                    }
                }
                OutlinedButton(
                    onClick = {
                        onCopyCleanUrl(state.url)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Copy Tracking-Cleaned Link")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
