package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.database.dao.SpineCompletionRow
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/**
 * «Completed seasons» is judged over the sealed spine's **aired** episodes only.
 *
 * The three cases the old `HAVING watched = COUNT(*)` got wrong:
 * - an episode ticked before it airs must not complete the season early, and must complete it
 *   once it has aired;
 * - a future episode the user has not watched must not hold a season hostage today;
 * - a season with no aired episode is not «complete» by vacuous truth.
 */
class SeasonCompletionTest {

    private val zone = ZoneOffset.UTC
    private val now = Instant.parse("2026-01-10T12:00:00Z").toEpochMilli()

    private fun row(season: Int, episode: Int, watched: Boolean, airDate: String? = null) =
        SpineCompletionRow(
            showId = 7,
            mediaType = "tv",
            season = season,
            episode = episode,
            airDate = airDate,
            isWatched = watched,
        )

    @Test
    fun `a watched episode does not complete its season before it airs`() {
        val future = listOf(row(1, 1, watched = true, airDate = "2999-01-01"))

        assertThat(future.completedSeasonsCount(now, zone)).isEqualTo(0)
        // Same rows, the date now in the past: the season is complete.
        val aired = listOf(row(1, 1, watched = true, airDate = "2000-01-01"))
        assertThat(aired.completedSeasonsCount(now, zone)).isEqualTo(1)
    }

    @Test
    fun `an unwatched future episode does not block an otherwise complete season`() {
        val rows = listOf(
            row(1, 1, watched = true, airDate = "2020-01-01"),
            row(1, 2, watched = false, airDate = "2999-01-01"),
        )

        assertThat(rows.completedSeasonsCount(now, zone)).isEqualTo(1)
    }

    @Test
    fun `one unwatched aired episode keeps the season incomplete`() {
        val rows = listOf(
            row(1, 1, watched = true, airDate = "2020-01-01"),
            row(1, 2, watched = false, airDate = "2020-01-02"),
        )

        assertThat(rows.completedSeasonsCount(now, zone)).isEqualTo(0)
    }

    @Test
    fun `a season with nothing aired is not complete`() {
        val rows = listOf(row(1, 1, watched = true, airDate = "2999-01-01"))

        assertThat(rows.completedSeasonsCount(now, zone)).isEqualTo(0)
    }

    @Test
    fun `seasons are counted apart and an orphan row outside the spine is not here at all`() {
        // The spine query never returns a row outside episode_numbers; a watched orphan is still
        // counted by the watched counters, which read `episodes` and are untouched.
        val rows = listOf(
            row(1, 1, watched = true),
            row(2, 1, watched = true),
            row(2, 2, watched = false),
        )

        assertThat(rows.completedSeasonsCount(now, zone)).isEqualTo(1)
    }
}
