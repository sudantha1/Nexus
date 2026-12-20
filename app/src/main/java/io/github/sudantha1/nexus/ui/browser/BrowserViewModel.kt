package io.github.sudantha1.nexus.ui.browser

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.sudantha1.nexus.core.download.NexusDownloadManager
import io.github.sudantha1.nexus.core.media.MediaCommand
import io.github.sudantha1.nexus.core.media.NexusMediaController
import io.github.sudantha1.nexus.core.model.BlockedRequestEntry
import io.github.sudantha1.nexus.core.model.BookmarkItem
import io.github.sudantha1.nexus.core.model.BrowserSettings
import io.github.sudantha1.nexus.core.model.BrowserTab
import io.github.sudantha1.nexus.core.model.ConsoleLogEntry
import io.github.sudantha1.nexus.core.model.DownloadTask
import io.github.sudantha1.nexus.core.model.ExternalPlayerPolicy
import io.github.sudantha1.nexus.core.model.MediaSessionState
import io.github.sudantha1.nexus.core.model.OfflineSnapshot
import io.github.sudantha1.nexus.core.model.ReaderArticle
import io.github.sudantha1.nexus.core.model.RedirectPreviewResult
import io.github.sudantha1.nexus.core.model.SearchEngineConfig
import io.github.sudantha1.nexus.core.model.SitePolicy
import io.github.sudantha1.nexus.core.model.TriStatePermission
import io.github.sudantha1.nexus.core.model.UserScript
import io.github.sudantha1.nexus.core.player.NextPlayerPlaybackResult
import io.github.sudantha1.nexus.core.player.NextPlayerRequest
import io.github.sudantha1.nexus.core.power.OfflineSnapshotManager
import io.github.sudantha1.nexus.core.power.UserScriptEngine
import io.github.sudantha1.nexus.core.privacy.AdBlockEngine
import io.github.sudantha1.nexus.core.privacy.PanicWiper
import io.github.sudantha1.nexus.core.privacy.UrlGuard
import io.github.sudantha1.nexus.core.security.EncryptedBackupManager
import io.github.sudantha1.nexus.core.storage.BrowserRepository
import io.github.sudantha1.nexus.core.webview.ExternalAppPrompt
import io.github.sudantha1.nexus.core.webview.HttpFallbackWarning
import io.github.sudantha1.nexus.core.webview.NexusWebView
import io.github.sudantha1.nexus.core.webview.SitePermissionPrompt
import io.github.sudantha1.nexus.core.webview.SslCertificateWarning
import io.github.sudantha1.nexus.core.webview.WebViewEngineInfo
import io.github.sudantha1.nexus.core.webview.WebViewPoolCallbacks
import io.github.sudantha1.nexus.core.webview.WebViewPoolManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

enum class OverlaySheet {
    NONE,
    TAB_SWITCHER,
    SITE_SETTINGS,
    DOWNLOADS,
    POWER_TOOLS,
    SETTINGS_BACKUP,
    DEBUG_DRAWER,
}

@Immutable
data class SplitPaneState(
    val isOpen: Boolean = false,
    val url: String = BrowserTab.DEFAULT_HOME_URL,
    val title: String = "Split Preview",
    val isLoading: Boolean = false,
)

@Immutable
data class FindInPageState(
    val isVisible: Boolean = false,
    val query: String = "",
    val activeOrdinal: Int = 0,
    val totalMatches: Int = 0,
)

@Immutable
data class RedirectPreviewDialogState(
    val isLoading: Boolean = true,
    val targetUrl: String,
    val result: RedirectPreviewResult? = null,
)

@Immutable
data class LinkContextMenuState(
    val url: String,
    val isMediaStream: Boolean,
)

@Stable
class BrowserViewModel(application: Application) : AndroidViewModel(application), WebViewPoolCallbacks {

    private val appCtx: Context
        get() = getApplication<Application>().applicationContext

    val adBlockEngine = AdBlockEngine()
    val repository = BrowserRepository(application.applicationContext, viewModelScope)
    val downloadManager = NexusDownloadManager(application.applicationContext, viewModelScope)
    val webViewPool = WebViewPoolManager(application.applicationContext, adBlockEngine, this)

    private val _tabs = MutableStateFlow<List<BrowserTab>>(emptyList())
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow("")
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    val settings: StateFlow<BrowserSettings> = repository.settings
    val bookmarks: StateFlow<List<BookmarkItem>> = repository.bookmarks
    val sitePolicies: StateFlow<Map<String, SitePolicy>> = repository.sitePolicies
    val customSearchEngines: StateFlow<List<SearchEngineConfig>> = repository.customSearchEngines
    val userScripts: StateFlow<List<UserScript>> = repository.userScripts
    val snapshots: StateFlow<List<OfflineSnapshot>> = repository.snapshots
    val downloads: StateFlow<List<DownloadTask>> = downloadManager.tasks
    val mediaState: StateFlow<MediaSessionState> = NexusMediaController.state
    val totalBlockedCount: StateFlow<Long> = adBlockEngine.totalBlockedCount
    val adBlockRuleCount: StateFlow<Int> = adBlockEngine.ruleCount
    val recentBlockedRequests: StateFlow<List<BlockedRequestEntry>> = adBlockEngine.recentBlocked

    private val _overlaySheet = MutableStateFlow(OverlaySheet.NONE)
    val overlaySheet: StateFlow<OverlaySheet> = _overlaySheet.asStateFlow()

    private val _splitPaneState = MutableStateFlow(SplitPaneState())
    val splitPaneState: StateFlow<SplitPaneState> = _splitPaneState.asStateFlow()

    private val _findInPageState = MutableStateFlow(FindInPageState())
    val findInPageState: StateFlow<FindInPageState> = _findInPageState.asStateFlow()

    private val _readerArticle = MutableStateFlow<ReaderArticle?>(null)
    val readerArticle: StateFlow<ReaderArticle?> = _readerArticle.asStateFlow()

    private val _sslWarning = MutableStateFlow<SslCertificateWarning?>(null)
    val sslWarning: StateFlow<SslCertificateWarning?> = _sslWarning.asStateFlow()

    private val _httpFallbackWarning = MutableStateFlow<HttpFallbackWarning?>(null)
    val httpFallbackWarning: StateFlow<HttpFallbackWarning?> = _httpFallbackWarning.asStateFlow()

    private val _externalAppPrompt = MutableStateFlow<ExternalAppPrompt?>(null)
    val externalAppPrompt: StateFlow<ExternalAppPrompt?> = _externalAppPrompt.asStateFlow()

    private val _sitePermissionPrompt = MutableStateFlow<SitePermissionPrompt?>(null)
    val sitePermissionPrompt: StateFlow<SitePermissionPrompt?> = _sitePermissionPrompt.asStateFlow()

    private val _redirectPreview = MutableStateFlow<RedirectPreviewDialogState?>(null)
    val redirectPreview: StateFlow<RedirectPreviewDialogState?> = _redirectPreview.asStateFlow()

    private val _streamHandoffPrompt = MutableStateFlow<NextPlayerRequest?>(null)
    val streamHandoffPrompt: StateFlow<NextPlayerRequest?> = _streamHandoffPrompt.asStateFlow()

    private val _linkContextMenu = MutableStateFlow<LinkContextMenuState?>(null)
    val linkContextMenu: StateFlow<LinkContextMenuState?> = _linkContextMenu.asStateFlow()

    private val _consoleLogs = MutableStateFlow<List<ConsoleLogEntry>>(emptyList())
    val consoleLogs: StateFlow<List<ConsoleLogEntry>> = _consoleLogs.asStateFlow()

    private val _fullscreenCustomView = MutableStateFlow<View?>(null)
    val fullscreenCustomView: StateFlow<View?> = _fullscreenCustomView.asStateFlow()
    private var fullscreenExitCallback: WebChromeClient.CustomViewCallback? = null

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _nextPlayerLaunchEvents = MutableSharedFlow<NextPlayerRequest>(extraBufferCapacity = 4)
    val nextPlayerLaunchEvents: SharedFlow<NextPlayerRequest> = _nextPlayerLaunchEvents.asSharedFlow()

    private var pendingIncomingExternalUrl: String? = null

    init {
        NexusMediaController.init(appCtx)

        viewModelScope.launch {
            adBlockEngine.initialize(appCtx)
        }

        viewModelScope.launch {
            val (loadedTabs, initialActiveId) = repository.loadInitialTabs()
            _tabs.value = loadedTabs
            _activeTabId.value = initialActiveId
            _isReady.value = true

            pendingIncomingExternalUrl?.let { extUrl ->
                pendingIncomingExternalUrl = null
                openExternalIncomingUrl(extUrl)
            }
        }

        viewModelScope.launch {
            NexusMediaController.commands.collectLatest { (targetTabId, command) ->
                webViewPool.executeMediaCommand(targetTabId, command)
            }
        }
    }

    fun activeTab(): BrowserTab? {
        val id = _activeTabId.value
        return _tabs.value.firstOrNull { it.id == id } ?: _tabs.value.firstOrNull()
    }

    fun openExternalIncomingUrl(rawInput: String) {
        if (!_isReady.value) {
            pendingIncomingExternalUrl = rawInput
            return
        }
        val resolved = resolveUserOmnibarInput(rawInput)
        createNewTab(resolved, selectImmediately = true)
    }

    fun resolveUserOmnibarInput(rawInput: String): String {
        val currentSettings = settings.value
        return UrlGuard.resolveInputToUrl(
            rawInput = rawInput,
            searchEngines = repository.allSearchEngines(),
            defaultEngineId = currentSettings.defaultSearchEngineId,
            httpsOnlyEnabled = currentSettings.httpsOnlyMode,
            stripTracking = currentSettings.stripTrackingParams,
            allowedCleartextHosts = webViewPool.allowedCleartextHosts(),
        )
    }

    fun submitOmnibarInput(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        if (settings.value.previewShortenedLinks &&
            (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) &&
            UrlGuard.isShortenerUrl(trimmed)
        ) {
            requestShortenerRedirectPreview(trimmed)
            return
        }

        val targetUrl = resolveUserOmnibarInput(trimmed)
        loadUrlInCurrentTab(targetUrl)
    }

    fun loadUrlInCurrentTab(url: String) {
        val current = activeTab() ?: run {
            createNewTab(url, selectImmediately = true)
            return
        }
        updateTabById(current.id) {
            it.copy(url = url, isRendererCrashed = false, isHibernated = false)
        }
        webViewPool.loadUrlInActiveTab(url)
        repository.persistTabs(_tabs.value, _activeTabId.value)
    }

    fun createNewTab(url: String = settings.value.homeUrl, selectImmediately: Boolean = true) {
        val newTab = BrowserTab(
            id = UUID.randomUUID().toString(),
            url = url,
            title = "New Tab",
            lastActiveEpochMs = System.currentTimeMillis(),
            isHibernated = !selectImmediately,
        )
        _tabs.update { prev ->
            prev.map { if (selectImmediately) it.copy(isHibernated = true) else it } + newTab
        }
        if (selectImmediately) {
            _activeTabId.value = newTab.id
        }
        repository.persistTabs(_tabs.value, _activeTabId.value)
    }

    fun selectTab(tabId: String) {
        if (_activeTabId.value == tabId) return
        val exists = _tabs.value.any { it.id == tabId }
        if (!exists) return
        val prevId = _activeTabId.value
        _tabs.update { list ->
            list.map { tab ->
                when (tab.id) {
                    prevId -> tab.copy(isHibernated = true)
                    tabId -> tab.copy(isHibernated = false, lastActiveEpochMs = System.currentTimeMillis())
                    else -> tab
                }
            }
        }
        _activeTabId.value = tabId
        closeFindInPage()
        repository.persistTabs(_tabs.value, _activeTabId.value)
    }

    /**
     * Horizontal swipe on bottom address bar switches smoothly to adjacent tabs.
     */
    fun switchAdjacentTab(directionDelta: Int) {
        val list = _tabs.value
        if (list.size <= 1) return
        val currentIndex = list.indexOfFirst { it.id == _activeTabId.value }.coerceAtLeast(0)
        val nextIndex = (currentIndex + directionDelta).mod(list.size)
        selectTab(list[nextIndex].id)
    }

    fun closeTab(tabId: String) {
        NexusMediaController.clearForTab(appCtx, tabId)
        webViewPool.onTabClosed(tabId)
        repository.deleteTabWebViewBundle(tabId)

        val currentList = _tabs.value
        val closedIdx = currentList.indexOfFirst { it.id == tabId }
        val remaining = currentList.filterNot { it.id == tabId }

        if (remaining.isEmpty()) {
            val fresh = BrowserTab(
                id = UUID.randomUUID().toString(),
                url = settings.value.homeUrl,
                title = "New Tab",
                lastActiveEpochMs = System.currentTimeMillis(),
            )
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val fallbackIdx = (closedIdx - 1).coerceIn(0, remaining.lastIndex)
                _activeTabId.value = remaining[fallbackIdx].id
            }
        }
        repository.persistTabs(_tabs.value, _activeTabId.value)
    }

    fun closeAllTabs() {
        _tabs.value.forEach { tab ->
            NexusMediaController.clearForTab(appCtx, tab.id)
            repository.deleteTabWebViewBundle(tab.id)
        }
        webViewPool.destroyAll()
        val fresh = BrowserTab(
            id = UUID.randomUUID().toString(),
            url = settings.value.homeUrl,
            title = "New Tab",
            lastActiveEpochMs = System.currentTimeMillis(),
        )
        _tabs.value = listOf(fresh)
        _activeTabId.value = fresh.id
        repository.persistTabs(_tabs.value, _activeTabId.value)
    }

    fun recoverCrashedActiveTab() {
        val current = activeTab() ?: return
        updateTabById(current.id) { it.copy(isRendererCrashed = false) }
    }

    // Split / Dual-Pane Preview
    fun openSplitPane(url: String = activeTab()?.url ?: settings.value.homeUrl) {
        val cleaned = if (settings.value.stripTrackingParams) UrlGuard.cleanTrackingParams(url) else url
        _splitPaneState.value = SplitPaneState(
            isOpen = true,
            url = cleaned,
            title = UrlGuard.extractNormalizedHost(cleaned) ?: "Split Preview",
            isLoading = true,
        )
    }

    fun closeSplitPane() {
        webViewPool.releaseSplitPreviewWebView()
        _splitPaneState.value = SplitPaneState(isOpen = false)
    }

    fun promoteSplitPaneToNewTab() {
        val splitUrl = _splitPaneState.value.url
        closeSplitPane()
        createNewTab(splitUrl, selectImmediately = true)
    }

    // Overlay sheets & drawers
    fun openSheet(sheet: OverlaySheet) {
        _overlaySheet.value = sheet
    }

    fun dismissSheet() {
        _overlaySheet.value = OverlaySheet.NONE
    }

    // Find-in-page
    fun openFindInPage() {
        _overlaySheet.value = OverlaySheet.NONE
        _findInPageState.value = FindInPageState(isVisible = true)
    }

    fun updateFindQuery(query: String) {
        _findInPageState.update { it.copy(query = query) }
        webViewPool.findInPage(query)
    }

    fun findNextMatch(forward: Boolean) {
        webViewPool.findNext(forward)
    }

    fun closeFindInPage() {
        if (_findInPageState.value.isVisible) {
            webViewPool.clearFindInPage()
            _findInPageState.value = FindInPageState(isVisible = false)
        }
    }

    // Reader Mode
    fun triggerReaderMode() {
        _overlaySheet.value = OverlaySheet.NONE
        webViewPool.extractReaderMode()
    }

    fun closeReaderMode() {
        _readerArticle.value = null
    }

    // Offline MHTML Snapshots
    fun saveCurrentPageOfflineSnapshot() {
        val tab = activeTab() ?: return
        val targetFile = OfflineSnapshotManager.prepareSnapshotTargetFile(appCtx, tab.title)
        webViewPool.saveMhtmlArchive(targetFile.absolutePath) { savedPath ->
            if (savedPath != null) {
                val record = OfflineSnapshotManager.buildSnapshotRecord(
                    title = tab.title,
                    sourceUrl = tab.url,
                    savedFilePath = savedPath,
                )
                if (record != null) {
                    repository.addSnapshot(record, _tabs.value, _activeTabId.value)
                    postSnackbar("Offline MHTML snapshot saved")
                } else {
                    postSnackbar("Unable to save offline snapshot")
                }
            } else {
                postSnackbar("Unable to save offline snapshot")
            }
        }
    }

    fun openOfflineSnapshot(snapshot: OfflineSnapshot) {
        _overlaySheet.value = OverlaySheet.NONE
        createNewTab(OfflineSnapshotManager.toWebViewFileUrl(snapshot), selectImmediately = true)
    }

    // Long-press link menu
    fun onWebViewLongPressLink(url: String) {
        val cleaned = if (settings.value.stripTrackingParams) UrlGuard.cleanTrackingParams(url) else url
        _linkContextMenu.value = LinkContextMenuState(
            url = cleaned,
            isMediaStream = UrlGuard.isDirectMediaStreamUrl(cleaned),
        )
    }

    fun dismissLinkContextMenu() {
        _linkContextMenu.value = null
    }

    // Redirect / Shortener Safe Preview
    fun requestShortenerRedirectPreview(url: String) {
        _redirectPreview.value = RedirectPreviewDialogState(isLoading = true, targetUrl = url)
        viewModelScope.launch {
            val preview = UrlGuard.previewRedirects(
                startUrl = url,
                stripTracking = settings.value.stripTrackingParams,
            )
            _redirectPreview.value = RedirectPreviewDialogState(
                isLoading = false,
                targetUrl = url,
                result = preview,
            )
        }
    }

    fun dismissRedirectPreview() {
        _redirectPreview.value = null
    }

    // Settings, Site Policies, Bookmarks, !bangs, UserScripts
    fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        repository.updateSettings(transform, _tabs.value, _activeTabId.value)
        webViewPool.getActivePrimaryWebView()?.let { view ->
            view.keepAliveInBackground = repository.settings.value.backgroundPlaybackEnabled
        }
    }

    fun updateSitePolicy(policy: SitePolicy, reloadAfter: Boolean = true) {
        repository.upsertSitePolicy(policy, _tabs.value, _activeTabId.value)
        if (reloadAfter) {
            webViewPool.reloadActiveTab()
        }
    }

    fun clearSiteOriginData(host: String) {
        viewModelScope.launch {
            PanicWiper.clearOriginStorage(host)
            repository.removeSitePolicy(host, _tabs.value, _activeTabId.value)
            webViewPool.reloadActiveTab()
            postSnackbar("Cleared storage and permissions for $host")
        }
    }

    fun toggleCurrentPageBookmark() {
        val tab = activeTab() ?: return
        val added = repository.toggleBookmark(tab.title, tab.url, _tabs.value, _activeTabId.value)
        postSnackbar(if (added) "Bookmark saved" else "Bookmark removed")
    }

    fun saveUserScriptSource(sourceCode: String, existingId: String? = null) {
        val parsed = UserScriptEngine.parseFromSource(sourceCode, existingId)
        repository.upsertUserScript(parsed, _tabs.value, _activeTabId.value)
        postSnackbar("Saved UserScript: ${parsed.name}")
    }

    fun refreshRemoteFilterList(url: String) {
        updateSettings { it.copy(customFilterListUrl = url) }
        viewModelScope.launch {
            val res = adBlockEngine.updateFromRemoteHttpsUrl(appCtx, url)
            res.fold(
                onSuccess = { count -> postSnackbar("Updated filter list ($count rules active)") },
                onFailure = { err -> postSnackbar("Filter update failed: ${err.message}") },
            )
        }
    }

    // One-Tap Panic / Wipe
    fun executePanicWipe() {
        _overlaySheet.value = OverlaySheet.NONE
        _readerArticle.value = null
        closeFindInPage()
        closeSplitPane()
        viewModelScope.launch {
            PanicWiper.executePanicWipe(appCtx) {
                webViewPool.destroyAll()
                val blankTab = BrowserTab(
                    id = UUID.randomUUID().toString(),
                    url = "about:blank",
                    title = "Session Cleared",
                    lastActiveEpochMs = System.currentTimeMillis(),
                )
                _tabs.value = listOf(blankTab)
                _activeTabId.value = blankTab.id
                repository.persistTabs(_tabs.value, _activeTabId.value)
            }
            _consoleLogs.value = emptyList()
            adBlockEngine.clearLogs()
            postSnackbar("Panic wipe complete: tabs, cache, cookies & WebView storage cleared")
        }
    }

    // Encrypted JSON Backup / Restore (Atomic swap)
    fun exportEncryptedBackupToUri(destinationUri: Uri, passphrase: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val payload = repository.buildBackupPayload()
                    val stagingDir = File(appCtx.cacheDir, "exports").apply { mkdirs() }
                    EncryptedBackupManager.exportToSafUriAtomically(
                        contentResolver = appCtx.contentResolver,
                        stagingDir = stagingDir,
                        destinationUri = destinationUri,
                        payload = payload,
                        passphrase = passphrase,
                    )
                }
            }
            result.fold(
                onSuccess = { postSnackbar("Encrypted AES-256-GCM backup exported & verified") },
                onFailure = { err -> postSnackbar("Backup failed: ${err.message}") },
            )
        }
    }

    fun importEncryptedBackupFromUri(sourceUri: Uri, passphrase: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    EncryptedBackupManager.importFromSafUri(
                        contentResolver = appCtx.contentResolver,
                        sourceUri = sourceUri,
                        passphrase = passphrase,
                    )
                }
            }
            result.fold(
                onSuccess = { payload ->
                    repository.applyBackupPayload(payload, _tabs.value, _activeTabId.value)
                    postSnackbar("Backup restored (${payload.bookmarks.size} bookmarks, ${payload.userScripts.size} scripts)")
                },
                onFailure = { err ->
                    postSnackbar("Restore failed (check passphrase): ${err.message}")
                },
            )
        }
    }

    // NextPlayer Handoff
    fun triggerNextPlayerForCurrentMedia() {
        val tab = activeTab() ?: return
        val media = mediaState.value
        val candidateUrl = when {
            media.streamUrl.isNotBlank() && media.tabId == tab.id -> media.streamUrl
            !tab.detectedStreamUrl.isNullOrBlank() -> tab.detectedStreamUrl
            UrlGuard.isDirectMediaStreamUrl(tab.url) -> tab.url
            else -> null
        } ?: run {
            postSnackbar("No direct video/stream URL detected on this page")
            return
        }

        val ua = webViewPool.getActivePrimaryWebView()?.settings?.userAgentString.orEmpty()
        val cookies = runCatching { CookieManager.getInstance().getCookie(tab.url).orEmpty() }.getOrDefault("")
        val posMs = if (media.tabId == tab.id) media.positionMs else 0L

        // Pause WebView playback before handing off to NextPlayer
        if (media.isPlaying) {
            NexusMediaController.dispatchCommand(MediaCommand.Pause)
        }

        val request = NextPlayerRequest(
            streamUrl = candidateUrl,
            mimeType = UrlGuard.inferMediaMimeType(candidateUrl),
            title = media.title.ifBlank { tab.title },
            positionMs = posMs,
            userAgent = ua,
            referer = tab.url,
            cookies = cookies,
            backgroundPlay = settings.value.nextPlayerBackgroundAudio,
        )
        _nextPlayerLaunchEvents.tryEmit(request)
    }

    fun launchNextPlayerForUrl(url: String, mimeType: String? = null) {
        val tab = activeTab()
        val ua = webViewPool.getActivePrimaryWebView()?.settings?.userAgentString.orEmpty()
        val pageUrl = tab?.url.orEmpty()
        val cookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
        val req = NextPlayerRequest(
            streamUrl = url,
            mimeType = mimeType,
            title = tab?.title.orEmpty(),
            positionMs = 0L,
            userAgent = ua,
            referer = pageUrl,
            cookies = cookies,
            backgroundPlay = settings.value.nextPlayerBackgroundAudio,
        )
        _streamHandoffPrompt.value = null
        _nextPlayerLaunchEvents.tryEmit(req)
    }

    fun dismissStreamHandoffPrompt(downloadInstead: Boolean = false) {
        val req = _streamHandoffPrompt.value
        _streamHandoffPrompt.value = null
        if (downloadInstead && req != null) {
            downloadManager.enqueueDownload(
                url = req.streamUrl,
                userAgent = req.userAgent,
                mimeType = req.mimeType.orEmpty(),
                referer = req.referer,
            )
            postSnackbar("Added stream file to Downloads")
        }
    }

    fun onNextPlayerResult(result: NextPlayerPlaybackResult) {
        if (result.failed) {
            postSnackbar("Next Player reported a playback error")
            return
        }
        val resumedPos = result.lastPositionMs
        if (result.succeeded && resumedPos != null && resumedPos > 0) {
            val activeId = _activeTabId.value
            if (activeId.isNotEmpty()) {
                webViewPool.executeMediaCommand(
                    activeId,
                    io.github.sudantha1.nexus.core.media.MediaCommand.SeekTo(resumedPos.toLong()),
                )
            }
            val secs = resumedPos / 1000
            postSnackbar("Synced Next Player position (${secs / 60}m ${secs % 60}s)")
        }
    }

    // Security Prompts (SSL, HTTP fallback, External App, Site Permissions)
    fun resolveSslWarning(proceedAnyway: Boolean) {
        val warning = _sslWarning.value ?: return
        _sslWarning.value = null
        if (proceedAnyway) {
            warning.proceedExplicitly()
        } else {
            warning.cancel()
        }
    }

    fun resolveHttpFallbackWarning(allowOnceForSession: Boolean) {
        val warning = _httpFallbackWarning.value ?: return
        _httpFallbackWarning.value = null
        if (allowOnceForSession) {
            webViewPool.allowCleartextForSession(warning.host)
            loadUrlInCurrentTab(warning.insecureUrl)
        }
    }

    fun dismissExternalAppPrompt() {
        _externalAppPrompt.value = null
    }

    fun resolveSitePermissionPrompt(granted: Boolean, rememberForSite: Boolean) {
        val prompt = _sitePermissionPrompt.value ?: return
        _sitePermissionPrompt.value = null
        if (rememberForSite && prompt.host.isNotBlank()) {
            val existing = repository.policyForHost(prompt.host)
            val decision = if (granted) TriStatePermission.ALLOW else TriStatePermission.BLOCK
            val updated = if (prompt.isGeolocation) {
                existing.copy(location = decision)
            } else {
                var p = existing
                if (prompt.resources.any { it.contains("VIDEO_CAPTURE") }) p = p.copy(camera = decision)
                if (prompt.resources.any { it.contains("AUDIO_CAPTURE") }) p = p.copy(microphone = decision)
                p
            }
            repository.upsertSitePolicy(updated, _tabs.value, _activeTabId.value)
        }
        prompt.onDecision(granted, rememberForSite)
    }

    fun exitCustomFullscreenVideo(): Boolean {
        if (_fullscreenCustomView.value != null) {
            fullscreenExitCallback?.onCustomViewHidden()
            _fullscreenCustomView.value = null
            fullscreenExitCallback = null
            return true
        }
        return false
    }

    fun clearConsoleLogs() {
        _consoleLogs.value = emptyList()
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun postSnackbar(msg: String) {
        _snackbarMessage.value = msg
    }

    fun inspectWebViewInfo(): WebViewEngineInfo = webViewPool.inspectWebViewEngine()

    fun acquirePrimaryWebView(activityContext: Context): NexusWebView? {
        val tab = activeTab() ?: return null
        if (tab.isRendererCrashed) return null
        return webViewPool.acquirePrimaryWebView(activityContext, tab.id, tab.url)
    }

    fun acquireSplitWebView(activityContext: Context): NexusWebView {
        return webViewPool.acquireSplitPreviewWebView(activityContext, _splitPaneState.value.url)
    }

    override fun onCleared() {
        exitCustomFullscreenVideo()
        webViewPool.destroyAll()
        super.onCleared()
    }

    // --- WebViewPoolCallbacks ---

    override fun currentSettings(): BrowserSettings = settings.value

    override fun sitePolicyForHost(host: String?): SitePolicy = repository.policyForHost(host)

    override fun userScripts(): List<UserScript> = userScripts.value

    override fun saveTabBundle(tabId: String, bundle: Bundle) {
        repository.saveTabWebViewBundle(tabId, bundle)
    }

    override fun loadTabBundle(tabId: String): Bundle? = repository.loadTabWebViewBundle(tabId)

    override fun onTabStateChanged(
        tabId: String,
        url: String?,
        title: String?,
        isLoading: Boolean?,
        progress: Int?,
        canGoBack: Boolean?,
        canGoForward: Boolean?,
        isSecure: Boolean?,
        scrollY: Int?,
        detectedStreamUrl: String?,
    ) {
        var urlOrTitleChanged = false
        updateTabById(tabId) { current ->
            val nextUrl = url ?: current.url
            val nextTitle = title ?: current.title
            if (nextUrl != current.url || nextTitle != current.title) {
                urlOrTitleChanged = true
            }
            current.copy(
                url = nextUrl,
                title = nextTitle,
                isLoading = isLoading ?: current.isLoading,
                progress = progress ?: current.progress,
                canGoBack = canGoBack ?: current.canGoBack,
                canGoForward = canGoForward ?: current.canGoForward,
                isSecure = isSecure ?: current.isSecure,
                scrollY = scrollY ?: current.scrollY,
                detectedStreamUrl = when {
                    detectedStreamUrl == null -> current.detectedStreamUrl
                    detectedStreamUrl.isEmpty() -> null
                    else -> detectedStreamUrl
                },
            )
        }
        if (urlOrTitleChanged) {
            repository.persistTabs(_tabs.value, _activeTabId.value)
        }
    }

    override fun onTabBlockedIncrement(tabId: String) {
        updateTabById(tabId) { it.copy(blockedCount = it.blockedCount + 1) }
    }

    override fun onTabRendererCrashed(tabId: String, didCrash: Boolean) {
        updateTabById(tabId) {
            it.copy(isRendererCrashed = true, isLoading = false, progress = 0)
        }
    }

    override fun onOpenNewTabRequested(url: String, selectImmediately: Boolean) {
        val cleaned = if (settings.value.stripTrackingParams) UrlGuard.cleanTrackingParams(url) else url
        createNewTab(cleaned, selectImmediately)
    }

    override fun onSslWarning(warning: SslCertificateWarning) {
        // Cancel any older pending SSL handler before showing the new warning
        _sslWarning.value?.cancel()
        _sslWarning.value = warning
    }

    override fun onHttpFallbackWarning(warning: HttpFallbackWarning) {
        _httpFallbackWarning.value = warning
    }

    override fun onExternalAppPrompt(prompt: ExternalAppPrompt) {
        _externalAppPrompt.value = prompt
    }

    override fun onShortenerPreviewRequested(url: String) {
        requestShortenerRedirectPreview(url)
    }

    override fun onSitePermissionPrompt(prompt: SitePermissionPrompt) {
        _sitePermissionPrompt.value = prompt
    }

    override fun onDownloadOrStreamRequested(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String,
        contentLength: Long,
        referer: String,
    ) {
        val isStream = UrlGuard.isDirectMediaStreamUrl(url, mimeType) &&
            !contentDisposition.contains("attachment", ignoreCase = true)

        if (isStream) {
            val cookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
            val req = NextPlayerRequest(
                streamUrl = url,
                mimeType = UrlGuard.inferMediaMimeType(url, mimeType),
                title = activeTab()?.title.orEmpty(),
                positionMs = 0L,
                userAgent = userAgent,
                referer = referer,
                cookies = cookies,
                backgroundPlay = settings.value.nextPlayerBackgroundAudio,
            )
            when (settings.value.externalPlayerPolicy) {
                ExternalPlayerPolicy.AUTO_NEXT_PLAYER -> _nextPlayerLaunchEvents.tryEmit(req)
                ExternalPlayerPolicy.ASK -> _streamHandoffPrompt.value = req
                ExternalPlayerPolicy.WEBVIEW_ONLY -> {
                    downloadManager.enqueueDownload(
                        url = url,
                        userAgent = userAgent,
                        contentDisposition = contentDisposition,
                        mimeType = mimeType,
                        contentLength = contentLength,
                        referer = referer,
                    )
                    postSnackbar("Download started")
                }
            }
        } else {
            val task = downloadManager.enqueueDownload(
                url = url,
                userAgent = userAgent,
                contentDisposition = contentDisposition,
                mimeType = mimeType,
                contentLength = contentLength,
                referer = referer,
            )
            postSnackbar("Downloading ${task.fileName}")
        }
    }

    override fun onConsoleLog(entry: ConsoleLogEntry) {
        _consoleLogs.update { current ->
            val next = if (current.size >= 150) current.dropLast(1) else current
            listOf(entry) + next
        }
    }

    override fun onReaderArticleResult(article: ReaderArticle?) {
        if (article == null || article.blocks.isEmpty()) {
            postSnackbar("No readable article text found on this page")
        } else {
            _readerArticle.value = article
        }
    }

    override fun onFullscreenCustomViewChanged(
        customView: View?,
        exitCallback: WebChromeClient.CustomViewCallback?,
    ) {
        _fullscreenCustomView.value = customView
        fullscreenExitCallback = exitCallback
    }

    override fun onFindMatchesUpdated(activeMatchOrdinal: Int, numberOfMatches: Int) {
        _findInPageState.update {
            it.copy(activeOrdinal = activeMatchOrdinal, totalMatches = numberOfMatches)
        }
    }

    override fun onSplitPaneMetaChanged(url: String, title: String, isLoading: Boolean) {
        _splitPaneState.update { prev ->
            if (!prev.isOpen) prev else prev.copy(
                url = url.ifBlank { prev.url },
                title = title.ifBlank { prev.title },
                isLoading = isLoading,
            )
        }
    }

    private fun updateTabById(tabId: String, transform: (BrowserTab) -> BrowserTab) {
        if (tabId.isEmpty()) return
        _tabs.update { list ->
            list.map { if (it.id == tabId) transform(it) else it }
        }
    }
}
