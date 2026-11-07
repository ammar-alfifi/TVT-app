package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Projects the library into the account tab's rails.
 *
 * All personal rails are filters over one unenriched Room stream, so the sections paint as soon as
 * the database answers instead of waiting for the IMDb enrichment chain. History, progress and the
 * episode rail have their own local projections; an episode borrows only its show's title and
 * artwork, so its own still stays the card's image.
 */
@HiltViewModel
class ProfileSectionsViewModel @Inject constructor(
    library: LibraryRepository,
) : ViewModel() {

    val uiState: StateFlow<ProfileSections> = combine(
        library.observeAllEntries(),
        library.observeWatchLog(),
        library.observeContinueWatching(),
        library.observeWatchedEpisodes(),
        library.observeRatedEpisodes(),
    ) { entries, history, continueWatching, episodes, ratedEpisodes ->
        val recent = entries.sortedByDescending { it.updatedAt }
        val entriesByShow = entries.associateBy { it.mediaId to it.mediaType }
        ProfileSections(
            loaded = true,
            favorites = recent.filter { it.isLiked },
            history = history,
            episodes = episodes.map { episode ->
                val show = entriesByShow[episode.showId to episode.mediaType]
                ProfileEpisode(
                    showId = episode.showId,
                    mediaType = episode.mediaType,
                    showTitle = show?.title.orEmpty(),
                    showPosterPath = show?.posterPath,
                    showBackdropPath = show?.backdropPath,
                    season = episode.season,
                    episode = episode.episode,
                    episodeTitle = episode.title,
                    stillPath = episode.stillPath,
                    watchedAt = episode.watchedAt,
                    userRating = episode.userRating,
                )
            },
            continueWatching = continueWatching,
            ratings = recent.filter { it.userRating != null },
            ratedEpisodes = ratedEpisodes,
            reviews = recent.filter { !it.review.isNullOrBlank() },
            watchlist = recent.filter { it.isInWatchlist },
        )
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = ProfileSections(),
        )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
