package com.alfifi.tvtracker.core.notifications

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import com.alfifi.tvtracker.core.domain.AppLinks
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationRenderer
import com.alfifi.tvtracker.core.domain.notification.PendingNotification
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether a channel with this importance can actually deliver. A missing channel (null)
 * drops silently on O+, and IMPORTANCE_NONE (user-blocked) drops silently too — while
 * `notify()` still returns normally in both cases, so it must never pose as success.
 */
internal fun isChannelDeliverable(importance: Int?): Boolean =
    importance != null && importance != NotificationManager.IMPORTANCE_NONE

/** One posted group: its events, the Android id it holds and the channel it went to. */
data class PostedNotification(
    val eventIds: List<Long>,
    val androidId: Int,
    val channel: String,
)

/**
 * Android delivery in Trakt's shape: one notification per release, a single channel, no action
 * buttons, and the release copy from [NotificationRenderer]. Episodes released together collapse
 * into the app's "S1 • E2-E4 are now available" form.
 */
@Singleton
class NotificationPoster @Inject constructor(
    @ApplicationContext private val context: Context,
    private val renderer: NotificationRenderer,
) : NotificationTray {

    fun canPost(): Boolean = NotificationPermissions.isGranted(context)

    @SuppressLint("MissingPermission") // guarded by canPost().
    fun publish(pending: List<PendingNotification>): List<PostedNotification> {
        if (pending.isEmpty() || !canPost()) return emptyList()
        val manager = NotificationManagerCompat.from(context)
        return groups(pending).mapNotNull { group -> post(manager, group) }
    }

    override fun cancel(androidId: Int?) {
        if (androidId == null) return
        NotificationManagerCompat.from(context).cancel(androidId)
    }

    override fun cancelAll() = NotificationManagerCompat.from(context).cancelAll()

    private fun groups(pending: List<PendingNotification>): List<List<PendingNotification>> {
        val grouped = linkedMapOf<String, MutableList<PendingNotification>>()
        pending.sortedBy { it.event.occurredAt }.forEach { item ->
            grouped.getOrPut(groupKey(item.event)) { mutableListOf() } += item
        }
        return grouped.values.toList()
    }

    private fun groupKey(event: NotificationEvent): String {
        val season = (event.payload as? EventPayload.Episode)?.season
        return if (season != null) {
            "${event.target.mediaId}:${event.target.mediaType}:$season"
        } else {
            "${event.target.mediaId}:${event.target.mediaType}:${event.key.value}"
        }
    }

    @SuppressLint("MissingPermission") // publish() checks permission first.
    private fun post(
        manager: NotificationManagerCompat,
        group: List<PendingNotification>,
    ): PostedNotification? {
        val androidId = group.firstNotNullOfOrNull { it.androidId }
        val channel = androidId?.let { notifyGroup(manager, group, it) }
        return if (androidId == null || channel == null) {
            null
        } else {
            PostedNotification(group.map { it.event.id }, androidId, channel)
        }
    }

    @SuppressLint("MissingPermission") // publish() checks permission first.
    private fun notifyGroup(
        manager: NotificationManagerCompat,
        group: List<PendingNotification>,
        androidId: Int,
    ): String? {
        val first = group.first().event
        val copy = renderer.copy(group.map { it.event })
        val channel = renderer.channel(first.kind)
        // notify() returns normally even when the system drops the post (missing or
        // user-blocked channel), so resolve deliverability first and let the caller
        // record this group as failed instead of delivered.
        if (!channelDeliverable(channel)) return null
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(copy.title)
            .setContentText(copy.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(copy.body))
            .setWhen(minOf(first.occurredAt, System.currentTimeMillis()))
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(first))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        val posted = runCatching { manager.notify(androidId, notification) }.isSuccess
        return if (posted) channel else null
    }

    /** Pre-O there are no channels to block on; on O+ the channel must exist and be live. */
    private fun channelDeliverable(channelId: String): Boolean =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            true
        } else {
            context.getSystemService<NotificationManager>()?.let { manager ->
                isChannelDeliverable(manager.getNotificationChannel(channelId)?.importance)
            } ?: false
        }

    private fun contentIntent(event: NotificationEvent): PendingIntent {
        val uri = if (event.target.mediaId > 0) {
            AppLinks.details(event.target.mediaType, event.target.mediaId)
        } else {
            AppLinks.notifications()
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            (event.id % REQUEST_MODULUS).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val REQUEST_MODULUS = 100_000L
    }
}
