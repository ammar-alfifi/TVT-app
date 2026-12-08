package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository

/** No-op ratings double for tests that do not exercise IMDb enrichment. */
internal class FakeRatingsRepository(
    /** What the published `ratings/` folder is pretended to answer with (`ratingFor`). */
    private val folderRating: RatingValue? = null,
    /** What the IMDb bulk chain is pretended to answer with (`resolveBrowse`), by title identity. */
    private val browseRatings: Map<MediaRef, RatingValue?> = emptyMap(),
    /** When true, `resolveBrowse` throws to exercise the pre-insert failure fallback. */
    private val failResolve: Boolean = false,
    /** The local TMDB→IMDb bridge (`cachedImdbIds`), by title identity. */
    private val imdbIds: Map<MediaRef, String> = emptyMap(),
) : RatingsRepository {

    val rememberedTitles = mutableListOf<Triple<String, Long, String?>>()

    /**
     * How many times the library asked for background enrichment. Enrichment writes the rating back
     * onto the row it just read, so a flow that enriches on every emission feeds itself.
     */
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
    ): Map<Int, RatingValue> = emptyMap()

    override suspend fun cachedEpisodeRatings(showImdbId: String, season: Int): Map<Int, RatingValue> =
        emptyMap()
}
