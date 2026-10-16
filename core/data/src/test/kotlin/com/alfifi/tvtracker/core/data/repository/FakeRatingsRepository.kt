package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository

/** No-op ratings double for tests that do not exercise IMDb enrichment. */
internal class FakeRatingsRepository(
    /** What the published `ratings/` folder is pretended to answer with (`ratingFor`). */
    private val folderRating: RatingValue? = null,
) : RatingsRepository {

    val rememberedTitles = mutableListOf<Triple<String, Long, String?>>()

    override suspend fun enrichBrowse(label: String, items: List<MediaSummary>) = Unit

    override suspend fun enrichLibrary(entries: List<LibraryEntry>) = Unit

    override fun enrichBrowseInBackground(label: String, items: List<MediaSummary>) = Unit

    override fun enrichLibraryInBackground(entries: List<LibraryEntry>) = Unit

    override suspend fun rememberTitle(
        mediaType: String,
        mediaId: Long,
        imdbId: String?,
        rating: RatingValue?,
    ) {
        rememberedTitles += Triple(mediaType, mediaId, imdbId)
    }

    override suspend fun imdbIdFor(mediaType: String, mediaId: Long): String? = null

    override suspend fun ratingFor(imdbId: String, mediaType: String?): RatingValue? = folderRating

    override suspend fun episodeRatings(showImdbId: String, season: Int): Map<Int, RatingValue> =
        emptyMap()
}
