package io.github.sudantha1.nexus.core.player

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import io.github.sudantha1.nexus.core.privacy.UrlGuard

data class NextPlayerRequest(
    val streamUrl: String,
    val mimeType: String? = null,
    val title: String = "",
    val positionMs: Long = 0L,
    val userAgent: String = "",
    val referer: String = "",
    val cookies: String = "",
    val backgroundPlay: Boolean = false,
)

data class NextPlayerPlaybackResult(
    val succeeded: Boolean,
    val canceled: Boolean,
    val failed: Boolean,
    val lastUri: String?,
    val endBy: String?,
    val lastPositionMs: Int?,
    val durationMs: Int?,
)

/**
 * Official Intent & Result integration with sudantha1/nextplayer (dev.anilbeesetti.nextplayer).
 * Implements the Next Player VIEW contract (PLAYER_API.md):
 * - Explicit PlayerActivity component addressing (release + .debug package detection)
 * - Concrete MIME inference (.m3u8 -> application/vnd.apple.mpegurl, .mpd -> application/dash+xml, etc.)
 * - Alternating String[] "headers" extra (User-Agent, Referer, Cookie) sanitized per spec
 * - Int "position" extra (ms), "title", "background", and "return_result" = true
 * - Result parsing for action "com.mxtech.intent.result.VIEW"
 */
object NextPlayerIntegration {

    const val PACKAGE_RELEASE = "dev.anilbeesetti.nextplayer"
    const val PACKAGE_DEBUG = "dev.anilbeesetti.nextplayer.debug"
    const val PLAYER_ACTIVITY_CLASS = "dev.anilbeesetti.nextplayer.feature.player.PlayerActivity"
    const val RESULT_ACTION = "com.mxtech.intent.result.VIEW"
    const val NEXTPLAYER_RELEASES_URL = "https://github.com/sudantha1/nextplayer/releases"

    fun resolveInstalledNextPlayerPackage(context: Context): String? {
        val pm = context.packageManager
        return listOf(PACKAGE_RELEASE, PACKAGE_DEBUG).firstOrNull { pkg ->
            isPackageInstalled(pm, pkg)
        }
    }

    fun buildNextPlayerIntent(
        targetPackage: String,
        request: NextPlayerRequest,
    ): Intent {
        val mediaUri = Uri.parse(request.streamUrl)
        val mime = UrlGuard.inferMediaMimeType(request.streamUrl, request.mimeType)

        return Intent(Intent.ACTION_VIEW).apply {
            setClassName(targetPackage, PLAYER_ACTIVITY_CLASS)
            setDataAndType(mediaUri, mime)

            if (request.title.isNotBlank()) {
                putExtra("title", request.title.trim())
            }
            if (request.positionMs >= 0L) {
                val clampedPos = request.positionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                putExtra("position", clampedPos)
            }

            val headers = buildSanitizedHeadersArray(
                userAgent = request.userAgent,
                referer = request.referer,
                cookies = request.cookies,
            )
            if (headers.isNotEmpty()) {
                putExtra("headers", headers)
            }

            if (request.backgroundPlay) {
                putExtra("background", true)
            }
            putExtra("return_result", true)

            if (mediaUri.scheme.equals("content", ignoreCase = true)) {
                clipData = ClipData.newRawUri("Playback media", mediaUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun buildSystemChooserIntent(request: NextPlayerRequest): Intent {
        val mediaUri = Uri.parse(request.streamUrl)
        val mime = UrlGuard.inferMediaMimeType(request.streamUrl, request.mimeType)
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(mediaUri, mime)
            if (request.title.isNotBlank()) {
                putExtra("title", request.title.trim())
            }
            if (mediaUri.scheme.equals("content", ignoreCase = true)) {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return Intent.createChooser(viewIntent, "Play stream with")
    }

    fun parseActivityResult(resultCode: Int, data: Intent?): NextPlayerPlaybackResult {
        val position = data?.takeIf { it.hasExtra("position") }?.getIntExtra("position", 0)
        val duration = data?.takeIf { it.hasExtra("duration") }?.getIntExtra("duration", 0)
        val endBy = data?.getStringExtra("end_by")
        val lastUri = data?.dataString

        return NextPlayerPlaybackResult(
            succeeded = resultCode == Activity.RESULT_OK,
            canceled = resultCode == Activity.RESULT_CANCELED,
            failed = resultCode == Activity.RESULT_FIRST_USER,
            lastUri = lastUri,
            endBy = endBy,
            lastPositionMs = position,
            durationMs = duration,
        )
    }

    /**
     * Builds alternating key/value String[] headers sanitized of CR, LF, and NUL characters
     * as required by Next Player's HTTP header parser.
     */
    fun buildSanitizedHeadersArray(
        userAgent: String,
        referer: String,
        cookies: String,
    ): Array<String> {
        val pairs = ArrayList<String>(6)
        fun addHeader(name: String, rawValue: String) {
            val cleanVal = rawValue
                .replace("\r", "")
                .replace("\n", "")
                .replace("\u0000", "")
                .trim()
            if (cleanVal.isNotEmpty()) {
                pairs.add(name)
                pairs.add(cleanVal)
            }
        }

        addHeader("User-Agent", userAgent)
        if (referer.startsWith("http://", true) || referer.startsWith("https://", true)) {
            addHeader("Referer", referer)
        }
        addHeader("Cookie", cookies)
        return pairs.toTypedArray()
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            pm.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)
    }
}
