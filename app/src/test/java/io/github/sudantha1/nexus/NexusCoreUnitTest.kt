package io.github.sudantha1.nexus

import io.github.sudantha1.nexus.core.model.BackupPayload
import io.github.sudantha1.nexus.core.model.BookmarkItem
import io.github.sudantha1.nexus.core.model.BrowserSettings
import io.github.sudantha1.nexus.core.model.ScriptRunAt
import io.github.sudantha1.nexus.core.model.SearchEngineConfig
import io.github.sudantha1.nexus.core.model.SitePolicy
import io.github.sudantha1.nexus.core.model.ThemeMode
import io.github.sudantha1.nexus.core.player.NextPlayerIntegration
import io.github.sudantha1.nexus.core.power.UserScriptEngine
import io.github.sudantha1.nexus.core.privacy.AdBlockEngine
import io.github.sudantha1.nexus.core.privacy.UrlGuard
import io.github.sudantha1.nexus.core.security.AtomicFileStore
import io.github.sudantha1.nexus.core.security.EncryptedBackupManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.GeneralSecurityException

class NexusCoreUnitTest {

    @Test
    fun urlGuard_stripsTrackingParametersAndPreservesFunctionalArgsAndFragments() {
        val dirty = "https://example.com/article?id=42&utm_source=newsletter&fbclid=IwAR123&lang=si&gclid=abc#section-2"
        val cleaned = UrlGuard.cleanTrackingParams(dirty)
        assertEquals("https://example.com/article?id=42&lang=si#section-2", cleaned)

        val onlyTracking = "https://news.lk/post?utm_medium=social&mc_eid=999"
        assertEquals("https://news.lk/post", UrlGuard.cleanTrackingParams(onlyTracking))
    }

    @Test
    fun urlGuard_resolvesBangsDomainsHttpsUpgradesAndUnicodeQueries() {
        val engines = SearchEngineConfig.builtInEngines()

        // !bang search resolution
        val ghUrl = UrlGuard.resolveInputToUrl(
            rawInput = "!gh sudantha1/Nexus",
            searchEngines = engines,
            defaultEngineId = "ddg",
            httpsOnlyEnabled = true,
        )
        assertEquals("https://github.com/search?q=sudantha1%2FNexus", ghUrl)

        // HTTP -> HTTPS auto-upgrade
        val upgraded = UrlGuard.resolveInputToUrl(
            rawInput = "http://example.org/test?utm_campaign=spring",
            searchEngines = engines,
            defaultEngineId = "ddg",
            httpsOnlyEnabled = true,
        )
        assertEquals("https://example.org/test", upgraded)

        // Sinhala Unicode search query encoding
        val sinhalaSearch = UrlGuard.resolveInputToUrl(
            rawInput = "ශ්‍රී ලංකා ප්‍රවෘත්ති",
            searchEngines = engines,
            defaultEngineId = "ddg",
            httpsOnlyEnabled = true,
        )
        assertTrue(sinhalaSearch.startsWith("https://duckduckgo.com/?q="))

        // Localhost preserves HTTP
        val local = UrlGuard.resolveInputToUrl(
            rawInput = "localhost:8080/api",
            searchEngines = engines,
            defaultEngineId = "ddg",
            httpsOnlyEnabled = true,
        )
        assertEquals("http://localhost:8080/api", local)
    }

    @Test
    fun urlGuard_detectsDirectMediaStreamsAndMimeTypes() {
        assertTrue(UrlGuard.isDirectMediaStreamUrl("https://cdn.example.com/live/master.m3u8?token=1"))
        assertTrue(UrlGuard.isDirectMediaStreamUrl("https://cdn.example.com/video/clip.mp4"))
        assertFalse(UrlGuard.isDirectMediaStreamUrl("https://example.com/index.html"))

        assertEquals(
            "application/vnd.apple.mpegurl",
            UrlGuard.inferMediaMimeType("https://stream.example.com/playlist.m3u8"),
        )
        assertEquals(
            "application/dash+xml",
            UrlGuard.inferMediaMimeType("https://stream.example.com/manifest.mpd"),
        )
        assertEquals(
            "video/x-matroska",
            UrlGuard.inferMediaMimeType("https://stream.example.com/movie.mkv"),
        )
    }

    @Test
    fun adBlockEngine_blocksEasyListHostsThirdPartyAndRespectsAllowlist() {
        val engine = AdBlockEngine()
        engine.loadFromRawRules(
            """
            ! Sample rules
            @@||trusted.ads.example.com^
            ||doubleclick.net^
            ||tracker.thirdparty.io^${'$'}third-party
            0.0.0.0 coinhive.com
            /pagead/js/adsbygoogle.js
            """.trimIndent(),
        )

        // Domain & subdomain block
        assertTrue(
            engine.shouldBlock(
                requestUrl = "https://ad.doubleclick.net/pixel.gif",
                pageUrl = "https://news.example.com/",
            ).blocked,
        )

        // Hosts-file crypto-miner block
        assertTrue(
            engine.shouldBlock(
                requestUrl = "https://coinhive.com/lib/miner.js",
                pageUrl = "https://site.org/",
            ).blocked,
        )

        // Allowlist exception takes precedence
        assertFalse(
            engine.shouldBlock(
                requestUrl = "https://trusted.ads.example.com/sdk.js",
                pageUrl = "https://news.example.com/",
            ).blocked,
        )

        // Third-party flag blocks cross-site but allows first-party
        assertTrue(
            engine.shouldBlock(
                requestUrl = "https://cdn.tracker.thirdparty.io/ping",
                pageUrl = "https://unrelated.com/",
            ).blocked,
        )
        assertFalse(
            engine.shouldBlock(
                requestUrl = "https://cdn.tracker.thirdparty.io/app.js",
                pageUrl = "https://www.thirdparty.io/home",
            ).blocked,
        )

        // Path token block
        assertTrue(
            engine.shouldBlock(
                requestUrl = "https://example.net/pagead/js/adsbygoogle.js",
                pageUrl = "https://example.net/",
            ).blocked,
        )
    }

    @Test
    fun atomicFileStore_andEncryptedBackupManager_roundTripAndDetectTampering() {
        val tempDir = Files.createTempDirectory("nexus_test").toFile()
        try {
            val targetFile = File(tempDir, "backup.enc.json")
            val payload = BackupPayload(
                exportedAtEpochMs = 1_750_000_000_000L,
                settings = BrowserSettings(themeMode = ThemeMode.AMOLED, httpsOnlyMode = true),
                bookmarks = listOf(
                    BookmarkItem(
                        id = "b1",
                        title = "සිංහල යුනිකෝඩ් පිටුව",
                        url = "https://si.wikipedia.org/",
                        createdAtEpochMs = 1234L,
                    ),
                ),
                sitePolicies = mapOf("example.com" to SitePolicy(host = "example.com", javascriptEnabled = false)),
                customSearchEngines = emptyList(),
                userScripts = emptyList(),
            )

            EncryptedBackupManager.exportToLocalFileAtomically(
                targetFile = targetFile,
                payload = payload,
                passphrase = "correct-horse-battery",
            )

            val rawOnDisk = AtomicFileStore.readTextOrNull(targetFile)
            assertNotNull(rawOnDisk)
            assertFalse(rawOnDisk!!.contains("wikipedia.org"))

            val restored = EncryptedBackupManager.decryptJsonToPayload(
                encryptedEnvelopeJson = rawOnDisk,
                passphrase = "correct-horse-battery",
            )
            assertEquals(ThemeMode.AMOLED, restored.settings.themeMode)
            assertEquals("සිංහල යුනිකෝඩ් පිටුව", restored.bookmarks.first().title)
            assertFalse(restored.sitePolicies.getValue("example.com").javascriptEnabled)

            // Wrong passphrase must fail GCM authentication cleanly
            var failedWithSecurityException = false
            try {
                EncryptedBackupManager.decryptJsonToPayload(rawOnDisk, "wrong-passphrase")
            } catch (_: GeneralSecurityException) {
                failedWithSecurityException = true
            }
            assertTrue(failedWithSecurityException)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun userScriptEngine_parsesMetadataMatchesUrlsAndSandboxesBridges() {
        val src = """
            // ==UserScript==
            // @name        YouTube Clean Helper
            // @match       https://*.youtube.com/*
            // @exclude     https://accounts.youtube.com/*
            // @run-at      document-start
            // ==/UserScript==
            document.documentElement.dataset.clean = '1';
        """.trimIndent()

        val parsed = UserScriptEngine.parseFromSource(src)
        assertEquals("YouTube Clean Helper", parsed.name)
        assertEquals(ScriptRunAt.DOCUMENT_START, parsed.runAt)

        val matched = UserScriptEngine.matchingScriptsForUrl(
            scripts = listOf(parsed),
            url = "https://m.youtube.com/watch?v=123",
            stage = ScriptRunAt.DOCUMENT_START,
        )
        assertEquals(1, matched.size)

        val excluded = UserScriptEngine.matchingScriptsForUrl(
            scripts = listOf(parsed),
            url = "https://accounts.youtube.com/signin",
            stage = ScriptRunAt.DOCUMENT_START,
        )
        assertTrue(excluded.isEmpty())

        val wrapped = UserScriptEngine.wrapInSandbox(parsed)
        assertTrue(wrapped.contains("const NexusMedia = undefined;"))
        assertTrue(wrapped.contains("const NexusReader = undefined;"))
    }

    @Test
    fun nextPlayerIntegration_sanitizesHeadersArrayPerPlayerApiSpec() {
        val headers = NextPlayerIntegration.buildSanitizedHeadersArray(
            userAgent = "Nexus/1.0\r\nInjected: bad",
            referer = "https://m.youtube.com/watch?v=abc",
            cookies = "SID=xyz;\u0000HSID=123",
        )
        assertArrayEquals(
            arrayOf(
                "User-Agent",
                "Nexus/1.0Injected: bad",
                "Referer",
                "https://m.youtube.com/watch?v=abc",
                "Cookie",
                "SID=xyz;HSID=123",
            ),
            headers,
        )
    }
}
