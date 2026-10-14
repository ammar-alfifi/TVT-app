package com.alfifi.tvtracker.core.domain.notification

import com.alfifi.tvtracker.core.domain.model.DiscoverSnapshot
import com.alfifi.tvtracker.core.domain.model.NotificationCandidate
import com.alfifi.tvtracker.core.domain.model.NotificationPriority
import com.alfifi.tvtracker.core.domain.model.NotificationType

/**
 * Body copy for the discovery-driven notifications: trending in Saudi Arabia, personalised
 * recommendations, the daily discovery, favourite-people works and passive-watched seasons.
 */
object DiscoveryNotificationBodies {

    /** `trending_tv_sa_{id}_{day}`. */
    fun trendingShow(item: DiscoverSnapshot, dayKey: String): NotificationCandidate = candidate(
        key = "trending_tv_sa_${item.mediaId}_$dayKey",
        type = NotificationType.TRENDING,
        title = NotificationTitles.TRENDING_SHOW,
        bodies = listOf(
            "مسلسل \"${item.title}\" يحقق رواجاً كبيراً في المملكة اليوم. لا يفوتك!",
        ),
        item = item,
    )

    /** `trending_movie_sa_{id}_{day}`. */
    fun trendingMovie(item: DiscoverSnapshot, dayKey: String): NotificationCandidate = candidate(
        key = "trending_movie_sa_${item.mediaId}_$dayKey",
        type = NotificationType.TRENDING,
        title = NotificationTitles.TRENDING_MOVIE,
        bodies = listOf(
            "فيلم \"${item.title}\" يتصدر قوائم المشاهدة في المملكة حالياً. هل شاهدته؟",
        ),
        item = item,
    )

    /** `smart_recommend_{baseId}_{recommendedId}`. */
    fun recommendation(
        baseId: Long,
        item: DiscoverSnapshot,
    ): NotificationCandidate = candidate(
        key = "smart_recommend_${baseId}_${item.mediaId}",
        type = NotificationType.RECOMMENDATION,
        title = NotificationTitles.RECOMMENDATION,
        bodies = listOf(
            "بناءً على اهتماماتك، ننصحك بتجربة استكشاف \"${item.title}\".",
        ),
        item = item,
    )

    /** `discovery_{day}`. */
    fun dailyDiscovery(item: DiscoverSnapshot, dayKey: String): NotificationCandidate = candidate(
        key = "discovery_$dayKey",
        type = NotificationType.DAILY_DISCOVERY,
        title = NotificationTitles.DAILY_DISCOVERY,
        bodies = listOf(
            "ما رأيك في استكشاف \"${item.title}\" اليوم؟",
        ),
        item = item,
    )

    /** `person_work_{personId}_{workId}`. */
    fun personWork(
        personId: Long,
        personName: String,
        item: DiscoverSnapshot,
    ): NotificationCandidate = candidate(
        key = "person_work_${personId}_${item.mediaId}",
        type = NotificationType.FAVORITE_PEOPLE,
        title = NotificationTitles.personWork(personName),
        bodies = listOf(
            "يشارك $personName في عمل جديد بعنوان \"${item.title}\".",
        ),
        item = item,
    )

    /** `passive_new_season_{id}_{seasons}` — low priority, never shown as a banner. */
    fun passiveNewSeason(
        showId: Long,
        showName: String,
        seasonNumber: Int,
        posterPath: String?,
    ): NotificationCandidate = candidate(
        key = "passive_new_season_${showId}_$seasonNumber",
        type = NotificationType.PASSIVE_WATCHED,
        title = NotificationTitles.PASSIVE_SEASON,
        bodies = listOf(
            "الموسم $seasonNumber من \"$showName\" أصبح متاحاً الآن.",
        ),
        item = DiscoverSnapshot(
            mediaId = showId,
            mediaType = "tv",
            title = showName,
            posterPath = posterPath,
        ),
    ).copy(priority = NotificationPriority.LOW)

    @Suppress("LongParameterList") // a thin constructor wrapper for the builders above.
    private fun candidate(
        key: String,
        type: NotificationType,
        title: String,
        bodies: List<String>,
        item: DiscoverSnapshot,
    ): NotificationCandidate = NotificationCandidate(
        dedupKey = key,
        type = type,
        title = title,
        body = NotificationRules.pickTemplate(bodies, key),
        mediaId = item.mediaId,
        mediaType = item.mediaType,
        posterPath = item.posterPath,
    )
}
