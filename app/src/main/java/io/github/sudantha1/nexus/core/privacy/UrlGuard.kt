package io.github.sudantha1.nexus.core.privacy

import android.content.Intent
import android.net.Uri
import io.github.sudantha1.nexus.core.model.RedirectHop
import io.github.sudantha1.nexus.core.model.RedirectPreviewResult
import io.github.sudantha1.nexus.core.model.SearchEngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class SanitizedExternalIntent(
    val intent: Intent?,
    val fallbackUrl: String?,
    val targetScheme: String,
    val targetPackage: String?,
)

/**
 * URL privacy cleaner, HTTPS-Only auto-upgrader, !bang search resolver,
 * shortener redirect inspector, media stream detector, and safe external intent sanitizer.
 */
object UrlGuard {

    private val TRACKING_EXACT_PARAMS = setOf(
        "fbclid",
        "gclid",
        "dclid",
        "gbraid",
        "wbraid",
        "msclkid",
        "twclid",
        "igshid",
        "mc_eid",
        "mc_cid",
        "yclid",
        "ysclid",
        "_hsenc",
        "_hsmi",
        "hsctatracking",
        "vero_id",
        "vero_conv",
        "oly_anon_id",
        "oly_enc_id",
        "rb_clickid",
        "s_kwcid",
        "wickedid",
        "mkt_tok",
        "__s",
        "_openstat",
        "spm",
        "scm",
        "ref_src",
        "ref_url",
    )

    private val TRACKING_PREFIXES = listOf(
        "utm_",
        "mtm_",
        "pk_",
        "ga_",
        "hsa_",
    )

    private val KNOWN_SHORTENER_HOSTS = setOf(
        "bit.ly",
        "tinyurl.com",
        "t.co",
        "goo.gl",
        "ow.ly",
        "is.gd",
        "v.gd",
        "buff.ly",
        "cutt.ly",
        "rb.gy",
        "shorturl.at",
        "rebrand.ly",
        "tiny.cc",
        "bl.ink",
        "lnkd.in",
        "youtu.be",
    )

    private val DIRECT_MEDIA_EXTENSIONS = setOf(
        "mp4",
        "mkv",
        "webm",
        "m3u8",
        "mpd",
        "mov",
        "m4v",
        "avi",
        "ts",
        "flv",
        "3gp",
        "mp3",
        "m4a",
        "flac",
        "ogg",
        "opus",
        "wav",
    )

    private val DIRECT_MEDIA_MIMES = setOf(
        "application/vnd.apple.mpegurl",
        "application/x-mpegurl",
        "audio/mpegurl",
        "audio/x-mpegurl",
        "application/dash+xml",
    )

    /**
     * Strips marketing/analytics tracking parameters while preserving functional query args and fragments.
     */
    fun cleanTrackingParams(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }

        val fragmentIndex = trimmed.indexOf('#')
        val withoutFragment = if (fragmentIndex >= 0) trimmed.substring(0, fragmentIndex) else trimmed
        val fragment = if (fragmentIndex >= 0) trimmed.substring(fragmentIndex) else ""

        val queryIndex = withoutFragment.indexOf('?')
        if (queryIndex < 0 || queryIndex == withoutFragment.length - 1) {
            return trimmed
        }

        val base = withoutFragment.substring(0, queryIndex)
        val rawQuery = withoutFragment.substring(queryIndex + 1)
        val pairs = rawQuery.split('&')
        var removedAny = false
        val retained = ArrayList<String>(pairs.size)

        for (pair in pairs) {
            if (pair.isEmpty()) continue
            val key = pair.substringBefore('=').lowercase(Locale.ROOT)
            if (isTrackingParameter(key)) {
                removedAny = true
            } else {
                retained.add(pair)
            }
        }

        if (!removedAny) return trimmed
        return if (retained.isEmpty()) {
            base + fragment
        } else {
            "$base?${retained.joinToString("&")}$fragment"
        }
    }

    fun isTrackingParameter(lowerKey: String): Boolean {
        if (lowerKey in TRACKING_EXACT_PARAMS) return true
        return TRACKING_PREFIXES.any { lowerKey.startsWith(it) }
    }

    /**
     * Upgrades http:// URLs to https:// unless the host is localhost/loopback or explicitly exempted.
     */
    fun upgradeToHttpsIfApplicable(
        url: String,
        httpsOnlyEnabled: Boolean,
        allowedCleartextHosts: Set<String> = emptySet(),
    ): String {
        if (!httpsOnlyEnabled) return url
        if (!url.startsWith("http://", ignoreCase = true)) return url
        val host = extractNormalizedHost(url) ?: return url
        if (isLocalLoopbackHost(host) || host in allowedCleartextHosts) {
            return url
        }
        return "https://" + url.substring("http://".length)
    }

    fun isLocalLoopbackHost(host: String): Boolean {
        val h = host.lowercase(Locale.ROOT)
        return h == "localhost" || h == "127.0.0.1" || h == "[::1]" || h.endsWith(".localhost")
    }

    fun extractNormalizedHost(url: String): String? {
        return runCatching {
            URI(url.trim()).host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.trimEnd('.')
                ?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: AdBlockEngine.extractHostFast(url.trim().lowercase(Locale.ROOT))
            ?.removePrefix("www.")
    }

    /**
     * Resolves user address-bar input:
     * - !bang shortcuts (!g, !ddg, !gh, !yt, or custom user bangs)
     * - Direct URLs (https://, http://, about:blank, file:// snapshot)
     * - Bare domains / IPs (example.com, 192.168.1.1:8080)
     * - Search queries using the active default SearchEngineConfig
     */
    fun resolveInputToUrl(
        rawInput: String,
        searchEngines: List<SearchEngineConfig>,
        defaultEngineId: String,
        httpsOnlyEnabled: Boolean,
        stripTracking: Boolean = true,
        allowedCleartextHosts: Set<String> = emptySet(),
    ): String {
        val input = rawInput.trim()
        if (input.isEmpty()) return "about:blank"
        if (input.equals("about:blank", ignoreCase = true)) return "about:blank"

        // 1. Check !bang prefix or suffix
        if (input.startsWith("!")) {
            val firstSpace = input.indexOf(' ')
            val bangToken = (if (firstSpace > 0) input.substring(0, firstSpace) else input)
                .lowercase(Locale.ROOT)
            val matchedEngine = searchEngines.firstOrNull {
                it.bang.lowercase(Locale.ROOT) == bangToken
            }
            if (matchedEngine != null) {
                val query = if (firstSpace > 0) input.substring(firstSpace + 1).trim() else ""
                return buildSearchUrl(matchedEngine.queryUrlTemplate, query)
            }
        }

        // 2. Explicit scheme
        if (input.startsWith("https://", ignoreCase = true) ||
            input.startsWith("http://", ignoreCase = true)
        ) {
            val upgraded = upgradeToHttpsIfApplicable(input, httpsOnlyEnabled, allowedCleartextHosts)
            return if (stripTracking) cleanTrackingParams(upgraded) else upgraded
        }

        // 3. Looks like a domain or host[:port][/path] without spaces
        if (' ' !in input && looksLikeHostOrDomain(input)) {
            val hostCandidate = input.substringBefore('/').substringBefore(':')
            val scheme = if (!httpsOnlyEnabled || isLocalLoopbackHost(hostCandidate)) {
                if (isLocalLoopbackHost(hostCandidate)) "http://" else "https://"
            } else {
                "https://"
            }
            val full = "$scheme$input"
            return if (stripTracking) cleanTrackingParams(full) else full
        }

        // 4. Fallback to selected default search engine
        val engine = searchEngines.firstOrNull { it.id == defaultEngineId }
            ?: SearchEngineConfig.builtInEngines().first()
        return buildSearchUrl(engine.queryUrlTemplate, input)
    }

    fun buildSearchUrl(template: String, query: String): String {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        return if (template.contains("%s")) {
            template.replace("%s", encoded)
        } else {
            "$template$encoded"
        }
    }

    fun looksLikeHostOrDomain(input: String): Boolean {
        val authority = input.substringBefore('/').substringBefore('?')
        val host = authority.substringBefore(':')
        val port = authority.substringAfter(':', "")
        if (port.isNotEmpty() && port.toIntOrNull() == null) return false
        if (isLocalLoopbackHost(host)) return true
        // IPv4 check
        val ipv4Parts = host.split('.')
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            return true
        }
        if ('.' !in host || host.startsWith('.') || host.endsWith('.')) return false
        val tld = host.substringAfterLast('.')
        return tld.length in 2..18 && tld.all { it.isLetter() }
    }

    fun isShortenerUrl(url: String): Boolean {
        val host = AdBlockEngine.extractHostFast(url.lowercase(Locale.ROOT))?.removePrefix("www.")
            ?: return false
        return host in KNOWN_SHORTENER_HOSTS
    }

    /**
     * Safely previews redirect hops without loading scripts, cookies, or WebView renderers.
     */
    suspend fun previewRedirects(
        startUrl: String,
        stripTracking: Boolean = true,
        maxHops: Int = 8,
    ): RedirectPreviewResult = withContext(Dispatchers.IO) {
        val hops = mutableListOf<RedirectHop>()
        var currentUrl = startUrl.trim()

        for (step in 1..maxHops) {
            val result = runCatching {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 5_000
                    readTimeout = 5_000
                    requestMethod = "HEAD"
                    setRequestProperty("User-Agent", "NexusBrowser/1.0")
                }
                try {
                    var code = conn.responseCode
                    var location = conn.getHeaderField("Location")
                    // Some servers reject HEAD with 405/403; retry gracefully with closed GET
                    if (code == HttpURLConnection.HTTP_BAD_METHOD || code == HttpURLConnection.HTTP_FORBIDDEN) {
                        conn.disconnect()
                        val getConn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                            instanceFollowRedirects = false
                            connectTimeout = 5_000
                            readTimeout = 5_000
                            requestMethod = "GET"
                            setRequestProperty("User-Agent", "NexusBrowser/1.0")
                        }
                        try {
                            code = getConn.responseCode
                            location = getConn.getHeaderField("Location")
                        } finally {
                            getConn.disconnect()
                        }
                    }
                    Pair(code, location)
                } finally {
                    conn.disconnect()
                }
            }

            if (result.isFailure) {
                val finalClean = if (stripTracking) cleanTrackingParams(currentUrl) else currentUrl
                return@withContext RedirectPreviewResult(
                    originalUrl = startUrl,
                    finalCleanedUrl = finalClean,
                    hops = hops,
                    errorMessage = result.exceptionOrNull()?.message ?: "Unable to resolve redirect",
                )
            }

            val (statusCode, locationHeader) = result.getOrThrow()
            hops.add(RedirectHop(step = step, url = currentUrl, statusCode = statusCode))

            if (statusCode in setOf(301, 302, 303, 307, 308) && !locationHeader.isNullOrBlank()) {
                val resolvedNext = runCatching {
                    URL(URL(currentUrl), locationHeader).toString()
                }.getOrDefault(locationHeader)
                currentUrl = resolvedNext
            } else {
                break
            }
        }

        val cleanedFinal = if (stripTracking) cleanTrackingParams(currentUrl) else currentUrl
        RedirectPreviewResult(
            originalUrl = startUrl,
            finalCleanedUrl = cleanedFinal,
            hops = hops,
        )
    }

    /**
     * Detects direct media stream URLs (.mp4, .mkv, .webm, .m3u8, .mpd, etc.) eligible for NextPlayer handoff.
     */
    fun isDirectMediaStreamUrl(url: String, mimeType: String? = null): Boolean {
        val lowerMime = mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim().orEmpty()
        if (lowerMime.startsWith("video/") || lowerMime in DIRECT_MEDIA_MIMES) {
            return true
        }
        val cleanPath = url.substringBefore('#').substringBefore('?').lowercase(Locale.ROOT)
        val ext = cleanPath.substringAfterLast('.', "")
        return ext in DIRECT_MEDIA_EXTENSIONS
    }

    fun inferMediaMimeType(url: String, reportedMimeType: String? = null): String {
        val reported = reportedMimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim().orEmpty()
        if (reported.isNotEmpty() && reported != "application/octet-stream" && reported != "binary/octet-stream") {
            return reported
        }
        val cleanPath = url.substringBefore('#').substringBefore('?').lowercase(Locale.ROOT)
        return when (cleanPath.substringAfterLast('.', "")) {
            "m3u8" -> "application/vnd.apple.mpegurl"
            "mpd" -> "application/dash+xml"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "ts" -> "video/mp2t"
            "3gp" -> "video/3gpp"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> "video/*"
        }
    }

    /**
     * Sanitizes external deep-links and intent:// URIs against Intent Redirection attacks.
     * Always clears explicit component & selector and restricts to BROWSABLE activities.
     */
    fun parseSafeExternalIntent(rawUrl: String): SanitizedExternalIntent {
        val scheme = rawUrl.substringBefore(':').lowercase(Locale.ROOT)
        if (scheme in setOf("javascript", "file", "content", "data", "about", "blob")) {
            return SanitizedExternalIntent(null, null, scheme, null)
        }

        return try {
            val parsed = if (scheme == "intent") {
                Intent.parseUri(rawUrl, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(rawUrl))
            }

            val fallbackUrl = parsed.getStringExtra("browser_fallback_url")
                ?.takeIf {
                    it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("http://", ignoreCase = true)
                }

            // Security hardening: block targeting arbitrary internal/unexported components
            parsed.component = null
            parsed.selector = null
            parsed.clipData = null
            parsed.addCategory(Intent.CATEGORY_BROWSABLE)
            parsed.flags = Intent.FLAG_ACTIVITY_NEW_TASK

            SanitizedExternalIntent(
                intent = parsed,
                fallbackUrl = fallbackUrl,
                targetScheme = scheme,
                targetPackage = parsed.`package`,
            )
        } catch (_: Exception) {
            SanitizedExternalIntent(null, null, scheme, null)
        }
    }
}
