package io.github.sudantha1.nexus.ui.browser

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import io.github.sudantha1.nexus.core.webview.NexusWebView
import kotlin.math.abs

/**
 * Native View container wrapping NexusWebView to provide zero-jank, scroll-guarded pull-to-refresh.
 * Strictly guards against accidental triggers: only intercepts a downward drag if the WebView
 * was already at scrollY == 0 at ACTION_DOWN and stays strictly vertical.
 */
class ScrollGuardedRefreshContainer(
    context: Context,
) : FrameLayout(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerDistancePx = context.resources.displayMetrics.density * 88f

    private var downX = 0f
    private var downY = 0f
    private var startedAtPageTop = false
    private var isDraggingRefresh = false

    var onPullFractionChanged: ((Float) -> Unit)? = null
    var onRefreshTriggered: (() -> Unit)? = null

    private fun childWebView(): NexusWebView? {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child is NexusWebView) return child
        }
        return null
    }

    fun attachWebView(webView: NexusWebView) {
        if (childCount == 1 && getChildAt(0) === webView) return
        removeAllViews()
        webView.detachFromParent()
        addView(
            webView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        val wv = childWebView() ?: return super.onInterceptTouchEvent(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                startedAtPageTop = wv.isAtTopForPullToRefresh() && ev.pointerCount == 1
                isDraggingRefresh = false
                onPullFractionChanged?.invoke(0f)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch pinch-zoom must never trigger pull-to-refresh
                startedAtPageTop = false
                isDraggingRefresh = false
                onPullFractionChanged?.invoke(0f)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!startedAtPageTop || ev.pointerCount > 1 || !wv.isAtTopForPullToRefresh()) {
                    startedAtPageTop = false
                    return false
                }
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    startedAtPageTop = false
                    return false
                }
                if (dy > touchSlop * 1.4f && dy > abs(dx) * 1.6f) {
                    isDraggingRefresh = true
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                startedAtPageTop = false
                isDraggingRefresh = false
                onPullFractionChanged?.invoke(0f)
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isDraggingRefresh) return super.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dy = (event.y - downY).coerceAtLeast(0f)
                val fraction = (dy / triggerDistancePx).coerceIn(0f, 1.25f)
                onPullFractionChanged?.invoke(fraction)
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dy = event.y - downY
                val shouldTrigger = dy >= triggerDistancePx
                isDraggingRefresh = false
                startedAtPageTop = false
                onPullFractionChanged?.invoke(0f)
                if (shouldTrigger) {
                    onRefreshTriggered?.invoke()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isDraggingRefresh = false
                startedAtPageTop = false
                onPullFractionChanged?.invoke(0f)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }
}
