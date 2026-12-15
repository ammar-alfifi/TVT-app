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
    /** The Anime presentation scope (ANIME_SUPPORT D3) — travels with the section's query. */
    val animeOnly: Boolean = false,
) : TvKey

/**
 * Library is the second top-level tab: the continue-watching rail, the three pinned lists and the
 * user's own lists, as one surface.
 */
@Serializable
data object Library : TvKey

/**
 * One pinned list, opened from the library or from a profile rail.
 *
 * [kind] is the enum's stable name (`WATCHLIST`/`WATCHED`/`RATED`) rather than the enum itself so
 * the navigation key stays serializable without making the app module depend on the library enum.
 * [category] opens «تقييماتي» on one category (`FILMS`/`SERIES`/`EPISODES`); null opens its hub.
 */
@Serializable
data class PinnedList(val kind: String, val category: String? = null) : TvKey

/** The full watch history, opened from the account tab. */
@Serializable
data object WatchLog : TvKey

/** Profile is the third and last top-level tab (account header, stats, badges, share). */
@Serializable
data object Profile : TvKey

/**
 * The notifications settings screen — a master switch and one delivery time.
 *
 * It is a screen inside Settings (Profile → Settings → Notifications), not a bottom-bar tab: the
 * bar carries destinations, and this one is a page of preferences.
 */
@Serializable
data object Notifications : TvKey

/** Person details, reachable from search results, cast rows and the `…/person?id=` deep link. */
@Serializable
data class PersonDetails(val personId: Long) : TvKey

/** Movie/series details, reachable from every card and the `…/details?…` deep link. */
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

/** A web list arriving through `…/list?data=…`: preview, then import. */
@Serializable
data class SharedList(val data: String) : TvKey

/** A public profile («ملف عامّ») decoded from the frozen snapshot in `…/profile?data=…`. */
@Serializable
data class PublicProfile(val data: String) : TvKey

/** A live public profile behind `?cloudProfile=…&token=…`, fetched read-only. */
@Serializable
data class PublicCloudProfile(val username: String, val token: String) : TvKey

/**
 * One shelf of a snapshot public profile on its own screen, under the owner's header.
 * Carries the same snapshot payload as [PublicProfile] plus the shelf's key — the section
 * screen re-derives the shelf from the payload instead of hauling the titles through saved state.
 */
@Serializable
data class PublicProfileSection(val data: String, val sectionKey: String) : TvKey

/** One shelf of a live public profile on its own screen, under the owner's header. */
@Serializable
data class PublicCloudProfileSection(
    val username: String,
    val token: String,
    val sectionKey: String,
) : TvKey
