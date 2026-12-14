package com.alfifi.tvtracker.core.notifications

import androidx.work.Data
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker
import androidx.work.ProgressUpdater
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.utils.taskexecutor.SerialExecutor
import androidx.work.impl.utils.taskexecutor.TaskExecutor
import com.alfifi.tvtracker.core.domain.notification.DeliveryStatus
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventStatus
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationCheckResult
import com.alfifi.tvtracker.core.domain.notification.NotificationCopy
import com.alfifi.tvtracker.core.domain.notification.NotificationEvent
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationRenderer
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.PendingNotification
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID
import java.util.concurrent.Executor
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Hand-built [WorkerParameters] for the JVM: the workers are driven by calling `doWork()`
 * directly, so none of the executor/updater collaborators is ever invoked — they only have
 * to exist. This keeps the worker branch tests free of a WorkManager database and of any
 * new test dependency in this module's build file.
 */
fun notificationWorkerParams(input: Data = Data.EMPTY): WorkerParameters = WorkerParameters(
    UUID.randomUUID(),
    input,
    emptyList<String>(),
    WorkerParameters.RuntimeExtras(),
    0,
    0,
    Executor { command -> command.run() },
    EmptyCoroutineContext,
    object : TaskExecutor {
        override fun getMainThreadExecutor(): Executor = Executor { command -> command.run() }

        override fun getSerialTaskExecutor(): SerialExecutor = object : SerialExecutor {
            override fun execute(command: Runnable) = command.run()

            override fun hasPendingTasks(): Boolean = false
        }
    },
    object : WorkerFactory() {
        override fun createWorker(
            appContext: android.content.Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker = error("workers here are constructed directly, never by a factory")
    },
    ProgressUpdater { _, _, _ -> throw UnsupportedOperationException("no progress in a JVM test") },
    ForegroundUpdater { _, _, _ -> throw UnsupportedOperationException("no foreground in a JVM test") },
)

/** A renderer that never touches Android resources; posting itself is not exercised on the JVM. */
val fakeRenderer: NotificationRenderer = object : NotificationRenderer {
    override fun copy(events: List<NotificationEvent>): NotificationCopy =
        NotificationCopy(title = "", body = "")

    override fun channel(kind: NotificationKind): String = NotificationChannels.RELEASES
}

/** One pending episode event at [occurredAt], pending (or failed) with no android id yet. */
fun pendingEpisode(
    id: Long,
    occurredAt: Long,
    deliveryStatus: DeliveryStatus = DeliveryStatus.PENDING,
    eventStatus: EventStatus = EventStatus.ACTIVE,
): PendingNotification = PendingNotification(
    event = NotificationEvent(
        id = id,
        key = EventKey.of("episode", "tv:7:S1E$id"),
        kind = NotificationKind.EPISODE_RELEASE,
        target = EventTarget(7, EventTarget.TV),
        payload = EventPayload.Episode(
            episodeId = id,
            season = 1,
            number = id.toInt(),
            airAt = occurredAt,
            showTitle = "Show",
        ),
        occurredAt = occurredAt,
        detectedAt = occurredAt,
        status = eventStatus,
    ),
    status = deliveryStatus,
)

/** Records every scheduling decision instead of touching WorkManager. */
class RecordingNotificationSchedule : NotificationSchedule {

    val synced = mutableListOf<NotificationPreferences>()
    val deliveries = mutableListOf<Long>()
    var cancelled = false

    override fun sync(preferences: NotificationPreferences) {
        synced += preferences
    }

    override fun cancel() {
        cancelled = true
    }

    override suspend fun runCheckNow(): NotificationCheckResult =
        NotificationCheckResult.Success(posted = 0, discovered = 0, failed = 0)

    override fun scheduleDelivery(at: Long) {
        deliveries += at
    }
}

/**
 * In-memory [NotificationRepository] for the worker branches: preferences live in a
 * [MutableStateFlow] so a test can flip the master switch *during* a scan, and every
 * delivery command is recorded instead of written to Room.
 */
class FakeNotificationRepository : NotificationRepository {

    val preferencesFlow = MutableStateFlow(NotificationPreferences())

    var pending: List<PendingNotification> = emptyList()

    /**
     * When set, [pendingForDelivery] hands these out in order (last one repeats): a worker
     * that reads pending twice (select, then re-arm) can see the list change between reads,
     * e.g. the claim winner delivering the lost events in between. Null keeps [pending].
     */
    var pendingSequence: List<List<PendingNotification>>? = null
    private var pendingSequenceIndex = 0

    var pendingError: Throwable? = null
    var scanResult = NotificationScanSummary(discovered = 0, failed = 0, nextAirAt = null)
    var scanError: Throwable? = null

    /** Runs inside [scan], before it returns — the moment a user toggle lands mid-scan. */
    var onScan: (() -> Unit)? = null

    /** What [claim] hands back; defaults to taking everything it was offered. */
    var claimResult: (List<Long>) -> List<Long> = { ids -> ids }

    var now = 0L

    val scanForces = mutableListOf<Boolean>()
    val claimCalls = mutableListOf<List<Long>>()
    val deliveredCalls = mutableListOf<List<Long>>()
    val failedCalls = mutableListOf<List<Long>>()
    val cancelledEvents = mutableListOf<Long>()

    override fun observePreferences(): Flow<NotificationPreferences> = preferencesFlow

    override fun observeSubscriptions(): Flow<List<FollowedTitle>> =
        MutableStateFlow(emptyList())

    override suspend fun updatePreferences(preferences: NotificationPreferences) {
        preferencesFlow.value = preferences
    }

    override suspend fun pendingForDelivery(): List<PendingNotification> {
        pendingError?.let { throw it }
        val sequence = pendingSequence?.takeIf { it.isNotEmpty() } ?: return pending
        val current = sequence[minOf(pendingSequenceIndex, sequence.lastIndex)]
        pendingSequenceIndex++
        return current
    }

    override suspend fun claim(ids: List<Long>, at: Long): List<Long> {
        claimCalls += ids
        return claimResult(ids)
    }

    override suspend fun markDelivered(
        ids: List<Long>,
        androidId: Int?,
        channel: String,
        at: Long,
    ) {
        deliveredCalls += ids
    }

    override suspend fun markFailed(ids: List<Long>, at: Long, error: String) {
        failedCalls += ids
    }

    override suspend fun cancelEvent(id: Long) {
        cancelledEvents += id
    }

    override suspend fun scan(force: Boolean): NotificationScanSummary {
        scanForces += force
        onScan?.invoke()
        scanError?.let { throw it }
        return scanResult
    }

    override suspend fun createTestEvent(): NotificationEvent =
        error("workers never create test events")

    override fun nowMillis(): Long = now
}
