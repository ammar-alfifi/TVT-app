package com.alfifi.tvtracker.core.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alfifi.tvtracker.core.domain.notification.NotificationDeliveryPolicy
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.time.Instant
import java.time.ZoneId

/** The local midnight that opens the day containing [now] in [zone], in epoch millis. */
internal fun startOfLocalDay(now: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(now)
        .atZone(zone)
        .toLocalDate()
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

/**
 * One complete notification run:
 * 1. scan every source and persist the new rows,
 * 2. pick the pending rows that may be posted now (quiet hours, cap, switches),
 * 3. post them and mark exactly those rows delivered,
 * 4. reconcile the schedule with the new `nextAirAt`.
 *
 * A row held back by quiet hours or the daily cap is *not* lost; the next run sees it in
 * `pendingForDelivery` again.
 */
@HiltWorker
class NotificationWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: NotificationRepository,
    private val schedule: NotificationSchedule,
    private val poster: NotificationPoster,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        NotificationChannels.ensure(applicationContext)
        val preferences = repository.observePreferences().first()
        val scan = repository.scan(force = inputData.getBoolean(KEY_FORCE, false))
        val now = repository.nowMillis()
        val pending = repository.pendingForDelivery()
        val deliveredToday = repository.deliveredSince(startOfLocalDay(now, ZoneId.systemDefault()))
        val selected = NotificationDeliveryPolicy.selectForDelivery(
            pending = pending,
            preferences = preferences,
            now = now,
            zone = ZoneId.systemDefault(),
            deliveredToday = deliveredToday,
        )
        val posted = poster.publish(selected)
        repository.markDelivered(posted, now)
        schedule.sync(
            preferences = preferences,
            subscriptions = repository.observeSubscriptions().first(),
        )
        Result.success(
            workDataOf(
                KEY_POSTED to posted.size,
                KEY_DISCOVERED to scan.discovered,
                KEY_FAILED_SOURCES to scan.failed,
            ),
        )
    }.getOrElse { error ->
        // WorkManager stops this work by cancelling it (the master toggle went off, or «تحقق الآن»
        // replaced the run). Turning that into Result.retry() resurrected a scan the user had just
        // disabled and hid the real reason from every cleanup path.
        if (error is CancellationException) throw error
        Timber.w(error, "Notification run failed")
        Result.retry()
    }

    companion object {
        const val KEY_FORCE = "force"
        const val KEY_POSTED = "posted"
        const val KEY_DISCOVERED = "discovered"
        const val KEY_FAILED_SOURCES = "failed_sources"

        /** Used by [NotificationPreferences] in tests and by the scheduler for the periodic name. */
        const val PERIODIC_WORK = "tvt_notification_scan"
        const val AIRING_WORK = "tvt_notification_airing"
        const val CHECK_NOW_WORK = "tvt_notification_check_now"
    }
}
