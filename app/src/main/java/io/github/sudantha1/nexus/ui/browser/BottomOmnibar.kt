package io.github.sudantha1.nexus.ui.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sudantha1.nexus.core.model.BrowserTab
import io.github.sudantha1.nexus.core.model.SearchEngineConfig
import io.github.sudantha1.nexus.core.privacy.UrlGuard
import io.github.sudantha1.nexus.ui.theme.LocalNexusGlass
import io.github.sudantha1.nexus.ui.theme.NexusIcons
import io.github.sudantha1.nexus.ui.theme.frostedSurface

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BottomOmnibar(
    activeTab: BrowserTab?,
    tabCount: Int,
    isBookmarked: Boolean,
    hasPlayableStream: Boolean,
    isSplitOpen: Boolean,
    isImmersive: Boolean,
    searchEngines: List<SearchEngineConfig>,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onSubmitInput: (String) -> Unit,
    onSwipeSwitchTab: (Int) -> Unit,
    onOpenSiteSettings: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onQuickNewTab: () -> Unit,
    onBookmarkToggle: () -> Unit,
    onReaderMode: () -> Unit,
    onFindInPage: () -> Unit,
    onSaveOfflineSnapshot: () -> Unit,
    onShareCleanedUrl: () -> Unit,
    onOpenNextPlayer: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleSplitPane: () -> Unit,
    onToggleImmersive: () -> Unit,
    onOpenPowerTools: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenDebugDrawer: () -> Unit,
    onOpenSettingsBackup: () -> Unit,
    onPanicWipe: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalNexusGlass.current
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    var isEditing by rememberSaveable { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(activeTab?.url.orEmpty()))
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            val initial = activeTab?.url?.takeUnless { it == "about:blank" }.orEmpty()
            textFieldValue = TextFieldValue(
                text = initial,
                selection = TextRange(0, initial.length),
            )
            focusRequester.requestFocus()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        // Focused !bang quick chips + clipboard helper bar when editing address bar
        if (isEditing) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .frostedSurface(RoundedCornerShape(14.dp), elevated = true)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val clipText = clipboard.getText()?.text?.trim().orEmpty()
                if (clipText.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            isEditing = false
                            focusManager.clearFocus()
                            onSubmitInput(clipText)
                        },
                    ) {
                        Text("Paste & Go", style = MaterialTheme.typography.labelLarge)
                    }
                }
                val currentUrl = activeTab?.url.orEmpty()
                if (currentUrl.startsWith("http", ignoreCase = true)) {
                    TextButton(
                        onClick = {
                            val clean = UrlGuard.cleanTrackingParams(currentUrl)
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(clean))
                            isEditing = false
                            focusManager.clearFocus()
                        },
                    ) {
                        Text("Copy Clean URL", style = MaterialTheme.typography.labelLarge)
                    }
                }
                searchEngines.forEach { engine ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(glass.pillBackground)
                            .clickable {
                                val prefix = "${engine.bang} "
                                val stripped = textFieldValue.text.removePrefix(prefix)
                                val next = "$prefix$stripped"
                                textFieldValue = TextFieldValue(next, TextRange(next.length))
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "${engine.bang} ${engine.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Main frosted bottom bar container
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .frostedSurface(RoundedCornerShape(22.dp)),
        ) {
            if (activeTab?.isLoading == true) {
                LinearProgressIndicator(
                    progress = { (activeTab.progress.coerceIn(5, 98)) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isEditing) {
                    IconButton(
                        onClick = onBack,
                        enabled = activeTab?.canGoBack == true,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = NexusIcons.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(
                        onClick = onForward,
                        enabled = activeTab?.canGoForward == true,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = NexusIcons.ArrowForward,
                            contentDescription = "Forward",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                // Omnibar Pill (supports horizontal swipe to switch tabs when not editing)
                var dragAccumPx by remember { mutableFloatStateOf(0f) }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(glass.pillBackground)
                        .border(1.dp, glass.hairlineBorder, RoundedCornerShape(14.dp))
                        .pointerInput(isEditing, tabCount) {
                            if (!isEditing && tabCount > 1) {
                                detectHorizontalDragGestures(
                                    onDragStart = { dragAccumPx = 0f },
                                    onDragEnd = {
                                        if (dragAccumPx > 90f) {
                                            onSwipeSwitchTab(-1)
                                        } else if (dragAccumPx < -90f) {
                                            onSwipeSwitchTab(1)
                                        }
                                        dragAccumPx = 0f
                                    },
                                    onHorizontalDrag = { _, dragAmount ->
                                        dragAccumPx += dragAmount
                                    },
                                )
                            }
                        }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isEditing) {
                        Icon(
                            imageVector = NexusIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(start = 4.dp, end = 6.dp)
                                .size(16.dp),
                        )
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = { textFieldValue = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                textDirection = if (textFieldValue.text.contains("://") ||
                                    ('.' in textFieldValue.text && ' ' !in textFieldValue.text)
                                ) {
                                    TextDirection.Ltr
                                } else {
                                    TextDirection.Content
                                },
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go,
                                autoCorrectEnabled = false,
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    val submitted = textFieldValue.text.trim()
                                    isEditing = false
                                    focusManager.clearFocus()
                                    if (submitted.isNotEmpty()) {
                                        onSubmitInput(submitted)
                                    }
                                },
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(focusRequester),
                        )
                        if (textFieldValue.text.isNotEmpty()) {
                            IconButton(
                                onClick = { textFieldValue = TextFieldValue("") },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = NexusIcons.Close,
                                    contentDescription = "Clear input",
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        } else {
                            TextButton(
                                onClick = {
                                    isEditing = false
                                    focusManager.clearFocus()
                                },
                            ) {
                                Text("Cancel", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else {
                        // Site Security & Domain Settings button
                        IconButton(
                            onClick = onOpenSiteSettings,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = if (activeTab?.isSecure != false) {
                                    NexusIcons.ShieldLock
                                } else {
                                    NexusIcons.Warning
                                },
                                contentDescription = "Site Privacy & Permissions",
                                tint = if (activeTab?.isSecure != false) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        val displayLabel = remember(activeTab?.url, activeTab?.title) {
                            val raw = activeTab?.url.orEmpty()
                            when {
                                raw.isBlank() || raw == "about:blank" -> "Search or enter address (!bangs)"
                                raw.startsWith("file://") -> "Offline Snapshot • ${activeTab?.title.orEmpty()}"
                                else -> UrlGuard.extractNormalizedHost(raw) ?: raw
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { isEditing = true }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = displayLabel,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textDirection = TextDirection.Ltr,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if ((activeTab?.blockedCount ?: 0) > 0) {
                            Text(
                                text = "${activeTab?.blockedCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                        }

                        IconButton(
                            onClick = onReloadOrStop,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = if (activeTab?.isLoading == true) {
                                    NexusIcons.Close
                                } else {
                                    NexusIcons.Reload
                                },
                                contentDescription = if (activeTab?.isLoading == true) "Stop" else "Reload",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                if (!isEditing) {
                    // Quick one-tap NextPlayer handoff button whenever media stream is detected
                    if (hasPlayableStream) {
                        IconButton(
                            onClick = onOpenNextPlayer,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = NexusIcons.ExternalPlayer,
                                contentDescription = "Play in Next Player",
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }

                    // Tab Switcher Counter Pill (Tap = Tab Switcher, Long-Press = Quick New Tab)
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = 1.4.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .combinedClickable(
                                onClick = onOpenTabSwitcher,
                                onLongClick = onQuickNewTab,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (tabCount > 99) "99" else tabCount.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    // Overflow Menu
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = NexusIcons.MoreVert,
                                contentDescription = "Browser Menu",
                                modifier = Modifier.size(19.dp),
                            )
                        }

                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            modifier = Modifier.background(MaterialTheme.colorScheme.surface),
                        ) {
                            // Top ergonomic quick-action icon row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                IconButton(onClick = {
                                    menuExpanded = false
                                    onBookmarkToggle()
                                }) {
                                    Icon(
                                        imageVector = if (isBookmarked) NexusIcons.BookmarkFilled else NexusIcons.Bookmark,
                                        contentDescription = "Bookmark",
                                    )
                                }
                                IconButton(onClick = {
                                    menuExpanded = false
                                    onReaderMode()
                                }) {
                                    Icon(NexusIcons.Reader, contentDescription = "Reader Mode")
                                }
                                IconButton(onClick = {
                                    menuExpanded = false
                                    onFindInPage()
                                }) {
                                    Icon(NexusIcons.Search, contentDescription = "Find in Page")
                                }
                                IconButton(onClick = {
                                    menuExpanded = false
                                    onSaveOfflineSnapshot()
                                }) {
                                    Icon(NexusIcons.Archive, contentDescription = "Save Offline Snapshot")
                                }
                                IconButton(onClick = {
                                    menuExpanded = false
                                    onShareCleanedUrl()
                                }) {
                                    Icon(NexusIcons.Share, contentDescription = "Share Clean Link")
                                }
                            }

                            HorizontalDivider()

                            DropdownMenuItem(
                                text = { Text("Open Stream in Next Player") },
                                leadingIcon = { Icon(NexusIcons.ExternalPlayer, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenNextPlayer()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Picture-in-Picture (PiP)") },
                                leadingIcon = { Icon(NexusIcons.Pip, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onEnterPip()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (isSplitOpen) "Close Split Pane" else "Dual-Pane Split View") },
                                leadingIcon = { Icon(NexusIcons.SplitPane, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onToggleSplitPane()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (isImmersive) "Exit Immersive Fullscreen" else "Immersive Fullscreen") },
                                leadingIcon = { Icon(NexusIcons.Fullscreen, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onToggleImmersive()
                                },
                            )

                            HorizontalDivider()

                            DropdownMenuItem(
                                text = { Text("Bookmarks, !Bangs & UserScripts") },
                                leadingIcon = { Icon(NexusIcons.Bookmark, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenPowerTools()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Downloads") },
                                leadingIcon = { Icon(NexusIcons.Download, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenDownloads()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Debug Drawer") },
                                leadingIcon = { Icon(NexusIcons.Terminal, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenDebugDrawer()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Settings & Encrypted Backup") },
                                leadingIcon = { Icon(NexusIcons.Settings, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenSettingsBackup()
                                },
                            )

                            HorizontalDivider()

                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "Panic / Wipe All Session Data",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = NexusIcons.PanicWipe,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onPanicWipe()
                                },
                            )
                        }
                    }
                } else {
                    TextButton(
                        onClick = {
                            val submitted = textFieldValue.text.trim()
                            isEditing = false
                            focusManager.clearFocus()
                            if (submitted.isNotEmpty()) {
                                onSubmitInput(submitted)
                            }
                        },
                    ) {
                        Text("Go")
                    }
                }
            }
        }
    }
}
