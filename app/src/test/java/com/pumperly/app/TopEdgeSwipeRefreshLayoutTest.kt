package com.pumperly.app

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.ViewCompat
import androidx.core.view.children
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * SwipeRefreshLayout calls its listener when the spinner's animation ends, which a real device
 * reports while drawing. Robolectric runs the animation but does not draw, so this makes the call.
 */
internal fun TopEdgeSwipeRefreshLayout.finishSpinnerAnimations(waitMs: (Long) -> Unit) {
    val spinner = children.filterIsInstance<ImageView>().single()
    val onAnimationEnd = View::class.java.getDeclaredMethod("onAnimationEnd").apply { isAccessible = true }
    var ended = 0
    while (spinner.animation != null) {
        check(ended++ < 5) { "the spinner keeps animating" }
        waitMs(500)
        check(spinner.animation == null) { "the animation did not finish" }
        onAnimationEnd.invoke(spinner)
    }
}

/** Which gestures refresh and which stay with the page. xhdpi, so a zone in px instead of dp fails. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class TopEdgeSwipeRefreshLayoutTest {
    private lateinit var controller: ActivityController<Activity>
    private lateinit var layout: TopEdgeSwipeRefreshLayout
    private val seenByPage = mutableListOf<Int>()
    private var refreshes = 0
    private var downAt = 0L
    private val spinner: View get() = layout.children.filterIsInstance<ImageView>().single()

    @Before
    fun setUp() {
        controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val page = View(activity).apply {
            setOnTouchListener { _, event -> seenByPage.add(event.actionMasked); true }
        }
        layout = TopEdgeSwipeRefreshLayout(activity).apply {
            addView(page, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setOnRefreshListener { refreshes++ }
        }
        activity.setContentView(layout)
        waitMs(100)
        assertEquals(2f, activity.resources.displayMetrics.density)
        assertTrue("the page was not laid out", page.height > 0)
    }

    @After
    fun tearDown() {
        controller.close()
    }

    private fun settle() = layout.finishSpinnerAnimations(::waitMs)

    private fun waitMs(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Sends one event with a finger at each (x, y), in dp. */
    private fun send(action: Int, vararg fingers: Pair<Int, Int>) {
        if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
        val density = layout.resources.displayMetrics.density
        val event = MotionEvent.obtain(
            downAt, SystemClock.uptimeMillis(), action, fingers.size,
            Array(fingers.size) { i ->
                MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER }
            },
            Array(fingers.size) { i ->
                MotionEvent.PointerCoords().apply {
                    x = fingers[i].first * density
                    y = fingers[i].second * density
                    pressure = 1f
                    size = 1f
                }
            },
            0, 0, 1f, 1f, 0, 0, 0, 0,
        )
        layout.dispatchTouchEvent(event)
        event.recycle()
        // The end of a gesture starts the spinner's animation, which settle() has to see running.
        if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) waitMs(16)
    }

    private fun drag(from: Pair<Int, Int>, to: Pair<Int, Int>) {
        send(MotionEvent.ACTION_DOWN, from)
        for (i in 1..10) {
            send(
                MotionEvent.ACTION_MOVE,
                from.first + (to.first - from.first) * i / 10 to from.second + (to.second - from.second) * i / 10,
            )
        }
        send(MotionEvent.ACTION_UP, to)
        settle()
    }

    private val wholeDrag =
        listOf(MotionEvent.ACTION_DOWN) + List(10) { MotionEvent.ACTION_MOVE } + MotionEvent.ACTION_UP

    private val secondFingerDown =
        MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
    private val secondFingerUp =
        MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    @Test
    fun aPullFromTheTopBarRefreshes() {
        drag(180 to 20, 180 to 320)
        assertEquals(1, refreshes)
        assertEquals(MotionEvent.ACTION_CANCEL, seenByPage.last())
    }

    @Test
    fun theZoneEndsAt48Dp() {
        drag(180 to 49, 180 to 349)
        assertEquals(0, refreshes)
        assertEquals(wholeDrag, seenByPage)
        drag(180 to 48, 180 to 348)
        assertEquals(1, refreshes)
    }

    @Test
    fun aDownwardDragOverTheMapStaysWithThePage() {
        drag(180 to 120, 180 to 420)
        assertEquals(0, refreshes)
        assertEquals(wholeDrag, seenByPage)
    }

    @Test
    fun aDragOverTheMapThatNoChildTakesDoesNotRefresh() {
        layout.children.first { it !== spinner }.setOnTouchListener { _, _ -> false }
        drag(180 to 120, 180 to 420)
        assertEquals(0, refreshes)
    }

    @Test
    fun aPinchThatStartsInTheTopBarStaysWithThePage() {
        send(MotionEvent.ACTION_DOWN, 120 to 20)
        send(secondFingerDown, 120 to 20, 240 to 30)
        for (i in 1..10) send(MotionEvent.ACTION_MOVE, 120 to 20 + i * 30, 240 to 30 + i * 30)
        send(secondFingerUp, 120 to 320, 240 to 330)
        // The first finger keeps going down alone: still the same gesture, still not a pull.
        for (i in 1..5) send(MotionEvent.ACTION_MOVE, 120 to 320 + i * 40)
        send(MotionEvent.ACTION_UP, 120 to 520)
        settle()

        assertEquals(0, refreshes)
        assertTrue(MotionEvent.ACTION_CANCEL !in seenByPage)
        assertEquals(MotionEvent.ACTION_UP, seenByPage.last())
    }

    @Test
    fun aSecondFingerDuringAPullGivesItUp() {
        send(MotionEvent.ACTION_DOWN, 120 to 20)
        for (i in 1..10) send(MotionEvent.ACTION_MOVE, 120 to 20 + i * 30)
        assertEquals("the pull never began", View.VISIBLE, spinner.visibility)
        send(secondFingerDown, 120 to 320, 240 to 330)
        assertEquals("the spinner was left on screen", View.GONE, spinner.visibility)
        send(MotionEvent.ACTION_MOVE, 120 to 340, 240 to 350)
        send(secondFingerUp, 120 to 340, 240 to 350)
        for (i in 1..5) send(MotionEvent.ACTION_MOVE, 120 to 340 + i * 30)
        send(MotionEvent.ACTION_UP, 120 to 490)
        settle()

        assertEquals(0, refreshes)
        assertEquals(View.GONE, spinner.visibility)

        drag(180 to 20, 180 to 320)
        assertEquals("the next pull must work again", 1, refreshes)
    }

    @Test
    fun aCancelledPullPutsTheSpinnerBack() {
        send(MotionEvent.ACTION_DOWN, 120 to 20)
        for (i in 1..10) send(MotionEvent.ACTION_MOVE, 120 to 20 + i * 30)
        assertEquals("the pull never began", View.VISIBLE, spinner.visibility)
        send(MotionEvent.ACTION_CANCEL, 120 to 320)
        settle()
        assertEquals(0, refreshes)
        assertEquals(View.GONE, spinner.visibility)
    }

    @Test
    fun aSidewaysSwipeInTheTopBarStaysWithThePage() {
        send(MotionEvent.ACTION_DOWN, 40 to 20)
        for (i in 1..5) send(MotionEvent.ACTION_MOVE, 40 + i * 40 to 20 + i)
        // Turning down later does not make it a pull.
        for (i in 1..10) send(MotionEvent.ACTION_MOVE, 240 to 25 + i * 30)
        send(MotionEvent.ACTION_UP, 240 to 325)
        settle()

        assertEquals(0, refreshes)
        assertTrue(MotionEvent.ACTION_CANCEL !in seenByPage)
        assertEquals(MotionEvent.ACTION_UP, seenByPage.last())
    }

    @Test
    fun aPullThatTurnsSidewaysGivesItUp() {
        send(MotionEvent.ACTION_DOWN, 40 to 20)
        // First go straight down past touch slop so the layout owns the gesture.
        for (i in 1..4) send(MotionEvent.ACTION_MOVE, 40 to 20 + i * 20)
        assertEquals("the pull never began", View.VISIBLE, spinner.visibility)
        // Then sweep predominantly sideways and release.
        send(MotionEvent.ACTION_MOVE, 340 to 200)
        send(MotionEvent.ACTION_UP, 340 to 200)
        settle()

        assertEquals(0, refreshes)
        assertEquals(View.GONE, spinner.visibility)

        drag(180 to 20, 180 to 320)
        assertEquals("the next pull must work again", 1, refreshes)
    }

    @Test
    fun nestedScrollingIsRejected() {
        val page = layout.children.first { it !== spinner }
        assertFalse(layout.onStartNestedScroll(page, page, ViewCompat.SCROLL_AXIS_VERTICAL))
        assertFalse(layout.onStartNestedScroll(page, page, ViewCompat.SCROLL_AXIS_VERTICAL, ViewCompat.TYPE_TOUCH))
    }

    @Test
    fun aTapInTheTopBarStaysWithThePage() {
        send(MotionEvent.ACTION_DOWN, 180 to 20)
        send(MotionEvent.ACTION_UP, 180 to 20)
        settle()
        assertEquals(0, refreshes)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), seenByPage)
    }

    @Test
    fun aScrolledPageScrollsUpInsteadOfRefreshing() {
        layout.setOnChildScrollUpCallback { _, _ -> true }
        drag(180 to 20, 180 to 320)
        assertEquals(0, refreshes)
        assertEquals(wholeDrag, seenByPage)
    }
}
