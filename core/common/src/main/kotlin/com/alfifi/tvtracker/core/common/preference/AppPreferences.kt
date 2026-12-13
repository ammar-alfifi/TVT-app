package com.alfifi.tvtracker.core.common.preference

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.common.datastore.appSettingsDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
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
    /**
     * The first-run spotlight tour has been finished or skipped — or the legacy slide tour was,
     * which counts as seen too (see [isFirstRunTourSeen]).
     */
    val firstRunTourSeen: Boolean = false,
) {
    val followsSystemLanguage: Boolean get() = languageTag == SYSTEM_LANGUAGE

    companion object {
        /** “Follow the device”, the behaviour the app had before the setting existed. */
        const val SYSTEM_LANGUAGE = "system"
    }
}

/**
 * Whether the first-run tour must stay hidden: seen under either tour generation. The legacy
 * slide tour's flag is read only here, so everyone who finished or skipped it keeps that answer
 * after the update, and only a brand-new install (both false) is offered the spotlight tour.
 */
internal fun isFirstRunTourSeen(legacyTourCompleted: Boolean, tourSeen: Boolean): Boolean =
    legacyTourCompleted || tourSeen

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
 * The one flag behind the first-run spotlight tour: it flips to true when the tour is finished or
 * skipped, and a user who finished or skipped the legacy slide tour also counts as seen, so an
 * update never replays a tour they already declined.
 */
interface FirstRunTourSettings {

    suspend fun isFirstRunTourSeen(): Boolean

    suspend fun setFirstRunTourSeen()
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
) : AppPreferencesSource, EpisodeRatingPromptSettings, FirstRunTourSettings, DonghuaInAnimeSettings {

    override val preferences: Flow<AppPreferences> = context.appSettingsDataStore.data
        .map { values ->
            AppPreferences(
                languageTag = values[LANGUAGE_TAG] ?: AppPreferences.SYSTEM_LANGUAGE,
                titleLanguage = values[TITLE_LANGUAGE] ?: "ar",
                posterLanguage = values[POSTER_LANGUAGE] ?: "en",
                episodeRatingPrompt = values[EPISODE_RATING_PROMPT] ?: true,
                spoilerProtection = values[SPOILER_PROTECTION] ?: false,
                includeDonghuaInAnime = values[INCLUDE_DONGHUA] ?: false,
                firstRunTourSeen = isFirstRunTourSeen(
                    legacyTourCompleted = values[LEGACY_ONBOARDING_COMPLETED] ?: false,
                    tourSeen = values[FIRST_RUN_TOUR_SEEN] ?: false,
                ),
            )
        }
        .retryWithDefault(default = AppPreferences())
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

    override suspend fun isFirstRunTourSeen(): Boolean = preferences.first().firstRunTourSeen

    override suspend fun setFirstRunTourSeen() = write(FIRST_RUN_TOUR_SEEN, true)

    /**
     * Returns every app preference to its shipped default — used by "clear all data", which
     * means a fresh-install state with nothing left behind, both tour flags included (the tour
     * shows again on next launch, like a first run). The KMPalette theme keys in this same
     * file are reset by the wipe's theme step, not here.
     */
    suspend fun reset() {
        context.appSettingsDataStore.edit { values ->
            values.remove(LANGUAGE_TAG)
            values.remove(TITLE_LANGUAGE)
            values.remove(POSTER_LANGUAGE)
            values.remove(EPISODE_RATING_PROMPT)
            values.remove(SPOILER_PROTECTION)
            values.remove(INCLUDE_DONGHUA)
            values.remove(LEGACY_ONBOARDING_COMPLETED)
            values.remove(FIRST_RUN_TOUR_SEEN)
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
        val LEGACY_ONBOARDING_COMPLETED = booleanPreferencesKey("pref_onboarding_completed")
        val FIRST_RUN_TOUR_SEEN = booleanPreferencesKey("pref_first_run_tour_seen")
    }
}
