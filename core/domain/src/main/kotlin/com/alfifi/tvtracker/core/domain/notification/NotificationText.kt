package com.alfifi.tvtracker.core.domain.notification

/**
 * The copy seam. Rules decide *what happened*; this interface turns it into the user's language.
 * The production implementation lives next to the Android resources, tests use a plain fake.
 */
interface NotificationText {
    fun title(kind: NotificationKind): String

    fun episode(
        showTitle: String,
        season: Int,
        episode: Int,
        seasonPremiere: Boolean,
    ): String

    fun announcedSeason(showTitle: String, season: Int, airAt: Long): String

    fun upcomingEpisode(
        showTitle: String,
        season: Int,
        episode: Int,
        airAt: Long,
    ): String

    fun backlog(showTitle: String, season: Int, episode: Int): String

    fun favoriteWork(personName: String, workTitle: String): String

    fun achievement(badgeId: String, tier: String): String

    fun weeklyDigest(episodesWatched: Int, moviesWatched: Int): String

    fun test(): String
}
