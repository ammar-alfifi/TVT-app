package com.alfifi.tvtracker.feature.library.ui

import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The badge's honesty rule: «التالي» may only name an episode the user can certainly watch —
 * a hole they left under their latest viewing. A sequential next (or the next season's premiere)
 * may not have aired yet, so the card states where the user actually stopped instead.
 */
class NextIsConfirmedHoleTest {

    @Test
    fun `a hole under the latest viewing is a confirmed next`() {
        val show = continueShow(lastSeason = 1, lastEpisode = 5, nextEpisode = 3)

        assertThat(nextIsConfirmedHole(show)).isTrue()
    }

    @Test
    fun `the episode right after the latest viewing is not a promise`() {
        val show = continueShow(lastSeason = 1, lastEpisode = 5, nextEpisode = 6)

        assertThat(nextIsConfirmedHole(show)).isFalse()
    }

    @Test
    fun `the next season's premiere is not a promise`() {
        val show = continueShow(lastSeason = 1, lastEpisode = 5, nextSeason = 2, nextEpisode = 1)

        assertThat(nextIsConfirmedHole(show)).isFalse()
    }

    @Test
    fun `the exact stop is not a promise`() {
        val show = continueShow(lastSeason = 1, lastEpisode = 5)

        assertThat(nextIsConfirmedHole(show)).isFalse()
    }

    private fun continueShow(
        lastSeason: Int,
        lastEpisode: Int,
        nextSeason: Int = lastSeason,
        nextEpisode: Int = lastEpisode,
    ) = ContinueWatchingShow(
        mediaId = 1L,
        title = "Show",
        posterPath = null,
        watchedEpisodes = 1,
        lastSeason = lastSeason,
        lastEpisode = lastEpisode,
        nextSeason = nextSeason,
        nextEpisode = nextEpisode,
    )
}
