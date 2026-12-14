package com.alfifi.tvtracker.core.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alfifi.tvtracker.core.domain.notification.DeliveryPolicy
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Local delivery: no network constraint. It atomically claims the events that are due under the
 * chosen delivery time, posts exactly those, and schedules the next release that will become due.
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
        val preferences = repository.observePreferences().first()
        val selected = DeliveryPolicy.selectForDelivery(
            pending = repository.pendingForDelivery(),
            preferences = preferences,
            now = now,
        )
        val claimed = repository.claim(selected.map { it.event.id }, now)
        val due = selected.filter { it.event.id in claimed }
        val posted = poster.publish(due)
        val nowPosted = repository.nowMillis()
        posted.forEach { group ->
            repository.markDelivered(group.eventIds, group.androidId, group.channel, nowPosted)
        }
        val failed = claimed - posted.flatMap { it.eventIds }.toSet()
        if (failed.isNotEmpty()) repository.markFailed(failed, nowPosted, "publish failed")

        // Only PENDING reschedules from here: re-arming FAILED immediately would spin
        // (publish keeps failing -> FAILED -> immediate run -> …). Discovery and the
        // launch-time reconcile retry FAILED instead, at most once per scan/start.
        // A disabled device must not re-arm either — its due events would spin the same way
        // (selectForDelivery returns nothing, but the reschedule used to arm them anyway).
        // A lost claim race is the same spin in disguise: the winner holds the lease, so
        // the loser's still-PENDING events are past due and re-arming them at min dueAt
        // reruns immediately, loses again, and spins until the lease ends. Arm at the
        // lease expiry instead (coerced up, never pulled earlier than the next due time).
        if (preferences.enabled) {
            val lostClaim = selected.isNotEmpty() && claimed.isEmpty()
            repository.pendingForDelivery()
                .filter { it.status == com.alfifi.tvtracker.core.domain.notification.DeliveryStatus.PENDING }
                .map { preferences.dueAt(it.event.occurredAt) }
                .minOrNull()
                ?.let { minDueAt ->
                    val nextAt = if (lostClaim) {
                        maxOf(minDueAt, now + CLAIM_LEASE_MILLIS)
                    } else {
                        minDueAt
                    }
                    schedule.scheduleDelivery(nextAt)
                }
        }
        Result.success(workDataOf(KEY_POSTED to posted.size))
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        Timber.w(error, "Delivery failed")
        Result.retry()
    }

    companion object {
        /**
         * Mirror of the canonical claim lease in core:data `NotificationStore.LEASE_MILLIS`
         * (5 min; that constant stays canonical — keep this in sync with it). [PendingNotification]
         * does not expose the winner's `lastAttemptAt`, so a lost claim can only derive its
         * retry point locally: the claim time read at [doWork] start plus this lease.
         */
        const val CLAIM_LEASE_MILLIS = 5 * 60 * 1000L

        const val KEY_POSTED = "posted"
        const val DELIVERY_WORK = "tvt_delivery_now"

        /** Every delivery request — base name and «running» side names alike — carries this tag. */
        const val DELIVERY_TAG = "tvt_delivery"
    }
}
