package com.alfifi.tvtracker.core.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alfifi.tvtracker.core.domain.notification.DeliveryPolicy
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.NotificationTime
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Local delivery: no network constraint. It atomically claims eligible events, posts exactly those,
 * and records failure without consuming the daily quota. Pending work survives quiet hours by
 * scheduling a wake-up at the end of the window, the local day or a snooze.
 */
@HiltWorker
class DeliveryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: NotificationRepository,
    private val poster: NotificationPoster,
    private val schedule: NotificationSchedule,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        NotificationChannels.ensure(applicationContext)
        val now = repository.nowMillis()
        val zone = repository.zone()
        val preferences = repository.observePreferences().first()
        val deliveredToday = repository.deliveredSince(NotificationTime.startOfLocalDay(now, zone))
        val pending = repository.pendingForDelivery()
        val selected = DeliveryPolicy.selectForDelivery(pending, preferences, now, zone, deliveredToday)
        val claimed = repository.claim(selected.map { it.id }, now)
        val items = selected.filter { it.id in claimed }.mapNotNull { repository.get(it.id) }
        val posted = poster.publish(items)
        repository.markDelivered(posted, repository.nowMillis())
        val failed = claimed - posted.toSet()
        if (failed.isNotEmpty()) repository.markFailed(failed, repository.nowMillis(), "publish failed")

        val remaining = repository.pendingForDelivery()
        if (remaining.isNotEmpty()) {
            val resume = NotificationTime.nextDeliverySlot(preferences, repository.nowMillis(), zone)
                ?: NotificationTime.startOfNextLocalDay(repository.nowMillis(), zone)
            val snoozeEnd = remaining.mapNotNull { it.snoozedUntil }.minOrNull()
            schedule.scheduleDelivery(listOfNotNull(resume, snoozeEnd).minOrNull() ?: resume)
        }
        Result.success(workDataOf(KEY_POSTED to posted.size))
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        Timber.w(error, "Delivery failed")
        Result.retry()
    }

    companion object {
        const val KEY_POSTED = "posted"
        const val DELIVERY_WORK = "tvt_delivery_now"
    }
}
