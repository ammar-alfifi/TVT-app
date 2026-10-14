package com.alfifi.tvtracker.core.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * WorkManager-backed [NotificationSchedule].
 *
 * The plan's Doze stance: only the default constraints are used (any network, battery not low) — no
 * battery-optimisation exemption is ever requested. WorkManager may therefore delay a check while
 * the device is idle, which is exactly why the notifications screen offers "check now" and says so
 * in plain language.
 */
@Singleton
class WorkManagerNotificationSchedule @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationSchedule {

    override fun schedulePeriodic(intervalHours: Int) {
        val request = PeriodicWorkRequestBuilder<NotificationsWorker>(
            intervalHours.coerceAtLeast(MIN_INTERVAL_HOURS).toLong(),
            TimeUnit.HOURS,
        )
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    override fun cancelPeriodic() {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
    }

    override suspend fun runCheckNow(): Int {
        val request = OneTimeWorkRequestBuilder<NotificationsWorker>()
            .setInputData(workDataOf(NotificationsWorker.KEY_FORCE to true))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            // Expedited work only accepts network/storage constraints (WorkRequest.Builder.build
            // throws otherwise), so the battery guard belongs to the periodic request alone.
            .setConstraints(expeditedConstraints())
            .build()
        val manager = WorkManager.getInstance(context)
        manager.enqueueUniqueWork(CHECK_NOW_WORK, ExistingWorkPolicy.REPLACE, request)

        val finished = runCatching {
            manager.getWorkInfosForUniqueWorkFlow(CHECK_NOW_WORK)
                .map { infos -> infos.firstOrNull()?.takeIf { it.state.isFinished } }
                .first { info -> info != null }
        }.getOrNull()

        val posted = finished
            ?.takeIf { it.state == WorkInfo.State.SUCCEEDED }
            ?.outputData
            ?.getInt(NotificationsWorker.KEY_POSTED, 0)
        return posted ?: NotificationSchedule.CHECK_FAILED
    }

    /** Constraint set of the periodic job: any network, battery not low. */
    private fun constraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    /** Constraint set of the forced one-shot: expedited jobs allow network only. */
    private fun expeditedConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    private companion object {
        const val PERIODIC_WORK = "tvt_notifications_periodic"
        const val CHECK_NOW_WORK = "tvt_notifications_check_now"
        const val MIN_INTERVAL_HOURS = 1
    }
}
