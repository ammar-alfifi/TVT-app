package com.alfifi.tvtracker.core.notifications

import androidx.work.ListenableWorker
import com.alfifi.tvtracker.core.domain.notification.DeliveryStatus
import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.domain.notification.NOTIFICATION_CLAIM_LEASE_MILLIS
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DeliveryWorker's JVM-reachable branches, driven through `doWork()` with a recording
 * repository and schedule. The poster is real but only ever sees an empty list here:
 * `NotificationPoster.publish` short-circuits on empty input before touching any Android
 * service, while a non-empty publish needs a NotificationManager (see the module report).
 * What is pinned here is the worker's own contract around that call: a disabled switch
 * claims and schedules nothing, only PENDING events re-arm the next delivery, a lost lease
 * posts nothing, marks nothing and re-arms only at lease expiry (never immediately, or the
 * loser would spin against the winner's lease), and any failure asks WorkManager for a retry.
 */
class DeliveryWorkerTest {

    private val repository = FakeNotificationRepository()
    private val schedule = RecordingNotificationSchedule()
    private val poster = NotificationPoster(FakeContext(), fakeRenderer)

    private fun worker() = DeliveryWorker(
        FakeContext(),
        notificationWorkerParams(),
        repository,
        poster,
        schedule,
    )

    @Test
    fun `a disabled switch claims nothing, posts nothing and schedules nothing`() = runBlocking {
        repository.now = NOW
        repository.preferencesFlow.value = NotificationPreferences(enabled = false)
        repository.pending = listOf(pendingEpisode(id = 1, occurredAt = NOW - 1_000))

        val result = worker().doWork()

        assertEquals(0, postedCount(result))
        assertEquals(listOf(emptyList<Long>()), repository.claimCalls)
        assertTrue(repository.deliveredCalls.isEmpty())
        assertTrue(repository.failedCalls.isEmpty())
        assertTrue(schedule.deliveries.isEmpty())
        assertTrue(schedule.synced.isEmpty())
    }

    @Test
    fun `a future pending event re-arms delivery at its due time under the chosen offset`() = runBlocking {
        repository.now = NOW
        repository.preferencesFlow.value =
            NotificationPreferences(deliveryTime = DeliveryTime.BEFORE_60)
        val dueAt = NOW + 3_600_000
        repository.pending = listOf(pendingEpisode(id = 1, occurredAt = dueAt + 3_600_000))

        val result = worker().doWork()

        assertEquals(0, postedCount(result))
        assertEquals(listOf(dueAt), schedule.deliveries)
    }

    @Test
    fun `only pending events re-arm delivery - a failed earlier event does not`() = runBlocking {
        repository.now = NOW
        repository.preferencesFlow.value = NotificationPreferences()
        val pendingAt = NOW + 7_200_000
        repository.pending = listOf(
            pendingEpisode(id = 1, occurredAt = NOW + 3_600_000, deliveryStatus = DeliveryStatus.FAILED),
            pendingEpisode(id = 2, occurredAt = pendingAt),
        )

        worker().doWork()

        // The FAILED event is earlier, but re-arming it here would spin: publish keeps
        // failing, FAILED would fire again at once, forever. Discovery retries it instead.
        assertEquals(listOf(pendingAt), schedule.deliveries)
    }

    @Test
    fun `losing the claim lease re-arms at lease expiry, not immediately`() = runBlocking {
        repository.now = NOW
        repository.claimResult = { emptyList() }
        repository.pending = listOf(pendingEpisode(id = 1, occurredAt = NOW - 1_000))

        val result = worker().doWork()

        assertEquals(0, postedCount(result))
        assertEquals(listOf(listOf(1L)), repository.claimCalls)
        assertTrue(repository.deliveredCalls.isEmpty())
        assertTrue(repository.failedCalls.isEmpty())
        // The event is still PENDING and past due, but the winner holds the claim lease:
        // re-arming at its past due time would rerun at once and spin until the lease ends.
        assertEquals(listOf(NOW + NOTIFICATION_CLAIM_LEASE_MILLIS), schedule.deliveries)
    }

    @Test
    fun `a lost claim coerces a future pending due before lease expiry up to lease expiry`() = runBlocking {
        repository.now = NOW
        repository.claimResult = { emptyList() }
        repository.pending = listOf(
            pendingEpisode(id = 1, occurredAt = NOW - 1_000),
            pendingEpisode(id = 2, occurredAt = NOW + 60_000),
        )

        worker().doWork()

        // Event 2 becomes due well before the winner's lease expires, but the next run
        // before lease expiry would only lose the claim again — so it waits for expiry.
        assertEquals(listOf(NOW + NOTIFICATION_CLAIM_LEASE_MILLIS), schedule.deliveries)
    }

    @Test
    fun `a lost claim keeps a future pending due after lease expiry at its own due time`() = runBlocking {
        repository.now = NOW
        repository.claimResult = { emptyList() }
        val afterLease = NOW + NOTIFICATION_CLAIM_LEASE_MILLIS + 60_000
        // First read sees the due event this worker loses; by the re-arm read the winner has
        // delivered it, leaving only an event due after the lease expires. max() then keeps
        // that later due time instead of pulling the arm back to lease expiry.
        repository.pendingSequence = listOf(
            listOf(pendingEpisode(id = 1, occurredAt = NOW - 1_000)),
            listOf(pendingEpisode(id = 2, occurredAt = afterLease)),
        )

        worker().doWork()

        assertEquals(listOf(afterLease), schedule.deliveries)
    }

    @Test
    fun `a repository failure asks WorkManager for a retry`() = runBlocking {
        repository.pendingError = IllegalStateException("ledger unreadable")

        val result = worker().doWork()

        assertTrue(result is ListenableWorker.Result.Retry)
    }

    @Test
    fun `cancellation propagates instead of posing as a retry`() = runBlocking {
        repository.pendingError = CancellationException("worker stopped")

        var propagated = false
        try {
            worker().doWork()
        } catch (expected: CancellationException) {
            propagated = true
        }

        assertTrue(propagated)
    }

    private fun postedCount(result: ListenableWorker.Result): Int {
        val success = result as ListenableWorker.Result.Success
        return success.outputData.getInt(DeliveryWorker.KEY_POSTED, -1)
    }

    private companion object {
        const val NOW = 1_800_000_000_000L
    }
}
