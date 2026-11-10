package com.alfifi.tvtracker.core.domain.notification

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class NotificationRulesTest {

    private val zone = ZoneOffset.UTC
    private val now = Instant.parse("2026-10-24T20:00:00Z").toEpochMilli()

    private val subscription = NotificationSubscription(
        mediaId = 42,
        mediaType = "tv",
        title = "Show",
        posterPath = "/poster.jpg",
        createdAt = now,
        primed = true,
        lastSeenSeason = 1,
        lastSeenEpisode = 2,
    )

    @Test
    fun `first scan primes the baseline without notifying`() {
        val result = evaluate(
            subscription = subscription.copy(primed = false, lastSeenSeason = null, lastSeenEpisode = null),
            show = show(last = episode(1, 5)),
        )

        assertThat(result.drafts).isEmpty()
        assertThat(result.subscription.primed).isTrue()
        assertThat(result.subscription.lastSeenSeason).isEqualTo(1)
        assertThat(result.subscription.lastSeenEpisode).isEqualTo(5)
    }

    @Test
    fun `a new episode produces one draft and advances the baseline`() {
        val result = evaluate(show = show(last = episode(1, 3)))

        assertThat(result.drafts).hasSize(1)
        val draft = result.drafts.single()
        assertThat(draft.kind).isEqualTo(NotificationKind.NEW_EPISODE)
        assertThat(draft.eventKey).isEqualTo("episode_42_S1E3")
        assertThat(draft.episode?.number).isEqualTo(3)
        assertThat(result.subscription.lastSeenEpisode).isEqualTo(3)
    }

    @Test
    fun `an episode the user already watched is not announced`() {
        val evaluated = evaluate(show = show(last = episode(1, 3)))

        val result = NotificationRules.skipWatched(evaluated, watched = listOf(1 to 3))

        assertThat(evaluated.drafts).hasSize(1)
        assertThat(result.drafts).isEmpty()
        // The baseline moved with the viewing, so the next scan stays quiet too.
        assertThat(result.subscription.lastSeenEpisode).isEqualTo(3)
    }

    @Test
    fun `a watched episode older than the baseline leaves the next episode's news alone`() {
        val evaluated = evaluate(show = show(last = episode(1, 5)))

        val result = NotificationRules.skipWatched(evaluated, watched = listOf(1 to 2))

        assertThat(result.drafts).hasSize(1)
        assertThat(result.subscription.lastSeenEpisode).isEqualTo(5)
    }

    @Test
    fun `the same episode is not announced again`() {
        val result = evaluate(
            subscription = subscription.copy(lastSeenEpisode = 3),
            show = show(last = episode(1, 3)),
        )

        assertThat(result.drafts).isEmpty()
    }

    @Test
    fun `the first episode of a higher season is a season premiere`() {
        val result = evaluate(
            show = show(
                last = episode(2, 1),
                seasons = listOf(
                    SeasonSnapshot(1, "2025-01-01", 8),
                    SeasonSnapshot(2, "2026-10-24", 8),
                ),
            ),
        )

        val draft = result.drafts.single()
        assertThat(draft.kind).isEqualTo(NotificationKind.SEASON_PREMIERE)
        assertThat(draft.priority).isEqualTo(NotificationPriority.HIGH)
    }

    @Test
    fun `an upcoming episode inside the window is announced once`() {
        val airAt = now + 2 * 60 * 60 * 1000L
        val result = evaluate(
            show = show(
                last = episode(1, 2),
                next = episode(1, 3, airAt),
            ),
        )

        val draft = result.drafts.single()
        assertThat(draft.kind).isEqualTo(NotificationKind.UPCOMING_EPISODE)
        assertThat(draft.priority).isEqualTo(NotificationPriority.HIGH)
        assertThat(draft.eventKey).isEqualTo("upcoming_42_S1E3")
    }

    @Test
    fun `an episode far in the future is not announced yet`() {
        val airAt = now + 3 * 24 * 60 * 60 * 1000L
        val result = evaluate(
            show = show(last = episode(1, 2), next = episode(1, 3, airAt)),
        )

        assertThat(result.drafts).isEmpty()
        assertThat(result.subscription.nextAirAt).isEqualTo(airAt)
    }

    @Test
    fun `an announced future season is reported when there is no next episode`() {
        val result = evaluate(
            show = show(
                last = episode(1, 8),
                seasons = listOf(
                    SeasonSnapshot(1, "2025-01-01", 8),
                    SeasonSnapshot(2, "2027-03-01", 8),
                ),
            ),
        )

        val draft = result.drafts.single { it.kind == NotificationKind.SEASON_ANNOUNCED }
        assertThat(draft.eventKey).isEqualTo("season_announced_42_2")
    }

    @Test
    fun `turning episode alerts off advances state without a draft`() {
        val result = evaluate(
            subscription = subscription.copy(notifyEpisodes = false),
            show = show(last = episode(1, 4)),
        )

        assertThat(result.drafts).isEmpty()
        assertThat(result.subscription.lastSeenEpisode).isEqualTo(4)
    }

    @Test
    fun `a season premiere still arrives as an episode when premieres are off`() {
        val result = evaluate(
            subscription = subscription.copy(notifyPremieres = false),
            show = show(last = episode(2, 1), seasons = listOf(SeasonSnapshot(2, "2026-10-24", 8))),
        )

        assertThat(result.drafts.single().kind).isEqualTo(NotificationKind.NEW_EPISODE)
    }

    @Test
    fun `episode ordering compares season before episode`() {
        assertThat(NotificationRules.isAfter(2, 1, 1, 10)).isTrue()
        assertThat(NotificationRules.isAfter(1, 10, 2, 1)).isFalse()
        assertThat(NotificationRules.isAfter(1, 3, 1, 3)).isFalse()
        assertThat(NotificationRules.isAfter(1, 1, null, null)).isTrue()
    }

    @Test
    fun `quiet hours wrap midnight`() {
        val quiet = NotificationQuietHours(enabled = true, startMinute = 22 * 60, endMinute = 8 * 60)

        assertThat(quiet.contains(23 * 60)).isTrue()
        assertThat(quiet.contains(7 * 60)).isTrue()
        assertThat(quiet.contains(8 * 60)).isFalse()
        assertThat(quiet.contains(12 * 60)).isFalse()
    }

    private fun evaluate(
        subscription: NotificationSubscription = this.subscription,
        show: ShowSnapshot,
    ): ShowEvaluation = NotificationRules.evaluateShow(
        subscription = subscription,
        show = show,
        now = now,
        zone = zone,
        text = FakeText,
    )

    private fun show(
        last: EpisodeSnapshot?,
        next: EpisodeSnapshot? = null,
        seasons: List<SeasonSnapshot> = listOf(SeasonSnapshot(1, "2025-01-01", 8)),
    ): ShowSnapshot = ShowSnapshot(
        title = "Show",
        posterPath = "/poster.jpg",
        seasonCount = seasons.size,
        seasons = seasons,
        lastAired = last,
        next = next,
    )

    private fun episode(season: Int, number: Int, airAt: Long? = null): EpisodeSnapshot =
        EpisodeSnapshot(
            id = season * 100L + number,
            title = "Episode",
            season = season,
            number = number,
            airDate = airAt?.let { Instant.ofEpochMilli(it).toString() }
                ?: LocalDate.of(2026, 10, 1).toString(),
        )
}

private object FakeText : NotificationText {
    override fun title(kind: NotificationKind): String = kind.raw
    override fun episode(showTitle: String, season: Int, episode: Int, seasonPremiere: Boolean) =
        "episode"

    override fun announcedSeason(showTitle: String, season: Int, airAt: Long) = "announced"
    override fun upcomingEpisode(showTitle: String, season: Int, episode: Int, airAt: Long) = "upcoming"
    override fun backlog(showTitle: String, season: Int, episode: Int) = "backlog"
    override fun favoriteWork(personName: String, workTitle: String) = "work"
    override fun achievement(badgeId: String, tier: String) = "badge"
    override fun weeklyDigest(episodesWatched: Int, moviesWatched: Int) = "digest"
    override fun test() = "test"
}
