package io.github.sudantha1.nexus.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sudantha1.nexus.core.model.BlockedRequestEntry
import io.github.sudantha1.nexus.core.model.ConsoleLogEntry
import io.github.sudantha1.nexus.core.model.ConsoleLogLevel
import io.github.sudantha1.nexus.core.webview.WebViewEngineInfo
import io.github.sudantha1.nexus.ui.theme.LocalNexusGlass
import io.github.sudantha1.nexus.ui.theme.LocalPerformanceProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugDrawerSheet(
    webViewInfo: WebViewEngineInfo,
    totalBlockedCount: Long,
    tabBlockedCount: Int,
    activeRuleCount: Int,
    tabCount: Int,
    consoleLogs: List<ConsoleLogEntry>,
    blockedLog: List<BlockedRequestEntry>,
    onClearConsole: () -> Unit,
    onClearBlockedLog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalNexusGlass.current
    val perf = LocalPerformanceProfile.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var errorsOnly by rememberSaveable { mutableIntStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Nexus Diagnostics & Debug Drawer", style = MaterialTheme.typography.titleMedium)

            // WebView version & engine health card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(glass.pillBackground)
                    .border(1.dp, glass.hairlineBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "WebView Engine: ${webViewInfo.packageName} (${webViewInfo.versionName})",
                    style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Ltr),
                )
                if (webViewInfo.needsUpdateHint) {
                    Text(
                        text = "Update Recommended: System WebView is older than v120. Updating Android System WebView improves security and media codec efficiency.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        text = "Engine status: Up-to-date modern Chromium WebView",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Blocked Requests: $tabBlockedCount tab / $totalBlockedCount session ($activeRuleCount rules)",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "RAM Profile: 1 active WebView ($tabCount total tabs) • Low-RAM=${perf.isLowRamDevice} • PowerSave=${perf.isBatterySaverOn}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text("JS Console (${consoleLogs.size})") },
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text("Blocked Network (${blockedLog.size})") },
                    )
                }

                if (selectedTab == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = errorsOnly == 1,
                            onClick = { errorsOnly = if (errorsOnly == 1) 0 else 1 },
                            label = { Text("Errors", style = MaterialTheme.typography.labelSmall) },
                        )
                        TextButton(onClick = onClearConsole) { Text("Clear") }
                    }
                } else {
                    TextButton(onClick = onClearBlockedLog) { Text("Clear") }
                }
            }

            if (selectedTab == 0) {
                val filtered = if (errorsOnly == 1) {
                    consoleLogs.filter { it.level == ConsoleLogLevel.ERROR || it.level == ConsoleLogLevel.WARNING }
                } else {
                    consoleLogs
                }
                if (filtered.isEmpty()) {
                    Text(
                        text = "No console messages captured.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filtered, key = { it.id }) { log ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(glass.pillBackground)
                                    .padding(10.dp),
                            ) {
                                Column {
                                    Text(
                                        text = "[${log.level.name}] ${log.message}",
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            textDirection = TextDirection.Ltr,
                                        ),
                                        color = when (log.level) {
                                            ConsoleLogLevel.ERROR -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    if (log.sourceId.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "${log.sourceId}:${log.lineNumber}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                textDirection = TextDirection.Ltr,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (blockedLog.isEmpty()) {
                    Text(
                        text = "No blocked tracker/ad requests recorded in current log buffer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(blockedLog, key = { it.id }) { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(glass.pillBackground)
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = "Rule: ${item.matchedRule}  •  Host: ${item.pageHost.ifBlank { "direct" }}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        textDirection = TextDirection.Ltr,
                                    ),
                                )
                                Text(
                                    text = item.requestUrl,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        textDirection = TextDirection.Ltr,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
