package com.alfifi.tvtracker.core.notifications

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Network-only discovery. It never posts to the tray; it decides when delivery should run next,
 * which is exactly the release time minus the user's chosen offset.
 */
@HiltWorker
class DiscoveryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val repository: NotificationRepository,
    private val schedule: NotificationSchedule,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = runCatching {
        NotificationChannels.ensure(applicationContext)
        // The master switch gates the scan itself, not just what it arms: scanning while
        // OFF spent network and inserted events that would then deliver as a stale batch
        // the moment the user turned notifications back on. This covers forced check-now
        // runs too — every enqueued run re-reads preferences before touching the network.
        val preferences = repository.observePreferences().first()
        if (!preferences.enabled) {
            Result.success(workDataOf(KEY_DISCOVERED to 0, KEY_FAILED to 0))
        } else {
            val scan = repository.scan(force = inputData.getBoolean(KEY_FORCE, false))
            // The scan takes network time; the user may have turned notifications off
            // meanwhile. Re-read before arming anything, or this worker resurrects the
            // periodic schedule (and a delivery) with the stale snapshot it started from.
            val preferencesNow = repository.observePreferences().first()
            schedule.sync(preferencesNow)
            if (preferencesNow.enabled) {
                // No future-only filter: an overdue PENDING/FAILED event is due now (its
                // delay clamps to zero in the scheduler), and this scan is the bounded
                // retry point.
                repository.pendingForDelivery()
                    .map { preferencesNow.dueAt(it.event.occurredAt) }
                    .minOrNull()
                    ?.let(schedule::scheduleDelivery)
            }
            Result.success(
                workDataOf(
                    KEY_DISCOVERED to scan.discovered,
                    KEY_FAILED to scan.failed,
                ),
            )
        }
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        Timber.w(error, "Discovery failed")
        Result.retry()
    }

    companion object {
        const val KEY_FORCE = "force"
        const val KEY_DISCOVERED = "discovered"
        const val KEY_FAILED = "failed"
        const val PERIODIC_WORK = "tvt_discovery_periodic"
        const val CHECK_NOW_WORK = "tvt_discovery_check_now"
    }
}
