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

    /** Personalized candidates for the «مختار لك» row, ranked from the user's local taste. */
    suspend fun recommendations(kind: MediaKind, limit: Int): RecommendationFeed
}
