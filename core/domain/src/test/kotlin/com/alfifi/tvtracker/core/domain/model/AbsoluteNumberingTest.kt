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
    fun `a normal series total is its regular seasons sum`() {
        assertThat(seasons.regularEpisodeTotal()).isEqualTo(274)
    }

    @Test
    fun `a mixed numbering space total uses the highest spine number`() {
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
                numbers = (62..77).toList(),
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

        assertThat(mixed.regularEpisodeTotal()).isEqualTo(1180)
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
    fun `effectiveNumbers is the sealed spine or the dense fallback, computed once`() {
        val sealed = SeasonSummary(
            seasonNumber = 1,
            name = null,
            overview = null,
            posterPath = null,
            airDate = null,
            episodeCount = 99,
            numbers = listOf(5, 9),
        )
        assertThat(sealed.effectiveNumbers).containsExactly(5, 9).inOrder()
        assertThat(sealed.effectiveNumbers).isSameInstanceAs(sealed.effectiveNumbers)

        val denseCases = listOf(
            0 to emptyList<Int>(),
            1 to listOf(1),
            3 to listOf(1, 2, 3),
        )
        for ((count, expected) in denseCases) {
            val unsealed = season(1, count)
            assertThat(unsealed.effectiveNumbers).containsExactlyElementsIn(expected).inOrder()
            assertThat(unsealed.effectiveNumbers).isSameInstanceAs(unsealed.effectiveNumbers)
        }
        assertThat(season(1, -4).effectiveNumbers).isEmpty()
        // The dense fallback is clamped at the sane maximum, as before.
        val clamped = season(1, 20_000).effectiveNumbers
        assertThat(clamped).hasSize(10_000)
        assertThat(clamped.first()).isEqualTo(1)
        assertThat(clamped.last()).isEqualTo(10_000)
    }

    @Test
    fun `effectiveNumbers stays out of equality hash code and copy`() {
        val first = season(1, 3)
        val same = season(1, 3)
        assertThat(first.effectiveNumbers).containsExactly(1, 2, 3).inOrder()
        assertThat(first).isEqualTo(same)
        assertThat(first.hashCode()).isEqualTo(same.hashCode())
        assertThat(first.copy(episodeCount = 2)).isEqualTo(season(1, 2))
        assertThat(first.copy(episodeCount = 2).effectiveNumbers)
            .containsExactly(1, 2).inOrder()
    }

    @Test
    fun `absolute projection matches manual sums for every dense episode and inverts`() {
        var expectedAbsolute = 0
        for (mainSeason in seasons.filter { it.seasonNumber > 0 }) {
            for (episode in 1..mainSeason.episodeCount) {
                expectedAbsolute++
                assertThat(absoluteEpisodeNumber(seasons, mainSeason.seasonNumber, episode))
                    .isEqualTo(expectedAbsolute)
                assertThat(seasonEpisodeForAbsolute(seasons, expectedAbsolute))
                    .isEqualTo(mainSeason.seasonNumber to episode)
            }
        }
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
