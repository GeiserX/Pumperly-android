package com.pumperly.app

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlin.math.abs

/**
 * Pull to refresh that only a single finger going down inside the top [topPullZonePx] can start.
 *
 * The map page fills the screen and never scrolls, so the stock layout takes every downward pan
 * or pinch over the map for a pull. The default zone is the site's 44 dp mobile navbar plus 4 dp.
 */
@SuppressLint("ViewConstructor") // Built in code only, never inflated.
internal class TopEdgeSwipeRefreshLayout(
    context: Context,
    private val topPullZonePx: Float = DEFAULT_TOP_PULL_ZONE_DP * context.resources.displayMetrics.density,
) : SwipeRefreshLayout(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    // Whether the gesture in progress may still become a pull. Once false it stays false until
    // the next first finger goes down.
    private var pullAllowed = false
    private var downX = 0f
    private var downY = 0f

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            pullAllowed = ev.y <= topPullZonePx
            downX = ev.x
            downY = ev.y
        }
        if (!pullAllowed) return false
        if (ev.pointerCount > 1 || isSidewaysSwipe(ev)) {
            pullAllowed = false
            withCancel(ev) { super.onInterceptTouchEvent(it) }
            return false
        }
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            pullAllowed = false
        }
        return super.onInterceptTouchEvent(ev)
    }

    // A pull has no click to report, and taps are never intercepted.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        // Also reached when no child took the touch, and after a pull was given up.
        if (!pullAllowed) return false
        if (ev.pointerCount > 1 || ev.actionMasked == MotionEvent.ACTION_CANCEL || isSidewaysSwipe(ev)) {
            pullAllowed = false
            withCancel(ev) { super.onTouchEvent(it) }
            // SwipeRefreshLayout leaves the half-pulled spinner on screen after a cancel. Disabling
            // it is the only public way to put the spinner back.
            isEnabled = false
            isEnabled = true
            return false
        }
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            pullAllowed = false
        }
        return super.onTouchEvent(ev)
    }

    // Nested scrolling bypasses onInterceptTouchEvent in SwipeRefreshLayout, so reject it.
    override fun onStartNestedScroll(child: View, target: View, nestedScrollAxes: Int): Boolean = false

    private fun isSidewaysSwipe(ev: MotionEvent): Boolean {
        if (ev.actionMasked != MotionEvent.ACTION_MOVE && ev.actionMasked != MotionEvent.ACTION_UP) return false
        val dx = abs(ev.x - downX)
        return dx > touchSlop && dx > abs(ev.y - downY)
    }

    private inline fun withCancel(ev: MotionEvent, send: (MotionEvent) -> Unit) {
        val cancel = MotionEvent.obtain(ev)
        cancel.action = MotionEvent.ACTION_CANCEL
        send(cancel)
        cancel.recycle()
    }

    companion object {
        const val DEFAULT_TOP_PULL_ZONE_DP = 48f
    }
}
