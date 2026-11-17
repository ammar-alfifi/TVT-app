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
import com.alfifi.tvtracker.core.domain.notification.MAX_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.MIN_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** The soonest still-future airing among the subscriptions, or null when none lies ahead. */
internal fun nextAiringAt(
    subscriptions: List<NotificationSubscription>,
    now: Long,
): Long? = subscriptions
    .mapNotNull { it.nextAirAt }
    .filter { it > now }
    .minOrNull()

internal const val AIRING_GRACE_MILLIS = 5 * 60 * 1000L

/** The airing job is never scheduled with a negative initial delay. */
internal fun airingDelay(next: Long, now: Long): Long =
    (next - now + AIRING_GRACE_MILLIS).coerceAtLeast(0)

/**
 * WorkManager-backed scheduler.
 *
 * Two kinds of work:
 * - a periodic scan (the safety net; interval comes from preferences),
 * - one one-time scan at the earliest known `nextAirAt` so a returning show does not wait for the
 *   next daily poll. Neither is exact: Doze may delay either, which is why the screen also offers
 *   "check now" and says so plainly.
 */
@Singleton
class WorkManagerNotificationSchedule @Inject constructor(
    @ApplicationContext private val context: Context,
) : NotificationSchedule {

    override fun sync(
        preferences: NotificationPreferences,
        subscriptions: List<NotificationSubscription>,
    ) {
        cancelLegacyWork()
        if (!preferences.enabled) {
            cancel()
            return
        }
        val periodic = PeriodicWorkRequestBuilder<NotificationWorker>(
            preferences.scanIntervalHours.coerceIn(
                MIN_SCAN_INTERVAL_HOURS,
                MAX_SCAN_INTERVAL_HOURS,
            ).toLong(),
            TimeUnit.HOURS,
        )
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            NotificationWorker.PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodic,
        )
        scheduleNextAiring(subscriptions)
    }

    override fun cancel() {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(NotificationWorker.PERIODIC_WORK)
            cancelUniqueWork(NotificationWorker.AIRING_WORK)
            cancelUniqueWork(NotificationWorker.CHECK_NOW_WORK)
        }
        cancelLegacyWork()
    }

    /**
     * WorkManager keeps its queue across app upgrades, so the previous system's periodic job would
     * otherwise stay scheduled forever and point at a worker class this build no longer has.
     */
    private fun cancelLegacyWork() {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(LEGACY_PERIODIC_WORK)
            cancelUniqueWork(LEGACY_CHECK_NOW_WORK)
        }
    }

    override suspend fun runCheckNow(): NotificationCheckResult {
        val request = OneTimeWorkRequestBuilder<NotificationWorker>()
            .setInputData(workDataOf(NotificationWorker.KEY_FORCE to true))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(networkConstraints())
            .build()
        val manager = WorkManager.getInstance(context)
        manager.enqueueUniqueWork(
            NotificationWorker.CHECK_NOW_WORK,
            ExistingWorkPolicy.REPLACE,
            request,
        )

        // Wait on this request's own id: the unique-name flow can still hold the previous run, and
        // any finished row satisfied the predicate — so «تحقق الآن» reported the last scan's counts
        // (or Failed) without waiting for the scan it had just started.
        val finished = withTimeoutOrNull(CHECK_NOW_TIMEOUT_MILLIS) {
            manager.getWorkInfoByIdFlow(request.id)
                .first { info -> info != null && info.state.isFinished }
        }
        return if (finished?.state != WorkInfo.State.SUCCEEDED) {
            NotificationCheckResult.Failed
        } else {
            NotificationCheckResult.Success(
                posted = finished.outputData.getInt(NotificationWorker.KEY_POSTED, 0),
                discovered = finished.outputData.getInt(NotificationWorker.KEY_DISCOVERED, 0),
            )
        }
    }

    private fun scheduleNextAiring(subscriptions: List<NotificationSubscription>) {
        val now = System.currentTimeMillis()
        val next = nextAiringAt(subscriptions, now)
        if (next == null) {
            WorkManager.getInstance(context).cancelUniqueWork(NotificationWorker.AIRING_WORK)
            return
        }
        val delay = airingDelay(next, now)
        val request = OneTimeWorkRequestBuilder<NotificationWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(NotificationWorker.KEY_FORCE to true))
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            NotificationWorker.AIRING_WORK,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    private companion object {
        const val CHECK_NOW_TIMEOUT_MILLIS = 60_000L
        const val LEGACY_PERIODIC_WORK = "tvt_notifications_periodic"
        const val LEGACY_CHECK_NOW_WORK = "tvt_notifications_check_now"
    }
}
