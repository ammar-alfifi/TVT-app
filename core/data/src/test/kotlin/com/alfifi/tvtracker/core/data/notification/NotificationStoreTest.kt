package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.entity.NotificationDeliveryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationEventEntity
import com.alfifi.tvtracker.core.domain.notification.DeliveryStatus
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.NOTIFICATION_CLAIM_LEASE_MILLIS
import com.alfifi.tvtracker.core.domain.notification.NotificationCandidate
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The delivery ledger's contract, against [FakeNotificationStoreDao] (which mirrors the Room
 * SQL): one row per identity, a moved release rewrites only a not-yet-posted event, the claim
 * lease is exclusive until it expires, a posted group shares one Android id, a failed event
 * stays FAILED (folding it back to PENDING would re-arm an endless retry), and retention
 * prunes only past the strict cutoff.
 */
class NotificationStoreTest {

    private val dao = FakeNotificationStoreDao()
    private val store = NotificationStore(dao, TransactionRunner { block -> block() })

    private val t0 = 1_800_000_000_000L

    private fun episodeCandidate(
        number: Int = 2,
        occurredAt: Long = t0,
        showTitle: String = "Show",
    ) = NotificationCandidate(
        key = EventKey.reading("episode_7_S1E$number"),
        kind = NotificationKind.EPISODE_RELEASE,
        target = EventTarget(7, EventTarget.TV),
        payload = EventPayload.Episode(
            episodeId = number.toLong(),
            season = 1,
            number = number,
            airAt = occurredAt,
            showTitle = showTitle,
        ),
        occurredAt = occurredAt,
    )

    @Test
    fun `committing a new candidate stores one pending event and counts it`() = runBlocking {
        assertEquals(1, store.commit(listOf(episodeCandidate()), now = t0))

        val pending = store.pending()
        assertEquals(1, pending.size)
        assertEquals(DeliveryStatus.PENDING, pending.single().status)
        assertEquals(t0, pending.single().event.detectedAt)
        assertEquals(episodeCandidate().payload, pending.single().event.payload)
    }

    @Test
    fun `the same identity twice in one batch is stored once`() = runBlocking {
        assertEquals(1, store.commit(listOf(episodeCandidate(), episodeCandidate()), now = t0))
        assertEquals(1, store.pending().size)
        assertEquals(1, dao.eventCount())
    }

    @Test
    fun `a moved release rewrites the pending event instead of duplicating it`() = runBlocking {
        store.commit(listOf(episodeCandidate(occurredAt = t0)), now = t0)

        val inserted = store.commit(
            listOf(episodeCandidate(occurredAt = t0 + 60_000, showTitle = "Show (new slot)")),
            now = t0 + 1,
        )

        assertEquals(0, inserted)
        val pending = store.pending()
        assertEquals(1, pending.size)
        assertEquals(t0 + 60_000, pending.single().event.occurredAt)
        assertEquals("Show (new slot)", (pending.single().event.payload as EventPayload.Episode).showTitle)
    }

    @Test
    fun `a moved release never rewrites an event that was already posted`() = runBlocking {
        store.commit(listOf(episodeCandidate(occurredAt = t0)), now = t0)
        val id = store.pending().single().event.id
        store.markDelivered(listOf(id), androidId = 42, channel = "chan", at = t0 + 10)

        val updatesBefore = dao.updateEventCalls
        assertEquals(0, store.commit(listOf(episodeCandidate(occurredAt = t0 + 99_000)), now = t0 + 20))

        assertEquals(updatesBefore, dao.updateEventCalls)
        assertEquals(t0, dao.eventByKey("episode_7_S1E2")?.occurredAt)
    }

    @Test
    fun `pending events come back oldest first with their payloads decoded`() = runBlocking {
        store.commit(listOf(episodeCandidate(number = 3, occurredAt = t0 + 20_000)), now = t0)
        store.commit(listOf(episodeCandidate(number = 2, occurredAt = t0 + 10_000)), now = t0)

        assertEquals(
            listOf(2, 3),
            store.pending().map { (it.event.payload as EventPayload.Episode).number },
        )
    }

    @Test
    fun `a row whose payload no longer decodes is skipped, not posted as a guess`() = runBlocking {
        dao.insertEvent(
            NotificationEventEntity(
                eventKey = "legacy_1",
                kind = "episode_release",
                mediaId = 7,
                mediaType = "tv",
                payload = "not json at all",
                occurredAt = t0,
                detectedAt = t0,
            ),
        )
        dao.insertDelivery(NotificationDeliveryEntity(eventId = 1))

        assertTrue(store.pending().isEmpty())
    }

    @Test
    fun `an unknown stored kind reads back as an episode release`() = runBlocking {
        dao.insertEvent(
            NotificationEventEntity(
                eventKey = "episode_7_S1E9",
                kind = "some_removed_kind",
                mediaId = 7,
                mediaType = "tv",
                payload = NotificationPayloadCodec.encode(
                    EventPayload.Episode(9, 1, 9, t0, "Show"),
                ),
                occurredAt = t0,
                detectedAt = t0,
            ),
        )
        dao.insertDelivery(NotificationDeliveryEntity(eventId = 1))

        assertEquals(NotificationKind.EPISODE_RELEASE, store.pending().single().event.kind)
    }

    @Test
    fun `claiming takes an event once and refuses it again inside the lease`() = runBlocking {
        store.commit(listOf(episodeCandidate()), now = t0)
        val id = store.pending().single().event.id

        assertEquals(listOf(id), store.claim(listOf(id), at = t0))
        // A racing worker with the same stamp loses: the lease column now holds this attempt.
        assertEquals(emptyList<Long>(), store.claim(listOf(id), at = t0))
        // Strictly inside the 5-minute lease window the claim is still refused…
        assertEquals(emptyList<Long>(), store.claim(listOf(id), at = t0 + NOTIFICATION_CLAIM_LEASE_MILLIS))
        // …and only once the lease is strictly past does the event become claimable again.
        assertEquals(listOf(id), store.claim(listOf(id), at = t0 + NOTIFICATION_CLAIM_LEASE_MILLIS + 1))
    }

    @Test
    fun `claiming nothing touches no row`() = runBlocking {
        assertEquals(emptyList<Long>(), store.claim(emptyList(), at = t0))
        assertEquals(0, dao.claimCalls)
    }

    @Test
    fun `a posted group gives the leader the android id and the siblings none`() = runBlocking {
        store.commit(
            listOf(
                episodeCandidate(number = 2, occurredAt = t0),
                episodeCandidate(number = 3, occurredAt = t0 + 1_000),
            ),
            now = t0,
        )
        val ids = store.pending().map { it.event.id }

        store.markDelivered(ids, androidId = 777, channel = "chan", at = t0 + 5_000)

        val leader = dao.deliveryOf(ids[0])!!
        val sibling = dao.deliveryOf(ids[1])!!
        assertEquals("POSTED", leader.status)
        assertEquals(777, leader.androidId)
        assertEquals("chan", leader.channel)
        assertEquals(t0 + 5_000, leader.postedAt)
        assertEquals("POSTED", sibling.status)
        assertNull(sibling.androidId)
        assertEquals("chan", sibling.channel)
        assertTrue(store.pending().isEmpty())
    }

    @Test
    fun `marking nothing delivered changes nothing`() = runBlocking {
        store.commit(listOf(episodeCandidate()), now = t0)
        store.markDelivered(emptyList(), androidId = 1, channel = "chan", at = t0)
        assertEquals(1, store.pending().size)
    }

    @Test
    fun `a null android id leaves the leader untouched while siblings group`() = runBlocking {
        // Characterization of the current contract: only the leader can carry the id, so a
        // group delivered without one marks just the siblings. Production always passes the
        // posted notification's id here.
        store.commit(
            listOf(
                episodeCandidate(number = 2, occurredAt = t0),
                episodeCandidate(number = 3, occurredAt = t0 + 1_000),
            ),
            now = t0,
        )
        val ids = store.pending().map { it.event.id }

        store.markDelivered(ids, androidId = null, channel = "chan", at = t0 + 5)

        assertEquals("PENDING", dao.deliveryOf(ids[0])?.status)
        assertEquals("POSTED", dao.deliveryOf(ids[1])?.status)
    }

    @Test
    fun `a failure truncates its error and the event stays FAILED, not PENDING`() = runBlocking {
        store.commit(listOf(episodeCandidate()), now = t0)
        val id = store.pending().single().event.id

        store.markFailed(listOf(id), at = t0 + 1, error = "x".repeat(400))

        val row = dao.deliveryOf(id)!!
        assertEquals("FAILED", row.status)
        assertEquals(300, row.error?.length)
        // FAILED must survive the read as FAILED: delivery reschedules only PENDING.
        assertEquals(DeliveryStatus.FAILED, store.pending().single().status)
    }

    @Test
    fun `an android id is allocated once and a racing reader converges on it`() = runBlocking {
        store.commit(listOf(episodeCandidate()), now = t0)
        val row = store.pending().single()
        assertNull(row.androidId)

        val assigned = store.assignAndroidId(row)
        val allocated = assigned.androidId
        assertNotNull(allocated)
        assertTrue(allocated!! in 1 until 2_000_000_000)
        assertTrue(dao.androidIdUsed(allocated))

        // The same stale row (still showing no id) must fall back to the stored id.
        assertEquals(allocated, store.assignAndroidId(row).androidId)
    }

    @Test
    fun `a row that already carries an android id is returned without allocating`() = runBlocking {
        store.commit(listOf(episodeCandidate()), now = t0)
        val row = store.pending().single().copy(androidId = 12345)

        assertEquals(12345, store.assignAndroidId(row).androidId)
        assertEquals(0, dao.assignAttempts)
    }

    @Test
    fun `a double-tapped test event reuses the same-millisecond row`() = runBlocking {
        val first = store.createTestEvent(now = t0)
        val second = store.createTestEvent(now = t0)

        assertEquals(first.id, second.id)
        assertEquals("test:$t0", first.key.value)
        assertEquals(NotificationKind.TEST, first.kind)
        assertEquals(EventPayload.Test, first.payload)
        assertEquals(1, store.pending().size)
    }

    @Test
    fun `a test event colliding with an undecodable row falls back to the test payload`() = runBlocking {
        dao.insertEvent(
            NotificationEventEntity(
                eventKey = "test:$t0",
                kind = "test",
                mediaId = 0,
                mediaType = "tv",
                payload = "garbage",
                occurredAt = t0,
                detectedAt = t0,
            ),
        )
        dao.insertDelivery(NotificationDeliveryEntity(eventId = 1))

        val event = store.createTestEvent(now = t0)

        assertEquals(EventPayload.Test, event.payload)
        assertEquals(1, dao.eventCount())
    }

    @Test
    fun `cancelling the unfollowed spares the test event and the still-followed`() = runBlocking {
        store.commit(listOf(episodeCandidate()), now = t0)
        store.createTestEvent(now = t0 + 1)
        dao.followed += 7L to "tv"

        store.cancelInvalid()

        val pending = store.pending()
        assertEquals(
            listOf(NotificationKind.EPISODE_RELEASE, NotificationKind.TEST),
            pending.map { it.event.kind },
        )

        dao.followed.clear()
        store.cancelInvalid()
        assertEquals("CANCELLED", dao.eventByKey("episode_7_S1E2")?.status)
        // The test event has no follow and never will; it is exempt by kind.
        assertEquals("ACTIVE", dao.eventByKey("test:${t0 + 1}")?.status)
    }

    @Test
    fun `prune keeps a posted event at exactly the retention cutoff and drops it after`() = runBlocking {
        store.commit(listOf(episodeCandidate()), now = t0)
        val id = store.pending().single().event.id
        val postedAt = t0 + 1_000
        store.markDelivered(listOf(id), androidId = 9, channel = "chan", at = postedAt)

        store.prune(now = postedAt + RETENTION_MILLIS)
        assertNotNull(dao.eventByKey("episode_7_S1E2"))

        store.prune(now = postedAt + RETENTION_MILLIS + 1)
        assertNull(dao.eventByKey("episode_7_S1E2"))
        assertNull(dao.deliveryOf(id))
    }

    @Test
    fun `prune drops a cancelled event only once its detection is a day old`() = runBlocking {
        store.commit(listOf(episodeCandidate()), now = t0)
        val id = store.pending().single().event.id
        store.cancelEvent(id)

        store.prune(now = t0 + DAY_MILLIS)
        assertNotNull(dao.eventByKey("episode_7_S1E2"))

        store.prune(now = t0 + DAY_MILLIS + 1)
        assertNull(dao.eventByKey("episode_7_S1E2"))
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        const val RETENTION_MILLIS = 30L * DAY_MILLIS
    }
}
