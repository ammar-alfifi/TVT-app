package com.alfifi.tvtracker.feature.profile

/** The three fixed profile tabs of the web (`data-tab`) plus one dynamic tab per custom list. */
sealed interface ProfileTab {

    val key: String

    data object Rated : ProfileTab {
        override val key: String = "rated"
    }

    data object Watchlist : ProfileTab {
        override val key: String = "watch-later"
    }

    data object Lists : ProfileTab {
        override val key: String = "lists"
    }

    /** A user-built list rendered as its own tab, exactly like `customTabsManager`. */
    data class CustomList(val listId: Long, val name: String) : ProfileTab {
        override val key: String get() = "custom-$listId"
    }
}

/** Ordering of the profile grids (the web's `ratedSort` / `watchLaterSort` selects). */
enum class ProfileSort {
    RECENT,
    RATING,
    TITLE,
}
