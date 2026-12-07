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
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.SCAN_INTERVAL_HOURS
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Two separate paths: discovery needs network, delivery never waits for it. */
@Singleton
class WorkManagerNotificationSchedule @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationSchedule {

    override fun sync(preferences: NotificationPreferences) {
        cancelLegacyWork()
        if (!preferences.enabled) {
            cancel()
            return
        }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DiscoveryWorker.PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<DiscoveryWorker>(SCAN_INTERVAL_HOURS.toLong(), TimeUnit.HOURS)
                .setConstraints(networkConstraints())
                .build(),
        )
    }

    override fun cancel() {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(DiscoveryWorker.PERIODIC_WORK)
            cancelUniqueWork(DiscoveryWorker.CHECK_NOW_WORK)
            cancelUniqueWork(DeliveryWorker.DELIVERY_WORK)
        }
        cancelLegacyWork()
    }

    override suspend fun runCheckNow(): NotificationCheckResult {
        val request = OneTimeWorkRequestBuilder<DiscoveryWorker>()
            .setInputData(workDataOf(DiscoveryWorker.KEY_FORCE to true))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(networkConstraints())
            .build()
        val manager = WorkManager.getInstance(context)
        // WorkManager serialises one-time work with the same unique name; a manual check cannot
        // overlap the periodic run, and the await below follows *this* request's id.
        manager.enqueueUniqueWork(DiscoveryWorker.CHECK_NOW_WORK, ExistingWorkPolicy.REPLACE, request)
        val finished = withTimeoutOrNull(CHECK_TIMEOUT_MILLIS) {
            manager.getWorkInfoByIdFlow(request.id).first { info ->
                info != null && info.state.isFinished
            }
        }
        if (finished?.state != WorkInfo.State.SUCCEEDED) return NotificationCheckResult.Failed
        return NotificationCheckResult.Success(
            posted = finished.outputData.getInt(DeliveryWorker.KEY_POSTED, 0),
            discovered = finished.outputData.getInt(DiscoveryWorker.KEY_DISCOVERED, 0),
            failed = finished.outputData.getInt(DiscoveryWorker.KEY_FAILED, 0),
        )
    }

    override fun scheduleDelivery(at: Long) {
        val delay = (at - System.currentTimeMillis()).coerceAtLeast(0)
        WorkManager.getInstance(context).enqueueUniqueWork(
            DeliveryWorker.DELIVERY_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<DeliveryWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build(),
        )
    }

    private fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /** Old queue entries outlive upgrades and would point at workers this build no longer has. */
    private fun cancelLegacyWork() {
        WorkManager.getInstance(context).apply {
            LEGACY_WORK.forEach(::cancelUniqueWork)
        }
    }

    private companion object {
        const val CHECK_TIMEOUT_MILLIS = 60_000L
        val LEGACY_WORK = listOf(
            "tvt_notification_scan",
            "tvt_notification_airing",
            "tvt_notification_check_now",
            "tvt_notifications_periodic",
            "tvt_notifications_check_now",
            "tvt_notifications_delivery",
            "tvt_discovery_airing",
        )
    }
}
