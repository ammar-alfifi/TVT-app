package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.NotificationOutboxDao
import com.alfifi.tvtracker.core.domain.notification.DetectionResult
import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.EventTarget
import com.alfifi.tvtracker.core.domain.notification.NotificationCandidate
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPriority
import com.alfifi.tvtracker.core.domain.notification.SourceCursor
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** Badge unlocks arrive from the badge write itself (the outbox), never from a Compose effect. */
@Singleton
class BadgeDetector @Inject constructor(
    private val outbox: NotificationOutboxDao,
    private val badges: BadgeDao,
    private val clock: Clock,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun detect(cursors: Map<String, SourceCursor>): DetectionResult {
        val now = clock.millis()
        val candidates = mutableListOf<NotificationCandidate>()
        val advanced = mutableListOf<SourceCursor>()

        outbox.pending().forEach { row ->
            val payload = runCatching { json.decodeFromString<EventPayload.BadgeUnlock>(row.payload) }
                .getOrNull() ?: return@forEach
            candidates += NotificationCandidate(
                key = EventKey.reading(row.key),
                kind = NotificationKind.ACHIEVEMENT,
                target = EventTarget.Badge(payload.badgeId, payload.tier),
                payload = payload,
                occurredAt = payload.unlockedAt,
                priority = NotificationPriority.LOW,
            )
            advanced += SourceCursor(OUTBOX_CURSOR_PREFIX + row.key, row.key, now)
        }

        val cursor = cursors[BADGE_CURSOR]
        val all = badges.observeAll().first()
        val last = cursor?.value?.toLongOrNull()
        if (last == null) {
            advanced += SourceCursor(
                BADGE_CURSOR,
                (all.maxOfOrNull { it.unlockedAt } ?: 0L).toString(),
                now,
            )
        } else {
            all.filter { it.unlockedAt > last }.forEach { badge ->
                candidates += NotificationCandidate(
                    key = EventKey.reading("badge_${badge.badgeId}_${badge.tier}"),
                    kind = NotificationKind.ACHIEVEMENT,
                    target = EventTarget.Badge(badge.badgeId, badge.tier),
                    payload = EventPayload.BadgeUnlock(badge.badgeId, badge.tier, badge.unlockedAt),
                    occurredAt = badge.unlockedAt,
                    priority = NotificationPriority.LOW,
                )
            }
            advanced += SourceCursor(
                BADGE_CURSOR,
                (all.maxOfOrNull { it.unlockedAt } ?: last).toString(),
                now,
            )
        }
        return DetectionResult(candidates, advanced)
    }

    private companion object {
        const val BADGE_CURSOR = "badge.baseline"
        const val OUTBOX_CURSOR_PREFIX = "outbox:"
    }
}
