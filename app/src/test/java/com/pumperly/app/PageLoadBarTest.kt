package com.pumperly.app

import android.app.Activity
import android.os.Looper
import android.view.View
import android.widget.ProgressBar
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PageLoadBarTest {
    private lateinit var bar: ProgressBar
    private lateinit var loadBar: PageLoadBar

    @Before
    fun setUp() {
        // The bar must be attached to a window: a detached view keeps its delayed work waiting.
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            visibility = View.GONE
        }
        activity.setContentView(bar)
        loadBar = PageLoadBar(bar)
        waitMs(0)
    }

    private fun waitMs(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun progressWithoutAStartNeverShowsTheBar() {
        loadBar.progress(10)
        waitMs(1_000)
        assertEquals(View.GONE, bar.visibility)
        assertEquals(0, bar.progress)
        loadBar.progress(100)
        waitMs(1_000)
        assertEquals(View.GONE, bar.visibility)
    }

    @Test
    fun theBarShowsOnlyOnceTheDelayIsOver() {
        loadBar.start()
        waitMs(299)
        assertEquals(View.GONE, bar.visibility)
        waitMs(1)
        assertEquals(View.VISIBLE, bar.visibility)
    }

    @Test
    fun aSecondStartDoesNotRestartTheDelayOrTheProgress() {
        loadBar.start()
        loadBar.progress(40)
        waitMs(200)
        loadBar.start()
        assertEquals(40, bar.progress)
        waitMs(100)
        assertEquals(View.VISIBLE, bar.visibility)
    }

    @Test
    fun aLoadStoppedBeforeTheDelayNeverShowsTheBar() {
        loadBar.start()
        waitMs(299)
        loadBar.stop()
        waitMs(1_000)
        assertEquals(View.GONE, bar.visibility)
    }

    @Test
    fun aLoadCompletedBeforeTheDelayNeverShowsTheBar() {
        loadBar.start()
        waitMs(299)
        loadBar.progress(100)
        waitMs(1_000)
        assertEquals(View.GONE, bar.visibility)
    }

    @Test
    fun progressNeverGoesBack() {
        loadBar.start()
        loadBar.progress(60)
        loadBar.progress(30)
        assertEquals(60, bar.progress)
        loadBar.progress(80)
        assertEquals(80, bar.progress)
    }

    @Test
    fun stopHidesTheBarAndTheNextLoadStartsFromZero() {
        loadBar.start()
        loadBar.progress(70)
        waitMs(300)
        assertEquals(View.VISIBLE, bar.visibility)
        loadBar.stop()
        assertEquals(View.GONE, bar.visibility)

        loadBar.start()
        assertEquals(0, bar.progress)
        waitMs(300)
        assertEquals(View.VISIBLE, bar.visibility)
    }
}
