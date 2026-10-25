package com.alfifi.tvtracker.navigation

import androidx.navigation3.runtime.NavKey
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import kotlinx.serialization.Serializable

/** Root destinations of the app graph (expanded feature by feature). */
@Serializable
sealed interface TvKey : NavKey

/** The explore feed is the first top-level tab (the Trakt-style «Discover» stack of sections). */
@Serializable
data object Home : TvKey

/**
 * The full grid behind an explore section — the drill-down of «عرض الكل».
 *
 * [section] is the explore section whose query the grid runs; a null section opens the plain
 * browse grid. [openSearch] starts the screen with the search overlay open.
 */
@Serializable
data class BrowseGrid(
    val section: ExploreSectionType? = null,
    val kind: MediaKind = MediaKind.MOVIE,
    val openSearch: Boolean = false,
) : TvKey

/**
 * Library is the second top-level tab (watchlist / watched / ratings / history / lists).
 *
 * [tab] carries the initial section when another screen deep-links into the library. It is the
 * enum's stable name rather than the enum itself so the navigation key stays serializable without
 * making the library module depend on the serialization plugin.
 */
@Serializable
data class Library(val tab: String? = null) : TvKey

/** Profile is the fourth top-level tab (account header, stats, badges, share). */
@Serializable
data object Profile : TvKey

/** Notification centre — the third top-level tab. */
@Serializable
data object Notifications : TvKey

/** Person details, reachable from search results, cast rows and the `tvt://person` deep link. */
@Serializable
data class PersonDetails(val personId: Long) : TvKey

/** Movie/series details, reachable from every card and the `tvt://details` deep link. */
@Serializable
data class Details(val mediaType: String, val mediaId: Long) : TvKey

/** One custom list (drag reorder, export, remove). */
@Serializable
data class CustomListDetail(val listId: Long) : TvKey

/** Create/rename a custom list; a null [listId] means "create". */
@Serializable
data class CustomListEditor(val listId: Long?) : TvKey

/** Create/edit a smart list's rules; a null [listId] means "create". */
@Serializable
data class SmartListEditor(val listId: Long?) : TvKey

/** Appearance, language, data and about. */
@Serializable
data object Settings : TvKey

/** The cloud account: sign in, register, backup and restore. */
@Serializable
data object CloudAccount : TvKey

/** The achievements screen. */
@Serializable
data object Badges : TvKey

/** A web list arriving through `tvt://list?data=…`: preview, then import. */
@Serializable
data class SharedList(val data: String) : TvKey

/** A read-only profile decoded from `tvt://profile?data=…`. */
@Serializable
data class SharedProfile(val data: String) : TvKey
