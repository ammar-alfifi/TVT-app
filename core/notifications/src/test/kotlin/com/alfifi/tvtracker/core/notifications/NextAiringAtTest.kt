package com.alfifi.tvtracker.core.notifications

import com.alfifi.tvtracker.core.domain.notification.NotificationSubscription
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The one-time airing job must point at the soonest show still ahead, not at a stale one. */
class NextAiringAtTest {

    private val now = 1_700_000_000_000L

    @Test
    fun `the closest future airing wins over past and absent ones`() {
        val subscriptions = listOf(
            subscription(id = 1, nextAirAt = now - 1_000L),
            subscription(id = 2, nextAirAt = null),
            subscription(id = 3, nextAirAt = now + 5_000L),
            subscription(id = 4, nextAirAt = now + 2_000L),
        )

        assertThat(nextAiringAt(subscriptions, now)).isEqualTo(now + 2_000L)
    }

    @Test
    fun `only past or absent airings give no next airing`() {
        val subscriptions = listOf(
            subscription(id = 1, nextAirAt = now - 1L),
            subscription(id = 2, nextAirAt = null),
            subscription(id = 3, nextAirAt = now - 5_000L),
        )

        assertThat(nextAiringAt(subscriptions, now)).isNull()
    }

    private fun subscription(id: Long, nextAirAt: Long?): NotificationSubscription =
        NotificationSubscription(
            mediaId = id,
            mediaType = "tv",
            title = "title-$id",
            posterPath = null,
            createdAt = now - (id + 1) * 1_000L,
            nextAirAt = nextAirAt,
        )
}
