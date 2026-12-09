package com.alfifi.tvtracker.core.notifications

import android.content.Context
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.NotificationCopy
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationRenderer
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renders Trakt's copy at the moment a surface reads the event, so a language change is visible
 * without a rescan. Text is never stored on the event.
 */
@Singleton
class AndroidNotificationRenderer @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationRenderer {

    override fun copy(events: List<NotificationEvent>): NotificationCopy {
        val first = events.firstOrNull() ?: return NotificationCopy(title = "", body = "")
        return when (val payload = first.payload) {
            is EventPayload.Episode -> NotificationCopy(
                title = payload.showTitle,
                body = episodeBody(events, payload),
            )
            is EventPayload.Movie -> NotificationCopy(
                title = payload.title,
                body = context.getString(R.string.notif_body_movie_release),
            )
            EventPayload.Test -> NotificationCopy(
                title = context.getString(R.string.notif_title_test),
                body = context.getString(R.string.notif_body_test),
            )
        }
    }

    override fun channel(kind: NotificationKind): String = NotificationChannels.forKind(kind)

    private fun episodeBody(events: List<NotificationEvent>, first: EventPayload.Episode): String {
        val numbers = events.mapNotNull { (it.payload as? EventPayload.Episode)?.number }.sorted()
        val smallest = numbers.firstOrNull() ?: first.number
        val largest = numbers.lastOrNull() ?: first.number
        return if (numbers.size > 1 && largest > smallest) {
            context.getString(R.string.notif_body_episodes_release, first.season, smallest, largest)
        } else {
            context.getString(R.string.notif_body_episode_release, first.season, first.number)
        }
    }
}
