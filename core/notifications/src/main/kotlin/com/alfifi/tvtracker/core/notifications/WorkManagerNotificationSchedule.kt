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
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.MAX_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.MIN_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

internal fun nextAiringAt(follows: List<FollowedTitle>, now: Long): Long? =
    follows.mapNotNull { it.nextAirAt }.filter { it > now }.minOrNull()

internal const val AIRING_GRACE_MILLIS = 5 * 60 * 1000L

/** No negative initial delay, even for an airing that is a few seconds away. */
internal fun airingDelay(next: Long, now: Long): Long =
    (next - now + AIRING_GRACE_MILLIS).coerceAtLeast(0)

/** Two separate paths: discovery needs network, delivery never waits for it. */
@Singleton
class WorkManagerNotificationSchedule @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationSchedule {

    private var scheduledAiring: Long? = null

    override fun sync(preferences: NotificationPreferences, follows: List<FollowedTitle>) {
        cancelLegacyWork()
        if (!preferences.enabled) {
            cancel()
            return
        }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DiscoveryWorker.PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<DiscoveryWorker>(
                preferences.scanIntervalHours.coerceIn(
                    MIN_SCAN_INTERVAL_HOURS,
                    MAX_SCAN_INTERVAL_HOURS,
                ).toLong(),
                TimeUnit.HOURS,
            ).setConstraints(networkConstraints()).build(),
        )
        val now = System.currentTimeMillis()
        val next = nextAiringAt(follows, now)
        // REPLACE only when the airing actually moved: a sync must not cancel a running scan.
        if (next != scheduledAiring) {
            scheduledAiring = next
            if (next == null) {
                WorkManager.getInstance(context).cancelUniqueWork(DiscoveryWorker.AIRING_WORK)
            } else {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    DiscoveryWorker.AIRING_WORK,
                    ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<DiscoveryWorker>()
                        .setInitialDelay(airingDelay(next, now), TimeUnit.MILLISECONDS)
                        .setInputData(workDataOf(DiscoveryWorker.KEY_FORCE to true))
                        .setConstraints(networkConstraints())
                        .build(),
                )
            }
        }
    }

    override fun cancel() {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(DiscoveryWorker.PERIODIC_WORK)
            cancelUniqueWork(DiscoveryWorker.AIRING_WORK)
            cancelUniqueWork(DiscoveryWorker.CHECK_NOW_WORK)
            cancelUniqueWork(DeliveryWorker.DELIVERY_WORK)
        }
        scheduledAiring = null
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
        manager.enqueueUniqueWork(
            DiscoveryWorker.CHECK_NOW_WORK,
            ExistingWorkPolicy.REPLACE,
            request,
        )
        val finished = withTimeoutOrNull(CHECK_TIMEOUT_MILLIS) {
            manager.getWorkInfoByIdFlow(request.id).first { info ->
                info != null && info.state.isFinished
            }
        }
        if (finished?.state != WorkInfo.State.SUCCEEDED) return NotificationCheckResult.Failed
        return NotificationCheckResult.Success(
            posted = 0,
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
        )
    }
}
