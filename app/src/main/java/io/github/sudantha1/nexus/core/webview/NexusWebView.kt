package io.github.sudantha1.nexus.core.webview

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView

/**
 * Lightweight hardened WebView subclass designed for:
 * 1. Screen-lock & background media survival (prevents Chromium window-visibility media freeze)
 * 2. Scroll-guarded pull-to-refresh inspection
 * 3. Leak-free teardown when hibernating tabs or recovering from renderer crashes
 */
@SuppressLint("ViewConstructor")
class NexusWebView(
    context: Context,
) : WebView(context) {

    @Volatile
    var keepAliveInBackground: Boolean = true

    @Volatile
    var boundTabId: String = ""

    var onScrollYChanged: ((Int) -> Unit)? = null

    private var isReleased = false

    override fun onWindowVisibilityChanged(visibility: Int) {
        if (isReleased) {
            super.onWindowVisibilityChanged(visibility)
            return
        }
        // Keep Chromium media audio pipeline alive across screen lock & app switches when enabled
        if (keepAliveInBackground && visibility != View.VISIBLE) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (t != oldt) {
            onScrollYChanged?.invoke(t)
        }
    }

    fun isAtTopForPullToRefresh(): Boolean {
        return !isReleased && scrollY <= 0 && !canScrollVertically(-1)
    }

    fun detachFromParent() {
        (parent as? ViewGroup)?.removeView(this)
    }

    fun releaseCleanly() {
        if (isReleased) return
        isReleased = true
        onScrollYChanged = null
        detachFromParent()
        runCatching {
            stopLoading()
            removeJavascriptInterface(JS_MEDIA_INTERFACE)
            removeJavascriptInterface(JS_READER_INTERFACE)
            onPause()
            clearHistory()
            loadUrl("about:blank")
            removeAllViews()
            destroy()
        }
    }

    companion object {
        const val JS_MEDIA_INTERFACE = "NexusMedia"
        const val JS_READER_INTERFACE = "NexusReader"
    }
}
