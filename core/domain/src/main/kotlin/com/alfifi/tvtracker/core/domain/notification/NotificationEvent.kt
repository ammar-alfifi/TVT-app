package com.alfifi.tvtracker.core.domain.notification

import kotlinx.serialization.Serializable

/**
 * A semantic identity: source, target and occurrence. It never contains a title, a translated body
 * or a database row id, so a repeated scan cannot create a second event.
 */
@JvmInline
value class EventKey(val value: String) {
    companion object {
        fun of(source: String, occurrence: String): EventKey = EventKey("$source:$occurrence")

        fun reading(value: String): EventKey = EventKey(value)
    }
}

/** What the event is about. The payload says what happened to it. */
@Serializable
sealed interface EventTarget {
    @Serializable
    data class Media(val mediaId: Long, val mediaType: String) : EventTarget

    @Serializable
    data class Person(val personId: Long) : EventTarget

    @Serializable
    data class Badge(val badgeId: String, val tier: String) : EventTarget

    @Serializable
    data object None : EventTarget
}

/**
 * Versioned, language-free facts. Copy is generated when a surface renders the event; nothing here
 * is a translation, and a title change in the source updates presentation without a new identity.
 */
@Serializable
sealed interface EventPayload {
    @Serializable
    data class Episode(
        val episodeId: Long,
        val title: String?,
        val season: Int,
        val number: Int,
        val seasonTotal: Int?,
        val airAt: Long?,
        val released: Boolean,
        val showTitle: String,
        val artPath: String? = null,
    ) : EventPayload

    @Serializable
    data class Season(
        val season: Int,
        val airAt: Long,
        val showTitle: String,
        val artPath: String? = null,
    ) : EventPayload

    @Serializable
    data class PersonWork(
        val workId: Long,
        val mediaType: String,
        val title: String,
        val releaseAt: Long?,
        val personName: String,
        val artPath: String? = null,
    ) : EventPayload

    @Serializable
    data class BadgeUnlock(val badgeId: String, val tier: String, val unlockedAt: Long) : EventPayload

    @Serializable
    data class Week(val weekStart: String, val episodes: Int, val movies: Int) : EventPayload

    @Serializable
    data object Test : EventPayload

    /** Migrated rows without enough structure keep their old copy **for display only**. */
    @Serializable
    data class Legacy(val title: String, val body: String) : EventPayload
}

/** The one event the centre, the tray, the counters and the links all read. */
data class NotificationEvent(
    val id: Long = 0,
    val key: EventKey,
    val kind: NotificationKind,
    val target: EventTarget,
    val payload: EventPayload,
    val occurredAt: Long,
    val detectedAt: Long,
    val status: EventStatus = EventStatus.ACTIVE,
)

/** What a detector found; detectors never write to storage themselves. */
data class NotificationCandidate(
    val key: EventKey,
    val kind: NotificationKind,
    val target: EventTarget,
    val payload: EventPayload,
    val occurredAt: Long,
    val priority: NotificationPriority = NotificationPriority.NORMAL,
    /** A changed airing or a superseded "new episode" replaces this event, not duplicates it. */
    val replaces: EventKey? = null,
)

/** Per-source basis and checkpoint. A missing basis is *unknown*, never the start of time. */
data class SourceCursor(
    val key: String,
    val value: String,
    val updatedAt: Long,
    val primed: Boolean = true,
) {
    companion object {
        fun unprimed(key: String, now: Long): SourceCursor = SourceCursor(key, "", now, false)
    }
}

data class DetectionResult(
    val candidates: List<NotificationCandidate> = emptyList(),
    val cursors: List<SourceCursor> = emptyList(),
    val failed: Boolean = false,
    val nextAirAt: Long? = null,
)

data class NotificationScanSummary(
    val discovered: Int,
    val failed: Int,
    val nextAirAt: Long?,
)

sealed interface NotificationCheckResult {
    data class Success(val posted: Int, val discovered: Int, val failed: Int = 0) : NotificationCheckResult
    data object Failed : NotificationCheckResult
}

sealed interface TestNotificationResult {
    data object Posted : TestNotificationResult
    data object NotAllowed : TestNotificationResult
    data object Failed : TestNotificationResult
}
