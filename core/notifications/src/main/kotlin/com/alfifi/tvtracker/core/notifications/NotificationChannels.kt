package com.alfifi.tvtracker.core.notifications

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.content.getSystemService
import com.alfifi.tvtracker.core.domain.notification.NotificationCategory

/**
 * Android channels of the new notification system. The two channels of the previous system are
 * deleted once so their old importance/sound choices cannot leak into the new design.
 */
object NotificationChannels {

    const val EPISODES = "tvt_episode_updates_v1"
    const val REMINDERS = "tvt_reminders_v1"
    const val UPDATES = "tvt_tracker_updates_v1"
    const val GROUP = "tvt_notifications_group"

    private const val LEGACY_EPISODES = "tvt_episodes"
    private const val LEGACY_QUIET = "tvt_quiet"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService<NotificationManager>() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannelGroup(
                NotificationChannelGroup(GROUP, context.getString(R.string.notification_summary_title)),
            )
        }
        manager.deleteNotificationChannel(LEGACY_EPISODES)
        manager.deleteNotificationChannel(LEGACY_QUIET)

        manager.createNotificationChannel(
            NotificationChannel(
                EPISODES,
                context.getString(R.string.notification_channel_episodes_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notification_channel_episodes_description)
                group = GROUP
                enableVibration(true)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                REMINDERS,
                context.getString(R.string.notification_channel_reminders_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = context.getString(R.string.notification_channel_reminders_description)
                group = GROUP
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                UPDATES,
                context.getString(R.string.notification_channel_updates_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notification_channel_updates_description)
                group = GROUP
                setShowBadge(false)
            },
        )
    }

    fun forCategory(category: NotificationCategory): String = when (category) {
        NotificationCategory.EPISODES -> EPISODES
        NotificationCategory.REMINDERS -> REMINDERS
        NotificationCategory.PEOPLE,
        NotificationCategory.MILESTONES,
        NotificationCategory.SYSTEM,
        -> UPDATES
    }
}
