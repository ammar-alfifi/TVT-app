package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue

/**
 * IMDb-first rating enrichment (MODIFICATIONS §1).
 *
 * The pipeline is deliberately lazy and offline-first: TMDB/IMDb ids are resolved once and cached
 * forever, ratings are read from the published shards, and every result is written back into the
 * snapshot rows (`browse_items`, `user_media`) so the paging/library flows pick it up reactively.
 *
 * Source priority is always IMDb-first: the stats store
 * (`/api/db/v1`), the published `ratings/` folder, Cinemeta, then the live `/api/imdb-rating` proxy.
 * The TMDB score is only ever the distinguished last resort.
 */
interface RatingsRepository {

    /** Resolve + persist IMDb ratings for one browse page. Best-effort; never throws. */
    suspend fun enrichBrowse(label: String, items: List<MediaSummary>)

    /**
     * Resolve the IMDb statistics for a page's items *before* they are stored, through the same
     * batched bulk chain [enrichBrowse] uses (one stats-store call per ≤50 ids, cached
     * `external_ids`). Every requested ref is present in the result; a null value only means "no
     * IMDb source answered now". Best-effort; never throws.
     */
    suspend fun resolveBrowse(items: List<MediaSummary>): Map<MediaRef, RatingValue?>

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
     * IMDb ids already cached in the local TMDB→IMDb bridge (`ExternalIdEntity`) for the given
     * items — pure local reads, no network. A missing entry only means the bridge has not resolved
     * that title yet; the caller keeps such a title unlinked.
     */
    suspend fun cachedImdbIds(items: List<MediaSummary>): Map<MediaRef, String>

    /**
     * The best IMDb rating for one title, resolved through the individual-access chain: the stats
     * store first, then the published `ratings/` folder and Cinemeta probed concurrently, then the
     * live proxy. Null only when *every* IMDb source misses, so the caller can fall back to the
     * distinguished TMDB score.
     *
     * [mediaType] (`movie`/`tv`) selects Cinemeta's `movie`/`series` endpoint; when omitted both are
     * probed (the wrong one simply answers empty).
     */
    suspend fun ratingFor(imdbId: String, mediaType: String? = null): RatingValue?

    /**
     * Per-episode IMDb ratings for one season (empty map when unavailable).
     *
     * [mediaId] is the title's TMDB id. It is optional so callers that only know the IMDb id keep
     * working, but supplying it enables the TMDB episode-id bridge: the stats store's season index
     * is empty for a large share of the catalogue, and without the bridge no episode id is ever
     * discovered and the season can never be scored.
     *
     * [expectedEpisodeCount] is the season's `episode_count` from the stored details payload. When it
     * is supplied and every episode `1..N` is already stored, the stored rows are the whole answer
     * and no network call is made at all — the hot path for a title the user has opened before.
     * Without it (or when the local check fails) the season is confirmed against TMDB exactly as
     * before, so a season with a non-contiguous numbering is never re-fetched forever.
     */
    suspend fun episodeRatings(
        showImdbId: String,
        season: Int,
        mediaId: Long? = null,
        expectedEpisodeCount: Int? = null,
    ): Map<Int, RatingValue>

    /**
     * What is already stored for one season, without touching the network.
     *
     * The screen paints this first and lets [episodeRatings] refresh it: a stored season shows its
     * ratings in the same frame the row appears instead of waiting on a round-trip.
     */
    suspend fun cachedEpisodeRatings(showImdbId: String, season: Int): Map<Int, RatingValue>
}
