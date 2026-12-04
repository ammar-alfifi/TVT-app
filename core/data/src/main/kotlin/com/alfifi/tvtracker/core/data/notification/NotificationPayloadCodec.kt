package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.EventKey
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import kotlinx.serialization.json.Json

/** The versioned payload boundary. No translated copy is written here. */
internal object NotificationPayloadCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(payload: EventPayload): String = json.encodeToString(payload)

    fun decode(raw: String, legacyTitle: String?, legacyBody: String?): EventPayload {
        if (!legacyTitle.isNullOrEmpty()) return EventPayload.Legacy(legacyTitle, legacyBody.orEmpty())
        return runCatching { json.decodeFromString<EventPayload>(raw) }
            .getOrDefault(EventPayload.Legacy("", ""))
    }

    /** Semantic search text: source names and codes, never the generated Arabic/English sentence. */
    fun searchText(key: EventKey, payload: EventPayload): String = buildString {
        append(key.value)
        append(' ')
        when (payload) {
            is EventPayload.Episode -> {
                append(payload.showTitle).append(' ')
                append(payload.title.orEmpty()).append(' ')
                append("S").append(payload.season).append("E").append(payload.number)
            }
            is EventPayload.Season -> append(payload.showTitle).append(' ').append(payload.season)
            is EventPayload.PersonWork -> append(payload.personName).append(' ').append(payload.title)
            is EventPayload.BadgeUnlock -> append(payload.badgeId).append(' ').append(payload.tier)
            is EventPayload.Week -> append(payload.weekStart)
            is EventPayload.Legacy -> append(payload.title).append(' ').append(payload.body)
            EventPayload.Test -> append("test")
        }
    }
}
