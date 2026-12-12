package com.pumperly.app

import android.webkit.WebView
import androidx.core.view.allViews
import com.pumperly.app.core.AppConfig
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class MainActivityBackTest {
    @Test
    fun backStillNavigatesWebHistoryAfterReturningFromTheRoot() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val activity = controller.get()
            val webView = activity.window.decorView.allViews.filterIsInstance<WebView>().single()
            val history = shadowOf(webView)
            history.pushEntryToHistory(AppConfig.BASE_URL)
            activity.onBackPressedDispatcher.onBackPressed()
            assertEquals(0, history.goBackInvocations)

            controller.pause().stop().restart().start().resume()
            history.pushEntryToHistory("${AppConfig.BASE_URL}/map")
            activity.onBackPressedDispatcher.onBackPressed()
            assertEquals(1, history.goBackInvocations)
        }
    }
}
