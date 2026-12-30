package com.alfifi.tvtracker.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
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

    // retryWithDefault, not a terminal catch: emit-once-then-complete froze a failed rail
    // empty for the rest of the session; resubscribing lets a transient Room error heal.
    val uiState: StateFlow<ProfileSections> = combine(
        library.observeAllEntries().map { it to false }
            .retryWithDefault(emptyList<LibraryEntry>() to true),
        library.observeWatchLog().map { it to false }
            .retryWithDefault(emptyList<WatchLogEntry>() to true),
        library.observeContinueWatching().map { it to false }
            .retryWithDefault(emptyList<ContinueWatchingShow>() to true),
        library.observeRatedEpisodes().map { it to false }
            .retryWithDefault(emptyList<RatedEpisode>() to true),
    ) { entriesResult, historyResult, continueResult, episodesResult ->
        val (entries, entriesFailed) = entriesResult
        val (history, historyFailed) = historyResult
        val (continueWatching, continueFailed) = continueResult
        val (ratedEpisodes, episodesFailed) = episodesResult
        // One broken stream used to terminate the whole combine and leave `loaded = false`
        // forever: the account tab showed skeletons instead of the rest of the user's rails.
        // Each stream now reports its own failure and contributes empty rows instead.
        // Every rail dates itself by its own field. Sorting them all by `updatedAt` meant that
        // toggling a watchlist flag or editing a like reordered «تقييماتي» although no rating had
        // changed, and the twelve shown were the twelve most recently *touched* titles. Legacy
        // rows with no rating date fall back to their watch date, never to that last touch.
        ProfileSections(
            loaded = true,
            failed = entriesFailed || historyFailed || continueFailed || episodesFailed,
            favorites = entries.filter { it.isLiked }.sortedByDescending { it.updatedAt },
            history = history,
            continueWatching = continueWatching,
            ratings = entries.filter { it.userRating != null }
                .sortedByDescending { it.ratedAt ?: it.watchedAt ?: 0L },
            ratedEpisodes = ratedEpisodes,
            reviews = entries.filter { !it.review.isNullOrBlank() }
                .sortedByDescending { it.ratedAt ?: it.watchedAt ?: 0L },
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
