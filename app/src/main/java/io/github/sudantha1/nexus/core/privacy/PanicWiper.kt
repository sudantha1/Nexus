package io.github.sudantha1.nexus.core.privacy

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebViewDatabase
import io.github.sudantha1.nexus.core.media.MediaPlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * One-tap Panic / Wipe & Per-Origin Storage Cleaner.
 */
object PanicWiper {

    /**
     * Performs a complete session, cookie, DOM storage, cache, and WebView storage wipe.
     */
    suspend fun executePanicWipe(
        context: Context,
        onClearActiveWebViewsAndTabs: () -> Unit,
    ) {
        // 1. Stop foreground media playback notification & release audio focus immediately
        MediaPlaybackService.stopService(context)

        // 2. Detach/clear active WebView instances & reset tab state on Main thread
        withContext(Dispatchers.Main.immediate) {
            onClearActiveWebViewsAndTabs()
            clearAllCookiesSuspend()
            WebStorage.getInstance().deleteAllData()
            runCatching {
                val db = WebViewDatabase.getInstance(context)
                db.clearHttpAuthUsernamePassword()
                @Suppress("DEPRECATION")
                db.clearFormData()
            }
        }

        // 3. Wipe disk caches & serialized tab bundles on IO thread
        withContext(Dispatchers.IO) {
            deleteChildrenQuietly(context.cacheDir)
            deleteChildrenQuietly(File(context.filesDir, "tab_states"))
            deleteChildrenQuietly(File(context.applicationInfo.dataDir, "app_webview/Default/Cache"))
            deleteChildrenQuietly(File(context.applicationInfo.dataDir, "app_webview/Default/Code Cache"))
        }
    }

    /**
     * Clears WebStorage (IndexedDB / LocalStorage) and cookies for a specific site origin/host only.
     */
    suspend fun clearOriginStorage(host: String) = withContext(Dispatchers.Main.immediate) {
        val cleanHost = host.trim().lowercase().removePrefix("www.")
        if (cleanHost.isBlank()) return@withContext

        val webStorage = WebStorage.getInstance()
        listOf(
            "https://$cleanHost",
            "http://$cleanHost",
            "https://www.$cleanHost",
            "http://www.$cleanHost",
        ).forEach { origin ->
            webStorage.deleteOrigin(origin)
        }

        val cookieManager = CookieManager.getInstance()
        listOf("https://$cleanHost", "https://www.$cleanHost", "http://$cleanHost").forEach { url ->
            val rawCookies = cookieManager.getCookie(url).orEmpty()
            rawCookies.split(';').forEach { pair ->
                val name = pair.substringBefore('=').trim()
                if (name.isNotEmpty()) {
                    cookieManager.setCookie(url, "$name=; Max-Age=0; Path=/")
                    cookieManager.setCookie(url, "$name=; Max-Age=0; Domain=.$cleanHost; Path=/")
                }
            }
        }
        cookieManager.flush()
    }

    private suspend fun clearAllCookiesSuspend() = suspendCancellableCoroutine { cont ->
        val cm = CookieManager.getInstance()
        cm.removeAllCookies {
            cm.flush()
            if (cont.isActive) cont.resume(Unit)
        }
    }

    private fun deleteChildrenQuietly(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }
}
