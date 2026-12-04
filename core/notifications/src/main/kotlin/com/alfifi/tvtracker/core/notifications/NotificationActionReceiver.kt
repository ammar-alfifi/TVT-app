package com.alfifi.tvtracker.core.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.alfifi.tvtracker.core.domain.notification.DEFAULT_SNOOZE_HOURS
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/** Idempotent one-tap actions from the tray; a failed watch-log write leaves the notification. */
@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var repository: com.alfifi.tvtracker.core.domain.notification.NotificationRepository

    @Inject
    lateinit var details: DetailsRepository

    @Inject
    lateinit var poster: NotificationPoster

    override fun onReceive(context: Context, intent: Intent) {
        val eventId = intent.getLongExtra(EXTRA_EVENT_ID, -1L)
        val androidId = if (intent.hasExtra(EXTRA_ANDROID_ID)) {
            intent.getIntExtra(EXTRA_ANDROID_ID, -1)
        } else {
            null
        }
        val action = intent.action ?: return
        if (eventId <= 0 && action != ACTION_DISMISSED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_MARK_WATCHED -> markWatched(eventId, androidId)
                    ACTION_SNOOZE -> {
                        repository.snooze(
                            eventId,
                            repository.nowMillis() + DEFAULT_SNOOZE_HOURS * HOUR_MILLIS,
                        )
                        poster.cancel(androidId)
                    }
                    ACTION_DISMISSED -> if (eventId > 0) repository.markDismissed(eventId)
                }
            } catch (expected: Exception) {
                Timber.w(expected, "Notification action failed")
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun markWatched(eventId: Long, androidId: Int?) {
        val item = repository.get(eventId)
        val episode = item?.episode
        val mediaId = item?.mediaId
        val canWrite = item != null && !item.isRead && item.canMarkWatched &&
            episode != null && mediaId != null
        if (!canWrite) {
            poster.cancel(androidId)
            return
        }
        val written = runCatching {
            details.setEpisodeWatched(
                showId = requireNotNull(mediaId),
                mediaType = TV,
                seasonNumber = requireNotNull(episode).season,
                episodeNumber = episode.number,
                episodeId = episode.id,
                title = episode.title,
                watched = true,
                seasonTotal = episode.seasonTotal,
            )
        }.isSuccess
        if (written) {
            repository.markRead(eventId)
            poster.cancel(androidId)
            repository.reconcile()
        }
    }

    companion object {
        const val ACTION_MARK_WATCHED = "com.alfifi.tvtracker.notification.MARK_WATCHED"
        const val ACTION_SNOOZE = "com.alfifi.tvtracker.notification.SNOOZE"
        const val ACTION_DISMISSED = "com.alfifi.tvtracker.notification.DISMISSED"
        const val EXTRA_EVENT_ID = "notification_event_id"
        const val EXTRA_ANDROID_ID = "notification_android_id"

        private const val TV = "tv"
        private const val HOUR_MILLIS = 60 * 60 * 1000L
    }
}
