package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.feature.library.data.PinnedListPreferences
import com.alfifi.tvtracker.feature.library.data.PinnedListViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Records the media-level writes a pinned list makes; every other method is unused here. */
internal class FakeMediaDetailsRepository : DetailsRepository {

    val ratings = mutableListOf<Pair<MediaSummary, Double?>>()
    val likes = mutableListOf<Pair<MediaSummary, Boolean>>()
    val reviews = mutableListOf<Pair<MediaSummary, String?>>()
    val watchlistWrites = mutableListOf<Pair<MediaSummary, Boolean>>()
    val watchedWrites = mutableListOf<Triple<MediaSummary, Boolean, Long?>>()
    val episodeFeedback = mutableListOf<EpisodeFeedbackWrite>()

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> = emptyFlow()

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean,
    ): MediaDetails? = null

    override suspend fun season(mediaId: Long, seasonNumber: Int, force: Boolean): SeasonDetails =
        error("not used by the pinned lists")

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> =
        emptyFlow()

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) {
        watchlistWrites += media to inWatchlist
    }

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) {
        likes += media to liked
    }

    override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) {
        watchedWrites += Triple(media, watched, watchedAt)
    }

    override suspend fun setRating(media: MediaSummary, rating: Double?) {
        ratings += media to rating
    }

    override suspend fun setReview(media: MediaSummary, review: String?) {
        reviews += media to review
    }

    override suspend fun rememberTitle(media: MediaSummary) = Unit

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = emptyFlow()

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
        watchedAt: Long?,
        stillPath: String?,
    ) = Unit

    override suspend fun setEpisodeFeedback(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long,
        title: String?,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) {
        episodeFeedback += EpisodeFeedbackWrite(
            showId = showId,
            mediaType = mediaType,
            season = seasonNumber,
            episode = episodeNumber,
            episodeId = episodeId,
            title = title,
            rating = rating,
            isLiked = isLiked,
            review = review,
        )
    }

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = emptyFlow()

    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = Unit

    override suspend fun parentsGuide(imdbId: String): ParentsGuide? = null

    override suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long?,
    ) = Unit

    override suspend fun watchedEpisodeCount(showId: Long): Int = 0
}

/** One per-episode write the pinned lists made, ready to assert on. */
internal data class EpisodeFeedbackWrite(
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val episodeId: Long,
    val title: String?,
    val rating: Double?,
    val isLiked: Boolean,
    val review: String?,
)

/** In-memory view-mode store; records every write so the toggle is assertable. */
internal class FakePinnedListPreferences : PinnedListPreferences {

    private val mode = MutableStateFlow(PinnedListViewMode.ROWS)

    val writes = mutableListOf<PinnedListViewMode>()

    override val viewMode: Flow<PinnedListViewMode> = mode

    override suspend fun setViewMode(mode: PinnedListViewMode) {
        writes += mode
        this.mode.value = mode
    }
}
