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
import android.widget.ProgressBar
import androidx.core.view.allViews
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.pumperly.app.core.AppConfig
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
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

    @Test
    fun thereIsNoPullToRefresh() {
        assertTrue(content.allViews.none { it.javaClass.name.contains("SwipeRefreshLayout") })
    }

    @Test
    fun aDownwardDragOverTheMapStaysWithTheWebView() {
        // Robolectric's WebView never stores its own frame, so give it the one its parent has.
        val frame = webView.parent as View
        webView.right = frame.width
        webView.bottom = frame.height

        val seen = mutableListOf<Int>()
        webView.setOnTouchListener { _, event -> seen.add(event.actionMasked); true }
        val x = content.width / 2f
        val top = content.height / 4f
        val step = content.height / 20f
        assertTrue("the content was not laid out", step > 0)
        val downAt = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float, atMs: Long) {
            val event = MotionEvent.obtain(downAt, downAt + atMs, action, x, y, 0)
            content.dispatchTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, top, 0)
        for (i in 1..10) send(MotionEvent.ACTION_MOVE, top + i * step, i * 16L)
        send(MotionEvent.ACTION_UP, top + 10 * step, 176)

        val expected = listOf(MotionEvent.ACTION_DOWN) + List(10) { MotionEvent.ACTION_MOVE } + MotionEvent.ACTION_UP
        assertEquals(expected, seen)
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
        assertEquals(View.GONE, (webView.parent as View).visibility)

        webView.webViewClient.onPageStarted(webView, AppConfig.BASE_URL, null)
        assertEquals(View.VISIBLE, (webView.parent as View).visibility)
    }

    @Test
    fun aDeadRendererGetsANewWebViewAndANewLoad() {
        waitMs(300)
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
        assertEquals(View.GONE, bar.visibility)
        assertEquals(AppConfig.BASE_URL, shadowOf(webView).lastLoadedUrl)
        waitMs(300)
        assertEquals(View.VISIBLE, bar.visibility)
        finishPage()
        assertEquals(View.GONE, bar.visibility)
    }
}
