package com.pumperly.app

import android.app.Application
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.pumperly.app.core.AppConfig
import com.pumperly.app.core.FuelType
import com.pumperly.app.core.SharedSettings
import com.pumperly.app.widget.WidgetRefreshWorker
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MapFuelTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val cookies = CookieManager.getInstance()
    private val directory = Files.createTempDirectory("map-fuel").toFile()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val settings = SharedSettings(SharedSettings.store(scope) { File(directory, "settings.preferences_pb") })

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app, Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        directory.deleteRecursively()
    }

    private fun refreshes() = WorkManager.getInstance(app).getWorkInfosForUniqueWork(WidgetRefreshWorker.NOW).get()

    @Test
    fun theFirstLoadUsesTheNativeChoice() = runBlocking {
        cookies.setCookie(AppConfig.BASE_URL, "pumperly-fuel=E5")
        settings.setFuel(FuelType.B7_PREMIUM)
        MapFuel.seed(settings)
        assertEquals("pumperly-fuel=B7_PREMIUM", cookies.getCookie(AppConfig.BASE_URL))
    }

    @Test
    fun aMapChoiceUpdatesSettingsAndEnqueuesOneRefresh() = runBlocking {
        MapFuel.seed(settings)
        cookies.setCookie(AppConfig.BASE_URL, "pumperly-locale=es")
        cookies.setCookie(AppConfig.BASE_URL, "pumperly-fuel=E5; path=/; secure")
        MapFuel.saveAfterSession(app, settings).join()
        assertEquals(FuelType.E5, settings.fuel())
        val refresh = refreshes().single().id

        MapFuel.saveAfterSession(app, settings).join()
        assertEquals(refresh, refreshes().single().id)
    }

    @Test
    fun unknownAndUnrelatedCookiesLeaveTheWidgetAlone() = runBlocking {
        settings.setFuel(FuelType.E10)
        cookies.setCookie(AppConfig.BASE_URL, "other-pumperly-fuel=E5")
        cookies.setCookie(AppConfig.BASE_URL, "pumperly-fuel=unknown")
        MapFuel.saveAfterSession(app, settings).join()
        assertEquals(FuelType.E10, settings.fuel())
        assertTrue(refreshes().isEmpty())
    }
}
