package com.pumperly.app

import android.app.Application
import android.webkit.CookieManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
    private val store = SharedSettings.store(scope) { File(directory, "settings.preferences_pb") }
    private val settings = SharedSettings(store)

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
    fun aPickDuringTheMapCommitWinsInBothStores() = runBlocking {
        settings.setFuel(FuelType.B7)
        cookies.setCookie(AppConfig.BASE_URL, "pumperly-fuel=E5; path=/; secure")
        val committing = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        // Pause only the map writer after it reads E5, before DataStore serializes the edit.
        val mapSettings = SharedSettings(object : DataStore<Preferences> by store {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                committing.complete(Unit)
                resume.await()
                return store.updateData(transform)
            }
        })

        val sync = MapFuel.saveAfterSession(app, mapSettings)
        val pick: Job
        try {
            withTimeout(5_000) { committing.await() }
            pick = launch(start = CoroutineStart.UNDISPATCHED) { MapFuel.pick(settings, FuelType.E10) }
            assertEquals("pumperly-fuel=E5", cookies.getCookie(AppConfig.BASE_URL))
        } finally {
            resume.complete(Unit)
            sync.join()
        }
        pick.join()
        assertEquals(FuelType.E10, settings.fuel())
        assertEquals("pumperly-fuel=E10", cookies.getCookie(AppConfig.BASE_URL))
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
