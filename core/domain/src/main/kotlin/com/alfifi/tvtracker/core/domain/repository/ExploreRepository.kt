package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.ExploreSection
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationFeed
import kotlinx.coroutines.flow.Flow

/**
 * The explore feed: the same shape Trakt calls «Discover» — a handful of independent sections
 * that each answer "what is worth watching right now?" with one row of posters.
 *
 * Unlike [BrowseRepository] this surface is not paged and not offline-first: the feed is a
 * short-lived set of curated rows, so every section is fetched on demand and cached in memory.
 */
interface ExploreRepository {

    /**
     * The whole feed of [kind], emitted in the order it becomes ready.
     *
     * The first emission is what the provider published — cached rows first, so the screen fills
     * immediately. When the poster language differs from the title language, a second emission
     * follows with the same rows and the posters rewritten in the chosen language.
     */
    fun feed(kind: MediaKind): Flow<List<ExploreSection>>

    /**
     * The «الأنمي» presentation (ANIME_SUPPORT D3): the same sections with the anime predicate
     * applied, plus the seasonal approximation and the anime-films section. A presentation
     * layer over the binary kinds — never a third identity in storage or sync.
     */
    fun animeFeed(): Flow<List<ExploreSection>> = feed(MediaKind.SERIES)

    /** Personalized candidates for the Anime tab's «مختار لك», ranked from local taste signals. */
    suspend fun animeRecommendations(limit: Int): RecommendationFeed =
        recommendations(MediaKind.SERIES, limit)

    /** Personalized candidates for the «مختار لك» row, ranked from the user's local taste. */
    suspend fun recommendations(kind: MediaKind, limit: Int): RecommendationFeed

    /**
     * Removes one title from «مختار لك» for good, on this device.
     *
     * The dismissal is a feedback signal, not a filter the row re-derives: [recommendations] never
     * returns a hidden title again, however the taste profile changes. It lives in DataStore beside
     * the other local decisions, so restoring a library backup can never resurrect a hidden pick.
     */
    suspend fun hideRecommendation(mediaType: String, mediaId: Long)

    /** Puts a hidden title back into the row — the snackbar's «تراجع». */
    suspend fun restoreRecommendation(mediaType: String, mediaId: Long)
}
