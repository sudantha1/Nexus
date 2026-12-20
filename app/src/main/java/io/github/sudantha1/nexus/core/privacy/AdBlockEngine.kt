package io.github.sudantha1.nexus.core.privacy

import android.content.Context
import android.webkit.WebResourceResponse
import io.github.sudantha1.nexus.core.model.BlockedRequestEntry
import io.github.sudantha1.nexus.core.security.AtomicFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

data class BlockDecision(
    val blocked: Boolean,
    val matchedRule: String? = null,
)

/**
 * High-speed, low-RAM network-level request blocker for WebView.shouldInterceptRequest.
 * Supports EasyList domain anchors (||domain^, $third-party, @@||allow^), URL path rules,
 * and standard hosts-file lines (0.0.0.0 / 127.0.0.1 domain).
 * Strictly operates at WebView request interception level (no DoH, no VPN/proxy routing).
 */
class AdBlockEngine {

    private data class RuleSnapshot(
        val blockedDomainsAll: Set<String> = emptySet(),
        val blockedDomainsThirdParty: Set<String> = emptySet(),
        val allowedDomains: Set<String> = emptySet(),
        val blockedPathTokens: List<String> = emptyList(),
        val allowedPathTokens: List<String> = emptyList(),
        val totalRuleCount: Int = 0,
    )

    @Volatile
    private var snapshot = RuleSnapshot()

    private val totalBlockedCounter = AtomicLong(0L)
    private val entryIdGenerator = AtomicLong(0L)

    private val _totalBlockedCount = MutableStateFlow(0L)
    val totalBlockedCount: StateFlow<Long> = _totalBlockedCount.asStateFlow()

    private val _ruleCount = MutableStateFlow(0)
    val ruleCount: StateFlow<Int> = _ruleCount.asStateFlow()

    private val _recentBlocked = MutableStateFlow<List<BlockedRequestEntry>>(emptyList())
    val recentBlocked: StateFlow<List<BlockedRequestEntry>> = _recentBlocked.asStateFlow()

    private val logLock = Any()
    private val ringBuffer = ArrayDeque<BlockedRequestEntry>(MAX_LOG_ENTRIES)

    fun loadFromRawRules(vararg ruleSources: String) {
        val blockedAll = HashSet<String>(2048)
        val blocked3p = HashSet<String>(1024)
        val allowedDom = HashSet<String>(128)
        val blockedPaths = ArrayList<String>(128)
        val allowedPaths = ArrayList<String>(32)

        for (source in ruleSources) {
            source.lineSequence().forEach { rawLine ->
                parseLine(
                    rawLine = rawLine,
                    blockedAll = blockedAll,
                    blocked3p = blocked3p,
                    allowedDom = allowedDom,
                    blockedPaths = blockedPaths,
                    allowedPaths = allowedPaths,
                )
            }
        }

        val count = blockedAll.size + blocked3p.size + allowedDom.size +
            blockedPaths.size + allowedPaths.size
        snapshot = RuleSnapshot(
            blockedDomainsAll = blockedAll,
            blockedDomainsThirdParty = blocked3p,
            allowedDomains = allowedDom,
            blockedPathTokens = blockedPaths.distinct(),
            allowedPathTokens = allowedPaths.distinct(),
            totalRuleCount = count,
        )
        _ruleCount.value = count
    }

    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) {
        val bundled = runCatching {
            context.assets.open("adblock/default_rules.txt").bufferedReader(StandardCharsets.UTF_8).use {
                it.readText()
            }
        }.getOrDefault("")

        val customFile = customRulesFile(context)
        val custom = AtomicFileStore.readTextOrNull(customFile).orEmpty()
        loadFromRawRules(bundled, custom)
    }

    suspend fun updateFromRemoteHttpsUrl(context: Context, filterUrl: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = filterUrl.trim()
                require(trimmed.startsWith("https://", ignoreCase = true)) {
                    "Filter list URL must use HTTPS."
                }
                val connection = (URL(trimmed).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 12_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "NexusBrowser/1.0")
                }
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        error("HTTP $code while fetching filter list")
                    }
                    val bytes = connection.inputStream.use { stream ->
                        val data = stream.readBytes()
                        require(data.size <= 5 * 1024 * 1024) {
                            "Filter list exceeds 5 MB low-RAM safety cap."
                        }
                        data
                    }
                    val downloadedRules = bytes.toString(StandardCharsets.UTF_8)
                    AtomicFileStore.writeTextAtomically(customRulesFile(context), downloadedRules)
                    initialize(context)
                    snapshot.totalRuleCount
                } finally {
                    connection.disconnect()
                }
            }
        }

    /**
     * Thread-safe, zero-lock hot-path evaluation invoked on WebView IO interceptor thread.
     */
    fun shouldBlock(
        requestUrl: String,
        pageUrl: String?,
        recordHit: Boolean = true,
    ): BlockDecision {
        if (requestUrl.isBlank()) return BlockDecision(false)
        val lowerUrl = requestUrl.lowercase(Locale.ROOT)
        if (!lowerUrl.startsWith("http://") && !lowerUrl.startsWith("https://")) {
            return BlockDecision(false)
        }

        val reqHost = extractHostFast(lowerUrl) ?: return BlockDecision(false)
        val pageHost = pageUrl?.let { extractHostFast(it.lowercase(Locale.ROOT)) }.orEmpty()
        val isThirdParty = pageHost.isNotEmpty() && !isSameRegistrableSite(reqHost, pageHost)

        val snap = snapshot

        // 1. Check allowlist exceptions first
        if (matchesDomainSet(reqHost, snap.allowedDomains) != null) {
            return BlockDecision(false)
        }
        for (allowToken in snap.allowedPathTokens) {
            if (lowerUrl.contains(allowToken)) {
                return BlockDecision(false)
            }
        }

        // 2. Check unconditional domain block rules
        matchesDomainSet(reqHost, snap.blockedDomainsAll)?.let { matchedDomain ->
            return onBlocked(requestUrl, pageHost, "||$matchedDomain^", recordHit)
        }

        // 3. Check third-party domain block rules
        if (isThirdParty) {
            matchesDomainSet(reqHost, snap.blockedDomainsThirdParty)?.let { matchedDomain ->
                return onBlocked(requestUrl, pageHost, "||$matchedDomain^\$third-party", recordHit)
            }
        }

        // 4. Check URL path/script substring rules
        for (token in snap.blockedPathTokens) {
            if (lowerUrl.contains(token)) {
                return onBlocked(requestUrl, pageHost, token, recordHit)
            }
        }

        return BlockDecision(false)
    }

    fun clearLogs() {
        synchronized(logLock) {
            ringBuffer.clear()
            _recentBlocked.value = emptyList()
        }
    }

    private fun onBlocked(
        requestUrl: String,
        pageHost: String,
        rule: String,
        recordHit: Boolean,
    ): BlockDecision {
        if (recordHit) {
            val total = totalBlockedCounter.incrementAndGet()
            _totalBlockedCount.value = total
            val entry = BlockedRequestEntry(
                id = entryIdGenerator.incrementAndGet(),
                timestampEpochMs = System.currentTimeMillis(),
                requestUrl = requestUrl.take(220),
                pageHost = pageHost,
                matchedRule = rule,
            )
            synchronized(logLock) {
                if (ringBuffer.size >= MAX_LOG_ENTRIES) {
                    ringBuffer.removeFirst()
                }
                ringBuffer.addLast(entry)
                _recentBlocked.value = ringBuffer.toList().asReversed()
            }
        }
        return BlockDecision(blocked = true, matchedRule = rule)
    }

    private fun parseLine(
        rawLine: String,
        blockedAll: MutableSet<String>,
        blocked3p: MutableSet<String>,
        allowedDom: MutableSet<String>,
        blockedPaths: MutableList<String>,
        allowedPaths: MutableList<String>,
    ) {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("#") || line.startsWith("[")) {
            return
        }
        // Skip cosmetic CSS rules (## / #@#) in network interceptor
        if (line.contains("##") || line.contains("#@#") || line.contains("#?#")) {
            return
        }

        // Hosts-file syntax: 0.0.0.0 tracker.example.com or 127.0.0.1 ad.example.com
        if (line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ") ||
            line.startsWith("0.0.0.0\t") || line.startsWith("127.0.0.1\t")
        ) {
            val parts = line.split(WHITESPACE_REGEX)
            if (parts.size >= 2) {
                val host = parts[1].substringBefore('#').trim().lowercase(Locale.ROOT)
                if (isValidDomainToken(host) && host != "localhost" && host != "0.0.0.0") {
                    blockedAll.add(host)
                }
            }
            return
        }

        val isException = line.startsWith("@@")
        val body = if (isException) line.removePrefix("@@") else line
        val rulePart = body.substringBefore('$')
        val optionsPart = body.substringAfter('$', "").lowercase(Locale.ROOT)
        val thirdPartyOnly = optionsPart.contains("third-party") && !optionsPart.contains("~third-party")

        if (rulePart.startsWith("||")) {
            val withoutAnchor = rulePart.removePrefix("||").trimEnd('^', '/')
            if ('/' !in withoutAnchor && '*' !in withoutAnchor) {
                val domain = withoutAnchor.lowercase(Locale.ROOT)
                if (isValidDomainToken(domain)) {
                    when {
                        isException -> allowedDom.add(domain)
                        thirdPartyOnly -> blocked3p.add(domain)
                        else -> blockedAll.add(domain)
                    }
                }
            } else {
                val token = withoutAnchor.replace("^", "").lowercase(Locale.ROOT)
                if (token.length >= 5) {
                    if (isException) allowedPaths.add(token) else blockedPaths.add(token)
                }
            }
        } else if (rulePart.startsWith("/") && !rulePart.endsWith("/")) {
            val token = rulePart.lowercase(Locale.ROOT)
            if (token.length >= 5) {
                if (isException) allowedPaths.add(token) else blockedPaths.add(token)
            }
        } else if (isValidDomainToken(rulePart.lowercase(Locale.ROOT))) {
            val domain = rulePart.lowercase(Locale.ROOT)
            if (isException) allowedDom.add(domain) else blockedAll.add(domain)
        }
    }

    private fun matchesDomainSet(host: String, domainSet: Set<String>): String? {
        if (domainSet.isEmpty()) return null
        if (host in domainSet) return host
        var dotIndex = host.indexOf('.')
        while (dotIndex != -1 && dotIndex < host.length - 1) {
            val suffix = host.substring(dotIndex + 1)
            if (suffix in domainSet) return suffix
            dotIndex = host.indexOf('.', dotIndex + 1)
        }
        return null
    }

    companion object {
        private const val MAX_LOG_ENTRIES = 100
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val EMPTY_BYTES = ByteArray(0)

        fun customRulesFile(context: Context): File =
            File(context.filesDir, "adblock/custom_rules.txt")

        fun createBlockedResponse(): WebResourceResponse = WebResourceResponse(
            "text/plain",
            "UTF-8",
            204,
            "Blocked",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(EMPTY_BYTES),
        )

        fun extractHostFast(lowerUrl: String): String? {
            val schemeEnd = lowerUrl.indexOf("://")
            if (schemeEnd == -1) return null
            val start = schemeEnd + 3
            if (start >= lowerUrl.length) return null
            var end = start
            while (end < lowerUrl.length) {
                val c = lowerUrl[end]
                if (c == '/' || c == '?' || c == '#' || c == ':') break
                end++
            }
            if (end <= start) return null
            val authority = lowerUrl.substring(start, end)
            val atIdx = authority.lastIndexOf('@')
            val host = if (atIdx != -1) authority.substring(atIdx + 1) else authority
            return host.trimEnd('.').takeIf { it.isNotEmpty() }
        }

        fun isSameRegistrableSite(hostA: String, hostB: String): Boolean {
            if (hostA == hostB) return true
            val baseA = registrableBase(hostA)
            val baseB = registrableBase(hostB)
            return baseA == baseB
        }

        private fun registrableBase(host: String): String {
            val parts = host.split('.')
            if (parts.size <= 2) return host
            val lastTwo = "${parts[parts.size - 2]}.${parts.last()}"
            // Handle common 2-part ccTLD suffixes like .co.uk, .lk, .com.au, .ac.lk
            val secondLast = parts[parts.size - 2]
            if (parts.last().length == 2 && secondLast.length <= 3 && parts.size >= 3) {
                return "${parts[parts.size - 3]}.$lastTwo"
            }
            return lastTwo
        }

        private fun isValidDomainToken(token: String): Boolean {
            if (token.length < 4 || '.' !in token) return false
            return token.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' }
        }
    }
}
