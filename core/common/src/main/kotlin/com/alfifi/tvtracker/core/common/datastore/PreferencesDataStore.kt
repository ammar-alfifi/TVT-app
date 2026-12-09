package com.alfifi.tvtracker.core.common.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * The single preferences file, keyed by the app's own files directory.
 *
 * The app has one files directory, so this is one store — and "multiple DataStores active for the
 * same file" stays impossible. A test that builds a fresh fake context per case gets a fresh store
 * per case instead of sharing one whose collector outlives the test and resumes on a Main dispatcher
 * that no longer exists (`UncaughtExceptionsBeforeTest` in `SettingsViewModelTest`).
 */
internal val Context.appSettingsDataStore: DataStore<Preferences>
    get() = STORES.computeIfAbsent(filesDir.absolutePath) {
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { File(filesDir, "datastore/settings.preferences_pb") },
        )
    }

private val STORES = ConcurrentHashMap<String, DataStore<Preferences>>()

/**
 * The per-series spoiler choices («منع الحرق» في هذا المسلسل), in their own file on purpose: they
 * are a device-local reading choice like the dismissed continue-watching rail, and keeping them
 * out of the settings file means a settings reset can never silently drop them.
 */
internal val Context.spoilerDataStore: DataStore<Preferences>
    get() = STORES.computeIfAbsent(spoilerStoreKey(filesDir.absolutePath)) {
        PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { File(filesDir, "datastore/spoiler_prefs.preferences_pb") },
        )
    }

private fun spoilerStoreKey(filesDirPath: String): String = "$filesDirPath#spoiler_prefs"
