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

/** What the event is about. */
@Serializable
data class EventTarget(val mediaId: Long, val mediaType: String) {
    companion object {
        const val TV = "tv"
        const val MOVIE = "movie"
    }
}

/**
 * Versioned, language-free facts. Copy is generated when the surface renders the event; nothing
 * here is a translation, and a title change in the source updates presentation without a new
 * identity.
 */
@Serializable
sealed interface EventPayload {
    @Serializable
    data class Episode(
        val episodeId: Long,
        val season: Int,
        val number: Int,
        val airAt: Long,
        val showTitle: String,
        val artPath: String? = null,
    ) : EventPayload

    @Serializable
    data class Movie(
        val movieId: Long,
        val title: String,
        val releasedAt: Long,
        val artPath: String? = null,
    ) : EventPayload

    @Serializable
    data object Test : EventPayload
}

/** The one event the tray, the text and the link all read. */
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
    /** A moved release replaces this event instead of duplicating it. */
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
