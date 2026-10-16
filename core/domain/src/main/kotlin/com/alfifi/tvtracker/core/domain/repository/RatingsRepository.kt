package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue

/**
 * IMDb-first rating enrichment (MODIFICATIONS §1).
 *
 * The pipeline is deliberately lazy and offline-first: TMDB/IMDb ids are resolved once and cached
 * forever, ratings are read from the published shards, and every result is written back into the
 * snapshot rows (`browse_items`, `user_media`) so the paging/library flows pick it up reactively.
 *
 * Source priority is always IMDb-first (`docs/IMDB_RATINGS_SOURCES.md`): the published `ratings/`
 * folder, Cinemeta, the live `/api/imdb-rating` proxy (which itself cascades live IMDb → OMDb →
 * MDBList), then OMDb. The TMDB score is only ever the distinguished last resort.
 */
interface RatingsRepository {

    /** Resolve + persist IMDb ratings for one browse page. Best-effort; never throws. */
    suspend fun enrichBrowse(label: String, items: List<MediaSummary>)

    /** Resolve + persist IMDb ratings for the library rows the user is looking at. */
    suspend fun enrichLibrary(entries: List<LibraryEntry>)

    /** Non-blocking variant for the paging layer: fire-and-forget enrichment. */
    fun enrichBrowseInBackground(label: String, items: List<MediaSummary>)

    /** Non-blocking variant for the library screens. */
    fun enrichLibraryInBackground(entries: List<LibraryEntry>)

    /**
     * Remember the IMDb id (and, if freshly scraped, the rating) learned while opening a title's
     * details — so the library/browse snapshots can be enriched without another round-trip.
     */
    suspend fun rememberTitle(
        mediaType: String,
        mediaId: Long,
        imdbId: String?,
        rating: RatingValue?,
    )

    /** Cached IMDb id for a title, if already resolved. */
    suspend fun imdbIdFor(mediaType: String, mediaId: Long): String?

    /**
     * The best IMDb rating for one title, resolved through the individual-access chain: Cinemeta
     * first (an instant score), then the published `ratings/` folder (to attach the vote count), then
     * the live proxy, then OMDb. Null only when *every* IMDb source misses, so the caller can fall
     * back to the distinguished TMDB score.
     *
     * [mediaType] (`movie`/`tv`) selects Cinemeta's `movie`/`series` endpoint; when omitted both are
     * probed (the wrong one simply answers empty).
     */
    suspend fun ratingFor(imdbId: String, mediaType: String? = null): RatingValue?

    /** Per-episode IMDb ratings for one season (empty map when unavailable). */
    suspend fun episodeRatings(showImdbId: String, season: Int): Map<Int, RatingValue>
}
