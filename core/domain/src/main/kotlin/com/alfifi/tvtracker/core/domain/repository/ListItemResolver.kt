package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot

/**
 * Turns any of the six item kinds into the snapshot a list row renders.
 *
 * This is what makes an imported list readable: the web stores **keys only**
 * (`customTabItems_<id>` is an array of `movie:603`-style strings), so every title, subtitle and
 * poster has to be resolved once and then kept — the app must never fetch while scrolling.
 *
 * `null` means "the source does not know this item" (deleted from TMDB, or a person without a
 * profile). Callers keep the item and show a placeholder instead of dropping user data.
 */
interface ListItemResolver {

    suspend fun resolve(ref: ListItemRef): ListItemSnapshot?

    /**
     * Per-episode IMDb scores for one season, keyed by episode number (empty when the source
     * knows none). One lookup for the whole season, so a shared profile enriches a long season
     * without re-fetching the series and its season rating for every single row.
     */
    suspend fun episodeRatings(showId: Long, seasonNumber: Int): Map<Int, Double> = emptyMap()
}
