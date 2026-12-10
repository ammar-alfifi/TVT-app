package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * D5: the absolute number is a display projection over the spine counts — never stored.
 * One Piece shape: season 0 specials excluded, season 1 has 61, season 21 is the long one.
 */
class AbsoluteNumberingTest {

    private fun season(number: Int, count: Int) = SeasonSummary(
        seasonNumber = number,
        name = null,
        overview = null,
        posterPath = null,
        airDate = null,
        episodeCount = count,
    )

    private val seasons = listOf(
        season(0, 39),
        season(1, 61),
        season(2, 16),
        season(21, 197),
    )

    @Test
    fun `absolute adds the earlier spine counts to the position`() {
        assertThat(absoluteEpisodeNumber(seasons, 1, 1)).isEqualTo(1)
        assertThat(absoluteEpisodeNumber(seasons, 1, 61)).isEqualTo(61)
        assertThat(absoluteEpisodeNumber(seasons, 2, 1)).isEqualTo(62)
        assertThat(absoluteEpisodeNumber(seasons, 2, 16)).isEqualTo(77)
        assertThat(absoluteEpisodeNumber(seasons, 21, 1)).isEqualTo(78)
        assertThat(absoluteEpisodeNumber(seasons, 21, 197)).isEqualTo(274)
    }

    @Test
    fun `specials have no absolute number and unknown episodes return null`() {
        assertThat(absoluteEpisodeNumber(seasons, 0, 1)).isNull()
        assertThat(absoluteEpisodeNumber(seasons, 1, 62)).isNull()
        assertThat(absoluteEpisodeNumber(seasons, 3, 1)).isNull()
    }

    @Test
    fun `mixed numbering spaces never manufacture an absolute`() {
        // One Piece shape: season 1 sealed with IMDb's absolute 1..1180, season 23 listed
        // by TMDB from 1156. Summing sizes would print «#2275» for S23E1156; instead the
        // projection collapses to the episode's own number (suffix suppressed) and the
        // inverse refuses to land anywhere.
        val mixed = listOf(
            SeasonSummary(
                seasonNumber = 1,
                name = null,
                overview = null,
                posterPath = null,
                airDate = null,
                episodeCount = 1180,
                numbers = (1..1180).toList(),
            ),
            SeasonSummary(
                seasonNumber = 2,
                name = null,
                overview = null,
                posterPath = null,
                airDate = null,
                episodeCount = 16,
                numbers = (1..16).toList(),
            ),
            SeasonSummary(
                seasonNumber = 23,
                name = null,
                overview = null,
                posterPath = null,
                airDate = null,
                episodeCount = 25,
                numbers = (1156..1180).toList(),
            ),
        )

        assertThat(absoluteEpisodeNumber(mixed, 23, 1156)).isEqualTo(1156)
        assertThat(absoluteEpisodeNumber(mixed, 2, 1)).isEqualTo(1)
        assertThat(absoluteEpisodeNumber(mixed, 1, 61)).isEqualTo(61)
        assertThat(seasonEpisodeForAbsolute(mixed, 1156)).isNull()
    }

    @Test
    fun `jump by absolute lands back on the same season and episode`() {
        assertThat(seasonEpisodeForAbsolute(seasons, 61)).isEqualTo(1 to 61)
        assertThat(seasonEpisodeForAbsolute(seasons, 62)).isEqualTo(2 to 1)
        assertThat(seasonEpisodeForAbsolute(seasons, 274)).isEqualTo(21 to 197)
        assertThat(seasonEpisodeForAbsolute(seasons, 275)).isNull()
        assertThat(seasonEpisodeForAbsolute(seasons, 0)).isNull()
    }
}
