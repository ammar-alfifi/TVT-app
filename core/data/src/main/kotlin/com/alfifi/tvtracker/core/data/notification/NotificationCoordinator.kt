package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.dao.NotificationCursorDao
import com.alfifi.tvtracker.core.database.entity.NotificationCursorEntity
import com.alfifi.tvtracker.core.domain.notification.DetectionResult
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationScanSummary
import com.alfifi.tvtracker.core.domain.notification.SourceCursor
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** One commit point for detection: candidates and cursors are written in short transactions. */
@Singleton
class NotificationCoordinator @Inject constructor(
    private val release: ReleaseDetector,
    private val store: NotificationStore,
    private val cursors: NotificationCursorDao,
    private val clock: Clock,
    private val transactions: TransactionRunner,
) {
    suspend fun scan(follows: List<FollowedTitle>): NotificationScanSummary {
        val now = clock.millis()
        val inHand = cursors.allCursors().associate { row ->
            row.key to SourceCursor(row.key, row.value, row.updatedAt, row.primed)
        }
        val result: DetectionResult = release.detect(follows, inHand)
        val discovered = store.commit(result.candidates, now)
        transactions.run {
            result.cursors.forEach { cursor ->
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
        store.prune(now)
        return NotificationScanSummary(
            discovered = discovered,
            failed = if (result.failed) 1 else 0,
            nextAirAt = result.nextAirAt,
        )
    }
}
