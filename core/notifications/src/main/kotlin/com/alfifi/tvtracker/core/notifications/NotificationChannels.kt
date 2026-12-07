package com.alfifi.tvtracker.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.content.getSystemService
import com.alfifi.tvtracker.core.domain.notification.NotificationKind

/**
 * Trakt has exactly one notification channel. Its id is kept stable across releases; the two
 * channels of the removed centre are deleted once so their importance choices cannot linger.
 */
object NotificationChannels {

    const val RELEASES = "tvt_episode_updates_v1"

    private val LEGACY = listOf(
        "tvt_episodes",
        "tvt_quiet",
        "tvt_reminders_v1",
        "tvt_tracker_updates_v1",
    )

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService<NotificationManager>() ?: return
        LEGACY.forEach(manager::deleteNotificationChannel)
        manager.createNotificationChannel(
            NotificationChannel(
                RELEASES,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notification_channel_description)
                enableVibration(true)
            },
        )
    }

    fun forKind(kind: NotificationKind): String = when (kind) {
        NotificationKind.EPISODE_RELEASE,
        NotificationKind.MOVIE_RELEASE,
        NotificationKind.TEST,
        -> RELEASES
    }
}
