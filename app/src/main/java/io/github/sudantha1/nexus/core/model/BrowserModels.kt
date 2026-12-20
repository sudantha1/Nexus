package io.github.sudantha1.nexus.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK_SLATE,
    AMOLED,
}

@Serializable
enum class AnimationMode {
    AUTO,
    FULL,
    MINIMAL,
}

@Serializable
enum class UserAgentMode {
    MOBILE,
    DESKTOP,
    CUSTOM,
}

@Serializable
enum class TriStatePermission {
    ASK,
    ALLOW,
    BLOCK,
}

@Serializable
enum class ExternalPlayerPolicy {
    ASK,
    AUTO_NEXT_PLAYER,
    WEBVIEW_ONLY,
}

@Serializable
enum class ExternalPlayerFallback {
    SYSTEM_CHOOSER,
    BUILT_IN_WEBVIEW,
    INSTALL_PROMPT,
}

@Serializable
enum class ScriptRunAt {
    DOCUMENT_START,
    DOCUMENT_END,
    DOCUMENT_IDLE,
}

@Immutable
@Serializable
data class SitePolicy(
    val host: String,
    val javascriptEnabled: Boolean = true,
    val cookiesEnabled: Boolean = true,
    val domStorageEnabled: Boolean = true,
    val adBlockEnabled: Boolean = true,
    val camera: TriStatePermission = TriStatePermission.ASK,
    val microphone: TriStatePermission = TriStatePermission.ASK,
    val location: TriStatePermission = TriStatePermission.ASK,
    val userAgentMode: UserAgentMode = UserAgentMode.MOBILE,
    val customUserAgent: String = "",
)

@Immutable
@Serializable
data class BrowserTab(
    val id: String,
    val url: String = DEFAULT_HOME_URL,
    val title: String = "New Tab",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isSecure: Boolean = true,
    val scrollY: Int = 0,
    val lastActiveEpochMs: Long = 0L,
    val isRendererCrashed: Boolean = false,
    val detectedStreamUrl: String? = null,
    val isHibernated: Boolean = false,
    val blockedCount: Int = 0,
) {
    companion object {
        const val DEFAULT_HOME_URL = "https://duckduckgo.com/"
    }
}

@Immutable
@Serializable
data class BookmarkItem(
    val id: String,
    val title: String,
    val url: String,
    val createdAtEpochMs: Long,
)

@Immutable
@Serializable
data class SearchEngineConfig(
    val id: String,
    val name: String,
    val bang: String,
    val queryUrlTemplate: String,
    val isBuiltIn: Boolean = false,
) {
    companion object {
        fun builtInEngines(): List<SearchEngineConfig> = listOf(
            SearchEngineConfig(
                id = "ddg",
                name = "DuckDuckGo",
                bang = "!ddg",
                queryUrlTemplate = "https://duckduckgo.com/?q=%s",
                isBuiltIn = true,
            ),
            SearchEngineConfig(
                id = "brave",
                name = "Brave Search",
                bang = "!b",
                queryUrlTemplate = "https://search.brave.com/search?q=%s",
                isBuiltIn = true,
            ),
            SearchEngineConfig(
                id = "startpage",
                name = "Startpage",
                bang = "!sp",
                queryUrlTemplate = "https://www.startpage.com/sp/search?query=%s",
                isBuiltIn = true,
            ),
            SearchEngineConfig(
                id = "google",
                name = "Google",
                bang = "!g",
                queryUrlTemplate = "https://www.google.com/search?q=%s",
                isBuiltIn = true,
            ),
            SearchEngineConfig(
                id = "wikipedia",
                name = "Wikipedia",
                bang = "!w",
                queryUrlTemplate = "https://en.wikipedia.org/w/index.php?search=%s",
                isBuiltIn = true,
            ),
            SearchEngineConfig(
                id = "github",
                name = "GitHub",
                bang = "!gh",
                queryUrlTemplate = "https://github.com/search?q=%s",
                isBuiltIn = true,
            ),
            SearchEngineConfig(
                id = "youtube",
                name = "YouTube",
                bang = "!yt",
                queryUrlTemplate = "https://m.youtube.com/results?search_query=%s",
                isBuiltIn = true,
            ),
        )
    }
}

@Immutable
@Serializable
data class UserScript(
    val id: String,
    val name: String,
    val matchPatterns: List<String> = listOf("*://*/*"),
    val excludePatterns: List<String> = emptyList(),
    val runAt: ScriptRunAt = ScriptRunAt.DOCUMENT_END,
    val enabled: Boolean = true,
    val sourceCode: String,
)

@Immutable
@Serializable
data class OfflineSnapshot(
    val id: String,
    val title: String,
    val sourceUrl: String,
    val filePath: String,
    val sizeBytes: Long,
    val savedAtEpochMs: Long,
)

@Serializable
enum class DownloadStatus {
    QUEUED,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED,
}

@Immutable
@Serializable
data class DownloadTask(
    val id: String,
    val url: String,
    val fileName: String,
    val mimeType: String = "application/octet-stream",
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val tempFilePath: String = "",
    val publishedUri: String? = null,
    val supportsRange: Boolean = false,
    val errorMessage: String? = null,
    val userAgent: String = "",
    val referer: String = "",
    val cookies: String = "",
    val createdAtEpochMs: Long = 0L,
)

@Immutable
data class MediaSessionState(
    val tabId: String = "",
    val hasMedia: Boolean = false,
    val isPlaying: Boolean = false,
    val title: String = "",
    val artist: String = "",
    val pageHost: String = "",
    val pageUrl: String = "",
    val artworkUrl: String = "",
    val streamUrl: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
)

@Serializable
enum class ReaderBlockType {
    HEADING,
    PARAGRAPH,
    QUOTE,
    CODE,
    LIST_ITEM,
}

@Immutable
@Serializable
data class ReaderBlock(
    val type: ReaderBlockType,
    val text: String,
)

@Immutable
@Serializable
data class ReaderArticle(
    val title: String,
    val byline: String = "",
    val siteName: String = "",
    val lang: String = "",
    val isRtl: Boolean = false,
    val estimatedMinutes: Int = 1,
    val blocks: List<ReaderBlock> = emptyList(),
)

enum class ConsoleLogLevel {
    DEBUG,
    LOG,
    WARNING,
    ERROR,
}

@Immutable
data class ConsoleLogEntry(
    val id: Long,
    val timestampEpochMs: Long,
    val level: ConsoleLogLevel,
    val message: String,
    val sourceId: String,
    val lineNumber: Int,
)

@Immutable
data class BlockedRequestEntry(
    val id: Long,
    val timestampEpochMs: Long,
    val requestUrl: String,
    val pageHost: String,
    val matchedRule: String,
)

@Immutable
data class RedirectHop(
    val step: Int,
    val url: String,
    val statusCode: Int,
)

@Immutable
data class RedirectPreviewResult(
    val originalUrl: String,
    val finalCleanedUrl: String,
    val hops: List<RedirectHop>,
    val errorMessage: String? = null,
)

@Immutable
@Serializable
data class BrowserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK_SLATE,
    val animationMode: AnimationMode = AnimationMode.AUTO,
    val httpsOnlyMode: Boolean = true,
    val stripTrackingParams: Boolean = true,
    val previewShortenedLinks: Boolean = true,
    val globalAdBlockEnabled: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val defaultSearchEngineId: String = "ddg",
    val backgroundPlaybackEnabled: Boolean = true,
    val autoPipEnabled: Boolean = true,
    val mediaBridgeEnabled: Boolean = true,
    val externalPlayerPolicy: ExternalPlayerPolicy = ExternalPlayerPolicy.ASK,
    val externalPlayerFallback: ExternalPlayerFallback = ExternalPlayerFallback.SYSTEM_CHOOSER,
    val nextPlayerBackgroundAudio: Boolean = false,
    val immersiveFullscreen: Boolean = false,
    val dualPaneEnabled: Boolean = false,
    val debugDrawerEnabled: Boolean = false,
    val homeUrl: String = BrowserTab.DEFAULT_HOME_URL,
    val customFilterListUrl: String = "",
)

@Immutable
@Serializable
data class BackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val settings: BrowserSettings,
    val bookmarks: List<BookmarkItem>,
    val sitePolicies: Map<String, SitePolicy>,
    val customSearchEngines: List<SearchEngineConfig>,
    val userScripts: List<UserScript>,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
