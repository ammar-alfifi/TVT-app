package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.notification.EventPayload
import com.alfifi.tvtracker.core.domain.notification.FollowedTitle
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.PersonCredit
import com.alfifi.tvtracker.core.domain.notification.SeasonSnapshot
import com.alfifi.tvtracker.core.domain.notification.ShowSnapshot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class DetectorsTest {

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-01-10T12:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), zone)

    @Test
    fun `first check is a baseline and later checks announce every missed episode once`(): Unit =
        runBlocking {
            val source = FakeShows(listOf(episode(2, 1, "2026-01-05"), episode(2, 2, "2026-01-08")))
            val detector = ReleaseDetector(source, FakeWatched(emptySet()), clock)
            val follow = follow()

            val first = detector.detect(listOf(follow), emptyMap())
            assertThat(first.candidates).isEmpty()
            assertThat(first.cursors).hasSize(1)

            val cursors = first.cursors.associateBy { it.key }
            source.episodes += episode(2, 3, "2026-01-09")
            val second = detector.detect(listOf(follow), cursors)
            assertThat(second.candidates.map { it.key.value })
                .containsExactly("episode_12_S2E3")
            assertThat(second.candidates.first().kind).isEqualTo(NotificationKind.NEW_EPISODE)

            val third = detector.detect(listOf(follow), second.cursors.associateBy { it.key })
            assertThat(third.candidates).isEmpty()
        }

    @Test
    fun `a watched episode and a season premiere produce one high priority event`(): Unit = runBlocking {
        val source = FakeShows(listOf(episode(2, 4, "2026-01-05")))
        val detector = ReleaseDetector(source, FakeWatched(setOf("S2E4")), clock)
        val follow = follow()
        val baseline = detector.detect(listOf(follow), emptyMap()).cursors.associateBy { it.key }

        source.episodes = listOf(episode(2, 4, "2026-01-05"), episode(3, 1, "2026-01-09"))
        val found = detector.detect(listOf(follow), baseline)
        assertThat(found.candidates).hasSize(1)
        assertThat(found.candidates.first().kind).isEqualTo(NotificationKind.SEASON_PREMIERE)
        assertThat(found.candidates.first().payload).isInstanceOf(EventPayload.Episode::class.java)
    }

    @Test
    fun `people baseline is explicit even with no credits and old credits never announce`(): Unit =
        runBlocking {
            val source = FakePeople(emptyList())
            val detector = PeopleDetector(source, FakeFavoritePeople(), clock)
            val first = detector.detect(emptyMap())
            assertThat(first.candidates).isEmpty()
            assertThat(first.cursors.any { it.key.startsWith("person:") }).isTrue()

            source.credits = emptyList()
            val second = detector.detect(first.cursors.associateBy { it.key })
            assertThat(second.candidates).isEmpty()
        }

    @Test
    fun `only recent credits inside the window are announced, at most three`(): Unit = runBlocking {
        val source = FakePeople(listOf(credit(1, "2025-01-01")))
        val detector = PeopleDetector(source, FakeFavoritePeople(), clock)
        val baseline = detector.detect(emptyMap()).cursors.associateBy { it.key }

        source.credits = listOf(
            credit(1, "2025-01-01"),
            credit(2, "2026-01-01"),
            credit(3, "2026-04-01"),
            credit(4, "2026-06-01"),
            credit(5, "2026-01-02"),
        )
        val found = detector.detect(baseline)
        assertThat(found.candidates.map { it.key.value }).containsExactly(
            "person_work_7_2",
            "person_work_7_3",
            "person_work_7_5",
        )
    }

    private fun follow() = FollowedTitle(
        mediaId = 12,
        mediaType = "tv",
        title = "show",
        posterPath = null,
        createdAt = 0L,
    )

    private fun episode(season: Int, number: Int, airDate: String) = EpisodeSnapshot(
        id = season * 100L + number,
        title = "episode $number",
        season = season,
        number = number,
        airDate = airDate,
    )

    private fun credit(id: Long, releaseDate: String) = PersonCredit(
        id = id,
        title = "work $id",
        mediaType = "tv",
        artPath = null,
        releaseDate = releaseDate,
    )

    private class FakeShows(var episodes: List<EpisodeSnapshot>) : ShowSnapshotSource {
        override suspend fun show(mediaId: Long) = ShowSnapshot(
            title = "show",
            posterPath = null,
            seasonCount = 3,
            seasons = listOf(SeasonSnapshot(2, "2026-01-01", 10), SeasonSnapshot(3, null, 1)),
            lastAired = episodes.maxByOrNull { it.season * 100 + it.number },
            next = null,
        )

        override suspend fun episodes(mediaId: Long, season: Int) = episodes
    }

    private class FakeWatched(private val codes: Set<String>) : WatchedEpisodeSource {
        override suspend fun codes(showId: Long) = codes
    }

    private class FakePeople(var credits: List<PersonCredit>) : PersonCreditsSource {
        override suspend fun credits(personId: Long) = credits
    }

    private class FakeFavoritePeople : com.alfifi.tvtracker.core.database.dao.FavoritePersonDao {
        private val rows = MutableStateFlow(
            listOf(
                com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity(
                    personId = 7,
                    name = "actor",
                    profilePath = null,
                    addedAt = 0L,
                ),
            ),
        )

        override fun observeAll() = rows
        override fun observe(personId: Long) = flowOf(rows.value.firstOrNull())
        override suspend fun upsert(entity: com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity) =
            Unit
        override suspend fun all() = rows.value
        override suspend fun setCheckedWorks(personId: Long, workIds: String) = Unit
        override fun observeCount() = flowOf(rows.value.size)
        override suspend fun remove(personId: Long) = Unit
    }
}
