package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry

/**
 * The horizontal rails of the account tab.
 *
 * They are a separate state from [ProfileUiState] on purpose: the identity/stats surface is a
 * profile concern, while these rails are projections of the library. Keeping them apart lets the
 * header render immediately while Room aggregates the rails, and it keeps the existing profile
 * holder free of the library repository.
 */
data class ProfileSections(
    /** False until the first combined emission, so rails show skeletons instead of empty states. */
    val loaded: Boolean = false,
    /** True when at least one rail stream failed; the other rails still render their own rows. */
    val failed: Boolean = false,
    /** Watched titles the user liked — the app's version of Trakt's favourites. */
    val favorites: List<LibraryEntry> = emptyList(),
    val history: List<WatchLogEntry> = emptyList(),
    val continueWatching: List<ContinueWatchingShow> = emptyList(),
    val ratings: List<LibraryEntry> = emptyList(),
    /** Episodes the user scored themselves — the episode half of «تقييماتي». */
    val ratedEpisodes: List<RatedEpisode> = emptyList(),
    val reviews: List<LibraryEntry> = emptyList(),
    /** Episodes the user wrote a review on — the episode half of «مراجعاتي». */
    val reviewEpisodes: List<RatedEpisode> = emptyList(),
    val watchlist: List<LibraryEntry> = emptyList(),
)
