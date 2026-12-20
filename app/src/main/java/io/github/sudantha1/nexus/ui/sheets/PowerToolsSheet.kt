package io.github.sudantha1.nexus.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sudantha1.nexus.core.model.BookmarkItem
import io.github.sudantha1.nexus.core.model.OfflineSnapshot
import io.github.sudantha1.nexus.core.model.SearchEngineConfig
import io.github.sudantha1.nexus.core.model.UserScript
import io.github.sudantha1.nexus.ui.theme.LocalNexusGlass
import io.github.sudantha1.nexus.ui.theme.NexusIcons
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowerToolsSheet(
    bookmarks: List<BookmarkItem>,
    snapshots: List<OfflineSnapshot>,
    searchEngines: List<SearchEngineConfig>,
    defaultSearchEngineId: String,
    userScripts: List<UserScript>,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onOpenSnapshot: (OfflineSnapshot) -> Unit,
    onShareSnapshot: (OfflineSnapshot) -> Unit,
    onDeleteSnapshot: (String) -> Unit,
    onSelectDefaultEngine: (String) -> Unit,
    onAddCustomEngine: (SearchEngineConfig) -> Unit,
    onDeleteCustomEngine: (String) -> Unit,
    onSaveUserScriptSource: (source: String, existingId: String?) -> Unit,
    onToggleUserScript: (UserScript, Boolean) -> Unit,
    onDeleteUserScript: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalNexusGlass.current
    var sectionIndex by rememberSaveable { mutableIntStateOf(0) }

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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "Bookmarks" to 0,
                    "Snapshots" to 1,
                    "!Bangs" to 2,
                    "UserScripts" to 3,
                ).forEach { (title, idx) ->
                    FilterChip(
                        selected = sectionIndex == idx,
                        onClick = { sectionIndex = idx },
                        label = { Text(title, style = MaterialTheme.typography.labelLarge) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (sectionIndex) {
                0 -> BookmarksTab(
                    bookmarks = bookmarks,
                    onOpenUrl = {
                        onOpenUrl(it)
                        onDismiss()
                    },
                    onDeleteBookmark = onDeleteBookmark,
                )
                1 -> SnapshotsTab(
                    snapshots = snapshots,
                    onOpenSnapshot = onOpenSnapshot,
                    onShareSnapshot = onShareSnapshot,
                    onDeleteSnapshot = onDeleteSnapshot,
                )
                2 -> SearchBangsTab(
                    engines = searchEngines,
                    defaultId = defaultSearchEngineId,
                    onSelectDefault = onSelectDefaultEngine,
                    onAddCustom = onAddCustomEngine,
                    onDeleteCustom = onDeleteCustomEngine,
                )
                3 -> UserScriptsTab(
                    scripts = userScripts,
                    onSaveSource = onSaveUserScriptSource,
                    onToggle = onToggleUserScript,
                    onDelete = onDeleteUserScript,
                )
            }
        }
    }
}

@Composable
private fun BookmarksTab(
    bookmarks: List<BookmarkItem>,
    onOpenUrl: (String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
) {
    val glass = LocalNexusGlass.current
    if (bookmarks.isEmpty()) {
        Text(
            text = "No saved bookmarks yet. Tap the bookmark icon in the bottom menu to save a page.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 20.dp),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.heightIn(max = 380.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(bookmarks, key = { it.id }) { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(glass.pillBackground)
                    .border(1.dp, glass.hairlineBorder, RoundedCornerShape(12.dp))
                    .clickable { onOpenUrl(item.url) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        item.url,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onDeleteBookmark(item.id) }, modifier = Modifier.size(32.dp)) {
                    Icon(NexusIcons.Trash, "Remove", Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SnapshotsTab(
    snapshots: List<OfflineSnapshot>,
    onOpenSnapshot: (OfflineSnapshot) -> Unit,
    onShareSnapshot: (OfflineSnapshot) -> Unit,
    onDeleteSnapshot: (String) -> Unit,
) {
    val glass = LocalNexusGlass.current
    if (snapshots.isEmpty()) {
        Text(
            text = "No offline MHTML archives saved yet. Tap the archive icon in the bottom menu to snapshot any page for offline reading.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 20.dp),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.heightIn(max = 380.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(snapshots, key = { it.id }) { snap ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(glass.pillBackground)
                    .border(1.dp, glass.hairlineBorder, RoundedCornerShape(12.dp))
                    .clickable { onOpenSnapshot(snap) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(snap.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${snap.sizeBytes / 1024} KB • ${snap.sourceUrl}",
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onShareSnapshot(snap) }, modifier = Modifier.size(32.dp)) {
                    Icon(NexusIcons.Share, "Share MHTML", Modifier.size(16.dp))
                }
                IconButton(onClick = { onDeleteSnapshot(snap.id) }, modifier = Modifier.size(32.dp)) {
                    Icon(NexusIcons.Trash, "Delete Snapshot", Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SearchBangsTab(
    engines: List<SearchEngineConfig>,
    defaultId: String,
    onSelectDefault: (String) -> Unit,
    onAddCustom: (SearchEngineConfig) -> Unit,
    onDeleteCustom: (String) -> Unit,
) {
    val glass = LocalNexusGlass.current
    var nameDraft by remember { mutableStateOf("") }
    var bangDraft by remember { mutableStateOf("!") }
    var urlDraft by remember { mutableStateOf("https://") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyColumn(
            modifier = Modifier.heightIn(max = 230.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(engines, key = { it.id }) { engine ->
                val isDefault = engine.id == defaultId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isDefault) MaterialTheme.colorScheme.primaryContainer else glass.pillBackground,
                        )
                        .clickable { onSelectDefault(engine.id) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${engine.bang}  •  ${engine.name}" + if (isDefault) " (Default)" else "",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = engine.queryUrlTemplate,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!engine.isBuiltIn) {
                        IconButton(onClick = { onDeleteCustom(engine.id) }, modifier = Modifier.size(30.dp)) {
                            Icon(NexusIcons.Trash, "Remove", Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        Text("Add Custom !Bang Search Engine", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = bangDraft,
                onValueChange = { bangDraft = it },
                label = { Text("!bang") },
                singleLine = true,
                modifier = Modifier.weight(0.6f),
            )
        }
        OutlinedTextField(
            value = urlDraft,
            onValueChange = { urlDraft = it },
            label = { Text("Query URL (%s for search term)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FilledTonalButton(
            onClick = {
                if (nameDraft.isNotBlank() && bangDraft.length >= 2 && urlDraft.startsWith("https://")) {
                    onAddCustom(
                        SearchEngineConfig(
                            id = UUID.randomUUID().toString(),
                            name = nameDraft.trim(),
                            bang = bangDraft.trim(),
                            queryUrlTemplate = urlDraft.trim(),
                            isBuiltIn = false,
                        ),
                    )
                    nameDraft = ""
                    bangDraft = "!"
                    urlDraft = "https://"
                }
            },
        ) {
            Text("Add !Bang Engine")
        }
    }
}

@Composable
private fun UserScriptsTab(
    scripts: List<UserScript>,
    onSaveSource: (String, String?) -> Unit,
    onToggle: (UserScript, Boolean) -> Unit,
    onDelete: (String) -> Unit,
) {
    val glass = LocalNexusGlass.current
    var editingId by remember { mutableStateOf<String?>(null) }
    var isCreating by remember { mutableStateOf(false) }
    var codeDraft by remember {
        mutableStateOf(
            """
            // ==UserScript==
            // @name        Dark Readability Tweaks
            // @match       *://*/*
            // @run-at      document-end
            // ==/UserScript==
            console.debug('Nexus sandboxed userscript active');
            """.trimIndent(),
        )
    }

    if (isCreating) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Sandboxed UserScript Editor (Isolated strict IIFE)",
                style = MaterialTheme.typography.titleSmall,
            )
            OutlinedTextField(
                value = codeDraft,
                onValueChange = { codeDraft = it },
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    textDirection = TextDirection.Ltr,
                ),
                minLines = 7,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        if (codeDraft.isNotBlank()) {
                            onSaveSource(codeDraft, editingId)
                            isCreating = false
                            editingId = null
                        }
                    },
                ) {
                    Text("Save Script")
                }
                OutlinedButton(onClick = {
                    isCreating = false
                    editingId = null
                }) {
                    Text("Cancel")
                }
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (scripts.isEmpty()) {
                Text(
                    text = "No UserScripts installed. Add Tampermonkey-lite scripts with @match, @exclude, and @run-at headers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(scripts, key = { it.id }) { script ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(glass.pillBackground)
                                .border(1.dp, glass.hairlineBorder, RoundedCornerShape(12.dp))
                                .clickable {
                                    editingId = script.id
                                    codeDraft = script.sourceCode
                                    isCreating = true
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(script.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${script.runAt.name} • ${script.matchPatterns.joinToString()}",
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Switch(
                                checked = script.enabled,
                                onCheckedChange = { onToggle(script, it) },
                            )
                            IconButton(onClick = { onDelete(script.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(NexusIcons.Trash, "Delete", Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = {
                    editingId = null
                    isCreating = true
                },
            ) {
                Icon(NexusIcons.Add, null, Modifier.size(17.dp))
                Text("  New UserScript")
            }
        }
    }
}
