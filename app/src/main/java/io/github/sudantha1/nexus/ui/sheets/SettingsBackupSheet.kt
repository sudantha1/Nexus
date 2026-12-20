package io.github.sudantha1.nexus.ui.sheets

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.sudantha1.nexus.core.model.AnimationMode
import io.github.sudantha1.nexus.core.model.BrowserSettings
import io.github.sudantha1.nexus.core.model.ExternalPlayerFallback
import io.github.sudantha1.nexus.core.model.ExternalPlayerPolicy
import io.github.sudantha1.nexus.core.model.ThemeMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsBackupSheet(
    settings: BrowserSettings,
    adBlockRuleCount: Int,
    isNextPlayerInstalled: Boolean,
    onUpdateSettings: ((BrowserSettings) -> BrowserSettings) -> Unit,
    onRefreshFilterListUrl: (String) -> Unit,
    onExportBackup: (Uri, String) -> Unit,
    onImportBackup: (Uri, String) -> Unit,
    onValidationError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var filterUrlDraft by remember(settings.customFilterListUrl) {
        mutableStateOf(settings.customFilterListUrl)
    }
    var homeUrlDraft by remember(settings.homeUrl) {
        mutableStateOf(settings.homeUrl)
    }
    var backupPassphrase by remember { mutableStateOf("") }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null && backupPassphrase.length >= 6) {
            onExportBackup(uri, backupPassphrase)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && backupPassphrase.isNotEmpty()) {
            onImportBackup(uri, backupPassphrase)
        }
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
                .padding(bottom = 30.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Nexus Settings", style = MaterialTheme.typography.titleMedium)

            // 1. Monochrome Theme & Low-RAM Animation Profile
            Text("Appearance & Battery Profile", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ThemeMode.DARK_SLATE to "Dark Slate",
                    ThemeMode.AMOLED to "Pure AMOLED",
                    ThemeMode.LIGHT to "Light Slate",
                    ThemeMode.SYSTEM to "System",
                ).forEach { (mode, label) ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                        label = { Text(label) },
                    )
                }
            }

            Text("Motion & GPU Degradation", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    AnimationMode.AUTO to "Auto (Low-RAM / Battery Saver)",
                    AnimationMode.FULL to "Smooth",
                    AnimationMode.MINIMAL to "Instant (Zero Motion)",
                ).forEach { (mode, label) ->
                    FilterChip(
                        selected = settings.animationMode == mode,
                        onClick = { onUpdateSettings { it.copy(animationMode = mode) } },
                        label = { Text(label) },
                    )
                }
            }

            HorizontalDivider()

            // 2. Privacy & Network Interception (No DoH / No VPN)
            Text(
                text = "Privacy & Security ($adBlockRuleCount active filter rules)",
                style = MaterialTheme.typography.titleSmall,
            )
            SettingSwitchRow(
                title = "HTTPS-Only Mode",
                subtitle = "Auto-upgrade HTTP to HTTPS and warn explicitly on fallback",
                checked = settings.httpsOnlyMode,
                onChecked = { v -> onUpdateSettings { it.copy(httpsOnlyMode = v) } },
            )
            SettingSwitchRow(
                title = "URL Tracking Cleaner",
                subtitle = "Strip utm_*, fbclid, gclid, msclkid & analytics query tokens",
                checked = settings.stripTrackingParams,
                onChecked = { v -> onUpdateSettings { it.copy(stripTrackingParams = v) } },
            )
            SettingSwitchRow(
                title = "Preview Shortened Links",
                subtitle = "Inspect redirect chain on bit.ly, t.co, tinyurl before opening",
                checked = settings.previewShortenedLinks,
                onChecked = { v -> onUpdateSettings { it.copy(previewShortenedLinks = v) } },
            )
            SettingSwitchRow(
                title = "Network Ad, Tracker & Miner Blocker",
                subtitle = "Bundled + updatable EasyList/hosts request interception",
                checked = settings.globalAdBlockEnabled,
                onChecked = { v -> onUpdateSettings { it.copy(globalAdBlockEnabled = v) } },
            )
            SettingSwitchRow(
                title = "Block Third-Party Cookies",
                subtitle = "Prevent cross-site tracking cookies across domains",
                checked = settings.blockThirdPartyCookies,
                onChecked = { v -> onUpdateSettings { it.copy(blockThirdPartyCookies = v) } },
            )

            OutlinedTextField(
                value = filterUrlDraft,
                onValueChange = { filterUrlDraft = it },
                label = { Text("Custom HTTPS Filter List URL (EasyList / Hosts)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = {
                    if (filterUrlDraft.startsWith("https://", ignoreCase = true)) {
                        onRefreshFilterListUrl(filterUrlDraft.trim())
                    } else {
                        onValidationError("Filter list URL must start with https://")
                    }
                },
            ) {
                Text("Update Filter Rules")
            }

            HorizontalDivider()

            // 3. Background Playback & Media Controls
            Text("Background Media & Picture-in-Picture", style = MaterialTheme.typography.titleSmall)
            SettingSwitchRow(
                title = "Background Audio/Video Playback",
                subtitle = "Survive screen lock & tab switches with MediaSession notification",
                checked = settings.backgroundPlaybackEnabled,
                onChecked = { v -> onUpdateSettings { it.copy(backgroundPlaybackEnabled = v) } },
            )
            SettingSwitchRow(
                title = "Injected HTML5 Media Bridge",
                subtitle = "Sync <video>/<audio> & m.youtube.com track controls with notification",
                checked = settings.mediaBridgeEnabled,
                onChecked = { v -> onUpdateSettings { it.copy(mediaBridgeEnabled = v) } },
            )
            SettingSwitchRow(
                title = "Auto Picture-in-Picture (PiP)",
                subtitle = "Enter floating PiP window when leaving active video",
                checked = settings.autoPipEnabled,
                onChecked = { v -> onUpdateSettings { it.copy(autoPipEnabled = v) } },
            )

            HorizontalDivider()

            // 4. sudantha1/nextplayer Integration
            Text(
                text = "sudantha1/nextplayer Integration (" +
                    (if (isNextPlayerInstalled) "Installed" else "Not Installed") + ")",
                style = MaterialTheme.typography.titleSmall,
            )
            Text("Default Video / Stream Player Policy", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ExternalPlayerPolicy.ASK to "Ask on Stream",
                    ExternalPlayerPolicy.AUTO_NEXT_PLAYER to "Auto Next Player",
                    ExternalPlayerPolicy.WEBVIEW_ONLY to "Built-in WebView",
                ).forEach { (policy, label) ->
                    FilterChip(
                        selected = settings.externalPlayerPolicy == policy,
                        onClick = { onUpdateSettings { it.copy(externalPlayerPolicy = policy) } },
                        label = { Text(label) },
                    )
                }
            }

            Text("Fallback When Next Player Unavailable", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ExternalPlayerFallback.SYSTEM_CHOOSER to "System Chooser",
                    ExternalPlayerFallback.BUILT_IN_WEBVIEW to "Built-in WebView",
                    ExternalPlayerFallback.INSTALL_PROMPT to "GitHub Release Page",
                ).forEach { (fb, label) ->
                    FilterChip(
                        selected = settings.externalPlayerFallback == fb,
                        onClick = { onUpdateSettings { it.copy(externalPlayerFallback = fb) } },
                        label = { Text(label) },
                    )
                }
            }

            SettingSwitchRow(
                title = "Next Player Direct Background Audio Handoff",
                subtitle = "Pass background=true extra so streams start directly in Next Player service",
                checked = settings.nextPlayerBackgroundAudio,
                onChecked = { v -> onUpdateSettings { it.copy(nextPlayerBackgroundAudio = v) } },
            )

            HorizontalDivider()

            // 5. Home Page
            OutlinedTextField(
                value = homeUrlDraft,
                onValueChange = { homeUrlDraft = it },
                label = { Text("Home / New Tab URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = {
                    if (homeUrlDraft.startsWith("https://", true) ||
                        homeUrlDraft.startsWith("http://", true) ||
                        homeUrlDraft == "about:blank"
                    ) {
                        onUpdateSettings { it.copy(homeUrl = homeUrlDraft.trim()) }
                    } else {
                        onValidationError("Home URL must start with https:// or about:blank")
                    }
                },
            ) {
                Text("Save Home URL")
            }

            HorizontalDivider()

            // 6. Encrypted Local JSON Backup / Restore (Atomic file swap)
            Text("Encrypted JSON Backup & Restore", style = MaterialTheme.typography.titleSmall)
            Text(
                text = "AES-256-GCM + PBKDF2-SHA256 encrypted export with atomic staging write + fsync verification.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = backupPassphrase,
                onValueChange = { backupPassphrase = it },
                label = { Text("Encryption Passphrase (min 6 chars)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        if (backupPassphrase.length < 6) {
                            onValidationError("Enter a passphrase of at least 6 characters first")
                        } else {
                            exportLauncher.launch("nexus_backup_${System.currentTimeMillis()}.enc.json")
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Export Backup")
                }
                OutlinedButton(
                    onClick = {
                        if (backupPassphrase.isEmpty()) {
                            onValidationError("Enter the backup passphrase before restoring")
                        } else {
                            importLauncher.launch(arrayOf("application/json", "*/*"))
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Restore Backup")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}
