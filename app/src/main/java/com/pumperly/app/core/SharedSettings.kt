package com.pumperly.app.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

// A corrupt file reads as empty settings (default fuel, first run) instead of throwing on every
// read until the user clears app data. iOS UserDefaults never fails that way either.
private val Context.sharedSettingsStore: DataStore<Preferences> by preferencesDataStore(
    name = "shared_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Settings the app writes and the widget and background refresh read. Same keys as iOS. */
class SharedSettings(private val store: DataStore<Preferences>) {
    /** The widget fuel; an unknown or missing stored code reads as [FuelType.DEFAULT]. */
    val fuelFlow: Flow<FuelType> = store.data.map { FuelType.fromCode(it[FUEL]) ?: FuelType.DEFAULT }

    suspend fun fuel(): FuelType = fuelFlow.first()

    suspend fun setFuel(fuel: FuelType) {
        store.edit { it[FUEL] = fuel.code }
    }

    /** False until the user has confirmed a fuel once; the app opens its fuel screen on first launch. */
    val hasChosenFuelFlow: Flow<Boolean> = store.data.map { it[FUEL_CHOSEN] ?: false }

    suspend fun hasChosenFuel(): Boolean = hasChosenFuelFlow.first()

    suspend fun setHasChosenFuel(chosen: Boolean) {
        store.edit { it[FUEL_CHOSEN] = chosen }
    }

    /** Saves the last position the app saw, rounded to about 110 m, for the widget and the offline screen. */
    suspend fun saveLocation(latitude: Double, longitude: Double, at: Instant = Instant.now()) {
        store.edit {
            it[LATITUDE] = StationsApi.round(latitude)
            it[LONGITUDE] = StationsApi.round(longitude)
            it[LOCATION_DATE] = at.toEpochMilli()
        }
    }

    /** The saved position, if it is at most [LAST_LOCATION_MAX_AGE] old. */
    suspend fun lastLocation(now: Instant = Instant.now()): Coordinate? {
        val prefs = store.data.first()
        val latitude = prefs[LATITUDE] ?: return null
        val longitude = prefs[LONGITUDE] ?: return null
        val stamp = prefs[LOCATION_DATE] ?: return null
        if (Duration.between(Instant.ofEpochMilli(stamp), now) > LAST_LOCATION_MAX_AGE) return null
        return Coordinate(latitude, longitude)
    }

    /** Forgets the position (permission revoked) and keeps the fuel. */
    suspend fun clearLocation() {
        store.edit {
            it.remove(LATITUDE)
            it.remove(LONGITUDE)
            it.remove(LOCATION_DATE)
        }
    }

    /** On permission loss, discard both the fix and the stations fetched around it. */
    suspend fun clearLocationAndCache(cache: StationCache) = withContext(Dispatchers.IO) {
        cache.clear()
        try {
            clearLocation()
        } catch (_: IOException) {
            // A storage failure must not prevent replacing the visible rows with the permission prompt.
        }
    }

    suspend fun reset() {
        store.edit { it.clear() }
    }

    companion object {
        val FUEL = stringPreferencesKey("widget.fuel")
        val FUEL_CHOSEN = booleanPreferencesKey("widget.fuelChosen")
        val LATITUDE = doublePreferencesKey("location.latitude")
        val LONGITUDE = doublePreferencesKey("location.longitude")
        val LOCATION_DATE = longPreferencesKey("location.date")

        /** How long a position saved by the app may stand in for a live fix. */
        val LAST_LOCATION_MAX_AGE: Duration = Duration.ofDays(7)

        /** The one settings store of the app process. */
        fun forContext(context: Context): SharedSettings = SharedSettings(context.applicationContext.sharedSettingsStore)

        /** A store at [file] that recovers from corruption the same way the app's store does. For tests. */
        internal fun store(scope: CoroutineScope, file: () -> File): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                scope = scope,
                produceFile = file,
            )
    }
}
