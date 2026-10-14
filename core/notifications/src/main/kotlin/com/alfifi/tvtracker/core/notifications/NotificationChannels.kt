package com.alfifi.tvtracker.core.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.content.getSystemService
import com.alfifi.tvtracker.core.domain.model.NotificationChannel as DomainChannel

/**
 * Creates the three notification channels of the plan.
 *
 * Importance mapping: episodes and recommendations are `DEFAULT` (they can make a sound), trending
 * is `LOW` — the "silent channel" of the plan, since a popularity alert should never buzz.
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
                channel = DomainChannel.RECOMMENDATIONS,
                nameRes = R.string.channel_recommendations_name,
                descriptionRes = R.string.channel_recommendations_description,
                importance = NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        manager.createNotificationChannel(
            channel(
                context = context,
                channel = DomainChannel.TRENDING,
                nameRes = R.string.channel_trending_name,
                descriptionRes = R.string.channel_trending_description,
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
