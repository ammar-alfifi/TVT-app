package com.alfifi.tvtracker.core.domain.notification

import com.alfifi.tvtracker.core.domain.model.DiscoverSnapshot
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import com.alfifi.tvtracker.core.domain.model.NotificationType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NotificationBodiesTest {

    @Test
    fun `season and episode keys keep the web identity`() {
        assertThat(EpisodeNotificationBodies.releasedSeason(subscription, 2).dedupKey)
            .isEqualTo("new_season_1396_2")
        assertThat(EpisodeNotificationBodies.announcedSeason(subscription, 2, "2027-01-01").dedupKey)
            .isEqualTo("new_season_announced_1396_2")
        assertThat(EpisodeNotificationBodies.seasonComplete(subscription, 2, "").dedupKey)
            .isEqualTo("complete_1396_S2")
        assertThat(EpisodeNotificationBodies.newEpisode(subscription, 2, 10, "").dedupKey)
            .isEqualTo("new_episodes_1396_S2E10")
        assertThat(EpisodeNotificationBodies.statusChange(subscription, "Ended").dedupKey)
            .isEqualTo("status_change_1396_Ended")
    }

    @Test
    fun `episode notifications carry the show identity`() {
        val candidate = EpisodeNotificationBodies.newEpisode(subscription, 2, 10, "\nالموعد: x")

        assertThat(candidate.type).isEqualTo(NotificationType.NEW_EPISODES)
        assertThat(candidate.mediaId).isEqualTo(1396L)
        assertThat(candidate.mediaType).isEqualTo("tv")
        assertThat(candidate.posterPath).isEqualTo("/poster.jpg")
        assertThat(candidate.body).contains("الموعد: x")
    }

    @Test
    fun `countdowns inside six hours are high priority`() {
        val soon = EpisodeNotificationBodies.countdown(subscription, episode, 6, "5 ساعات", "")
        val later = EpisodeNotificationBodies.countdown(subscription, episode, 24, "يوم واحد", "")

        assertThat(soon.priority.raw).isEqualTo("high")
        assertThat(later.priority.raw).isEqualTo("normal")
        assertThat(soon.dedupKey).isEqualTo("countdown_1396_S2E11_6h")
    }

    @Test
    fun `discovery keys follow the web`() {
        assertThat(DiscoveryNotificationBodies.trendingShow(item, "2026-10-14").dedupKey)
            .isEqualTo("trending_tv_sa_100_2026-10-14")
        assertThat(DiscoveryNotificationBodies.trendingMovie(item, "2026-10-14").dedupKey)
            .isEqualTo("trending_movie_sa_100_2026-10-14")
        assertThat(DiscoveryNotificationBodies.recommendation(baseId = 7, item = item).dedupKey)
            .isEqualTo("smart_recommend_7_100")
        assertThat(DiscoveryNotificationBodies.dailyDiscovery(item, "2026-10-14").dedupKey)
            .isEqualTo("discovery_2026-10-14")
        assertThat(DiscoveryNotificationBodies.personWork(31, "Actor", item).dedupKey)
            .isEqualTo("person_work_31_100")
        assertThat(DiscoveryNotificationBodies.passiveNewSeason(5, "Show", 3, null).dedupKey)
            .isEqualTo("passive_new_season_5_3")
    }

    @Test
    fun `passive alerts are low priority`() {
        val candidate = DiscoveryNotificationBodies.passiveNewSeason(5, "Show", 3, null)

        assertThat(candidate.priority.raw).isEqualTo("low")
        assertThat(candidate.type).isEqualTo(NotificationType.PASSIVE_WATCHED)
    }

    @Test
    fun `person alerts name the person in the title`() {
        val candidate = DiscoveryNotificationBodies.personWork(31, "Tom Hanks", item)

        assertThat(candidate.title).contains("Tom Hanks")
        assertThat(candidate.type).isEqualTo(NotificationType.FAVORITE_PEOPLE)
    }

    private val subscription = NotificationSubscription(
        mediaId = 1396L,
        mediaType = "tv",
        title = "Breaking Bad",
        posterPath = "/poster.jpg",
        lastKnownSeason = 2,
        lastKnownEpisode = "S2E10",
        lastAnnouncedSeason = 2,
        createdAt = 0L,
    )

    private val episode = com.alfifi.tvtracker.core.domain.model.EpisodeSnapshot(
        season = 2,
        number = 11,
        airDate = "2026-10-15",
    )

    private val item = DiscoverSnapshot(
        mediaId = 100L,
        mediaType = "tv",
        title = "Show",
        posterPath = "/p.jpg",
    )
}
