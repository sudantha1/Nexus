package io.github.sudantha1.nexus.ui.browser

import android.content.Intent
import android.content.res.Configuration
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sudantha1.nexus.core.model.DownloadTask
import io.github.sudantha1.nexus.core.player.NextPlayerIntegration
import io.github.sudantha1.nexus.core.power.OfflineSnapshotManager
import io.github.sudantha1.nexus.core.privacy.UrlGuard
import io.github.sudantha1.nexus.core.webview.ExternalAppPrompt
import io.github.sudantha1.nexus.core.webview.SitePermissionPrompt
import io.github.sudantha1.nexus.ui.sheets.DebugDrawerSheet
import io.github.sudantha1.nexus.ui.sheets.DownloadsSheet
import io.github.sudantha1.nexus.ui.sheets.PowerToolsSheet
import io.github.sudantha1.nexus.ui.sheets.ReaderModeOverlay
import io.github.sudantha1.nexus.ui.sheets.SettingsBackupSheet
import io.github.sudantha1.nexus.ui.sheets.SiteSettingsSheet
import io.github.sudantha1.nexus.ui.sheets.TabSwitcherSheet
import io.github.sudantha1.nexus.ui.theme.LocalPerformanceProfile
import io.github.sudantha1.nexus.ui.theme.NexusIcons
import io.github.sudantha1.nexus.ui.theme.frostedSurface

@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    isInPipMode: Boolean,
    onSetImmersiveBars: (Boolean) -> Unit,
    onEnterPipRequested: () -> Unit,
    onRequestAndroidPermissionsForSite: (SitePermissionPrompt) -> Unit,
    onLaunchExternalIntentSafely: (ExternalAppPrompt) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val configuration = LocalConfiguration.current
    val perf = LocalPerformanceProfile.current

    val isReady by viewModel.isReady.collectAsStateWithLifecycle()
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val customEngines by viewModel.customSearchEngines.collectAsStateWithLifecycle()
    val userScripts by viewModel.userScripts.collectAsStateWithLifecycle()
    val snapshots by viewModel.snapshots.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val mediaState by viewModel.mediaState.collectAsStateWithLifecycle()
    val overlaySheet by viewModel.overlaySheet.collectAsStateWithLifecycle()
    val splitPaneState by viewModel.splitPaneState.collectAsStateWithLifecycle()
    val findInPageState by viewModel.findInPageState.collectAsStateWithLifecycle()
    val readerArticle by viewModel.readerArticle.collectAsStateWithLifecycle()
    val sslWarning by viewModel.sslWarning.collectAsStateWithLifecycle()
    val httpFallbackWarning by viewModel.httpFallbackWarning.collectAsStateWithLifecycle()
    val externalAppPrompt by viewModel.externalAppPrompt.collectAsStateWithLifecycle()
    val sitePermissionPrompt by viewModel.sitePermissionPrompt.collectAsStateWithLifecycle()
    val redirectPreview by viewModel.redirectPreview.collectAsStateWithLifecycle()
    val streamHandoffPrompt by viewModel.streamHandoffPrompt.collectAsStateWithLifecycle()
    val linkContextMenu by viewModel.linkContextMenu.collectAsStateWithLifecycle()
    val consoleLogs by viewModel.consoleLogs.collectAsStateWithLifecycle()
    val totalBlockedCount by viewModel.totalBlockedCount.collectAsStateWithLifecycle()
    val adBlockRuleCount by viewModel.adBlockRuleCount.collectAsStateWithLifecycle()
    val recentBlocked by viewModel.recentBlockedRequests.collectAsStateWithLifecycle()
    val fullscreenCustomView by viewModel.fullscreenCustomView.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val activeTab = remember(tabs, activeTabId) {
        tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeSnackbar()
    }

    val effectiveImmersive = settings.immersiveFullscreen || fullscreenCustomView != null || isInPipMode
    LaunchedEffect(effectiveImmersive) {
        onSetImmersiveBars(effectiveImmersive)
    }

    // Coordinated Back-Stack Handler
    val shouldInterceptBack = fullscreenCustomView != null ||
        readerArticle != null ||
        overlaySheet != OverlaySheet.NONE ||
        findInPageState.isVisible ||
        settings.immersiveFullscreen ||
        activeTab?.canGoBack == true ||
        splitPaneState.isOpen

    BackHandler(enabled = shouldInterceptBack) {
        when {
            fullscreenCustomView != null -> viewModel.exitCustomFullscreenVideo()
            readerArticle != null -> viewModel.closeReaderMode()
            overlaySheet != OverlaySheet.NONE -> viewModel.dismissSheet()
            findInPageState.isVisible -> viewModel.closeFindInPage()
            settings.immersiveFullscreen -> viewModel.updateSettings { it.copy(immersiveFullscreen = false) }
            activeTab?.canGoBack == true -> viewModel.webViewPool.goBackActiveTab()
            splitPaneState.isOpen -> viewModel.closeSplitPane()
        }
    }

    // HTML5 Custom Video Fullscreen Container
    if (fullscreenCustomView != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { ctx -> FrameLayout(ctx) },
                update = { container ->
                    val custom = fullscreenCustomView
                    if (custom != null && custom.parent !== container) {
                        (custom.parent as? ViewGroup)?.removeView(custom)
                        container.removeAllViews()
                        container.addView(
                            custom,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    var pullFraction by remember { mutableFloatStateOf(0f) }
    var leftEdgeSwipePx by remember { mutableFloatStateOf(0f) }
    var rightEdgeSwipePx by remember { mutableFloatStateOf(0f) }

    val isWideScreen = configuration.screenWidthDp >= 600 ||
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val allEngines = remember(customEngines) {
        SearchEngineConfigListCache.merge(customEngines)
    }

    val isCurrentBookmarked = remember(bookmarks, activeTab?.url) {
        activeTab != null && bookmarks.any { it.url == activeTab.url }
    }

    val hasPlayableStream = remember(activeTab, mediaState) {
        val tab = activeTab
        tab != null && (
            !tab.detectedStreamUrl.isNullOrBlank() ||
                (mediaState.tabId == tab.id && mediaState.streamUrl.isNotBlank()) ||
                UrlGuard.isDirectMediaStreamUrl(tab.url)
            )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            if (!isInPipMode) {
                SnackbarHost(hostState = snackbarHostState)
            }
        },
        bottomBar = {
            if (!isInPipMode && !settings.immersiveFullscreen) {
                Column {
                    AnimatedVisibility(
                        visible = findInPageState.isVisible,
                        enter = fadeIn(tween(perf.transitionDurationMs)),
                        exit = fadeOut(tween(perf.transitionDurationMs)),
                    ) {
                        FindInPageBar(
                            state = findInPageState,
                            onQueryChange = viewModel::updateFindQuery,
                            onPrevious = { viewModel.findNextMatch(false) },
                            onNext = { viewModel.findNextMatch(true) },
                            onClose = viewModel::closeFindInPage,
                        )
                    }

                    BottomOmnibar(
                        activeTab = activeTab,
                        tabCount = tabs.size.coerceAtLeast(1),
                        isBookmarked = isCurrentBookmarked,
                        hasPlayableStream = hasPlayableStream,
                        isSplitOpen = splitPaneState.isOpen,
                        isImmersive = settings.immersiveFullscreen,
                        searchEngines = allEngines,
                        onBack = { viewModel.webViewPool.goBackActiveTab() },
                        onForward = { viewModel.webViewPool.goForwardActiveTab() },
                        onReloadOrStop = {
                            if (activeTab?.isLoading == true) {
                                viewModel.webViewPool.stopLoadingActiveTab()
                            } else {
                                viewModel.webViewPool.reloadActiveTab()
                            }
                        },
                        onSubmitInput = viewModel::submitOmnibarInput,
                        onSwipeSwitchTab = viewModel::switchAdjacentTab,
                        onOpenSiteSettings = { viewModel.openSheet(OverlaySheet.SITE_SETTINGS) },
                        onOpenTabSwitcher = { viewModel.openSheet(OverlaySheet.TAB_SWITCHER) },
                        onQuickNewTab = { viewModel.createNewTab() },
                        onBookmarkToggle = viewModel::toggleCurrentPageBookmark,
                        onReaderMode = viewModel::triggerReaderMode,
                        onFindInPage = viewModel::openFindInPage,
                        onSaveOfflineSnapshot = viewModel::saveCurrentPageOfflineSnapshot,
                        onShareCleanedUrl = {
                            val raw = activeTab?.url.orEmpty()
                            if (raw.isNotBlank()) {
                                val cleaned = UrlGuard.cleanTrackingParams(raw)
                                val sendIntent = Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, cleaned)
                                    },
                                    "Share Clean Link",
                                )
                                runCatching { context.startActivity(sendIntent) }
                            }
                        },
                        onOpenNextPlayer = viewModel::triggerNextPlayerForCurrentMedia,
                        onEnterPip = onEnterPipRequested,
                        onToggleSplitPane = {
                            if (splitPaneState.isOpen) viewModel.closeSplitPane()
                            else viewModel.openSplitPane()
                        },
                        onToggleImmersive = {
                            viewModel.updateSettings { it.copy(immersiveFullscreen = !it.immersiveFullscreen) }
                        },
                        onOpenPowerTools = { viewModel.openSheet(OverlaySheet.POWER_TOOLS) },
                        onOpenDownloads = { viewModel.openSheet(OverlaySheet.DOWNLOADS) },
                        onOpenDebugDrawer = { viewModel.openSheet(OverlaySheet.DEBUG_DRAWER) },
                        onOpenSettingsBackup = { viewModel.openSheet(OverlaySheet.SETTINGS_BACKUP) },
                        onPanicWipe = viewModel::executePanicWipe,
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isInPipMode || settings.immersiveFullscreen) {
                        Modifier
                    } else {
                        Modifier
                            .statusBarsPadding()
                            .padding(bottom = innerPadding.calculateBottomPadding())
                    },
                ),
        ) {
            if (isReady) {
                if (splitPaneState.isOpen && isWideScreen) {
                    // Tablet / Landscape Side-by-Side Dual-Pane Split View
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            PrimaryWebViewPane(
                                viewModel = viewModel,
                                activeTab = activeTab,
                                onPullFraction = { pullFraction = it },
                            )
                        }
                        VerticalDivider(color = MaterialTheme.colorScheme.outline)
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            SplitPreviewPane(
                                viewModel = viewModel,
                                state = splitPaneState,
                            )
                        }
                    }
                } else if (splitPaneState.isOpen) {
                    // Portrait Top/Bottom Dual-Pane Split View
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            PrimaryWebViewPane(
                                viewModel = viewModel,
                                activeTab = activeTab,
                                onPullFraction = { pullFraction = it },
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            SplitPreviewPane(
                                viewModel = viewModel,
                                state = splitPaneState,
                            )
                        }
                    }
                } else {
                    PrimaryWebViewPane(
                        viewModel = viewModel,
                        activeTab = activeTab,
                        onPullFraction = { pullFraction = it },
                    )
                }
            }

            // Scroll-Guarded Pull-to-Refresh Monochrome Pill Indicator
            if (pullFraction > 0.05f && !isInPipMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = (14.dp + (pullFraction * 26f).dp))
                        .frostedSurface(CircleShape, elevated = true)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = NexusIcons.Reload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (pullFraction >= 1f) "Release to reload" else "Pull to reload",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }

            // Edge Swipe Back / Forward Gesture Zones
            if (!isInPipMode) {
                // Left edge swipe -> WebView Back
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(16.dp)
                        .fillMaxHeight(0.75f)
                        .pointerInput(activeTab?.canGoBack) {
                            detectHorizontalDragGestures(
                                onDragStart = { leftEdgeSwipePx = 0f },
                                onDragEnd = {
                                    if (leftEdgeSwipePx > 85f && activeTab?.canGoBack == true) {
                                        viewModel.webViewPool.goBackActiveTab()
                                    }
                                    leftEdgeSwipePx = 0f
                                },
                                onDragCancel = { leftEdgeSwipePx = 0f },
                                onHorizontalDrag = { _, delta ->
                                    leftEdgeSwipePx = (leftEdgeSwipePx + delta).coerceAtLeast(0f)
                                },
                            )
                        },
                )

                // Right edge swipe -> WebView Forward
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(16.dp)
                        .fillMaxHeight(0.75f)
                        .pointerInput(activeTab?.canGoForward) {
                            detectHorizontalDragGestures(
                                onDragStart = { rightEdgeSwipePx = 0f },
                                onDragEnd = {
                                    if (rightEdgeSwipePx < -85f && activeTab?.canGoForward == true) {
                                        viewModel.webViewPool.goForwardActiveTab()
                                    }
                                    rightEdgeSwipePx = 0f
                                },
                                onDragCancel = { rightEdgeSwipePx = 0f },
                                onHorizontalDrag = { _, delta ->
                                    rightEdgeSwipePx = (rightEdgeSwipePx + delta).coerceAtMost(0f)
                                },
                            )
                        },
                )

                if (leftEdgeSwipePx > 25f && activeTab?.canGoBack == true) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 12.dp)
                            .frostedSurface(CircleShape, elevated = true)
                            .padding(10.dp),
                    ) {
                        Icon(NexusIcons.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }

                if (rightEdgeSwipePx < -25f && activeTab?.canGoForward == true) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp)
                            .frostedSurface(CircleShape, elevated = true)
                            .padding(10.dp),
                    ) {
                        Icon(NexusIcons.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Floating minimal exit pill when Immersive Reading Fullscreen is active
            if (settings.immersiveFullscreen && !isInPipMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .frostedSurface(CircleShape, elevated = true),
                ) {
                    IconButton(
                        onClick = { viewModel.updateSettings { it.copy(immersiveFullscreen = false) } },
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(NexusIcons.Fullscreen, "Exit Fullscreen", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    // Full-screen Distraction-Free Reader Mode Overlay
    readerArticle?.let { article ->
        ReaderModeOverlay(
            article = article,
            onClose = viewModel::closeReaderMode,
        )
    }

    // Modular Bottom Sheets
    if (!isInPipMode) {
        when (overlaySheet) {
            OverlaySheet.NONE -> {}
            OverlaySheet.TAB_SWITCHER -> {
                TabSwitcherSheet(
                    tabs = tabs,
                    activeTabId = activeTabId,
                    playingMediaTabId = if (mediaState.isPlaying) mediaState.tabId else "",
                    onSelectTab = viewModel::selectTab,
                    onCloseTab = viewModel::closeTab,
                    onNewTab = { viewModel.createNewTab() },
                    onOpenInSplitPane = viewModel::openSplitPane,
                    onCloseAllTabs = viewModel::closeAllTabs,
                    onDismiss = viewModel::dismissSheet,
                )
            }
            OverlaySheet.SITE_SETTINGS -> {
                val url = activeTab?.url.orEmpty()
                val host = UrlGuard.extractNormalizedHost(url).orEmpty()
                val policy = viewModel.sitePolicyForHost(host)
                SiteSettingsSheet(
                    currentUrl = url,
                    host = host,
                    isSecure = activeTab?.isSecure != false,
                    blockedCountOnTab = activeTab?.blockedCount ?: 0,
                    policy = policy,
                    onUpdatePolicy = { updated -> viewModel.updateSitePolicy(updated) },
                    onPreviewRedirects = viewModel::requestShortenerRedirectPreview,
                    onClearOriginStorage = viewModel::clearSiteOriginData,
                    onDismiss = viewModel::dismissSheet,
                )
            }
            OverlaySheet.DOWNLOADS -> {
                DownloadsSheet(
                    tasks = downloads,
                    onPause = viewModel.downloadManager::pauseDownload,
                    onResume = viewModel.downloadManager::resumeDownload,
                    onCancelDelete = viewModel.downloadManager::cancelAndRemoveDownload,
                    onOpenCompleted = { task: DownloadTask ->
                        val openIntent = viewModel.downloadManager.buildOpenCompletedIntent(task)
                        if (openIntent != null) {
                            runCatching { context.startActivity(openIntent) }
                                .onFailure { viewModel.postSnackbar("No app available to open ${task.fileName}") }
                        }
                    },
                    onClearCompleted = viewModel.downloadManager::clearCompleted,
                    onDismiss = viewModel::dismissSheet,
                )
            }
            OverlaySheet.POWER_TOOLS -> {
                PowerToolsSheet(
                    bookmarks = bookmarks,
                    snapshots = snapshots,
                    searchEngines = allEngines,
                    defaultSearchEngineId = settings.defaultSearchEngineId,
                    userScripts = userScripts,
                    onOpenUrl = viewModel::loadUrlInCurrentTab,
                    onDeleteBookmark = { id ->
                        viewModel.repository.removeBookmark(id, tabs, activeTabId)
                    },
                    onOpenSnapshot = viewModel::openOfflineSnapshot,
                    onShareSnapshot = { snap ->
                        OfflineSnapshotManager.buildShareSnapshotIntent(context, snap)?.let { intent ->
                            runCatching { context.startActivity(intent) }
                        }
                    },
                    onDeleteSnapshot = { id ->
                        viewModel.repository.deleteSnapshot(id, tabs, activeTabId)
                    },
                    onSelectDefaultEngine = { id ->
                        viewModel.updateSettings { it.copy(defaultSearchEngineId = id) }
                    },
                    onAddCustomEngine = { engine ->
                        viewModel.repository.upsertCustomSearchEngine(engine, tabs, activeTabId)
                    },
                    onDeleteCustomEngine = { id ->
                        viewModel.repository.deleteCustomSearchEngine(id, tabs, activeTabId)
                    },
                    onSaveUserScriptSource = viewModel::saveUserScriptSource,
                    onToggleUserScript = { script, enabled ->
                        viewModel.repository.upsertUserScript(script.copy(enabled = enabled), tabs, activeTabId)
                    },
                    onDeleteUserScript = { id ->
                        viewModel.repository.deleteUserScript(id, tabs, activeTabId)
                    },
                    onDismiss = viewModel::dismissSheet,
                )
            }
            OverlaySheet.SETTINGS_BACKUP -> {
                val nextPlayerInstalled = remember(context) {
                    NextPlayerIntegration.resolveInstalledNextPlayerPackage(context) != null
                }
                SettingsBackupSheet(
                    settings = settings,
                    adBlockRuleCount = adBlockRuleCount,
                    isNextPlayerInstalled = nextPlayerInstalled,
                    onUpdateSettings = viewModel::updateSettings,
                    onRefreshFilterListUrl = viewModel::refreshRemoteFilterList,
                    onExportBackup = viewModel::exportEncryptedBackupToUri,
                    onImportBackup = viewModel::importEncryptedBackupFromUri,
                    onValidationError = viewModel::postSnackbar,
                    onDismiss = viewModel::dismissSheet,
                )
            }
            OverlaySheet.DEBUG_DRAWER -> {
                val engineInfo = remember { viewModel.inspectWebViewInfo() }
                DebugDrawerSheet(
                    webViewInfo = engineInfo,
                    totalBlockedCount = totalBlockedCount,
                    tabBlockedCount = activeTab?.blockedCount ?: 0,
                    activeRuleCount = adBlockRuleCount,
                    tabCount = tabs.size,
                    consoleLogs = consoleLogs,
                    blockedLog = recentBlocked,
                    onClearConsole = viewModel::clearConsoleLogs,
                    onClearBlockedLog = viewModel.adBlockEngine::clearLogs,
                    onDismiss = viewModel::dismissSheet,
                )
            }
        }

        // Modal Security & Handoff Dialogs
        sslWarning?.let { warning ->
            SslWarningDialog(
                warning = warning,
                onCancelSafe = { viewModel.resolveSslWarning(proceedAnyway = false) },
                onProceedExplicit = { viewModel.resolveSslWarning(proceedAnyway = true) },
            )
        }

        httpFallbackWarning?.let { warning ->
            HttpFallbackWarningDialog(
                warning = warning,
                onCancel = { viewModel.resolveHttpFallbackWarning(allowOnceForSession = false) },
                onAllowSession = { viewModel.resolveHttpFallbackWarning(allowOnceForSession = true) },
            )
        }

        redirectPreview?.let { state ->
            RedirectPreviewDialog(
                state = state,
                onOpenDestination = { cleanUrl ->
                    viewModel.dismissRedirectPreview()
                    viewModel.loadUrlInCurrentTab(cleanUrl)
                },
                onCopyDestination = { cleanUrl ->
                    clipboard.setText(AnnotatedString(cleanUrl))
                    viewModel.dismissRedirectPreview()
                    viewModel.postSnackbar("Copied cleaned destination URL")
                },
                onDismiss = viewModel::dismissRedirectPreview,
            )
        }

        externalAppPrompt?.let { prompt ->
            ExternalAppPromptDialog(
                prompt = prompt,
                onLaunchExternal = {
                    viewModel.dismissExternalAppPrompt()
                    onLaunchExternalIntentSafely(it)
                },
                onOpenFallbackUrl = { fallbackUrl ->
                    viewModel.dismissExternalAppPrompt()
                    viewModel.loadUrlInCurrentTab(fallbackUrl)
                },
                onDismiss = viewModel::dismissExternalAppPrompt,
            )
        }

        sitePermissionPrompt?.let { prompt ->
            SitePermissionPromptDialog(
                prompt = prompt,
                onDecision = { granted, rememberForSite ->
                    if (granted) {
                        onRequestAndroidPermissionsForSite(prompt)
                        viewModel.resolveSitePermissionPrompt(true, rememberForSite)
                    } else {
                        viewModel.resolveSitePermissionPrompt(false, rememberForSite)
                    }
                },
            )
        }

        streamHandoffPrompt?.let { req ->
            StreamHandoffDialog(
                request = req,
                onPlayInNextPlayer = { viewModel.launchNextPlayerForUrl(req.streamUrl, req.mimeType) },
                onDownloadInstead = { viewModel.dismissStreamHandoffPrompt(downloadInstead = true) },
                onCancel = { viewModel.dismissStreamHandoffPrompt(downloadInstead = false) },
            )
        }

        linkContextMenu?.let { linkMenu ->
            LinkContextDialog(
                state = linkMenu,
                onOpenNewTab = { url -> viewModel.createNewTab(url, selectImmediately = true) },
                onOpenBackgroundTab = { url ->
                    viewModel.createNewTab(url, selectImmediately = false)
                    viewModel.postSnackbar("Opened in background tab")
                },
                onOpenSplitPreview = viewModel::openSplitPane,
                onInspectRedirects = viewModel::requestShortenerRedirectPreview,
                onOpenInNextPlayer = { url -> viewModel.launchNextPlayerForUrl(url) },
                onCopyCleanUrl = { url ->
                    clipboard.setText(AnnotatedString(UrlGuard.cleanTrackingParams(url)))
                    viewModel.postSnackbar("Copied clean link")
                },
                onDismiss = viewModel::dismissLinkContextMenu,
            )
        }
    }
}

@Composable
private fun PrimaryWebViewPane(
    viewModel: BrowserViewModel,
    activeTab: io.github.sudantha1.nexus.core.model.BrowserTab?,
    onPullFraction: (Float) -> Unit,
) {
    if (activeTab?.isRendererCrashed == true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .frostedSurface(RoundedCornerShape(20.dp), elevated = true)
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = NexusIcons.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = "Tab Renderer Isolated",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "The WebView rendering process exited due to low memory or a site crash. Nexus isolated the fault without closing your session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                FilledTonalButton(onClick = viewModel::recoverCrashedActiveTab) {
                    Text("Restore Tab")
                }
            }
        }
        return
    }

    AndroidView(
        factory = { ctx ->
            ScrollGuardedRefreshContainer(ctx).apply {
                onPullFractionChanged = onPullFraction
                onRefreshTriggered = { viewModel.webViewPool.reloadActiveTab() }
            }
        },
        update = { container ->
            container.onPullFractionChanged = onPullFraction
            container.onRefreshTriggered = { viewModel.webViewPool.reloadActiveTab() }
            val wv = viewModel.acquirePrimaryWebView(container.context)
            if (wv != null) {
                wv.setOnLongClickListener {
                    val hit = wv.hitTestResult
                    val linkUrl = when (hit.type) {
                        WebView.HitTestResult.SRC_ANCHOR_TYPE,
                        WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE,
                        WebView.HitTestResult.IMAGE_TYPE,
                        -> hit.extra
                        else -> null
                    }
                    if (!linkUrl.isNullOrBlank() &&
                        (linkUrl.startsWith("http://", true) || linkUrl.startsWith("https://", true))
                    ) {
                        viewModel.onWebViewLongPressLink(linkUrl)
                        true
                    } else {
                        false
                    }
                }
                container.attachWebView(wv)
            }
        },
        onRelease = { container ->
            container.removeAllViews()
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun SplitPreviewPane(
    viewModel: BrowserViewModel,
    state: SplitPaneState,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = state.url,
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = viewModel::promoteSplitPaneToNewTab,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(NexusIcons.Add, contentDescription = "Promote to Main Tab", modifier = Modifier.size(17.dp))
            }
            IconButton(
                onClick = viewModel::closeSplitPane,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(NexusIcons.Close, contentDescription = "Close Split Pane", modifier = Modifier.size(17.dp))
            }
        }
        if (state.isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }
        AndroidView(
            factory = { ctx -> FrameLayout(ctx) },
            update = { container ->
                val splitWv = viewModel.acquireSplitWebView(container.context)
                if (container.childCount != 1 || container.getChildAt(0) !== splitWv) {
                    container.removeAllViews()
                    splitWv.detachFromParent()
                    container.addView(
                        splitWv,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                        ),
                    )
                }
            },
            onRelease = { container ->
                container.removeAllViews()
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private object SearchEngineConfigListCache {
    fun merge(
        custom: List<io.github.sudantha1.nexus.core.model.SearchEngineConfig>,
    ): List<io.github.sudantha1.nexus.core.model.SearchEngineConfig> =
        io.github.sudantha1.nexus.core.model.SearchEngineConfig.builtInEngines() + custom
}
