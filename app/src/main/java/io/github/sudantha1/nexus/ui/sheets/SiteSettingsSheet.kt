package io.github.sudantha1.nexus.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.github.sudantha1.nexus.core.model.SitePolicy
import io.github.sudantha1.nexus.core.model.TriStatePermission
import io.github.sudantha1.nexus.core.model.UserAgentMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiteSettingsSheet(
    currentUrl: String,
    host: String,
    isSecure: Boolean,
    blockedCountOnTab: Int,
    policy: SitePolicy,
    onUpdatePolicy: (SitePolicy) -> Unit,
    onPreviewRedirects: (String) -> Unit,
    onClearOriginStorage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var customUaDraft by remember(policy.customUserAgent) {
        mutableStateOf(policy.customUserAgent)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = host.ifBlank { "Local / Blank Page" },
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
            )
            Text(
                text = if (isSecure) {
                    "Encrypted Connection (HTTPS) • $blockedCountOnTab requests blocked on tab"
                } else {
                    "Unencrypted Connection (HTTP) • $blockedCountOnTab requests blocked on tab"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isSecure) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )

            if (host.isNotBlank()) {
                HorizontalDivider()

                PolicyToggleRow(
                    title = "Ad, Tracker & Miner Shield",
                    subtitle = "Intercept network trackers on this domain",
                    checked = policy.adBlockEnabled,
                    onCheckedChange = { onUpdatePolicy(policy.copy(adBlockEnabled = it)) },
                )
                PolicyToggleRow(
                    title = "JavaScript",
                    subtitle = "Allow script execution on $host",
                    checked = policy.javascriptEnabled,
                    onCheckedChange = { onUpdatePolicy(policy.copy(javascriptEnabled = it)) },
                )
                PolicyToggleRow(
                    title = "Cookies",
                    subtitle = "Allow site cookies for sign-in and sessions",
                    checked = policy.cookiesEnabled,
                    onCheckedChange = { onUpdatePolicy(policy.copy(cookiesEnabled = it)) },
                )
                PolicyToggleRow(
                    title = "Local & DOM Storage",
                    subtitle = "Allow localStorage and IndexedDB",
                    checked = policy.domStorageEnabled,
                    onCheckedChange = { onUpdatePolicy(policy.copy(domStorageEnabled = it)) },
                )

                HorizontalDivider()

                Text("Hardware & Sensor Permissions", style = MaterialTheme.typography.titleSmall)
                TriStatePermissionRow(
                    label = "Camera",
                    value = policy.camera,
                    onChange = { onUpdatePolicy(policy.copy(camera = it)) },
                )
                TriStatePermissionRow(
                    label = "Microphone",
                    value = policy.microphone,
                    onChange = { onUpdatePolicy(policy.copy(microphone = it)) },
                )
                TriStatePermissionRow(
                    label = "Location",
                    value = policy.location,
                    onChange = { onUpdatePolicy(policy.copy(location = it)) },
                )

                HorizontalDivider()

                Text("User-Agent Profile", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UserAgentMode.entries.forEach { mode ->
                        FilterChip(
                            selected = policy.userAgentMode == mode,
                            onClick = { onUpdatePolicy(policy.copy(userAgentMode = mode)) },
                            label = {
                                Text(
                                    when (mode) {
                                        UserAgentMode.MOBILE -> "Mobile"
                                        UserAgentMode.DESKTOP -> "Desktop"
                                        UserAgentMode.CUSTOM -> "Custom"
                                    },
                                )
                            },
                        )
                    }
                }

                if (policy.userAgentMode == UserAgentMode.CUSTOM) {
                    OutlinedTextField(
                        value = customUaDraft,
                        onValueChange = { customUaDraft = it },
                        label = { Text("Custom User-Agent String") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = { onUpdatePolicy(policy.copy(customUserAgent = customUaDraft.trim())) },
                    ) {
                        Text("Apply Custom User-Agent")
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (currentUrl.startsWith("http", ignoreCase = true)) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onPreviewRedirects(currentUrl)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Inspect Redirects")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onClearOriginStorage(host)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "Clear Site Storage",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Open an HTTP/HTTPS website to configure per-domain privacy and permission rules.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PolicyToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TriStatePermissionRow(
    label: String,
    value: TriStatePermission,
    onChange: (TriStatePermission) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TriStatePermission.entries.forEach { option ->
                FilterChip(
                    selected = value == option,
                    onClick = { onChange(option) },
                    label = {
                        Text(
                            when (option) {
                                TriStatePermission.ASK -> "Ask"
                                TriStatePermission.ALLOW -> "Allow"
                                TriStatePermission.BLOCK -> "Block"
                            },
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                )
            }
        }
    }
}
