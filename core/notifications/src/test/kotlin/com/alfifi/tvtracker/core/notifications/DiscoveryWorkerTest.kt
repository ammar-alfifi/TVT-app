package com.alfifi.tvtracker.core.notifications

import androidx.work.ListenableWorker
import androidx.work.workDataOf
import com.alfifi.tvtracker.core.domain.notification.DeliveryStatus
import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DiscoveryWorker never posts; it scans, then decides when delivery runs next. The branch
 * that matters most is the re-read: preferences are read again *after* the scan, because the
 * user may have switched notifications off while the network scan was in flight — arming
 * anything from the stale snapshot would resurrect a schedule the user just turned off.
 */
class DiscoveryWorkerTest {

    private val repository = FakeNotificationRepository()
    private val schedule = RecordingNotificationSchedule()

    private fun worker(force: Boolean = false): DiscoveryWorker {
        val input = if (force) {
            workDataOf(DiscoveryWorker.KEY_FORCE to true)
        } else {
            androidx.work.Data.EMPTY
        }
        return DiscoveryWorker(
            FakeContext(),
            notificationWorkerParams(input),
            repository,
            schedule,
        )
    }

    @Test
    fun `the scan summary reaches the output and an enabled schedule syncs`() = runBlocking {
        repository.scanResult = NotificationScanSummary(discovered = 3, failed = 1, nextAirAt = 42L)
        repository.preferencesFlow.value = NotificationPreferences()

        val result = worker().doWork()

        val success = result as ListenableWorker.Result.Success
        assertEquals(3, success.outputData.getInt(DiscoveryWorker.KEY_DISCOVERED, -1))
        assertEquals(1, success.outputData.getInt(DiscoveryWorker.KEY_FAILED, -1))
        assertEquals(listOf(NotificationPreferences()), schedule.synced)
        assertEquals(listOf(false), repository.scanForces)
    }

    @Test
    fun `the forced check-now input reaches the scan`() = runBlocking {
        worker(force = true).doWork()

        assertEquals(listOf(true), repository.scanForces)
    }

    @Test
    fun `a forced check-now while disabled does not scan`() = runBlocking {
        repository.preferencesFlow.value = NotificationPreferences(enabled = false)
        repository.pending = listOf(pendingEpisode(id = 1, occurredAt = NOW + 3_600_000))

        val result = worker(force = true).doWork()

        val success = result as ListenableWorker.Result.Success
        assertEquals(0, success.outputData.getInt(DiscoveryWorker.KEY_DISCOVERED, -1))
        assertEquals(0, success.outputData.getInt(DiscoveryWorker.KEY_FAILED, -1))
        assertTrue(repository.scanForces.isEmpty())
        assertTrue(schedule.synced.isEmpty())
        assertTrue(schedule.deliveries.isEmpty())
    }

    @Test
    fun `a periodic run while disabled does not scan`() = runBlocking {
        repository.preferencesFlow.value = NotificationPreferences(enabled = false)
        repository.pending = listOf(pendingEpisode(id = 1, occurredAt = NOW + 3_600_000))

        worker().doWork()

        assertTrue(repository.scanForces.isEmpty())
        assertTrue(schedule.synced.isEmpty())
        assertTrue(schedule.deliveries.isEmpty())
    }

    @Test
    fun `switching notifications off during the scan arms nothing`() = runBlocking {
        repository.preferencesFlow.value = NotificationPreferences(enabled = true)
        repository.pending = listOf(pendingEpisode(id = 1, occurredAt = NOW + 3_600_000))
        repository.onScan = {
            repository.preferencesFlow.value = NotificationPreferences(enabled = false)
        }

        worker().doWork()

        assertEquals(
            listOf(NotificationPreferences(enabled = false)),
            schedule.synced,
        )
        assertTrue(schedule.deliveries.isEmpty())
    }

    @Test
    fun `delivery is armed at the earliest due time, offset applied, failed included`() = runBlocking {
        repository.preferencesFlow.value =
            NotificationPreferences(deliveryTime = DeliveryTime.BEFORE_30)
        repository.pending = listOf(
            pendingEpisode(id = 1, occurredAt = NOW + 7_200_000),
            pendingEpisode(id = 2, occurredAt = NOW + 3_600_000, deliveryStatus = DeliveryStatus.FAILED),
        )

        worker().doWork()

        // No PENDING-only filter here (unlike DeliveryWorker): this scan is the bounded
        // retry point for FAILED events, so the earlier FAILED event wins the minimum.
        assertEquals(listOf(NOW + 3_600_000 - 30 * 60_000L), schedule.deliveries)
    }

    @Test
    fun `an enabled scan with nothing pending arms no delivery`() = runBlocking {
        repository.pending = emptyList()

        worker().doWork()

        assertEquals(1, schedule.synced.size)
        assertTrue(schedule.deliveries.isEmpty())
    }

    @Test
    fun `a scan failure asks WorkManager for a retry`() = runBlocking {
        repository.scanError = IllegalStateException("network down")

        val result = worker().doWork()

        assertTrue(result is ListenableWorker.Result.Retry)
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
