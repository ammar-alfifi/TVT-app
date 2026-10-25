package com.alfifi.tvtracker.core.common.datastore

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.datastore.preferences.core.edit
import com.alfifi.tvtracker.core.common.preference.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataStoreManager @Inject constructor(
    @ApplicationContext private val appContext: Context,
) {

    suspend fun setThemeMode(mode: Int) {
        appContext.appSettingsDataStore.edit { settings ->
            settings[Settings.NIGHT_MODE] = mode
        }
    }

    val themeMode: Flow<Int> = appContext.appSettingsDataStore.data
        .map { preferences ->
            preferences[Settings.NIGHT_MODE] ?: AppCompatDelegate.MODE_NIGHT_UNSPECIFIED
        }
        .catch { e ->
            if (e is ClassCastException) {
                appContext.appSettingsDataStore.edit { it.remove(Settings.NIGHT_MODE) }
                emit(AppCompatDelegate.MODE_NIGHT_UNSPECIFIED)
            } else {
                throw e
            }
        }
}
