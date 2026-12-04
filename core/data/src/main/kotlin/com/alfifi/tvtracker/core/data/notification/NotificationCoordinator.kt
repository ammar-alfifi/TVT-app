package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.dao.NotificationCursorDao
import com.alfifi.tvtracker.core.database.dao.NotificationOutboxDao
import com.alfifi.tvtracker.core.database.entity.NotificationCursorEntity
import com.alfifi.tvtracker.core.domain.notification.DetectionResult
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.SourceCursor
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** One commit point for all detectors: candidates and cursors are written in short transactions. */
@Singleton
class NotificationCoordinator @Inject constructor(
    private val release: ReleaseDetector,
    private val people: PeopleDetector,
    private val progress: ProgressDetector,
    private val badges: BadgeDetector,
    private val store: NotificationStore,
    private val cursors: NotificationCursorDao,
    private val outbox: NotificationOutboxDao,
    private val clock: Clock,
    private val transactions: TransactionRunner,
) {
    suspend fun scan(
        follows: List<com.alfifi.tvtracker.core.domain.notification.FollowedTitle>,
        preferences: NotificationPreferences,
    ): NotificationScanSummary {
        val now = clock.millis()
        val cursorsInHand = cursors.allCursors().associate { row ->
            row.key to SourceCursor(row.key, row.value, row.updatedAt, row.primed)
        }

        val results = mutableListOf<DetectionResult>()
        results += release.detect(follows, cursorsInHand)
        results += people.detect(cursorsInHand)
        results += progress.detect(
            cursors = cursorsInHand,
            preferencesEnabled = preferences.enabled,
            digestEnabled = preferences.isKindEnabled(
                com.alfifi.tvtracker.core.domain.notification.NotificationKind.WEEKLY_DIGEST,
            ),
        )
        results += badges.detect(cursorsInHand)

        val candidates = results.flatMap { it.candidates }
            .filter { preferences.isKindEnabled(it.kind) }
            .distinctBy { it.key.value }
        val discovered = store.commit(candidates, now)

        transactions.run {
            results.flatMap { it.cursors }.forEach { cursor ->
                cursors.put(
                    NotificationCursorEntity(
                        key = cursor.key,
                        value = cursor.value,
                        updatedAt = cursor.updatedAt,
                        primed = cursor.primed,
                    ),
                )
            }
        }
        results.flatMap { it.cursors }
            .filter { it.key.startsWith(OUTBOX_PREFIX) }
            .forEach { outbox.markProcessed(it.value, now) }
        store.prune(now)
        return NotificationScanSummary(
            discovered = discovered,
            failed = results.count { it.failed },
            nextAirAt = results.mapNotNull { it.nextAirAt }.minOrNull(),
        )
    }

    private companion object {
        const val OUTBOX_PREFIX = "outbox:"
    }
}
