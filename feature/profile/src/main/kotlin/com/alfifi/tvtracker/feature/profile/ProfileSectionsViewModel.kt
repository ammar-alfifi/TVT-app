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
        val recent = entries.sortedByDescending { it.updatedAt }
        ProfileSections(
            loaded = true,
            favorites = recent.filter { it.isLiked },
            history = history,
            continueWatching = continueWatching,
            ratings = recent.filter { it.userRating != null },
            ratedEpisodes = ratedEpisodes,
            reviews = recent.filter { !it.review.isNullOrBlank() },
            reviewEpisodes = ratedEpisodes.filter { !it.review.isNullOrBlank() },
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
