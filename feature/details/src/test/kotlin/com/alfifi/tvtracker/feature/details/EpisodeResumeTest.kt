package com.alfifi.tvtracker.feature.details

import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The next-up card is read while the screen scrolls, so its cost has to be linear in the episodes
 * it looks at, and it must never offer an episode that has not aired. Both are locked here.
 */
class EpisodeResumeTest {

    private val now = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC).millis()

    @Test
    fun `the air-date index is built once, not searched per episode`() {
        val episodes = CountingList(
            (1..EPISODE_COUNT).map { number ->
                episode(number, airDate = if (number == EPISODE_COUNT) "2020-01-01" else null)
            },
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
            now = now,
            zone = ZoneId.of("UTC"),
        )

        assertThat(next?.episodeNumber).isEqualTo(EPISODE_COUNT)
        // A per-episode linear search would read the list ~EPISODE_COUNT² times; indexing it costs
        // one pass plus the name lookup.
        assertThat(episodes.reads).isAtMost(EPISODE_COUNT * 2)
    }

    @Test
    fun `an announced episode is not the next one once its season is loaded`() {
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
            now = now,
            zone = ZoneId.of("UTC"),
        )

        // The hole is episode 2, and it has not aired: there is nothing to offer yet.
        assertThat(next).isNull()
    }

    @Test
    fun `the hole is offered again when the season it belongs to is loaded`() {
        // Before the season loads there are no air dates, and «undated» must stay a real episode.
        val beforeLoad = EpisodeResume.nextUp(
            seasons = listOf(summary(1, 2)),
            states = mapOf(1 to mapOf(1 to watched(1))),
            now = now,
            zone = ZoneId.of("UTC"),
        )
        assertThat(beforeLoad?.episodeNumber).isEqualTo(2)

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
            now = now,
            zone = ZoneId.of("UTC"),
        )
        assertThat(afterLoad?.episodeNumber).isEqualTo(2)
        assertThat(afterLoad?.episodeName).isEqualTo("Episode 2")
    }

    private fun watched(number: Int) = EpisodeWatchState(
        seasonNumber = 1,
        episodeNumber = number,
        isWatched = true,
        userRating = null,
    )

    private fun summary(number: Int, episodes: Int) = SeasonSummary(
        seasonNumber = number,
        name = null,
        overview = null,
        posterPath = null,
        airDate = null,
        episodeCount = episodes,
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
