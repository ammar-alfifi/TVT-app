package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.EventPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The payload is the storage boundary: whatever a scan detected must read back identical,
 * and whatever an older (or a removed) build wrote must fail closed to null instead of
 * posting a wrong notification. The copy itself is never stored here.
 */
class NotificationPayloadCodecTest {

    private val episode = EventPayload.Episode(
        episodeId = 42,
        season = 2,
        number = 5,
        airAt = 1_800_000_000_000L,
        showTitle = "Show",
        artPath = "/poster.jpg",
    )
    private val movie = EventPayload.Movie(
        movieId = 11,
        title = "Film",
        releasedAt = 1_800_100_000_000L,
        artPath = null,
    )

    @Test
    fun `an episode payload round-trips unchanged`() {
        assertEquals(episode, NotificationPayloadCodec.decode(NotificationPayloadCodec.encode(episode)))
    }

    @Test
    fun `a movie payload round-trips unchanged, with no art path`() {
        assertEquals(movie, NotificationPayloadCodec.decode(NotificationPayloadCodec.encode(movie)))
    }

    @Test
    fun `the test payload round-trips unchanged`() {
        assertEquals(
            EventPayload.Test,
            NotificationPayloadCodec.decode(NotificationPayloadCodec.encode(EventPayload.Test)),
        )
    }

    @Test
    fun `garbage rows decode to null instead of a guess`() {
        assertNull(NotificationPayloadCodec.decode(""))
        assertNull(NotificationPayloadCodec.decode("not json"))
        assertNull(NotificationPayloadCodec.decode("{}"))
    }

    @Test
    fun `a payload type this build does not know decodes to null`() {
        // Rows written by the removed notification centre carry types like this one.
        val legacy = NotificationPayloadCodec.encode(episode)
            .replaceFirst(Regex("\"type\"\\s*:\\s*\"[^\"]*\""), "\"type\":\"legacy_removed\"")

        assertNull(NotificationPayloadCodec.decode(legacy))
    }

    @Test
    fun `an unknown field in a stored payload is ignored, not fatal`() {
        val withFutureField = NotificationPayloadCodec.encode(episode)
            .replaceFirst("{", "{\"a_field_from_a_newer_build\":123,")

        assertEquals(episode, NotificationPayloadCodec.decode(withFutureField))
    }
}
