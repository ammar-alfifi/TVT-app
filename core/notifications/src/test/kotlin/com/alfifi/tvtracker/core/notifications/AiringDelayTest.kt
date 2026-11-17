package com.alfifi.tvtracker.core.notifications

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** WorkManager rejects a negative initial delay, which would drop the one-time airing job. */
class AiringDelayTest {

    private val now = 1_700_000_000_000L

    @Test
    fun `a date beyond the grace keeps the whole delay`() {
        val next = now + AIRING_GRACE_MILLIS + 1_000L

        assertThat(airingDelay(next, now)).isEqualTo(next - now + AIRING_GRACE_MILLIS)
    }

    @Test
    fun `a date at now yields the grace`() {
        assertThat(airingDelay(now, now)).isEqualTo(AIRING_GRACE_MILLIS)
    }

    @Test
    fun `a date older than the grace clamps to zero, never negative`() {
        val insideGrace = now + AIRING_GRACE_MILLIS / 2
        val justTooOld = now - AIRING_GRACE_MILLIS - 1L
        val alreadyPast = now - AIRING_GRACE_MILLIS * 2

        // The grace is added, so even a near-future date keeps a positive delay.
        assertThat(airingDelay(insideGrace, now)).isEqualTo(insideGrace - now + AIRING_GRACE_MILLIS)
        assertThat(airingDelay(justTooOld, now)).isEqualTo(0L)
        assertThat(airingDelay(alreadyPast, now)).isEqualTo(0L)
        assertThat(airingDelay(alreadyPast, now)).isAtLeast(0L)
    }
}
