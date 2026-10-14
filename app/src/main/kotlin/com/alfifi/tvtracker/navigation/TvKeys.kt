package com.alfifi.tvtracker.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Root destinations of the app graph (expanded feature by feature per BUILD_PLAN). */
@Serializable
sealed interface TvKey : NavKey

/** Browse is the first top-level tab. */
@Serializable
data object Home : TvKey

/** Library is the second top-level tab (watchlist / watched / ratings / custom lists). */
@Serializable
data object Library : TvKey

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

/** The achievements screen. */
@Serializable
data object Badges : TvKey

/** A read-only profile decoded from `tvt://profile?data=…`. */
@Serializable
data class SharedProfile(val data: String) : TvKey
