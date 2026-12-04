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

/** Android delivery of events from one shared inbox row, with a stable id per event. */
@Singleton
@Suppress("TooManyFunctions") // every helper is one Android delivery concern.
class NotificationPoster @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationTray {

    fun canPost(): Boolean = NotificationPermissions.isGranted(context)

    @SuppressLint("MissingPermission") // guarded by canPost().
    fun publish(items: List<InboxNotification>): List<Long> {
        if (items.isEmpty() || !canPost()) return emptyList()
        val manager = NotificationManagerCompat.from(context)
        val posted = items.filter { item ->
            val androidId = item.androidId ?: return@filter false
            runCatching { manager.notify(androidId, buildChild(item, androidId)) }.isSuccess
        }
        postSummaries(manager, posted)
        return posted.map { it.id }
    }

    override fun cancel(androidId: Int?) {
        if (androidId == null) return
        NotificationManagerCompat.from(context).cancel(androidId)
    }

    override fun cancelAll() = NotificationManagerCompat.from(context).cancelAll()

    @SuppressLint("MissingPermission") // publish() checks permission first.
    private fun postSummaries(manager: NotificationManagerCompat, posted: List<InboxNotification>) {
        posted.groupBy { it.category }
            .filterValues { it.size > 1 }
            .forEach { (category, rows) ->
                val style = NotificationCompat.InboxStyle()
                    .setBigContentTitle(context.getString(R.string.notification_summary_title))
                rows.take(SUMMARY_LINES).forEach { row ->
                    style.addLine("${row.title} • ${row.body}")
                }
                if (rows.size > SUMMARY_LINES) style.setSummaryText("+${rows.size - SUMMARY_LINES}")
                val summary = NotificationCompat.Builder(context, channelFor(category))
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

    private fun channelFor(category: NotificationCategory): String = when (category) {
        NotificationCategory.EPISODES -> NotificationChannels.EPISODES
        NotificationCategory.REMINDERS -> NotificationChannels.REMINDERS
        else -> NotificationChannels.UPDATES
    }

    private fun buildChild(item: InboxNotification, androidId: Int): android.app.Notification {
        val builder = NotificationCompat.Builder(context, channelFor(item.category))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(item.title)
            .setContentText(item.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.body))
            .setAutoCancel(true)
            .setGroup(item.category.raw)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setWhen(item.occurredAt)
            .setShowWhen(true)
            .setContentIntent(contentIntent(item))
            .setDeleteIntent(actionIntent(item, NotificationActionReceiver.ACTION_DISMISSED, androidId, 3))

        when (item.priority) {
            NotificationPriority.HIGH -> builder.setPriority(NotificationCompat.PRIORITY_HIGH)
            NotificationPriority.NORMAL -> builder.setPriority(NotificationCompat.PRIORITY_DEFAULT)
            NotificationPriority.LOW -> builder.setPriority(NotificationCompat.PRIORITY_LOW).setSilent(true)
        }

        item.actions().forEachIndexed { index, action ->
            val (label, intentAction) = when (action) {
                NotificationAction.MARK_WATCHED ->
                    R.string.notification_action_watched to NotificationActionReceiver.ACTION_MARK_WATCHED
                NotificationAction.SNOOZE ->
                    R.string.notification_action_snooze to NotificationActionReceiver.ACTION_SNOOZE
            }
            builder.addAction(
                R.drawable.ic_notification,
                context.getString(label),
                actionIntent(item, intentAction, androidId, index + 1),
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
        // Request codes come from the stable Android id, not from a truncated Long.
        return PendingIntent.getActivity(
            context,
            requestCode(requireNotNull(item.androidId), SLOT_OPEN),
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
        androidId: Int,
        slot: Int,
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("tvt-notif://$androidId/$action"))
            .putExtra(NotificationActionReceiver.EXTRA_ANDROID_ID, androidId)
            .putExtra(NotificationActionReceiver.EXTRA_EVENT_ID, item.id)
        return PendingIntent.getBroadcast(
            context,
            requestCode(androidId, slot),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun requestCode(androidId: Int, slot: Int): Int =
        (androidId % REQUEST_MODULUS) * SLOT_COUNT + slot

    private fun summaryId(category: NotificationCategory): Int = SUMMARY_BASE + category.ordinal

    private companion object {
        const val MOVIE = "movie"
        const val SUMMARY_LINES = 5
        const val SUMMARY_BASE = 1_500_000
        const val SUMMARY_REQUEST_CODE = 1_499_999
        const val REQUEST_MODULUS = 100_000
        const val SLOT_COUNT = 8
        const val SLOT_OPEN = 0
    }
}
