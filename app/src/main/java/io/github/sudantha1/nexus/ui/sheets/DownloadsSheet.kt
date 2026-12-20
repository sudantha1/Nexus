package io.github.sudantha1.nexus.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sudantha1.nexus.core.model.DownloadStatus
import io.github.sudantha1.nexus.core.model.DownloadTask
import io.github.sudantha1.nexus.ui.theme.LocalNexusGlass
import io.github.sudantha1.nexus.ui.theme.NexusIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsSheet(
    tasks: List<DownloadTask>,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onCancelDelete: (String) -> Unit,
    onOpenCompleted: (DownloadTask) -> Unit,
    onClearCompleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalNexusGlass.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 26.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Downloads", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Scoped Storage (Downloads/Nexus) • HTTP Range Pause/Resume",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (tasks.any { it.status == DownloadStatus.COMPLETED }) {
                    TextButton(onClick = onClearCompleted) {
                        Text("Clear Done")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (tasks.isEmpty()) {
                Text(
                    text = "No downloads yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tasks, key = { it.id }) { task ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(glass.pillBackground)
                                .border(1.dp, glass.hairlineBorder, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = task.fileName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    when (task.status) {
                                        DownloadStatus.RUNNING, DownloadStatus.QUEUED -> {
                                            IconButton(
                                                onClick = { onPause(task.id) },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(NexusIcons.Pause, "Pause", Modifier.size(17.dp))
                                            }
                                        }
                                        DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                                            IconButton(
                                                onClick = { onResume(task.id) },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(NexusIcons.Play, "Resume", Modifier.size(17.dp))
                                            }
                                        }
                                        DownloadStatus.COMPLETED -> {
                                            TextButton(onClick = { onOpenCompleted(task) }) {
                                                Text("Open")
                                            }
                                        }
                                        DownloadStatus.CANCELED -> {}
                                    }

                                    IconButton(
                                        onClick = { onCancelDelete(task.id) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(NexusIcons.Trash, "Remove", Modifier.size(17.dp))
                                    }
                                }
                            }

                            if (task.status == DownloadStatus.RUNNING || task.status == DownloadStatus.PAUSED) {
                                if (task.totalBytes > 0L) {
                                    val frac = (task.downloadedBytes.toFloat() / task.totalBytes.toFloat())
                                        .coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }

                            val statusLine = buildString {
                                append(task.status.name)
                                append(" • ")
                                append(formatBytes(task.downloadedBytes))
                                if (task.totalBytes > 0L) {
                                    append(" / ")
                                    append(formatBytes(task.totalBytes))
                                }
                                if (task.status == DownloadStatus.RUNNING && task.speedBytesPerSec > 0L) {
                                    append(" • ")
                                    append(formatBytes(task.speedBytesPerSec))
                                    append("/s")
                                }
                                if (!task.errorMessage.isNullOrBlank()) {
                                    append(" • ")
                                    append(task.errorMessage)
                                }
                            }

                            Text(
                                text = statusLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (task.status == DownloadStatus.FAILED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.2f MB", mb)
    return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
}
