package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The next-up card is read while the screen scrolls, so its cost has to be linear in the episodes
 * it looks at, and it must offer every hole the user can still fill — an announced episode is a
 * row they can record, so it is a hole. Both are locked here.
 */
class EpisodeResumeTest {

    @Test
    fun `the loaded season is read once, not searched per candidate hole`() {
        val episodes = CountingList(
            (1..EPISODE_COUNT).map { number -> episode(number, airDate = null) },
        )
        val loaded = mapOf(
            1 to SeasonDetails(
                seasonNumber = 1,
                name = null,
                overview = null,
                posterPath = null,
                episodes = episodes,
            ),
        )
        // Everything up to the last episode is watched: the answer is the last one, so the whole
        // season is walked in both directions.
        val states = mapOf(
            1 to (1 until EPISODE_COUNT).associateWith { watched(it) },
        )

        val next = EpisodeResume.nextUp(
            seasons = listOf(summary(1, EPISODE_COUNT)),
            states = states,
            loadedEpisodes = loaded,
        )

        assertThat(next?.episodeNumber).isEqualTo(EPISODE_COUNT)
        // A per-hole linear search would read the list ~EPISODE_COUNT² times; the name lookup is
        // one pass over the season.
        assertThat(episodes.reads).isAtMost(EPISODE_COUNT)
    }

    @Test
    fun `an announced episode is still the next one once its season is loaded`() {
        val seasons = listOf(summary(1, 2))
        val announced = mapOf(
            1 to SeasonDetails(
                seasonNumber = 1,
                name = null,
                overview = null,
                posterPath = null,
                episodes = listOf(episode(1, airDate = null), episode(2, airDate = FUTURE_AIR_DATE)),
            ),
        )

        val next = EpisodeResume.nextUp(
            seasons = seasons,
            states = mapOf(1 to mapOf(1 to watched(1))),
            loadedEpisodes = announced,
        )

        // The hole is episode 2, and its air date is a display fact: the row says «لم تُعرض بعد»
        // while the card still offers it, so a tap can record it.
        assertThat(next?.episodeNumber).isEqualTo(2)
        assertThat(next?.episodeName).isEqualTo("Episode 2")
    }

    @Test
    fun `the hole is offered before its season loads and named after it`() {
        // A season nobody opened has no episodes loaded: the number is still answerable.
        val beforeLoad = EpisodeResume.nextUp(
            seasons = listOf(summary(1, 2)),
            states = mapOf(1 to mapOf(1 to watched(1))),
        )
        assertThat(beforeLoad?.episodeNumber).isEqualTo(2)
        assertThat(beforeLoad?.episodeName).isNull()

        val loaded = mapOf(
            1 to SeasonDetails(
                seasonNumber = 1,
                name = null,
                overview = null,
                posterPath = null,
                episodes = listOf(episode(1, airDate = null), episode(2, airDate = "2020-01-01")),
            ),
        )
        val afterLoad = EpisodeResume.nextUp(
            seasons = listOf(summary(1, 2)),
            states = mapOf(1 to mapOf(1 to watched(1))),
            loadedEpisodes = loaded,
        )
        assertThat(afterLoad?.episodeNumber).isEqualTo(2)
        assertThat(afterLoad?.episodeName).isEqualTo("Episode 2")
    }

    @Test
    fun `a season with no hole left is skipped whatever its air dates say`() {
        val loaded = mapOf(
            1 to SeasonDetails(
                seasonNumber = 1,
                name = null,
                overview = null,
                posterPath = null,
                episodes = listOf(episode(1, airDate = FUTURE_AIR_DATE), episode(2, airDate = null)),
            ),
        )

        val next = EpisodeResume.nextUp(
            seasons = listOf(summary(1, 2), summary(2, 1)),
            states = mapOf(
                1 to mapOf(1 to watched(1), 2 to watched(2)),
                2 to mapOf(1 to watched(1)),
            ),
            loadedEpisodes = loaded,
        )

        // Season 1 is done, announced episodes included; season 2 has no hole either.
        assertThat(next).isNull()
    }

    private fun watched(number: Int) = EpisodeWatchState(
        seasonNumber = 1,
        episodeNumber = number,
        isWatched = true,
        userRating = null,
    )

    @Test
    fun `a loaded offset season resumes at its real first hole, not the invented dense one`() {
        // One Piece shape: the summary carries no spine yet (dense 1..25 fallback) while the
        // loaded season's real numbers start at 1156. Resuming must answer 1156, not 1.
        val unsealed = SeasonSummary(
            seasonNumber = 23,
            name = null,
            overview = null,
            posterPath = null,
            airDate = null,
            episodeCount = 25,
            numbers = emptyList(),
        )
        val loaded = mapOf(
            23 to SeasonDetails(
                seasonNumber = 23,
                name = null,
                overview = null,
                posterPath = null,
                episodes = (1156..1180).map { number ->
                    EpisodeItem(
                        episodeId = number.toLong(),
                        seasonNumber = 23,
                        episodeNumber = number,
                        name = "Episode $number",
                        overview = null,
                        stillPath = null,
                        airDate = null,
                        runtime = null,
                    )
                },
                numbers = (1156..1180).toList(),
            ),
        )
        val states = mapOf(23 to (1156..1158).associateWith { watched(it) })

        val next = EpisodeResume.nextUp(listOf(unsealed), states, loaded)

        assertThat(next?.seasonNumber).isEqualTo(23)
        assertThat(next?.episodeNumber).isEqualTo(1159)
        assertThat(next?.episodeName).isEqualTo("Episode 1159")
    }

    private fun summary(number: Int, episodes: Int) = SeasonSummary(
        seasonNumber = number,
        name = null,
        overview = null,
        posterPath = null,
        airDate = null,
        episodeCount = episodes,
        numbers = (1..episodes).toList(),
    )

    private fun episode(number: Int, airDate: String?) = EpisodeItem(
        episodeId = number.toLong(),
        seasonNumber = 1,
        episodeNumber = number,
        name = "Episode $number",
        overview = null,
        stillPath = null,
        airDate = airDate,
        runtime = null,
    )

    private companion object {
        const val EPISODE_COUNT = 40
        const val FUTURE_AIR_DATE = "2030-01-01"
    }
}

/** Counts how often the season's episode list was read. */
private class CountingList<T>(private val items: List<T>) : AbstractList<T>() {

    var reads = 0
        private set

    override val size: Int get() = items.size

    override fun get(index: Int): T {
        reads++
        return items[index]
    }
}
