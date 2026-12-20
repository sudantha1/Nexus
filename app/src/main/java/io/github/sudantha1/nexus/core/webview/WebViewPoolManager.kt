package io.github.sudantha1.nexus.core.webview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewCompat
import io.github.sudantha1.nexus.core.media.MediaBridgeScript
import io.github.sudantha1.nexus.core.media.MediaCommand
import io.github.sudantha1.nexus.core.media.NexusMediaController
import io.github.sudantha1.nexus.core.model.BrowserSettings
import io.github.sudantha1.nexus.core.model.ConsoleLogEntry
import io.github.sudantha1.nexus.core.model.ConsoleLogLevel
import io.github.sudantha1.nexus.core.model.MediaSessionState
import io.github.sudantha1.nexus.core.model.ReaderArticle
import io.github.sudantha1.nexus.core.model.ScriptRunAt
import io.github.sudantha1.nexus.core.model.SitePolicy
import io.github.sudantha1.nexus.core.model.TriStatePermission
import io.github.sudantha1.nexus.core.model.UserAgentMode
import io.github.sudantha1.nexus.core.model.UserScript
import io.github.sudantha1.nexus.core.power.ReaderModeExtractor
import io.github.sudantha1.nexus.core.power.UserScriptEngine
import io.github.sudantha1.nexus.core.privacy.AdBlockEngine
import io.github.sudantha1.nexus.core.privacy.SanitizedExternalIntent
import io.github.sudantha1.nexus.core.privacy.UrlGuard
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class SslCertificateWarning(
    val url: String,
    val primaryErrorCode: Int,
    val errorSummary: String,
    val issuedTo: String,
    val issuedBy: String,
    private val handler: SslErrorHandler,
) {
    fun cancel() = handler.cancel()
    fun proceedExplicitly() = handler.proceed()
}

data class HttpFallbackWarning(
    val tabId: String,
    val insecureUrl: String,
    val host: String,
)

data class ExternalAppPrompt(
    val rawUrl: String,
    val sanitized: SanitizedExternalIntent,
)

data class SitePermissionPrompt(
    val host: String,
    val resources: List<String>,
    val isGeolocation: Boolean,
    val onDecision: (granted: Boolean, rememberForSite: Boolean) -> Unit,
)

data class WebViewEngineInfo(
    val packageName: String,
    val versionName: String,
    val majorVersion: Int,
    val needsUpdateHint: Boolean,
)

interface WebViewPoolCallbacks {
    fun currentSettings(): BrowserSettings
    fun sitePolicyForHost(host: String?): SitePolicy
    fun userScripts(): List<UserScript>
    fun saveTabBundle(tabId: String, bundle: Bundle)
    fun loadTabBundle(tabId: String): Bundle?
    fun onTabStateChanged(
        tabId: String,
        url: String? = null,
        title: String? = null,
        isLoading: Boolean? = null,
        progress: Int? = null,
        canGoBack: Boolean? = null,
        canGoForward: Boolean? = null,
        isSecure: Boolean? = null,
        scrollY: Int? = null,
        detectedStreamUrl: String? = null,
    )
    fun onTabBlockedIncrement(tabId: String)
    fun onTabRendererCrashed(tabId: String, didCrash: Boolean)
    fun onOpenNewTabRequested(url: String, selectImmediately: Boolean)
    fun onSslWarning(warning: SslCertificateWarning)
    fun onHttpFallbackWarning(warning: HttpFallbackWarning)
    fun onExternalAppPrompt(prompt: ExternalAppPrompt)
    fun onShortenerPreviewRequested(url: String)
    fun onSitePermissionPrompt(prompt: SitePermissionPrompt)
    fun onDownloadOrStreamRequested(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String,
        contentLength: Long,
        referer: String,
    )
    fun onConsoleLog(entry: ConsoleLogEntry)
    fun onReaderArticleResult(article: ReaderArticle?)
    fun onFullscreenCustomViewChanged(customView: View?, exitCallback: WebChromeClient.CustomViewCallback?)
    fun onFindMatchesUpdated(activeMatchOrdinal: Int, numberOfMatches: Int)
    fun onSplitPaneMetaChanged(url: String, title: String, isLoading: Boolean)
}

/**
 * Enforces the Single-Active-WebView / serialized inactive-tab RAM strategy:
 * - Only 1 active primary NexusWebView lives in memory during normal browsing (regardless of tab count).
 * - Optional 1 parked background-audio WebView stays alive ONLY while actively playing background media,
 *   and is serialized + destroyed immediately once playback stops.
 * - Optional 1 split-pane preview WebView exists ONLY while Dual-Pane mode is open.
 */
class WebViewPoolManager(
    private val appContext: Context,
    private val adBlockEngine: AdBlockEngine,
    private val callbacks: WebViewPoolCallbacks,
) {
    private var primaryWebView: NexusWebView? = null
    private var backgroundAudioWebView: NexusWebView? = null
    private var splitPreviewWebView: NexusWebView? = null

    private var defaultMobileUserAgent: String = ""
    private val sessionAllowedCleartextHosts = ConcurrentHashMap.newKeySet<String>()
    private val pendingHttpsUpgradeUrls = ConcurrentHashMap.newKeySet<String>()
    private val consoleIdGen = AtomicLong(0L)

    fun allowCleartextForSession(host: String) {
        sessionAllowedCleartextHosts.add(host.lowercase().removePrefix("www."))
    }

    fun allowedCleartextHosts(): Set<String> = sessionAllowedCleartextHosts

    /**
     * Switches or returns the single active primary WebView for [tabId].
     */
    fun acquirePrimaryWebView(activityContext: Context, tabId: String, initialUrl: String): NexusWebView {
        // 1. Already bound to this tab
        primaryWebView?.let { current ->
            if (current.boundTabId == tabId) {
                applySettingsToWebView(current, current.url ?: initialUrl)
                return current
            }
        }

        // 2. Check if the requested tab is currently the parked background-audio WebView
        backgroundAudioWebView?.let { bgView ->
            if (bgView.boundTabId == tabId) {
                hibernateOrParkCurrentPrimary()
                backgroundAudioWebView = null
                primaryWebView = bgView
                applySettingsToWebView(bgView, bgView.url ?: initialUrl)
                syncNavigationFlags(bgView)
                return bgView
            }
        }

        // 3. Serialize & either park (if playing background media) or recycle/destroy the outgoing primary WebView
        hibernateOrParkCurrentPrimary()

        // 4. Create fresh lightweight NexusWebView and restore serialized Bundle or load initialUrl
        val freshView = createConfiguredWebView(activityContext, tabId, isSplitPreview = false)
        primaryWebView = freshView

        val savedBundle = callbacks.loadTabBundle(tabId)
        val restoredState = if (savedBundle != null && !savedBundle.isEmpty) {
            freshView.restoreState(savedBundle)
        } else {
            null
        }

        if (restoredState == null) {
            loadUrlIntoWebView(freshView, initialUrl)
        } else {
            applySettingsToWebView(freshView, freshView.url ?: initialUrl)
            syncNavigationFlags(freshView)
        }
        return freshView
    }

    fun getActivePrimaryWebView(): NexusWebView? = primaryWebView

    /**
     * Acquires or updates the secondary split-pane preview WebView (tablet / landscape / link preview).
     */
    fun acquireSplitPreviewWebView(activityContext: Context, url: String): NexusWebView {
        val existing = splitPreviewWebView
        if (existing != null) {
            if (existing.url != url && url.isNotBlank()) {
                loadUrlIntoWebView(existing, url)
            }
            return existing
        }
        val view = createConfiguredWebView(activityContext, SPLIT_PANE_TAB_ID, isSplitPreview = true)
        splitPreviewWebView = view
        loadUrlIntoWebView(view, url)
        return view
    }

    fun releaseSplitPreviewWebView() {
        splitPreviewWebView?.releaseCleanly()
        splitPreviewWebView = null
    }

    fun loadUrlInActiveTab(rawUrl: String) {
        val view = primaryWebView ?: return
        loadUrlIntoWebView(view, rawUrl)
    }

    fun reloadActiveTab() {
        val view = primaryWebView ?: return
        applySettingsToWebView(view, view.url.orEmpty())
        view.reload()
    }

    fun stopLoadingActiveTab() {
        primaryWebView?.stopLoading()
    }

    fun goBackActiveTab(): Boolean {
        val view = primaryWebView ?: return false
        return if (view.canGoBack()) {
            view.goBack()
            true
        } else {
            false
        }
    }

    fun goForwardActiveTab(): Boolean {
        val view = primaryWebView ?: return false
        return if (view.canGoForward()) {
            view.goForward()
            true
        } else {
            false
        }
    }

    fun findInPage(query: String) {
        val view = primaryWebView ?: return
        if (query.isBlank()) {
            view.clearMatches()
            callbacks.onFindMatchesUpdated(0, 0)
        } else {
            view.findAllAsync(query)
        }
    }

    fun findNext(forward: Boolean) {
        primaryWebView?.findNext(forward)
    }

    fun clearFindInPage() {
        primaryWebView?.clearMatches()
    }

    fun extractReaderMode() {
        val view = primaryWebView ?: run {
            callbacks.onReaderArticleResult(null)
            return
        }
        view.evaluateJavascript(ReaderModeExtractor.buildExtractionScript(), null)
    }

    fun saveMhtmlArchive(destinationPath: String, onComplete: (String?) -> Unit) {
        val view = primaryWebView ?: run {
            onComplete(null)
            return
        }
        view.saveWebArchive(destinationPath, false) { savedPath ->
            onComplete(savedPath)
        }
    }

    fun executeMediaCommand(targetTabId: String, command: MediaCommand) {
        val view = when {
            primaryWebView?.boundTabId == targetTabId -> primaryWebView
            backgroundAudioWebView?.boundTabId == targetTabId -> backgroundAudioWebView
            else -> primaryWebView ?: backgroundAudioWebView
        } ?: return

        val jsCall = when (command) {
            MediaCommand.Play -> "window.__nexusMediaControl && window.__nexusMediaControl('play', 0);"
            MediaCommand.Pause -> "window.__nexusMediaControl && window.__nexusMediaControl('pause', 0);"
            MediaCommand.TogglePlayPause -> "window.__nexusMediaControl && window.__nexusMediaControl('toggle', 0);"
            MediaCommand.Previous -> "window.__nexusMediaControl && window.__nexusMediaControl('prev', 0);"
            MediaCommand.Next -> "window.__nexusMediaControl && window.__nexusMediaControl('next', 0);"
            MediaCommand.Stop -> "window.__nexusMediaControl && window.__nexusMediaControl('stop', 0);"
            is MediaCommand.SeekTo -> "window.__nexusMediaControl && window.__nexusMediaControl('seek', ${command.positionMs});"
            MediaCommand.Duck -> "window.__nexusMediaControl && window.__nexusMediaControl('duck', 0);"
            MediaCommand.Unduck -> "window.__nexusMediaControl && window.__nexusMediaControl('unduck', 0);"
        }
        view.evaluateJavascript(jsCall, null)

        // If background-audio WebView was stopped, hibernate and free its RAM immediately
        if (command is MediaCommand.Stop && backgroundAudioWebView != null) {
            releaseParkedBackgroundWebView()
        }
    }

    fun onTabClosed(tabId: String) {
        if (backgroundAudioWebView?.boundTabId == tabId) {
            backgroundAudioWebView?.releaseCleanly()
            backgroundAudioWebView = null
        }
        if (primaryWebView?.boundTabId == tabId) {
            primaryWebView?.releaseCleanly()
            primaryWebView = null
        }
    }

    fun onActivityPaused() {
        val settings = callbacks.currentSettings()
        val mediaPlaying = NexusMediaController.state.value.isPlaying
        val keepAlive = settings.backgroundPlaybackEnabled && mediaPlaying

        primaryWebView?.keepAliveInBackground = keepAlive
        backgroundAudioWebView?.keepAliveInBackground = keepAlive

        if (!keepAlive) {
            primaryWebView?.onPause()
            releaseParkedBackgroundWebView()
        }
        splitPreviewWebView?.onPause()
    }

    fun onActivityResumed() {
        val bgEnabled = callbacks.currentSettings().backgroundPlaybackEnabled
        primaryWebView?.apply {
            keepAliveInBackground = bgEnabled
            onResume()
        }
        splitPreviewWebView?.onResume()
    }

    fun onLowMemoryTrim() {
        primaryWebView?.clearCache(false)
        if (NexusMediaController.state.value.isPlaying.not()) {
            releaseParkedBackgroundWebView()
        }
    }

    fun destroyAll() {
        primaryWebView?.clearCache(true)
        primaryWebView?.releaseCleanly()
        primaryWebView = null
        backgroundAudioWebView?.releaseCleanly()
        backgroundAudioWebView = null
        splitPreviewWebView?.releaseCleanly()
        splitPreviewWebView = null
        sessionAllowedCleartextHosts.clear()
    }

    fun inspectWebViewEngine(): WebViewEngineInfo {
        val pkg = WebViewCompat.getCurrentWebViewPackage(appContext)
        val pkgName = pkg?.packageName ?: "android.webkit"
        val verName = pkg?.versionName ?: "Unknown"
        val major = verName.substringBefore('.').toIntOrNull() ?: 0
        val needsUpdate = major in 1..119
        return WebViewEngineInfo(
            packageName = pkgName,
            versionName = verName,
            majorVersion = major,
            needsUpdateHint = needsUpdate,
        )
    }

    private fun hibernateOrParkCurrentPrimary() {
        val outgoing = primaryWebView ?: return
        val outgoingTabId = outgoing.boundTabId
        if (outgoingTabId.isNotEmpty()) {
            val bundle = Bundle()
            if (outgoing.saveState(bundle) != null) {
                callbacks.saveTabBundle(outgoingTabId, bundle)
            }
        }

        val mediaState = NexusMediaController.state.value
        val shouldParkForBackgroundAudio = callbacks.currentSettings().backgroundPlaybackEnabled &&
            mediaState.isPlaying &&
            mediaState.tabId == outgoingTabId

        if (shouldParkForBackgroundAudio) {
            releaseParkedBackgroundWebView()
            outgoing.detachFromParent()
            backgroundAudioWebView = outgoing
        } else {
            outgoing.releaseCleanly()
        }
        primaryWebView = null
    }

    private fun releaseParkedBackgroundWebView() {
        val parked = backgroundAudioWebView ?: return
        if (parked.boundTabId.isNotEmpty()) {
            val bundle = Bundle()
            if (parked.saveState(bundle) != null) {
                callbacks.saveTabBundle(parked.boundTabId, bundle)
            }
        }
        parked.releaseCleanly()
        backgroundAudioWebView = null
    }

    private fun loadUrlIntoWebView(view: NexusWebView, rawUrl: String) {
        val settings = callbacks.currentSettings()
        var targetUrl = rawUrl.trim()
        if (targetUrl.isEmpty()) targetUrl = "about:blank"

        val isLocalSnapshot = isSafeLocalSnapshotUrl(targetUrl)
        if (!isLocalSnapshot &&
            (targetUrl.startsWith("http://", ignoreCase = true) ||
                targetUrl.startsWith("https://", ignoreCase = true))
        ) {
            if (settings.stripTrackingParams) {
                targetUrl = UrlGuard.cleanTrackingParams(targetUrl)
            }
            if (settings.httpsOnlyMode && targetUrl.startsWith("http://", ignoreCase = true)) {
                val host = UrlGuard.extractNormalizedHost(targetUrl).orEmpty()
                if (!UrlGuard.isLocalLoopbackHost(host) && host !in sessionAllowedCleartextHosts) {
                    val upgraded = "https://" + targetUrl.substring("http://".length)
                    pendingHttpsUpgradeUrls.add(upgraded)
                    targetUrl = upgraded
                }
            }
        }

        applySettingsToWebView(view, targetUrl)
        view.loadUrl(targetUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun applySettingsToWebView(view: NexusWebView, targetUrl: String) {
        val browserSettings = callbacks.currentSettings()
        val host = UrlGuard.extractNormalizedHost(targetUrl)
        val policy = callbacks.sitePolicyForHost(host)
        val isLocalSnapshot = isSafeLocalSnapshotUrl(targetUrl)

        view.keepAliveInBackground = browserSettings.backgroundPlaybackEnabled

        val ws = view.settings
        if (defaultMobileUserAgent.isEmpty()) {
            // Strip "; wv" marker so sites serve standard mobile HTML5 streams & auth cleanly
            defaultMobileUserAgent = ws.userAgentString
                .replace("; wv)", ")")
                .replace("Version/4.0 ", "")
        }

        // Offline MHTML snapshots strictly isolate JS off and scope file access solely to filesDir/snapshots/
        ws.javaScriptEnabled = !isLocalSnapshot && policy.javascriptEnabled
        ws.domStorageEnabled = !isLocalSnapshot && policy.domStorageEnabled
        @Suppress("DEPRECATION")
        ws.databaseEnabled = !isLocalSnapshot && policy.domStorageEnabled
        ws.allowFileAccess = isLocalSnapshot
        ws.allowContentAccess = false
        @Suppress("DEPRECATION")
        ws.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        ws.allowUniversalAccessFromFileURLs = false

        ws.mediaPlaybackRequiresUserGesture = !browserSettings.backgroundPlaybackEnabled
        ws.javaScriptCanOpenWindowsAutomatically = false
        ws.setSupportMultipleWindows(true)
        ws.builtInZoomControls = true
        ws.displayZoomControls = false
        ws.useWideViewPort = true
        ws.loadWithOverviewMode = true
        ws.setSupportZoom(true)
        ws.cacheMode = WebSettings.LOAD_DEFAULT
        ws.mixedContentMode = if (browserSettings.httpsOnlyMode) {
            WebSettings.MIXED_CONTENT_NEVER_ALLOW
        } else {
            WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ws.safeBrowsingEnabled = true
        }

        ws.userAgentString = when (policy.userAgentMode) {
            UserAgentMode.MOBILE -> defaultMobileUserAgent
            UserAgentMode.DESKTOP -> DESKTOP_USER_AGENT
            UserAgentMode.CUSTOM -> policy.customUserAgent.ifBlank { defaultMobileUserAgent }
        }

        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(policy.cookiesEnabled)
        cm.setAcceptThirdPartyCookies(
            view,
            policy.cookiesEnabled && !browserSettings.blockThirdPartyCookies,
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(
        context: Context,
        tabId: String,
        isSplitPreview: Boolean,
    ): NexusWebView {
        val webView = NexusWebView(context).apply {
            boundTabId = tabId
            isFocusable = true
            isFocusableInTouchMode = true
            setBackgroundColor(0xFF0D0F12.toInt())
            if (!isSplitPreview) {
                onScrollYChanged = { scrollYVal ->
                    callbacks.onTabStateChanged(boundTabId, scrollY = scrollYVal)
                }
                setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
                    callbacks.onFindMatchesUpdated(
                        if (numberOfMatches > 0) activeMatchOrdinal + 1 else 0,
                        numberOfMatches,
                    )
                }
            }
        }

        if (!isSplitPreview) {
            webView.addJavascriptInterface(
                NexusJsMediaBridge(
                    tabIdProvider = { webView.boundTabId },
                    onStateReceived = { mediaState: MediaSessionState ->
                        val bgEnabled = callbacks.currentSettings().backgroundPlaybackEnabled
                        NexusMediaController.onWebMediaStateUpdated(appContext, mediaState, bgEnabled)
                        if (mediaState.streamUrl.isNotBlank()) {
                            callbacks.onTabStateChanged(
                                webView.boundTabId,
                                detectedStreamUrl = mediaState.streamUrl,
                            )
                        }
                    },
                ),
                NexusWebView.JS_MEDIA_INTERFACE,
            )

            webView.addJavascriptInterface(
                NexusJsReaderBridge { article ->
                    callbacks.onReaderArticleResult(article)
                },
                NexusWebView.JS_READER_INTERFACE,
            )
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
            if (url.isNullOrBlank()) return@setDownloadListener
            callbacks.onDownloadOrStreamRequested(
                url = url,
                userAgent = userAgent.orEmpty(),
                contentDisposition = contentDisposition.orEmpty(),
                mimeType = mimeType.orEmpty(),
                contentLength = contentLength,
                referer = webView.url.orEmpty(),
            )
        }

        webView.webViewClient = createWebViewClient(webView, isSplitPreview)
        webView.webChromeClient = createWebChromeClient(webView, isSplitPreview)

        return webView
    }

    private fun createWebViewClient(
        ownerView: NexusWebView,
        isSplitPreview: Boolean,
    ): WebViewClient = object : WebViewClient() {

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse? {
            val reqUrl = request.url?.toString() ?: return null
            if (request.isForMainFrame) return null

            val settings = callbacks.currentSettings()
            if (!settings.globalAdBlockEnabled) return null

            // Note: do not call view.url on WebView IO interceptor thread; inspect Referer header safely
            val refererUrl = request.requestHeaders["Referer"] ?: request.requestHeaders["Origin"]
            val pageHost = refererUrl?.let { UrlGuard.extractNormalizedHost(it) }
            val sitePolicy = callbacks.sitePolicyForHost(pageHost)
            if (!sitePolicy.adBlockEnabled) return null

            val decision = adBlockEngine.shouldBlock(
                requestUrl = reqUrl,
                pageUrl = refererUrl,
                recordHit = true,
            )
            if (decision.blocked) {
                if (!isSplitPreview && ownerView.boundTabId.isNotEmpty()) {
                    callbacks.onTabBlockedIncrement(ownerView.boundTabId)
                }
                return AdBlockEngine.createBlockedResponse()
            }
            return null
        }

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean {
            val targetUrl = request.url?.toString()?.trim().orEmpty()
            if (targetUrl.isEmpty()) return false
            if (targetUrl.equals("about:blank", ignoreCase = true)) return false

            // 1. Block arbitrary file:// access unless inside Nexus snapshots directory
            if (targetUrl.startsWith("file://", ignoreCase = true)) {
                return !isSafeLocalSnapshotUrl(targetUrl)
            }

            // 2. External scheme / intent:// deep-link protection
            if (!targetUrl.startsWith("http://", ignoreCase = true) &&
                !targetUrl.startsWith("https://", ignoreCase = true)
            ) {
                val sanitized = UrlGuard.parseSafeExternalIntent(targetUrl)
                callbacks.onExternalAppPrompt(ExternalAppPrompt(targetUrl, sanitized))
                return true
            }

            val settings = callbacks.currentSettings()

            // 3. Optional shortened link redirect preview on main-frame user taps
            if (request.isForMainFrame && request.hasGesture() &&
                settings.previewShortenedLinks && UrlGuard.isShortenerUrl(targetUrl)
            ) {
                callbacks.onShortenerPreviewRequested(targetUrl)
                return true
            }

            // 4. Direct media stream interception (.m3u8, .mp4, .mkv, .mpd) on user navigation
            if (request.isForMainFrame && UrlGuard.isDirectMediaStreamUrl(targetUrl)) {
                callbacks.onDownloadOrStreamRequested(
                    url = targetUrl,
                    userAgent = ownerView.settings.userAgentString,
                    contentDisposition = "",
                    mimeType = UrlGuard.inferMediaMimeType(targetUrl),
                    contentLength = -1L,
                    referer = view.url.orEmpty(),
                )
                return true
            }

            // 5. Tracking parameter stripping
            var effectiveUrl = if (settings.stripTrackingParams && request.isForMainFrame) {
                UrlGuard.cleanTrackingParams(targetUrl)
            } else {
                targetUrl
            }

            // 6. HTTPS-Only enforcement & auto-upgrade / explicit fallback warning
            if (request.isForMainFrame && settings.httpsOnlyMode &&
                effectiveUrl.startsWith("http://", ignoreCase = true)
            ) {
                val host = UrlGuard.extractNormalizedHost(effectiveUrl).orEmpty()
                if (!UrlGuard.isLocalLoopbackHost(host) && host !in sessionAllowedCleartextHosts) {
                    val httpsCandidate = "https://" + effectiveUrl.substring("http://".length)
                    if (httpsCandidate in pendingHttpsUpgradeUrls) {
                        // Server redirected HTTPS right back to HTTP -> ask user explicitly!
                        pendingHttpsUpgradeUrls.remove(httpsCandidate)
                        callbacks.onHttpFallbackWarning(
                            HttpFallbackWarning(ownerView.boundTabId, effectiveUrl, host),
                        )
                        return true
                    }
                    pendingHttpsUpgradeUrls.add(httpsCandidate)
                    effectiveUrl = httpsCandidate
                }
            }

            if (effectiveUrl != targetUrl) {
                applySettingsToWebView(ownerView, effectiveUrl)
                view.loadUrl(effectiveUrl)
                return true
            }

            if (request.isForMainFrame) {
                applySettingsToWebView(ownerView, effectiveUrl)
            }
            return false
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            val safeUrl = url.orEmpty()
            applySettingsToWebView(ownerView, safeUrl)
            if (isSplitPreview) {
                callbacks.onSplitPaneMetaChanged(safeUrl, view.title.orEmpty(), true)
            } else {
                callbacks.onTabStateChanged(
                    tabId = ownerView.boundTabId,
                    url = safeUrl,
                    isLoading = true,
                    isSecure = safeUrl.startsWith("https://", ignoreCase = true) ||
                        safeUrl.startsWith("about:", ignoreCase = true) ||
                        isSafeLocalSnapshotUrl(safeUrl),
                    canGoBack = view.canGoBack(),
                    canGoForward = view.canGoForward(),
                    detectedStreamUrl = if (UrlGuard.isDirectMediaStreamUrl(safeUrl)) safeUrl else "",
                )
            }

            injectMatchingUserScripts(ownerView, safeUrl, ScriptRunAt.DOCUMENT_START)
        }

        override fun onPageFinished(view: WebView, url: String?) {
            val safeUrl = url.orEmpty()
            pendingHttpsUpgradeUrls.remove(safeUrl)
            if (isSplitPreview) {
                callbacks.onSplitPaneMetaChanged(safeUrl, view.title.orEmpty(), false)
            } else {
                syncNavigationFlags(ownerView)
                callbacks.onTabStateChanged(
                    tabId = ownerView.boundTabId,
                    url = safeUrl,
                    title = view.title?.takeIf { it.isNotBlank() },
                    isLoading = false,
                    progress = 100,
                )
                injectMediaBridgeIfAllowed(ownerView, safeUrl)
            }

            injectMatchingUserScripts(ownerView, safeUrl, ScriptRunAt.DOCUMENT_END)
            injectMatchingUserScripts(ownerView, safeUrl, ScriptRunAt.DOCUMENT_IDLE)
        }

        override fun onReceivedError(
            view: WebView,
            request: WebResourceRequest,
            error: WebResourceError,
        ) {
            if (!request.isForMainFrame) return
            val failingUrl = request.url?.toString().orEmpty()
            // If an automatic HTTPS-Only upgrade failed to connect, show explicit HTTP fallback confirmation
            if (failingUrl in pendingHttpsUpgradeUrls &&
                failingUrl.startsWith("https://", ignoreCase = true)
            ) {
                pendingHttpsUpgradeUrls.remove(failingUrl)
                val fallbackHttp = "http://" + failingUrl.substring("https://".length)
                val host = UrlGuard.extractNormalizedHost(fallbackHttp).orEmpty()
                view.stopLoading()
                callbacks.onHttpFallbackWarning(
                    HttpFallbackWarning(ownerView.boundTabId, fallbackHttp, host),
                )
            }
        }

        override fun onReceivedSslError(
            view: WebView,
            handler: SslErrorHandler,
            error: SslError,
        ) {
            // Never silently bypass SSL certificate errors!
            if (isSplitPreview) {
                handler.cancel()
                return
            }
            val reason = when (error.primaryError) {
                SslError.SSL_EXPIRED -> "Certificate has expired (SSL_EXPIRED)"
                SslError.SSL_IDMISMATCH -> "Hostname mismatch (SSL_IDMISMATCH)"
                SslError.SSL_NOTYETVALID -> "Certificate is not yet valid (SSL_NOTYETVALID)"
                SslError.SSL_DATE_INVALID -> "Certificate date is invalid (SSL_DATE_INVALID)"
                SslError.SSL_UNTRUSTED -> "Certificate authority is not trusted (SSL_UNTRUSTED)"
                else -> "Invalid TLS/SSL certificate (Error ${error.primaryError})"
            }
            callbacks.onSslWarning(
                SslCertificateWarning(
                    url = error.url ?: view.url.orEmpty(),
                    primaryErrorCode = error.primaryError,
                    errorSummary = reason,
                    issuedTo = error.certificate?.issuedTo?.dName.orEmpty(),
                    issuedBy = error.certificate?.issuedBy?.dName.orEmpty(),
                    handler = handler,
                ),
            )
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
        ): Boolean {
            val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                detail.didCrash()
            } else {
                true
            }
            val crashedTabId = ownerView.boundTabId

            if (ownerView === primaryWebView) {
                primaryWebView = null
            }
            if (ownerView === backgroundAudioWebView) {
                backgroundAudioWebView = null
            }
            if (ownerView === splitPreviewWebView) {
                splitPreviewWebView = null
            }
            ownerView.releaseCleanly()

            if (!isSplitPreview && crashedTabId.isNotEmpty()) {
                NexusMediaController.clearForTab(appContext, crashedTabId)
                callbacks.onTabRendererCrashed(crashedTabId, didCrash)
            }
            callbacks.onConsoleLog(
                ConsoleLogEntry(
                    id = consoleIdGen.incrementAndGet(),
                    timestampEpochMs = System.currentTimeMillis(),
                    level = ConsoleLogLevel.ERROR,
                    message = "WebView renderer process exited (didCrash=$didCrash). Tab safely isolated.",
                    sourceId = "NexusRendererGuard",
                    lineNumber = 0,
                ),
            )
            // Return true so Android does NOT terminate the Nexus host app
            return true
        }
    }

    private fun createWebChromeClient(
        ownerView: NexusWebView,
        isSplitPreview: Boolean,
    ): WebChromeClient = object : WebChromeClient() {

        override fun onProgressChanged(view: WebView, newProgress: Int) {
            if (!isSplitPreview) {
                callbacks.onTabStateChanged(
                    tabId = ownerView.boundTabId,
                    progress = newProgress,
                    isLoading = newProgress < 100,
                    canGoBack = view.canGoBack(),
                    canGoForward = view.canGoForward(),
                )
            }
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            if (isSplitPreview) {
                callbacks.onSplitPaneMetaChanged(view.url.orEmpty(), title.orEmpty(), false)
            } else if (!title.isNullOrBlank()) {
                callbacks.onTabStateChanged(tabId = ownerView.boundTabId, title = title)
            }
        }

        override fun onCreateWindow(
            view: WebView,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
        ): Boolean {
            if (!isUserGesture) return false
            val hitResult = view.hitTestResult
            val url = hitResult.extra
            if (!url.isNullOrBlank() && (URLUtil.isHttpsUrl(url) || URLUtil.isHttpUrl(url))) {
                callbacks.onOpenNewTabRequested(url, selectImmediately = true)
                return false
            }
            // Fallback WebViewTransport capture for target="_blank" links
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
            val tempWebView = WebView(view.context)
            tempWebView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, req: WebResourceRequest): Boolean {
                    val target = req.url?.toString().orEmpty()
                    if (target.startsWith("http://", true) || target.startsWith("https://", true)) {
                        callbacks.onOpenNewTabRequested(target, selectImmediately = true)
                    }
                    tempWebView.destroy()
                    return true
                }
            }
            transport.webView = tempWebView
            resultMsg.sendToTarget()
            return true
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (isSplitPreview) {
                callback?.onCustomViewHidden()
                return
            }
            callbacks.onFullscreenCustomViewChanged(view, callback)
        }

        override fun onHideCustomView() {
            if (!isSplitPreview) {
                callbacks.onFullscreenCustomViewChanged(null, null)
            }
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            if (isSplitPreview) {
                request.deny()
                return
            }
            val originHost = UrlGuard.extractNormalizedHost(request.origin?.toString().orEmpty()).orEmpty()
            val policy = callbacks.sitePolicyForHost(originHost)
            val requested = request.resources?.toList().orEmpty()

            val needsCamera = PermissionRequest.RESOURCE_VIDEO_CAPTURE in requested
            val needsMic = PermissionRequest.RESOURCE_AUDIO_CAPTURE in requested

            if ((needsCamera && policy.camera == TriStatePermission.BLOCK) ||
                (needsMic && policy.microphone == TriStatePermission.BLOCK)
            ) {
                request.deny()
                return
            }

            if (!needsCamera && !needsMic) {
                // Allow protected media ID if requested, deny unknown capabilities
                val allowed = requested.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
                if (allowed.isNotEmpty()) request.grant(allowed.toTypedArray()) else request.deny()
                return
            }

            val alreadyAllowed = (!needsCamera || policy.camera == TriStatePermission.ALLOW) &&
                (!needsMic || policy.microphone == TriStatePermission.ALLOW)

            if (alreadyAllowed) {
                callbacks.onSitePermissionPrompt(
                    SitePermissionPrompt(
                        host = originHost,
                        resources = requested,
                        isGeolocation = false,
                        onDecision = { granted, _ ->
                            if (granted) request.grant(requested.toTypedArray()) else request.deny()
                        },
                    ),
                )
            } else {
                callbacks.onSitePermissionPrompt(
                    SitePermissionPrompt(
                        host = originHost,
                        resources = requested,
                        isGeolocation = false,
                        onDecision = { granted, _ ->
                            if (granted) request.grant(requested.toTypedArray()) else request.deny()
                        },
                    ),
                )
            }
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String?,
            callback: GeolocationPermissions.Callback?,
        ) {
            if (callback == null) return
            if (isSplitPreview) {
                callback.invoke(origin, false, false)
                return
            }
            val host = UrlGuard.extractNormalizedHost(origin.orEmpty()).orEmpty()
            val policy = callbacks.sitePolicyForHost(host)
            when (policy.location) {
                TriStatePermission.BLOCK -> callback.invoke(origin, false, false)
                TriStatePermission.ALLOW, TriStatePermission.ASK -> {
                    callbacks.onSitePermissionPrompt(
                        SitePermissionPrompt(
                            host = host,
                            resources = listOf("GEOLOCATION"),
                            isGeolocation = true,
                            onDecision = { granted, remember ->
                                callback.invoke(origin, granted, remember)
                            },
                        ),
                    )
                }
            }
        }

        override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
            val cm = consoleMessage ?: return false
            val level = when (cm.messageLevel()) {
                ConsoleMessage.MessageLevel.ERROR -> ConsoleLogLevel.ERROR
                ConsoleMessage.MessageLevel.WARNING -> ConsoleLogLevel.WARNING
                ConsoleMessage.MessageLevel.DEBUG -> ConsoleLogLevel.DEBUG
                else -> ConsoleLogLevel.LOG
            }
            callbacks.onConsoleLog(
                ConsoleLogEntry(
                    id = consoleIdGen.incrementAndGet(),
                    timestampEpochMs = System.currentTimeMillis(),
                    level = level,
                    message = cm.message().orEmpty().take(500),
                    sourceId = cm.sourceId().orEmpty().take(160),
                    lineNumber = cm.lineNumber(),
                ),
            )
            return false
        }
    }

    private fun injectMediaBridgeIfAllowed(view: NexusWebView, url: String) {
        val settings = callbacks.currentSettings()
        if (!settings.mediaBridgeEnabled) return
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return
        val policy = callbacks.sitePolicyForHost(UrlGuard.extractNormalizedHost(url))
        if (!policy.javascriptEnabled) return

        val script = MediaBridgeScript.buildInjectionScript(
            enableBackgroundVisibilityGuard = settings.backgroundPlaybackEnabled,
        )
        view.evaluateJavascript(script, null)
    }

    private fun injectMatchingUserScripts(view: NexusWebView, url: String, stage: ScriptRunAt) {
        val policy = callbacks.sitePolicyForHost(UrlGuard.extractNormalizedHost(url))
        if (!policy.javascriptEnabled) return
        val matching = UserScriptEngine.matchingScriptsForUrl(callbacks.userScripts(), url, stage)
        for (script in matching) {
            view.evaluateJavascript(UserScriptEngine.wrapInSandbox(script), null)
        }
    }

    private fun syncNavigationFlags(view: NexusWebView) {
        val url = view.url.orEmpty()
        callbacks.onTabStateChanged(
            tabId = view.boundTabId,
            url = url.takeIf { it.isNotBlank() },
            title = view.title?.takeIf { it.isNotBlank() },
            canGoBack = view.canGoBack(),
            canGoForward = view.canGoForward(),
            isSecure = url.startsWith("https://", true) ||
                url.startsWith("about:", true) ||
                isSafeLocalSnapshotUrl(url),
        )
    }

    private fun isSafeLocalSnapshotUrl(url: String): Boolean {
        if (!url.startsWith("file://", ignoreCase = true)) return false
        val path = url.removePrefix("file://").substringBefore('?').substringBefore('#')
        return runCatching {
            val snapshotsRoot = File(appContext.filesDir, "snapshots").canonicalPath
            val targetCanonical = File(path).canonicalPath
            targetCanonical.startsWith("$snapshotsRoot/")
        }.getOrDefault(false)
    }

    companion object {
        const val SPLIT_PANE_TAB_ID = "__split_preview__"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    }
}
