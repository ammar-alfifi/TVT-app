package com.alfifi.tvtracker.core.common.preference

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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
    val reduceMotion: Boolean = false,
    val languageTag: String = SYSTEM_LANGUAGE,
    val titleLanguage: String = "ar",
    val posterLanguage: String = "en",
    val ratingScale: Int = 10,
) {
    val followsSystemLanguage: Boolean get() = languageTag == SYSTEM_LANGUAGE

    val isArabic: Boolean get() = languageTag.startsWith("ar")

    val isFivePointScale: Boolean get() = ratingScale == 5

    companion object {
        /** “Follow the device”, the behaviour the app had before the setting existed. */
        const val SYSTEM_LANGUAGE = "system"
    }
}

/**
 * Persistence for [AppPreferences].
 *
 * The language defaults mirror what the app shipped with (`ar` for UI and titles, English posters
 * for the widest image coverage), so an existing install sees no change until it chooses one.
 */
@Singleton
class AppPreferencesStore @Inject constructor(@ApplicationContext private val context: Context) {

    val preferences: Flow<AppPreferences> = context.appSettingsDataStore.data
        .map { values ->
            AppPreferences(
                dynamicColor = values[DYNAMIC_COLOR] ?: true,
                reduceMotion = values[REDUCE_MOTION] ?: false,
                languageTag = values[LANGUAGE_TAG] ?: AppPreferences.SYSTEM_LANGUAGE,
                titleLanguage = values[TITLE_LANGUAGE] ?: "ar",
                posterLanguage = values[POSTER_LANGUAGE] ?: "en",
                ratingScale = values[RATING_SCALE] ?: 10,
            )
        }
        .distinctUntilChanged()

    suspend fun setDynamicColor(enabled: Boolean) = write(DYNAMIC_COLOR, enabled)

    suspend fun setReduceMotion(enabled: Boolean) = write(REDUCE_MOTION, enabled)

    suspend fun setLanguageTag(tag: String) = write(LANGUAGE_TAG, tag)

    suspend fun setTitleLanguage(tag: String) = write(TITLE_LANGUAGE, tag)

    suspend fun setPosterLanguage(tag: String) = write(POSTER_LANGUAGE, tag)

    suspend fun setRatingScale(scale: Int) = write(RATING_SCALE, scale)

    /** Returns every preference to its shipped default — used by “clear all data”. */
    suspend fun reset() {
        context.appSettingsDataStore.edit { values ->
            values.remove(DYNAMIC_COLOR)
            values.remove(REDUCE_MOTION)
            values.remove(LANGUAGE_TAG)
            values.remove(TITLE_LANGUAGE)
            values.remove(POSTER_LANGUAGE)
            values.remove(RATING_SCALE)
        }
    }

    private suspend fun <T> write(key: androidx.datastore.preferences.core.Preferences.Key<T>, value: T) {
        context.appSettingsDataStore.edit { values -> values[key] = value }
    }

    private companion object {
        val DYNAMIC_COLOR = booleanPreferencesKey("pref_dynamic_color")
        val REDUCE_MOTION = booleanPreferencesKey("pref_reduce_motion")
        val LANGUAGE_TAG = stringPreferencesKey("pref_language_tag")
        val TITLE_LANGUAGE = stringPreferencesKey("pref_title_language")
        val POSTER_LANGUAGE = stringPreferencesKey("pref_poster_language")
        val RATING_SCALE = intPreferencesKey("pref_rating_scale")
    }
}
