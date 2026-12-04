package com.alfifi.tvtracker.core.notifications

import android.content.Context
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.BadgeTier
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.NotificationCopy
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationRenderer
import com.alfifi.tvtracker.core.notifications.text.NotificationTextStyle
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns one event into the current language's copy at the moment a surface reads it. Neither the
 * centre nor the tray stores this text; a language change is visible without a rescan.
 */
@Singleton
class AndroidNotificationRenderer @Inject constructor(
    @ApplicationContext private val appContext: Context,
) : NotificationRenderer {

    private val style = NotificationTextStyle(appContext)

    override fun copy(event: NotificationEvent): NotificationCopy = when (val payload = event.payload) {
        is EventPayload.Legacy -> NotificationCopy(payload.title, payload.body)
        is EventPayload.Episode -> episodeCopy(event.kind, payload)
        is EventPayload.Season -> NotificationCopy(
            title = string(kindTitle(NotificationKind.SEASON_ANNOUNCED)),
            body = string(
                R.string.notif_body_season_announced,
                payload.season,
                payload.showTitle,
                format(payload.airAt),
            ),
        )
        is EventPayload.PersonWork -> NotificationCopy(
            title = string(kindTitle(NotificationKind.FAVORITE_WORK)),
            body = string(R.string.notif_body_favorite_work, payload.personName, payload.title),
        )
        is EventPayload.BadgeUnlock -> badgeCopy(payload)
        is EventPayload.Week -> NotificationCopy(
            title = string(kindTitle(NotificationKind.WEEKLY_DIGEST)),
            body = string(R.string.notif_body_weekly_digest, payload.episodes, payload.movies),
        )
        EventPayload.Test -> NotificationCopy(
            title = string(kindTitle(NotificationKind.TEST)),
            body = string(R.string.notif_body_test),
        )
    }

    override fun channel(kind: NotificationKind): String =
        NotificationChannels.forCategory(kind.category)

    private fun episodeCopy(kind: NotificationKind, payload: EventPayload.Episode): NotificationCopy {
        val title = string(kindTitle(kind))
        val body = when {
            kind == NotificationKind.UPCOMING_EPISODE && payload.airAt != null -> string(
                R.string.notif_body_upcoming,
                payload.number,
                payload.season,
                payload.showTitle,
                format(requireNotNull(payload.airAt)),
            )
            kind == NotificationKind.SEASON_PREMIERE -> string(
                R.string.notif_body_season_premiere,
                payload.season,
                payload.showTitle,
            )
            kind == NotificationKind.BACKLOG -> string(
                R.string.notif_body_backlog,
                payload.showTitle,
                episodeCode(payload.season, payload.number),
            )
            else -> string(
                R.string.notif_body_episode,
                payload.number,
                payload.season,
                payload.showTitle,
            )
        }
        return NotificationCopy(title, body)
    }

    private fun badgeCopy(payload: EventPayload.BadgeUnlock): NotificationCopy {
        val badge = BadgesCatalog.byId(payload.badgeId)?.titleRes
            ?.let(style.context::getString) ?: payload.badgeId
        val tier = BadgeTier.fromRawOrNull(payload.tier)?.let { style.context.getString(it.titleRes) }
        val body = if (tier == null) {
            string(R.string.notif_body_achievement_untiered, badge)
        } else {
            string(R.string.notif_body_achievement, badge, tier)
        }
        return NotificationCopy(string(kindTitle(NotificationKind.ACHIEVEMENT)), body)
    }

    private fun kindTitle(kind: NotificationKind): Int = when (kind) {
        NotificationKind.NEW_EPISODE -> R.string.notif_title_new_episode
        NotificationKind.SEASON_PREMIERE -> R.string.notif_title_season_premiere
        NotificationKind.UPCOMING_EPISODE -> R.string.notif_title_upcoming_episode
        NotificationKind.SEASON_ANNOUNCED -> R.string.notif_title_season_announced
        NotificationKind.BACKLOG -> R.string.notif_title_backlog
        NotificationKind.WEEKLY_DIGEST -> R.string.notif_title_weekly_digest
        NotificationKind.FAVORITE_WORK -> R.string.notif_title_favorite_work
        NotificationKind.ACHIEVEMENT -> R.string.notif_title_achievement
        NotificationKind.TEST -> R.string.notif_title_test
        NotificationKind.UNKNOWN -> R.string.notif_title_unknown
    }

    private fun string(id: Int, vararg args: Any): String = style.context.getString(id, *args)

    private fun format(at: Long): String = style.formatter.format(Instant.ofEpochMilli(at))

    private fun episodeCode(season: Int, episode: Int): String =
        string(R.string.notif_episode_code, season, episode)
}
