package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationText

/**
 * Fixed copy for the engine's unit tests: android.jar refuses every `Context.getString` call on a
 * JVM test, and the engine's decisions never depend on the wording. Each value names its inputs so
 * a test can tell which branch produced the body.
 */
internal object FakeNotificationText : NotificationText {

    override fun title(kind: NotificationKind): String = "title:$kind"

    override fun episode(
        showTitle: String,
        season: Int,
        episode: Int,
        seasonPremiere: Boolean,
    ): String = "episode:$showTitle:S$season:E$episode"

    override fun announcedSeason(showTitle: String, season: Int, airAt: Long): String =
        "announced:$showTitle:$season"

    override fun upcomingEpisode(
        showTitle: String,
        season: Int,
        episode: Int,
        airAt: Long,
    ): String = "upcoming:$showTitle:S$season:E$episode"

    override fun backlog(showTitle: String, season: Int, episode: Int): String =
        "backlog:$showTitle:S$season:E$episode"

    override fun favoriteWork(personName: String, workTitle: String): String =
        "work:$personName:$workTitle"

    override fun achievement(badgeId: String, tier: String): String = "badge:$badgeId:$tier"

    override fun weeklyDigest(episodesWatched: Int, moviesWatched: Int): String =
        "digest:$episodesWatched:$moviesWatched"

    override fun test(): String = "test"
}
