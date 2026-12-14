package com.alfifi.tvtracker.core.testing.fake

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import kotlinx.coroutines.awaitCancellation
import java.io.IOException

/**
 * In-memory [RatingsRepository] shared by the details/data tests: the union of the former
 * details copy (per-season episode-rating knobs, hang/fail/error seasons) and the former
 * data copy (constructor-seeded folder/bulk ratings, `failResolve`, remembered titles and
 * the library-enrichment counter). Defaults reproduce both: every answer is empty/null.
 */
class FakeRatingsRepository(
    /** What the published `ratings/` folder is pretended to answer with (`ratingFor`). */
    private val folderRating: RatingValue? = null,
    /** What the IMDb bulk chain is pretended to answer with (`resolveBrowse`), by title identity. */
    private val browseRatings: Map<MediaRef, RatingValue?> = emptyMap(),
    /** When true, `resolveBrowse` throws to exercise the pre-insert failure fallback. */
    private val failResolve: Boolean = false,
    /** The local TMDB→IMDb bridge (`cachedImdbIds`/`imdbIdFor`), by title identity. */
    private val imdbIds: Map<MediaRef, String> = emptyMap(),
) : RatingsRepository {

    val requestedSeasons = mutableListOf<Int>()

    /** The expected episode count handed down with every `episodeRatings` request. */
    val expectedCounts = mutableListOf<Int?>()

    var episodeRatingsBySeason: Map<Int, Map<Int, RatingValue>> = emptyMap()

    /** What Room already holds, published before the network answer. */
    var cachedBySeason: Map<Int, Map<Int, RatingValue>> = emptyMap()

    /** Seasons whose answer never arrives. */
    var hangSeasons: Set<Int> = emptySet()

    /** Seasons the network cannot answer at all. */
    var failSeasons: Set<Int> = emptySet()

    /** Seasons whose request throws. */
    var errorSeasons: Set<Int> = emptySet()

    val rememberedTitles = mutableListOf<Triple<String, Long, String?>>()

    /** How many times the library asked for background enrichment. */
    var libraryEnrichCalls = 0
        private set

    override suspend fun enrichBrowse(label: String, items: List<MediaSummary>) = Unit

    override suspend fun resolveBrowse(items: List<MediaSummary>): Map<MediaRef, RatingValue?> {
        if (failResolve) throw IllegalStateException("ratings chain down")
        return browseRatings
    }

    override suspend fun enrichLibrary(entries: List<LibraryEntry>) = Unit

    override fun enrichBrowseInBackground(label: String, items: List<MediaSummary>) = Unit

    override fun enrichLibraryInBackground(entries: List<LibraryEntry>) {
        libraryEnrichCalls++
    }

    override suspend fun rememberTitle(
        mediaType: String,
        mediaId: Long,
        imdbId: String?,
        rating: RatingValue?,
    ) {
        rememberedTitles += Triple(mediaType, mediaId, imdbId)
    }

    override suspend fun imdbIdFor(mediaType: String, mediaId: Long): String? =
        imdbIds[MediaRef(mediaType, mediaId)]

    override suspend fun cachedImdbIds(items: List<MediaSummary>): Map<MediaRef, String> = imdbIds

    override suspend fun ratingFor(imdbId: String, mediaType: String?): RatingValue? = folderRating

    override suspend fun episodeRatings(
        showImdbId: String,
        season: Int,
        mediaId: Long?,
        expectedEpisodeCount: Int?,
    ): Map<Int, RatingValue> {
        requestedSeasons += season
        expectedCounts += expectedEpisodeCount
        if (season in hangSeasons) awaitCancellation()
        if (season in errorSeasons) throw IOException("network down")
        if (season in failSeasons) return emptyMap()
        return episodeRatingsBySeason[season].orEmpty()
    }

    override suspend fun cachedEpisodeRatings(showImdbId: String, season: Int): Map<Int, RatingValue> =
        cachedBySeason[season].orEmpty()
}
