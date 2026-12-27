package com.pumperly.app

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.core.view.allViews
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.pumperly.app.core.AppConfig
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowNetworkCapabilities

/** The view tree around the WebView: who gets the touches, and what the loading bar does to it. */
@RunWith(RobolectricTestRunner::class)
class MainActivityShellTest {
    private lateinit var controller: ActivityController<MainActivity>
    private val content: ViewGroup get() = controller.get().findViewById(android.R.id.content)
    private val webView: WebView get() = content.allViews.filterIsInstance<WebView>().single()
    private val swipeRefresh get() = content.allViews.filterIsInstance<TopEdgeSwipeRefreshLayout>().single()
    private val bar: ProgressBar get() = content.allViews.filterIsInstance<ProgressBar>().single()

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app, Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val online = ShadowNetworkCapabilities.newInstance()
        shadowOf(online).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(connectivity).setNetworkCapabilities(connectivity.activeNetwork, online)

        // A restored start skips the first-run fuel picker, so the page load begins by itself.
        controller = Robolectric.buildActivity(MainActivity::class.java).setup(Bundle())
        val deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos()
        while (shadowOf(webView).lastLoadedUrl == null) {
            assertTrue("the first page load never started", System.nanoTime() < deadline)
            waitMs(0)
            Thread.sleep(10)
        }
    }

    @After
    fun tearDown() {
        controller.close()
    }

    private fun waitMs(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun finishPage() = webView.webViewClient.onPageFinished(webView, AppConfig.BASE_URL)

    private fun failPage() = webView.webViewClient.onReceivedHttpError(
        webView,
        object : WebResourceRequest {
            override fun getUrl(): Uri = Uri.parse(AppConfig.BASE_URL)
            override fun isForMainFrame() = true
            override fun isRedirect() = false
            override fun hasGesture() = false
            override fun getMethod() = "GET"
            override fun getRequestHeaders() = emptyMap<String, String>()
        },
        WebResourceResponse("text/html", "utf-8", 503, "Unavailable", emptyMap(), null),
    )

    /** Drags one finger down over the page and returns the actions the WebView saw. */
    private fun dragDown(fromDp: Int, toDp: Int): List<Int> {
        // Robolectric's WebView never stores its own frame, so give it the one its parent has.
        val frame = webView.parent as View
        webView.right = frame.width
        webView.bottom = frame.height
        assertTrue("the content was not laid out", frame.height > 0)

        val seen = mutableListOf<Int>()
        webView.setOnTouchListener { _, event -> seen.add(event.actionMasked); true }
        val density = content.resources.displayMetrics.density
        val downAt = SystemClock.uptimeMillis()
        fun send(action: Int, yDp: Float, atMs: Long) {
            val event = MotionEvent.obtain(downAt, downAt + atMs, action, frame.width / 2f, yDp * density, 0)
            swipeRefresh.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, fromDp.toFloat(), 0)
        for (i in 1..10) send(MotionEvent.ACTION_MOVE, fromDp + i * (toDp - fromDp) / 10f, i * 16L)
        send(MotionEvent.ACTION_UP, toDp.toFloat(), 176)
        swipeRefresh.finishSpinnerAnimations(::waitMs)
        return seen
    }

    private fun setOffline() {
        val connectivity = controller.get().getSystemService(ConnectivityManager::class.java)
        shadowOf(connectivity).setNetworkCapabilities(
            connectivity.activeNetwork, ShadowNetworkCapabilities.newInstance(),
        )
    }

    @Test
    fun aDownwardDragOverTheMapStaysWithTheWebView() {
        finishPage()
        val seen = dragDown(fromDp = 120, toDp = 420)

        val expected = listOf(MotionEvent.ACTION_DOWN) + List(10) { MotionEvent.ACTION_MOVE } + MotionEvent.ACTION_UP
        assertEquals(expected, seen)
        assertEquals(0, shadowOf(webView).reloadInvocations)
        assertEquals(View.GONE, bar.visibility)
    }

    @Test
    fun aPullFromTheTopBarReloadsThePageAndShowsTheLoadingBar() {
        finishPage()
        val seen = dragDown(fromDp = 20, toDp = 320)

        assertEquals(MotionEvent.ACTION_CANCEL, seen.last())
        assertEquals(1, shadowOf(webView).reloadInvocations)
        assertEquals(View.VISIBLE, bar.visibility)
        assertFalse("still refreshing", swipeRefresh.isRefreshing)
        val spinner = swipeRefresh.children.filterIsInstance<ImageView>().single()
        assertEquals("the spinner was left on screen", View.GONE, spinner.visibility)
        finishPage()
        assertEquals(View.GONE, bar.visibility)
    }

    @Test
    fun aPullFromTheTopBarOfflineShowsTheErrorScreen() {
        finishPage()
        setOffline()
        dragDown(fromDp = 20, toDp = 320)

        assertEquals(0, shadowOf(webView).reloadInvocations)
        assertEquals(View.GONE, swipeRefresh.visibility)
        assertFalse(swipeRefresh.isRefreshing)
        assertEquals(View.GONE, bar.visibility)
    }

    @Test
    fun aPullStillWorksAfterTheRendererDied() {
        finishPage()
        killRenderer()
        finishPage()
        dragDown(fromDp = 20, toDp = 320)
        assertEquals(1, shadowOf(webView).reloadInvocations)
    }

    @Test
    fun theLoadingBarNeverResizesTheWebView() {
        fun boundsWithBar(visibility: Int): List<Int> {
            bar.visibility = visibility
            waitMs(50)
            // Robolectric's WebView is measured but never stores its own frame: read the parent's place.
            val frame = webView.parent as View
            val place = IntArray(2).also(frame::getLocationInWindow)
            return listOf(webView.measuredWidth, webView.measuredHeight, frame.height, place[0], place[1])
        }
        val hidden = boundsWithBar(View.GONE)
        assertTrue("the WebView was not laid out", hidden[1] > 0)
        assertEquals(hidden, boundsWithBar(View.VISIBLE))
        assertTrue("the bar was not laid out", bar.height > 0)
        assertEquals(hidden, boundsWithBar(View.GONE))
    }

    @Test
    fun theFirstLoadShowsTheBarUntilThePageFinishes() {
        waitMs(300)
        assertEquals(View.VISIBLE, bar.visibility)
        webView.webChromeClient!!.onProgressChanged(webView, 40)
        assertEquals(40, bar.progress)
        finishPage()
        assertEquals(View.GONE, bar.visibility)
    }

    @Test
    fun progressAfterThePageFinishedDoesNotShowTheBar() {
        finishPage()
        // The map rewrites its URL while panning, and the WebView reports progress for that.
        webView.webChromeClient!!.onProgressChanged(webView, 10)
        waitMs(1_000)
        assertEquals(View.GONE, bar.visibility)
    }

    @Test
    fun aLinkInThePageShowsTheBar() {
        finishPage()
        webView.webViewClient.onPageStarted(webView, AppConfig.BASE_URL, null)
        waitMs(300)
        assertEquals(View.VISIBLE, bar.visibility)
    }

    @Test
    fun theErrorScreenHidesTheBarAndThePage() {
        waitMs(300)
        assertEquals(View.VISIBLE, bar.visibility)
        failPage()
        waitMs(1_000)
        assertEquals(View.GONE, bar.visibility)
        assertEquals(View.GONE, swipeRefresh.visibility)

        webView.webViewClient.onPageStarted(webView, AppConfig.BASE_URL, null)
        assertEquals(View.VISIBLE, swipeRefresh.visibility)
    }

    private fun killRenderer() {
        val dead = webView
        dead.webViewClient.onRenderProcessGone(
            dead,
            @Suppress("DEPRECATION")
            object : RenderProcessGoneDetail() {
                override fun didCrash() = true
                override fun rendererPriorityAtExit() = 0
            },
        )
        assertNotSame(dead, webView)
    }

    @Test
    fun aDeadRendererGetsANewWebViewAndANewLoad() {
        waitMs(300)
        killRenderer()
        assertEquals(View.GONE, bar.visibility)
        assertEquals(AppConfig.BASE_URL, shadowOf(webView).lastLoadedUrl)
        waitMs(300)
        assertEquals(View.VISIBLE, bar.visibility)
        finishPage()
        assertEquals(View.GONE, bar.visibility)
    }
}
