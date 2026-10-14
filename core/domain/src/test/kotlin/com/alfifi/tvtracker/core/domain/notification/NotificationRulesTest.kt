package com.alfifi.tvtracker.core.domain.notification

import com.alfifi.tvtracker.core.domain.model.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import com.alfifi.tvtracker.core.domain.model.SeasonSnapshot
import com.alfifi.tvtracker.core.domain.model.ShowSnapshot
import com.alfifi.tvtracker.core.domain.model.SubscriptionCheck
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class NotificationRulesTest {

    // ── Small pure predicates ────────────────────────────────────────────

    @Test
    fun `countdown bucket is the smallest threshold still ahead`() {
        assertThat(NotificationRules.countdownBucket(0.5)).isEqualTo(1)
        assertThat(NotificationRules.countdownBucket(5.0)).isEqualTo(6)
        assertThat(NotificationRules.countdownBucket(11.0)).isEqualTo(12)
        assertThat(NotificationRules.countdownBucket(23.0)).isEqualTo(24)
        assertThat(NotificationRules.countdownBucket(47.0)).isEqualTo(48)
        assertThat(NotificationRules.countdownBucket(71.0)).isEqualTo(72)
        assertThat(NotificationRules.countdownBucket(72.0)).isNull()
        assertThat(NotificationRules.countdownBucket(200.0)).isNull()
    }

    @Test
    fun `time left labels follow the web pluralisation`() {
        assertThat(NotificationRules.timeLeftLabel(0.5)).isEqualTo("أقل من ساعة")
        assertThat(NotificationRules.timeLeftLabel(1.0)).isEqualTo("ساعة واحدة")
        assertThat(NotificationRules.timeLeftLabel(5.0)).isEqualTo("5 ساعات")
        assertThat(NotificationRules.timeLeftLabel(11.0)).isEqualTo("11 ساعة")
        assertThat(NotificationRules.timeLeftLabel(24.0)).isEqualTo("يوم واحد")
        assertThat(NotificationRules.timeLeftLabel(30.0)).isEqualTo("يوم واحد و 6 ساعات")
        assertThat(NotificationRules.timeLeftLabel(48.0)).isEqualTo("يومين")
        assertThat(NotificationRules.timeLeftLabel(72.0)).isEqualTo("3 أيام")
        assertThat(NotificationRules.timeLeftLabel(300.0)).isEqualTo("12 يوم و 12 ساعة")
    }

    @Test
    fun `season completion needs the season's final episode`() {
        assertThat(NotificationRules.isSeasonComplete(episodeNumber = 10, seasonEpisodeCount = 10)).isTrue()
        assertThat(NotificationRules.isSeasonComplete(episodeNumber = 9, seasonEpisodeCount = 10)).isFalse()
        assertThat(NotificationRules.isSeasonComplete(episodeNumber = 1, seasonEpisodeCount = null)).isFalse()
    }

    @Test
    fun `episode code matches the web format`() {
        assertThat(NotificationRules.episodeCode(2, 3)).isEqualTo("S2E3")
    }

    @Test
    fun `status labels are translated, unknown ones pass through`() {
        assertThat(NotificationRules.statusLabel("Ended")).isEqualTo("انتهى عرضه 🏁")
        assertThat(NotificationRules.statusLabel("Returning Series")).isEqualTo("سيعود بموسم جديد 🔄")
        assertThat(NotificationRules.statusLabel("Pilot")).isEqualTo("Pilot")
    }

    @Test
    fun `template choice is stable per seed`() {
        val templates = listOf("a", "b", "c")

        assertThat(NotificationRules.pickTemplate(templates, "key")).isEqualTo(
            NotificationRules.pickTemplate(templates, "key"),
        )
        assertThat(NotificationRules.pickTemplate(templates, "key")).isIn(templates)
    }

    @Test
    fun `high rating threshold follows the personal scale`() {
        assertThat(NotificationRules.isHighRating(rating = 4.0, scale = 5.0)).isTrue()
        assertThat(NotificationRules.isHighRating(rating = 3.9, scale = 5.0)).isFalse()
        assertThat(NotificationRules.isHighRating(rating = 8.0, scale = 10.0)).isTrue()
        assertThat(NotificationRules.isHighRating(rating = 7.9, scale = 10.0)).isFalse()
    }

    @Test
    fun `person work window is exclusive on both ends`() {
        assertThat(NotificationRules.isWithinPersonWindow(-29.0)).isTrue()
        assertThat(NotificationRules.isWithinPersonWindow(-31.0)).isFalse()
        assertThat(NotificationRules.isWithinPersonWindow(89.0)).isTrue()
        assertThat(NotificationRules.isWithinPersonWindow(91.0)).isFalse()
    }

    @Test
    fun `discovery pick stays inside the first ten items`() {
        assertThat(NotificationRules.pickDiscoveryIndex(size = 40, seed = "2026-10-14")).isLessThan(10)
        assertThat(NotificationRules.pickDiscoveryIndex(size = 3, seed = "2026-10-14")).isLessThan(3)
        assertThat(NotificationRules.pickDiscoveryIndex(size = 0, seed = "x")).isEqualTo(0)
    }

    // ── Subscription evaluation ──────────────────────────────────────────

    @Test
    fun `an un-primed subscription only records a baseline`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(subscription = subscription(lastKnownSeason = null), show = show()),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates).isEmpty()
        assertThat(outcome.subscription.lastKnownSeason).isEqualTo(2)
        assertThat(outcome.subscription.lastKnownEpisode).isEqualTo("S2E10")
        assertThat(outcome.subscription.isPrimed).isTrue()
    }

    @Test
    fun `a primed subscription announces a newly released season`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 1, lastKnownEpisode = "S1E10"),
                show = show(),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates.map { it.dedupKey }).contains("new_season_1396_2")
        assertThat(outcome.candidates.map { it.type.raw }).contains("new_season")
        assertThat(outcome.subscription.lastKnownSeason).isEqualTo(2)
    }

    @Test
    fun `a future season is announced rather than released`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 1, lastKnownEpisode = "S1E10"),
                show = show(seasonTwoAirDate = "2027-03-01"),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates.map { it.dedupKey })
            .contains("new_season_announced_1396_2")
        assertThat(outcome.subscription.lastAnnouncedSeason).isEqualTo(2)
        // The season has not aired, so the known season stays where it was.
        assertThat(outcome.subscription.lastKnownSeason).isEqualTo(1)
    }

    @Test
    fun `a season is not announced twice`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(
                    lastKnownSeason = 1,
                    lastAnnouncedSeason = 2,
                    lastKnownEpisode = "S1E10",
                ),
                show = show(seasonTwoAirDate = "2027-03-01"),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates.map { it.dedupKey }).doesNotContain("new_season_announced_1396_2")
    }

    @Test
    fun `a new episode is reported`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 2, lastKnownEpisode = "S2E9"),
                show = show(seasonTwoEpisodes = 12, lastEpisodeNumber = 10),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates.map { it.dedupKey }).contains("new_episodes_1396_S2E10")
        assertThat(outcome.subscription.lastKnownEpisode).isEqualTo("S2E10")
    }

    @Test
    fun `the final episode of a season reports completion`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 2, lastKnownEpisode = "S2E9"),
                show = show(seasonTwoEpisodes = 10),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates.map { it.dedupKey }).contains("complete_1396_S2")
        assertThat(outcome.candidates.map { it.type.raw }).contains("season_complete")
    }

    @Test
    fun `a known episode produces nothing`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 2, lastKnownEpisode = "S2E10"),
                show = show(),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates.map { it.dedupKey }).doesNotContain("new_episodes_1396_S2E10")
    }

    @Test
    fun `disabled episode alerts stay silent`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(
                    lastKnownSeason = 2,
                    lastKnownEpisode = "S2E9",
                    notifyNewEpisodes = false,
                ),
                show = show(),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates).isEmpty()
    }

    @Test
    fun `a released season suppresses the same-run episode alert`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 1, lastKnownEpisode = "S1E10"),
                show = show(),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates.map { it.dedupKey }).contains("new_season_1396_2")
        assertThat(outcome.candidates.map { it.type.raw }).doesNotContain("new_episodes")
    }

    @Test
    fun `an upcoming episode yields one countdown per bucket`() {
        val soon = show(nextEpisodeAirDate = "2026-10-15T09:00:00Z")
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 2, lastKnownEpisode = "S2E10"),
                show = soon,
            ),
            now = NOW,
            zone = ZONE,
        )

        // ~21h away ⇒ the 24h bucket.
        assertThat(outcome.candidates.map { it.dedupKey }).contains("countdown_1396_S2E11_24h")
    }

    @Test
    fun `an episode far in the future yields no countdown`() {
        val outcome = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 2, lastKnownEpisode = "S2E10"),
                show = show(nextEpisodeAirDate = "2027-01-01T00:00:00Z"),
            ),
            now = NOW,
            zone = ZONE,
        )

        assertThat(outcome.candidates.map { it.type.raw }).doesNotContain("countdown")
    }

    @Test
    fun `a status change is reported once`() {
        val changed = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 2, lastKnownEpisode = "S2E10"),
                show = show(status = "Ended"),
            ),
            now = NOW,
            zone = ZONE,
            lastStatus = "Returning Series",
        )
        assertThat(changed.candidates.map { it.type.raw }).contains("new_season")

        val unchanged = NotificationRules.evaluateSubscription(
            check = SubscriptionCheck(
                subscription = subscription(lastKnownSeason = 2, lastKnownEpisode = "S2E10"),
                show = show(status = "Ended"),
            ),
            now = NOW,
            zone = ZONE,
            lastStatus = "Ended",
        )
        assertThat(unchanged.candidates.map { it.dedupKey })
            .doesNotContain("status_change_1396_Ended")
    }

    // ── Fixtures ─────────────────────────────────────────────────────────

    private fun subscription(
        lastKnownSeason: Int?,
        lastKnownEpisode: String? = null,
        lastAnnouncedSeason: Int? = null,
        notifyNewEpisodes: Boolean = true,
    ) = NotificationSubscription(
        mediaId = SHOW_ID,
        mediaType = "tv",
        title = "Breaking Bad",
        posterPath = "/poster.jpg",
        lastKnownSeason = lastKnownSeason,
        lastKnownEpisode = lastKnownEpisode,
        lastAnnouncedSeason = lastAnnouncedSeason,
        notifyNewEpisodes = notifyNewEpisodes,
        createdAt = 0L,
    )

    private fun show(
        seasonTwoAirDate: String = "2026-10-01",
        seasonTwoEpisodes: Int = 10,
        lastEpisodeNumber: Int = seasonTwoEpisodes,
        status: String = "Returning Series",
        nextEpisodeAirDate: String? = null,
    ) = ShowSnapshot(
        title = "Breaking Bad",
        posterPath = "/poster.jpg",
        numberOfSeasons = 2,
        status = status,
        seasons = listOf(
            SeasonSnapshot(seasonNumber = 1, airDate = "2020-01-01", episodeCount = 10),
            SeasonSnapshot(seasonNumber = 2, airDate = seasonTwoAirDate, episodeCount = seasonTwoEpisodes),
        ),
        lastEpisode = EpisodeSnapshot(season = 2, number = lastEpisodeNumber, airDate = "2026-10-10"),
        nextEpisode = nextEpisodeAirDate?.let { EpisodeSnapshot(season = 2, number = 11, airDate = it) },
    )

    private companion object {
        const val SHOW_ID = 1396L
        val ZONE: ZoneId = ZoneId.of("Asia/Riyadh")
        val NOW: Long = Instant.parse("2026-10-14T12:00:00Z").toEpochMilli()
    }
}
