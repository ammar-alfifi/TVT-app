package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.database.dao.NotificationOutboxDao
import com.alfifi.tvtracker.core.database.entity.NotificationOutboxEntity
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** Writes a badge unlock beside the badge row, so a UI effect can never create it twice. */
interface BadgeUnlockWriter {
    suspend fun record(badgeId: String, tier: String, at: Long)
}

@Singleton
class RoomBadgeUnlockWriter @Inject constructor(
    private val outbox: NotificationOutboxDao,
) : BadgeUnlockWriter {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun record(badgeId: String, tier: String, at: Long) {
        outbox.insert(
            NotificationOutboxEntity(
                key = "badge_${badgeId}_${tier}_$at",
                kind = NotificationKind.ACHIEVEMENT.raw,
                payload = json.encodeToString(
                    EventPayload.BadgeUnlock(badgeId, tier, at),
                ),
                createdAt = at,
            ),
        )
    }
}

/** Only for tests that construct the profile store without an outbox. */
object NoOpBadgeUnlockWriter : BadgeUnlockWriter {
    override suspend fun record(badgeId: String, tier: String, at: Long) = Unit
}
