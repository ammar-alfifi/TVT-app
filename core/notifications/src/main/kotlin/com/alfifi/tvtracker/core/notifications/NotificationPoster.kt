package com.alfifi.tvtracker.core.notifications

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.alfifi.tvtracker.core.domain.model.AppNotification
import com.alfifi.tvtracker.core.domain.model.NotificationPriority
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts the logged notifications to the system tray, one per history row.
 *
 * The tap target is the same `tvt://details?...&notif_id=` deep link the web uses
 * (`details.html?…&notif_id=`), so the app opens the title **and** marks the row read.
 */
@Singleton
class NotificationPoster @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /** Whether the app may post right now (runtime permission on 33+, user toggle otherwise). */
    fun canPost(): Boolean =
        NotificationPermissions.isGranted(context) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Posts [notification]; a no-op when posting is not allowed. */
    @SuppressLint("MissingPermission") // guarded by canPost() above.
    fun post(notification: AppNotification) {
        if (!canPost()) return
        val builder = NotificationCompat.Builder(context, notification.channel.id)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(notification.title)
            .setContentText(notification.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.body))
            .setAutoCancel(true)
            .setGroup(notification.channel.id)
            .setContentIntent(contentIntent(notification))

        if (notification.priority == NotificationPriority.LOW) {
            builder.setSilent(true).setPriority(NotificationCompat.PRIORITY_LOW)
        } else if (notification.priority == NotificationPriority.HIGH) {
            builder.setPriority(NotificationCompat.PRIORITY_HIGH)
        }

        NotificationManagerCompat.from(context).notify(notification.id.toInt(), builder.build())
    }

    private fun contentIntent(notification: AppNotification): PendingIntent = PendingIntent.getActivity(
        context,
        notification.id.toInt(),
        launchIntent(notification),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun launchIntent(notification: AppNotification): Intent {
        val mediaId = notification.mediaId
        val deepLink = mediaId?.let {
            val type = notification.mediaType ?: MOVIE
            "tvt://details?type=$type&id=$it&notif_id=${notification.id}"
        }
        val intent = deepLink?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)) }
            ?: context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(Intent.ACTION_MAIN)
        return intent
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    private companion object {
        const val MOVIE = "movie"
    }
}
