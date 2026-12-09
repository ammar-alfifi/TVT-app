package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.EpisodeItem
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
import kotlinx.coroutines.flow.flowOf

/** Records the media-level writes a pinned list makes; every other method is unused here. */
internal class FakeMediaDetailsRepository : DetailsRepository {

    val ratings = mutableListOf<Pair<MediaSummary, Double?>>()
    val likes = mutableListOf<Pair<MediaSummary, Boolean>>()
    val reviews = mutableListOf<Pair<MediaSummary, String?>>()
    val watchlistWrites = mutableListOf<Pair<MediaSummary, Boolean>>()
    val watchedWrites = mutableListOf<Triple<MediaSummary, Boolean, Long?>>()
    val episodeFeedback = mutableListOf<EpisodeFeedbackWrite>()

    /** Assignments for the quick-log path: the episode listing and the aggregate it completes against. */
    var seasonEpisodes: List<EpisodeItem> = emptyList()
    var detailsResult: MediaDetails? = null
    var watchedCount: Int = 0
    val episodeWrites = mutableListOf<Triple<List<EpisodeMark>, Boolean, Long?>>()
    val rememberedTitles = mutableListOf<Long>()

    /** Wired by a test to make every write fail, the way a Room call that cannot store would. */
    var failWrites = false

    /** The row as Room holds it after each write, re-emitted to the screen's list flow. */
    private var stored: Personal? = null

    /** Wired by a test to keep its library flow in step with the writes, the way Room does. */
    var onPersonalWrite: ((mediaId: Long, rating: Double?, liked: Boolean, review: String?) -> Unit)? =
        null

    private data class Personal(
        val mediaId: Long,
        val rating: Double?,
        val liked: Boolean,
        val review: String?,
    )

    /** Seeds the stored row so a write re-emits updated values instead of an empty row. */
    fun seedPersonal(mediaId: Long, rating: Double?, liked: Boolean, review: String?) {
        stored = Personal(mediaId, rating, liked, review)
    }

    private fun reemit(media: MediaSummary, change: (Personal) -> Personal) {
        val next = change(stored ?: Personal(media.mediaId, null, false, null))
        stored = next
        onPersonalWrite?.invoke(next.mediaId, next.rating, next.liked, next.review)
    }

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> =
        flowOf(detailsResult)

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean,
    ): MediaDetails? = null

    override suspend fun season(mediaId: Long, seasonNumber: Int, force: Boolean): SeasonDetails =
        SeasonDetails(
            seasonNumber = seasonNumber,
            name = null,
            overview = null,
            posterPath = null,
            episodes = seasonEpisodes.filter { it.seasonNumber == seasonNumber },
        )

    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> =
        emptyFlow()

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) {
        if (failWrites) error("wired write failure")
        watchlistWrites += media to inWatchlist
    }

    override suspend fun setLiked(media: MediaSummary, liked: Boolean) {
        if (failWrites) error("wired write failure")
        likes += media to liked
        reemit(media) { it.copy(liked = liked) }
    }

    override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) {
        if (failWrites) error("wired write failure")
        watchedWrites += Triple(media, watched, watchedAt)
    }

    override suspend fun setRating(media: MediaSummary, rating: Double?) {
        if (failWrites) error("wired write failure")
        ratings += media to rating
        reemit(media) { it.copy(rating = rating) }
    }

    override suspend fun setReview(media: MediaSummary, review: String?) {
        if (failWrites) error("wired write failure")
        reviews += media to review
        reemit(media) { it.copy(review = review) }
    }

    override suspend fun rememberTitle(media: MediaSummary) {
        rememberedTitles += media.mediaId
    }

    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = emptyFlow()

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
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
        episodeId: Long?,
        title: String?,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) {
        if (failWrites) error("wired write failure")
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
    ) {
        if (failWrites) error("wired write failure")
        episodeWrites += Triple(episodes, watched, watchedAt)
        watchedCount += if (watched) episodes.size else -episodes.size
    }

    override suspend fun watchedEpisodeCount(showId: Long): Int = watchedCount
}

/** One per-episode write the pinned lists made, ready to assert on. */
internal data class EpisodeFeedbackWrite(
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val episodeId: Long?,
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
