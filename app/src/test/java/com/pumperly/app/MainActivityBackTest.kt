package com.pumperly.app

import android.webkit.WebView
import androidx.core.view.allViews
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.pumperly.app.core.AppConfig
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class MainActivityBackTest {
    @Before
    fun setUp() {
        // MainActivity asks WorkManager for a widget refresh on resume.
        WorkManagerTestInitHelper.initializeTestWorkManager(
            ApplicationProvider.getApplicationContext(),
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
    }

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
