package io.github.sudantha1.nexus.core.webview

import android.webkit.JavascriptInterface
import io.github.sudantha1.nexus.core.model.MediaSessionState
import io.github.sudantha1.nexus.core.model.ReaderArticle
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class JsMediaPayload(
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

class NexusJsMediaBridge(
    private val tabIdProvider: () -> String,
    private val onStateReceived: (MediaSessionState) -> Unit,
) {
    private val json = Json { ignoreUnknownKeys = true }

    @JavascriptInterface
    fun onMediaStateJson(rawJson: String) {
        if (rawJson.length > 16_384) return
        val parsed = runCatching { json.decodeFromString<JsMediaPayload>(rawJson) }.getOrNull()
            ?: return
        val tabId = tabIdProvider()
        if (tabId.isEmpty()) return
        onStateReceived(
            MediaSessionState(
                tabId = tabId,
                hasMedia = parsed.hasMedia,
                isPlaying = parsed.isPlaying,
                title = parsed.title.take(180),
                artist = parsed.artist.take(140),
                pageHost = parsed.pageHost.take(120),
                pageUrl = parsed.pageUrl.take(1024),
                artworkUrl = parsed.artworkUrl.take(1024),
                streamUrl = parsed.streamUrl.take(2048),
                positionMs = parsed.positionMs.coerceAtLeast(0L),
                durationMs = parsed.durationMs.coerceAtLeast(0L),
                videoWidth = parsed.videoWidth.coerceIn(0, 7680),
                videoHeight = parsed.videoHeight.coerceIn(0, 7680),
            ),
        )
    }
}

class NexusJsReaderBridge(
    private val onArticleExtracted: (ReaderArticle?) -> Unit,
) {
    private val json = Json { ignoreUnknownKeys = true }

    @JavascriptInterface
    fun onReaderJson(rawJson: String) {
        if (rawJson.isBlank() || rawJson.length > 512_000) {
            onArticleExtracted(null)
            return
        }
        val article = runCatching {
            json.decodeFromString<ReaderArticle>(rawJson)
        }.getOrNull()
        onArticleExtracted(article)
    }
}
