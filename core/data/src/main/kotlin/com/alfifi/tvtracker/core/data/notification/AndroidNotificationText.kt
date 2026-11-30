package com.alfifi.tvtracker.core.data.notification

import android.content.Context
import com.alfifi.tvtracker.core.data.R
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.BadgeTier
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationText
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resource-backed copy for generated notifications. Lives in the data module so the engine can
 * persist text in the user's current language, while the centre's own labels stay Compose resources.
 */
@Singleton
class AndroidNotificationText @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationText {

    /** The language and zone of the copy, re-read whenever either changes (see [NotificationTextStyle]). */
    private val style = NotificationTextStyle(context)

    override fun title(kind: NotificationKind): String = style.context.getString(
        when (kind) {
            NotificationKind.NEW_EPISODE -> R.string.notif_title_new_episode
            NotificationKind.SEASON_PREMIERE -> R.string.notif_title_season_premiere
            NotificationKind.UPCOMING_EPISODE -> R.string.notif_title_upcoming_episode
            NotificationKind.SEASON_ANNOUNCED -> R.string.notif_title_season_announced
            NotificationKind.BACKLOG -> R.string.notif_title_backlog
            NotificationKind.FAVORITE_WORK -> R.string.notif_title_favorite_work
            NotificationKind.ACHIEVEMENT -> R.string.notif_title_achievement
            NotificationKind.WEEKLY_DIGEST -> R.string.notif_title_weekly_digest
            NotificationKind.TEST -> R.string.notif_title_test
            NotificationKind.UNKNOWN -> R.string.notif_title_unknown
        },
    )

    override fun episode(
        showTitle: String,
        season: Int,
        episode: Int,
        seasonPremiere: Boolean,
    ): String = if (seasonPremiere) {
        style.context.getString(R.string.notif_body_season_premiere, season, showTitle)
    } else {
        style.context.getString(R.string.notif_body_episode, episode, season, showTitle)
    }

    override fun announcedSeason(showTitle: String, season: Int, airAt: Long): String =
        style.context.getString(
            R.string.notif_body_season_announced,
            season,
            showTitle,
            formatAirTime(airAt),
        )

    override fun upcomingEpisode(
        showTitle: String,
        season: Int,
        episode: Int,
        airAt: Long,
    ): String = style.context.getString(
        R.string.notif_body_upcoming,
        episode,
        season,
        showTitle,
        formatAirTime(airAt),
    )

    override fun backlog(showTitle: String, season: Int, episode: Int): String =
        style.context.getString(
            R.string.notif_body_backlog,
            showTitle,
            episodeLabel(season, episode),
        )

    override fun favoriteWork(personName: String, workTitle: String): String =
        style.context.getString(R.string.notif_body_favorite_work, personName, workTitle)

    override fun achievement(badgeId: String, tier: String): String {
        // Neither the catalog id nor the tier key may reach the sentence: the body used to read
        // «فتحت شارة عاشق السينما (silver)». Both are resolved to text here, in the reader's
        // language, and an unknown key degrades to what can still be said.
        val current = style.context
        val title = BadgesCatalog.byId(badgeId)?.titleRes
            ?.let(current::getString)
            ?: badgeId
        val tierLabel = BadgeTier.fromRawOrNull(tier)?.let { current.getString(it.titleRes) }
        return if (tierLabel == null) {
            current.getString(R.string.notif_body_achievement_untiered, title)
        } else {
            current.getString(R.string.notif_body_achievement, title, tierLabel)
        }
    }

    override fun weeklyDigest(episodesWatched: Int, moviesWatched: Int): String =
        style.context.getString(R.string.notif_body_weekly_digest, episodesWatched, moviesWatched)

    override fun test(): String = style.context.getString(R.string.notif_body_test)

    private fun formatAirTime(epochMillis: Long): String =
        style.formatter.format(Instant.ofEpochMilli(epochMillis))

    /** `الموسم 2 · الحلقة 4` in Arabic, `Season 2 · Episode 4` in English. */
    private fun episodeLabel(season: Int, episode: Int): String =
        style.context.getString(R.string.notif_episode_code, season, episode)
}
