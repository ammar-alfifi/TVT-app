package com.alfifi.tvtracker.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.content.getSystemService
import com.alfifi.tvtracker.core.domain.model.NotificationChannel as DomainChannel

/**
 * Creates the notification channels of the personal system (MODIFICATIONS §7): a service channel
 * that may make a sound, and a silent channel for everything else.
 */
object NotificationChannels {

    fun ensure(context: Context) {
        val manager = context.getSystemService<NotificationManager>() ?: return
        manager.createNotificationChannel(
            channel(
                context = context,
                channel = DomainChannel.EPISODES,
                nameRes = R.string.channel_episodes_name,
                descriptionRes = R.string.channel_episodes_description,
                importance = NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        manager.createNotificationChannel(
            channel(
                context = context,
                channel = DomainChannel.QUIET,
                nameRes = R.string.channel_quiet_name,
                descriptionRes = R.string.channel_quiet_description,
                importance = NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun channel(
        context: Context,
        channel: DomainChannel,
        nameRes: Int,
        descriptionRes: Int,
        importance: Int,
    ): NotificationChannel = NotificationChannel(
        channel.id,
        context.getString(nameRes),
        importance,
    ).apply {
        description = context.getString(descriptionRes)
    }
}
