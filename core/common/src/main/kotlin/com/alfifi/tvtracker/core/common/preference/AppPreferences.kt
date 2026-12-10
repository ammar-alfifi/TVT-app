package com.alfifi.tvtracker.core.common.preference

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.alfifi.tvtracker.core.common.datastore.appSettingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Every user-visible preference that is not the KMPalette theme or the notification schedule. */
data class AppPreferences(
    val languageTag: String = SYSTEM_LANGUAGE,
    val titleLanguage: String = "ar",
    val posterLanguage: String = "en",
    /** Offer a rating right after an episode is marked watched (details screen). */
    val episodeRatingPrompt: Boolean = true,
    /**
     * Hide unwatched-episode stills, overviews and IMDb scores on started series (details screen).
     * Local only, like [episodeRatingPrompt]: the web never reads it, so it stays out of the sync
     * payload. Off by default — no existing user sees a changed screen without choosing it.
     */
    val spoilerProtection: Boolean = false,
    /**
     * Include Chinese/Korean animation (donghua) in the anime classification (ANIME_SUPPORT D1).
     * Off by default: anime is Japanese animation only. Local only, like [spoilerProtection]:
     * it never enters the web payload or [com.alfifi.tvtracker.core.sync.SyncSettings] (D6).
     */
    val includeDonghuaInAnime: Boolean = false,
    /** The intro tour shows once, on the first launch after install. */
    val onboardingCompleted: Boolean = false,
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
 * The one switch behind the post-watch rating prompt. The prompt is a convenience: turning it off
 * never removes the inline rating control, it only stops the automatic question.
 */
interface EpisodeRatingPromptSettings {

    suspend fun isPromptEnabled(): Boolean

    suspend fun setPromptEnabled(enabled: Boolean)
}

/**
 * The one flag behind the intro tour. It flips to true when the tour is finished or skipped and is
 * never reset.
 */
interface OnboardingSettings {

    suspend fun isOnboardingCompleted(): Boolean

    suspend fun setOnboardingCompleted(completed: Boolean)
}

/**
 * The one switch behind «include donghua in anime». It only changes the effective classification
 * predicate; rows store the raw origin, so flipping it reclassifies instantly with no writes.
 */
interface DonghuaInAnimeSettings {

    suspend fun isDonghuaIncluded(): Boolean

    suspend fun setDonghuaIncluded(included: Boolean)
}

/**
 * Persistence for [AppPreferences].
 *
 * The language defaults mirror what the app shipped with (`ar` for UI and titles, English posters
 * for the widest image coverage), so an existing install sees no change until it chooses one.
 */
@Singleton
@Suppress("TooManyFunctions") // one accessor per settings interface this store serves
class AppPreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : AppPreferencesSource, EpisodeRatingPromptSettings, OnboardingSettings, DonghuaInAnimeSettings {

    override val preferences: Flow<AppPreferences> = context.appSettingsDataStore.data
        .map { values ->
            AppPreferences(
                languageTag = values[LANGUAGE_TAG] ?: AppPreferences.SYSTEM_LANGUAGE,
                titleLanguage = values[TITLE_LANGUAGE] ?: "ar",
                posterLanguage = values[POSTER_LANGUAGE] ?: "en",
                episodeRatingPrompt = values[EPISODE_RATING_PROMPT] ?: true,
                spoilerProtection = values[SPOILER_PROTECTION] ?: false,
                includeDonghuaInAnime = values[INCLUDE_DONGHUA] ?: false,
                onboardingCompleted = values[ONBOARDING_COMPLETED] ?: false,
            )
        }
        .catch { error ->
            if (error is CancellationException) throw error
            emit(AppPreferences())
        }
        .distinctUntilChanged()

    suspend fun setLanguageTag(tag: String) = write(LANGUAGE_TAG, tag)

    suspend fun setTitleLanguage(tag: String) = write(TITLE_LANGUAGE, tag)

    suspend fun setPosterLanguage(tag: String) = write(POSTER_LANGUAGE, tag)

    override suspend fun isPromptEnabled(): Boolean = preferences.first().episodeRatingPrompt

    override suspend fun setPromptEnabled(enabled: Boolean) =
        write(EPISODE_RATING_PROMPT, enabled)

    override suspend fun isDonghuaIncluded(): Boolean = preferences.first().includeDonghuaInAnime

    override suspend fun setDonghuaIncluded(included: Boolean) =
        write(INCLUDE_DONGHUA, included)

    suspend fun setSpoilerProtection(enabled: Boolean) = write(SPOILER_PROTECTION, enabled)

    override suspend fun isOnboardingCompleted(): Boolean = preferences.first().onboardingCompleted

    override suspend fun setOnboardingCompleted(completed: Boolean) =
        write(ONBOARDING_COMPLETED, completed)

    /**
     * Returns every app preference to its shipped default — used by “clear all data”. The
     * KMPalette theme keys in this same file are reset by the wipe's theme step, not here.
     *
     * The tour flag is deliberately excluded: the tour is once per install; the Settings row
     * «عرض الجولة التعريفية» is the only re-entry.
     */
    suspend fun reset() {
        context.appSettingsDataStore.edit { values ->
            values.remove(LANGUAGE_TAG)
            values.remove(TITLE_LANGUAGE)
            values.remove(POSTER_LANGUAGE)
            values.remove(EPISODE_RATING_PROMPT)
            values.remove(SPOILER_PROTECTION)
            values.remove(INCLUDE_DONGHUA)
            values.remove(Settings.NIGHT_MODE)
        }
    }

    private suspend fun <T> write(
        key: androidx.datastore.preferences.core.Preferences.Key<T>,
        value: T,
    ) {
        context.appSettingsDataStore.edit { values -> values[key] = value }
    }

    private companion object {
        val LANGUAGE_TAG = stringPreferencesKey("pref_language_tag")
        val TITLE_LANGUAGE = stringPreferencesKey("pref_title_language")
        val POSTER_LANGUAGE = stringPreferencesKey("pref_poster_language")
        val EPISODE_RATING_PROMPT = booleanPreferencesKey("pref_episode_rating_prompt")
        val SPOILER_PROTECTION = booleanPreferencesKey("pref_spoiler_protection")
        val INCLUDE_DONGHUA = booleanPreferencesKey("pref_include_donghua_in_anime")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("pref_onboarding_completed")
    }
}
