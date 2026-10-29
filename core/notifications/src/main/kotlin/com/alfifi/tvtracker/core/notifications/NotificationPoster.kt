package com.alfifi.tvtracker.core.notifications

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.notification.InboxNotification
import com.alfifi.tvtracker.core.domain.notification.NotificationAction
import com.alfifi.tvtracker.core.domain.notification.NotificationCategory
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android delivery of inbox rows. One row = one child notification; two or more rows of the same
 * category also get a group summary. Tap targets are the same `…/details?…&notif_id=` links the
 * rest of the app hands out; rows without a title open the notification centre.
 */
@Singleton
class NotificationPoster @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationTray {

    fun canPost(): Boolean = NotificationPermissions.isGranted(context)

    /** Posts [items] and returns the ids that were actually handed to the system. */
    @SuppressLint("MissingPermission") // guarded by canPost().
    fun publish(items: List<InboxNotification>): List<Long> {
        if (items.isEmpty() || !canPost()) return emptyList()
        val manager = NotificationManagerCompat.from(context)
        val posted = items.filter { item ->
            runCatching { manager.notify(item.id.toInt(), buildChild(item)) }.isSuccess
        }
        postSummaries(manager, posted)
        return posted.map { it.id }
    }

    override fun cancel(id: Long) {
        NotificationManagerCompat.from(context).cancel(id.toInt())
    }

    override fun cancelAll() {
        NotificationManagerCompat.from(context).cancelAll()
    }

    @SuppressLint("MissingPermission") // publish() checks permission first.
    private fun postSummaries(
        manager: NotificationManagerCompat,
        posted: List<InboxNotification>,
    ) {
        posted.groupBy { it.category }
            .filterValues { it.size > 1 }
            .forEach { (category, rows) ->
                val style = NotificationCompat.InboxStyle()
                    .setBigContentTitle(context.getString(R.string.notification_summary_title))
                rows.take(SUMMARY_LINES).forEach { row ->
                    style.addLine("${row.title} • ${row.body}")
                }
                if (rows.size > SUMMARY_LINES) {
                    style.setSummaryText("+${rows.size - SUMMARY_LINES}")
                }
                val summary = NotificationCompat.Builder(context, NotificationChannels.forCategory(category))
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(context.getString(R.string.notification_summary_title))
                    .setContentText(rows.first().title)
                    .setStyle(style)
                    .setGroup(category.raw)
                    .setGroupSummary(true)
                    .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                    .setContentIntent(inboxIntent())
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .build()
                manager.notify(summaryId(category), summary)
            }
    }

    private fun buildChild(item: InboxNotification): android.app.Notification {
        val builder = NotificationCompat.Builder(context, NotificationChannels.forCategory(item.category))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(item.title)
            .setContentText(item.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.body))
            .setAutoCancel(true)
            .setGroup(item.category.raw)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setWhen(item.createdAt)
            .setShowWhen(true)
            .setContentIntent(contentIntent(item))

        when (item.priority) {
            NotificationPriority.HIGH -> builder.setPriority(NotificationCompat.PRIORITY_HIGH)
            NotificationPriority.NORMAL -> builder.setPriority(NotificationCompat.PRIORITY_DEFAULT)
            NotificationPriority.LOW ->
                builder.setPriority(NotificationCompat.PRIORITY_LOW).setSilent(true)
        }

        val actions = item.actions()
        if (NotificationAction.MARK_WATCHED in actions) {
            builder.addAction(
                R.drawable.ic_notification,
                context.getString(R.string.notification_action_watched),
                actionIntent(item, NotificationActionReceiver.ACTION_MARK_WATCHED, 1),
            )
        }
        if (NotificationAction.SNOOZE in actions) {
            builder.addAction(
                R.drawable.ic_notification,
                context.getString(R.string.notification_action_snooze),
                actionIntent(item, NotificationActionReceiver.ACTION_SNOOZE, 2),
            )
        }
        return builder.build()
    }

    private fun contentIntent(item: InboxNotification): PendingIntent {
        val uri = item.mediaId?.let { mediaId ->
            AppLinks.details(item.mediaType ?: MOVIE, mediaId, notificationId = item.id)
        } ?: AppLinks.notifications(item.id)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            requestCode(item.id, SLOT_OPEN),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun inboxIntent(): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.notifications()))
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            SUMMARY_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionIntent(
        item: InboxNotification,
        action: String,
        slot: Int,
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("tvt-notif://${item.id}/$action"))
            .putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, item.id)
        return PendingIntent.getBroadcast(
            context,
            requestCode(item.id, slot),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun summaryId(category: NotificationCategory): Int = SUMMARY_BASE + category.ordinal

    private fun requestCode(id: Long, slot: Int): Int = ((id % REQUEST_MODULUS).toInt() * 4) + slot

    private companion object {
        const val MOVIE = "movie"
        const val SUMMARY_LINES = 5
        const val SUMMARY_BASE = 1_500_000
        const val SUMMARY_REQUEST_CODE = 1_499_999
        const val REQUEST_MODULUS = 100_000_000L
        const val SLOT_OPEN = 0
    }
}
