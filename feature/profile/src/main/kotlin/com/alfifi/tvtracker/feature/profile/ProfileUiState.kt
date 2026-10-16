package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.badges.BadgeLevels
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile

/** Everything the profile screen renders; every field streams from Room or DataStore. */
data class ProfileUiState(
    val profile: UserProfile = UserProfile(),
    val stats: ProfileStats = ProfileStats(),
    val badges: List<UnlockedBadge> = emptyList(),
    val rated: List<LibraryEntry> = emptyList(),
    val watchlist: List<LibraryEntry> = emptyList(),
    val lists: List<CustomList> = emptyList(),
    val listItems: List<ListItem> = emptyList(),
    val selectedTab: ProfileTab = ProfileTab.Rated,
    val sort: ProfileSort = ProfileSort.RECENT,
    val dashboard: ProfileDashboard = ProfileDashboard(),
    val loading: Boolean = true,
) {

    /** Fixed tabs followed by one tab per custom list (the web injects them into the same row). */
    val tabs: List<ProfileTab>
        get() = listOf(ProfileTab.Rated, ProfileTab.Watchlist, ProfileTab.Lists) +
            lists.map { ProfileTab.CustomList(listId = it.id, name = it.name) }

    val points: Int get() = BadgesCatalog.pointsOf(badges.map { it.badgeId })

    val level: ProfileLevel get() = BadgeLevels.levelFor(points)

    val unlockedIds: Set<String> get() = badges.map { it.badgeId }.toSet()

    val unlockedAt: Map<String, Long> get() = badges.associate { it.badgeId to it.unlockedAt }

    val visibleRated: List<LibraryEntry> get() = rated.sortedFor(sort)

    val visibleWatchlist: List<LibraryEntry> get() = watchlist.sortedFor(sort)

    /** The dynamic tab's title, or `null` while a custom list tab is selected. */
    val selectedListName: String?
        get() = (selectedTab as? ProfileTab.CustomList)?.name
}

private fun List<LibraryEntry>.sortedFor(sort: ProfileSort): List<LibraryEntry> = when (sort) {
    ProfileSort.RECENT -> sortedByDescending { it.updatedAt }
    ProfileSort.RATING -> sortedByDescending { it.userRating ?: 0.0 }
    ProfileSort.TITLE -> sortedBy { it.title }
}
