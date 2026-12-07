package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.EventPayload
import kotlinx.serialization.json.Json

/** The versioned payload boundary. No translated copy is written here. */
internal object NotificationPayloadCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(payload: EventPayload): String = json.encodeToString(payload)

    /** Rows written by the removed centre carry payload types this version no longer knows. */
    fun decode(raw: String): EventPayload? =
        runCatching { json.decodeFromString<EventPayload>(raw) }.getOrNull()
}
