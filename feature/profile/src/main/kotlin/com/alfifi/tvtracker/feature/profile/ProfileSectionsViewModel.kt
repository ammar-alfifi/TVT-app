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
 * the database answers instead of waiting for the IMDb enrichment chain. History and progress have
 * their own local projections.
 */
@HiltViewModel
class ProfileSectionsViewModel @Inject constructor(
    library: LibraryRepository,
) : ViewModel() {

    val uiState: StateFlow<ProfileSections> = combine(
        library.observeAllEntries(),
        library.observeWatchLog(),
        library.observeContinueWatching(),
        library.observeRatedEpisodes(),
    ) { entries, history, continueWatching, ratedEpisodes ->
        // Every rail dates itself by its own field. Sorting them all by `updatedAt` meant that
        // toggling a watchlist flag or editing a like reordered «تقييماتي» although no rating had
        // changed, and the twelve shown were the twelve most recently *touched* titles.
        ProfileSections(
            loaded = true,
            favorites = entries.filter { it.isLiked }.sortedByDescending { it.updatedAt },
            history = history,
            continueWatching = continueWatching,
            ratings = entries.filter { it.userRating != null }
                .sortedByDescending { it.ratedAt ?: it.updatedAt },
            ratedEpisodes = ratedEpisodes,
            reviews = entries.filter { !it.review.isNullOrBlank() }
                .sortedByDescending { it.ratedAt ?: it.updatedAt },
            reviewEpisodes = ratedEpisodes.filter { !it.review.isNullOrBlank() },
            watchlist = entries.filter { it.isInWatchlist }
                .sortedByDescending { if (it.createdAt > 0) it.createdAt else it.updatedAt },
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
