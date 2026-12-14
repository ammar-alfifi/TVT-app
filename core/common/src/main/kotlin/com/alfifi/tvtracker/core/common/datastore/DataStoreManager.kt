package com.alfifi.tvtracker.core.common.datastore

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The persisted half of a KMPalette theme selection, kept free of library types. */
data class StoredThemeSelection(
    val mode: String? = null,
    val explicitThemeId: String? = null,
)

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
        .retryWithDefault(
            default = AppCompatDelegate.MODE_NIGHT_UNSPECIFIED,
            onError = { error ->
                // A wrong-typed stored value rethrows on every read until the key is gone;
                // the retry then lands on a healthy file instead of looping on the same error.
                if (error is ClassCastException) {
                    runCatchingCancellable {
                        appContext.appSettingsDataStore.edit { it.remove(Settings.NIGHT_MODE) }
                    }
                }
            },
        )

    val storedThemeSelection: Flow<StoredThemeSelection> = appContext.appSettingsDataStore.data
        .map { preferences ->
            StoredThemeSelection(
                mode = preferences[KMPALETTE_MODE]?.takeIf(String::isNotEmpty),
                explicitThemeId = preferences[KMPALETTE_THEME_ID]?.takeIf(String::isNotEmpty),
            )
        }
        .retryWithDefault(default = StoredThemeSelection())
        .distinctUntilChanged()

    suspend fun setStoredThemeSelection(selection: StoredThemeSelection) {
        appContext.appSettingsDataStore.edit { preferences ->
            preferences[KMPALETTE_MODE] = selection.mode.orEmpty()
            preferences[KMPALETTE_THEME_ID] = selection.explicitThemeId.orEmpty()
        }
    }

    /**
     * Reset the old library choice once so existing installs start on the app default — no
     * explicit palette, mode follows the system — instead of a palette from a picker that no
     * longer exists. Later choices are preserved.
     *
     * The flag's persisted key string must never change: renaming it would re-run this reset
     * on every install and wipe explicit choices (System included).
     */
    suspend fun ensureDefaultThemeSelection() {
        appContext.appSettingsDataStore.edit { preferences ->
            if (preferences[DEFAULT_THEME_MIGRATED] != true) {
                preferences[KMPALETTE_MODE] = "SYSTEM"
                preferences[KMPALETTE_THEME_ID] = ""
                preferences[DEFAULT_THEME_MIGRATED] = true
            }
        }
    }

    private companion object {
        val KMPALETTE_MODE = stringPreferencesKey("pref_kmpalette_mode")
        val KMPALETTE_THEME_ID = stringPreferencesKey("pref_kmpalette_theme_id")

        // Key string kept verbatim from when the default was the System palette — see the
        // warning on `ensureDefaultThemeSelection`.
        val DEFAULT_THEME_MIGRATED = booleanPreferencesKey("pref_kmpalette_system_default")
    }
}
