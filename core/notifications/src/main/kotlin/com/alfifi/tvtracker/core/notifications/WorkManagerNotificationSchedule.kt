package com.alfifi.tvtracker.core.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.SCAN_INTERVAL_HOURS
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Two separate paths: discovery needs network, delivery never waits for it. */
@Singleton
class WorkManagerNotificationSchedule @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exactAlarmScheduler: ExactAlarmScheduler,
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
            cancelUniqueWork(DeliveryWorker.DELIVERY_WORK)
            // The side-named delivery runs (…_now_<at>) share one tag with the base name:
            // cancelling the base unique work alone left a running delivery armed to fire
            // after the user had turned notifications off.
            cancelAllWorkByTag(DeliveryWorker.DELIVERY_TAG)
        }
        exactAlarmScheduler.cancel()
        cancelLegacyWork()
    }

    override fun scheduleDelivery(at: Long) {
        val delay = (at - System.currentTimeMillis()).coerceAtLeast(0)
        val manager = WorkManager.getInstance(context)
        // REPLACE cancels even a *running* delivery (mid-publish, between claim and
        // markDelivered). While one is running, enqueue under a side name instead; the
        // atomic claim keeps the two runs from posting the same event twice.
        val running = manager.getWorkInfosForUniqueWork(DeliveryWorker.DELIVERY_WORK).get()
            .any { it.state == WorkInfo.State.RUNNING }
        val name = if (running) DeliveryWorker.DELIVERY_WORK + "_" + at else DeliveryWorker.DELIVERY_WORK
        manager.enqueueUniqueWork(
            name,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<DeliveryWorker>()
                .addTag(DeliveryWorker.DELIVERY_TAG)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build(),
        )
        // Dual-arm: the enqueue above stays the baseline; when exact alarms are permitted,
        // ALSO arm the exact alarm for the same moment so Doze cannot slip the delivery.
        // A SecurityException (permission revoked between the check and the call) leaves
        // the already-enqueued WorkManager arm carrying delivery, as before.
        if (deliveryTiming(exactAlarmScheduler.canSchedule()) == DeliveryTiming.EXACT) {
            try {
                exactAlarmScheduler.schedule(at)
            } catch (_: SecurityException) {
                // Fall back to the WorkManager arm enqueued above.
            }
        }
    }

    override fun exactAlarmsPermitted(): Boolean = exactAlarmScheduler.canSchedule()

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
