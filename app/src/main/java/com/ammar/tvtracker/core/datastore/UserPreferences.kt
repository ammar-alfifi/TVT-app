package com.ammar.tvtracker.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val isDarkMode: Boolean = true,
    val animationsEnabled: Boolean = true,
    val posterLanguage: String = "ar",
    val titleLanguage: String = "ar",
    val ratingScale: Int = 10,
)

@Singleton
class UserPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            isDarkMode = prefs[IS_DARK_MODE] ?: true,
            animationsEnabled = prefs[ANIMATIONS_ENABLED] ?: true,
            posterLanguage = prefs[POSTER_LANGUAGE] ?: "ar",
            titleLanguage = prefs[TITLE_LANGUAGE] ?: "ar",
            ratingScale = prefs[RATING_SCALE] ?: 10,
        )
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[IS_DARK_MODE] = enabled }
    }

    suspend fun setAnimationsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[ANIMATIONS_ENABLED] = enabled }
    }

    suspend fun setPosterLanguage(lang: String) {
        context.dataStore.edit { it[POSTER_LANGUAGE] = lang }
    }

    suspend fun setTitleLanguage(lang: String) {
        context.dataStore.edit { it[TITLE_LANGUAGE] = lang }
    }

    suspend fun setRatingScale(scale: Int) {
        context.dataStore.edit { it[RATING_SCALE] = scale }
    }

    companion object {
        private val IS_DARK_MODE = booleanPreferencesKey("is_dark_mode")
        private val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        private val POSTER_LANGUAGE = stringPreferencesKey("poster_language")
        private val TITLE_LANGUAGE = stringPreferencesKey("title_language")
        private val RATING_SCALE = intPreferencesKey("rating_scale")
    }
}
