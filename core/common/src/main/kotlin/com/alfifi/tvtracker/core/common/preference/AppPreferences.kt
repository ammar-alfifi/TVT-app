package com.alfifi.tvtracker.core.common.preference

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.alfifi.tvtracker.core.common.datastore.appSettingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Every user-visible preference that is not the theme or the notification schedule. */
data class AppPreferences(
    val dynamicColor: Boolean = true,
    val languageTag: String = SYSTEM_LANGUAGE,
    val titleLanguage: String = "ar",
    val posterLanguage: String = "en",
) {
    val followsSystemLanguage: Boolean get() = languageTag == SYSTEM_LANGUAGE

    companion object {
        /** “Follow the device”, the behaviour the app had before the setting existed. */
        const val SYSTEM_LANGUAGE = "system"
    }
}

/** Read-only view of the stored preferences, for classes that only observe them. */
interface AppPreferencesSource {

    val preferences: Flow<AppPreferences>
}

/**
 * Persistence for [AppPreferences].
 *
 * The language defaults mirror what the app shipped with (`ar` for UI and titles, English posters
 * for the widest image coverage), so an existing install sees no change until it chooses one.
 */
@Singleton
class AppPreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : AppPreferencesSource {

    override val preferences: Flow<AppPreferences> = context.appSettingsDataStore.data
        .map { values ->
            AppPreferences(
                dynamicColor = values[DYNAMIC_COLOR] ?: true,
                languageTag = values[LANGUAGE_TAG] ?: AppPreferences.SYSTEM_LANGUAGE,
                titleLanguage = values[TITLE_LANGUAGE] ?: "ar",
                posterLanguage = values[POSTER_LANGUAGE] ?: "en",
            )
        }
        .distinctUntilChanged()

    suspend fun setDynamicColor(enabled: Boolean) = write(DYNAMIC_COLOR, enabled)

    suspend fun setLanguageTag(tag: String) = write(LANGUAGE_TAG, tag)

    suspend fun setTitleLanguage(tag: String) = write(TITLE_LANGUAGE, tag)

    suspend fun setPosterLanguage(tag: String) = write(POSTER_LANGUAGE, tag)

    /** Returns every preference to its shipped default — used by “clear all data”. */
    suspend fun reset() {
        context.appSettingsDataStore.edit { values ->
            values.remove(DYNAMIC_COLOR)
            values.remove(LANGUAGE_TAG)
            values.remove(TITLE_LANGUAGE)
            values.remove(POSTER_LANGUAGE)
        }
    }

    private suspend fun <T> write(key: androidx.datastore.preferences.core.Preferences.Key<T>, value: T) {
        context.appSettingsDataStore.edit { values -> values[key] = value }
    }

    private companion object {
        val DYNAMIC_COLOR = booleanPreferencesKey("pref_dynamic_color")
        val LANGUAGE_TAG = stringPreferencesKey("pref_language_tag")
        val TITLE_LANGUAGE = stringPreferencesKey("pref_title_language")
        val POSTER_LANGUAGE = stringPreferencesKey("pref_poster_language")
    }
}
