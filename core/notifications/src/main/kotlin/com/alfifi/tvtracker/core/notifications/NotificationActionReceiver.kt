package com.alfifi.tvtracker.core.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.alfifi.tvtracker.core.domain.notification.DEFAULT_SNOOZE_HOURS
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Handles the notification's one-tap actions without opening the app UI.
 *
 * `goAsync()` keeps the process alive for the short local write; the finish happens even when the
 * row has already been deleted, so a stale action cannot leak a broadcast receiver slot.
 */
@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var repository: NotificationRepository

    @Inject
    lateinit var details: DetailsRepository

    @Inject
    lateinit var poster: NotificationPoster

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_NOTIFICATION_ID, -1L)
        if (id <= 0) return
        val action = intent.action ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_MARK_WATCHED -> markWatched(id)
                    ACTION_SNOOZE -> snooze(id)
                }
            } catch (expected: Exception) {
                // The receiver runs after the notification was posted; local writes are the only
                // work and any failure must still finish the broadcast.
                Timber.w(expected, "Notification action failed")
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun markWatched(id: Long) {
        val item = repository.get(id)
        // One pair narrows both nullable fields, so the guard stays one readable condition and the
        // write below needs no not-null assertion.
        val target = item?.episode?.let { episode -> item.mediaId?.let { showId -> episode to showId } }
        if (item == null || !item.canMarkWatched || target == null) {
            // Nothing to write. The row used to be marked read anyway, so the notification
            // vanished and the next scan posted the same episode again.
            if (item == null) poster.cancel(id)
            Timber.w("Notification action: nothing to mark watched for %d", id)
            return
        }
        val (episode, showId) = target
        val written = runCatching {
            details.setEpisodeWatched(
                showId = showId,
                mediaType = TV,
                seasonNumber = episode.season,
                episodeNumber = episode.number,
                episodeId = episode.id,
                title = episode.title,
                watched = true,
                seasonTotal = episode.seasonTotal,
            )
        }.isSuccess
        // Only a real write dismisses the notification, so a failed one stays and can be retried.
        if (!written) {
            Timber.w("Notification action: the write failed for %d", id)
            return
        }
        repository.markRead(id)
        poster.cancel(id)
    }

    private suspend fun snooze(id: Long) {
        repository.snooze(id, repository.nowMillis() + DEFAULT_SNOOZE_HOURS * HOUR_MILLIS)
        poster.cancel(id)
    }

    companion object {
        const val ACTION_MARK_WATCHED = "com.alfifi.tvtracker.notification.MARK_WATCHED"
        const val ACTION_SNOOZE = "com.alfifi.tvtracker.notification.SNOOZE"
        const val EXTRA_NOTIFICATION_ID = "notification_id"

        private const val TV = "tv"
        private const val HOUR_MILLIS = 60 * 60 * 1000L
    }
}
