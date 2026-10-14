package com.alfifi.tvtracker.core.domain.notification

import com.alfifi.tvtracker.core.domain.model.EpisodeSnapshot
import com.alfifi.tvtracker.core.domain.model.NotificationCandidate
import com.alfifi.tvtracker.core.domain.model.NotificationPriority
import com.alfifi.tvtracker.core.domain.model.NotificationSubscription
import com.alfifi.tvtracker.core.domain.model.NotificationType

/**
 * Body copy for the subscription-driven notifications: seasons, episodes, completions, status
 * changes and air-time countdowns. Texts are the web's, with the same dedup-key identities.
 */
object EpisodeNotificationBodies {

    /** Countdowns inside this window are `high` priority (the web's `currentInterval <= 6`). */
    private const val HIGH_PRIORITY_BUCKET_HOURS = 6

    /** `new_season_{id}_{n}` — the season is already available. */
    fun releasedSeason(
        subscription: NotificationSubscription,
        seasonNumber: Int,
    ): NotificationCandidate {
        val name = subscription.title
        return candidate(
            key = "new_season_${subscription.mediaId}_$seasonNumber",
            type = NotificationType.NEW_SEASON,
            title = NotificationTitles.SEASON_RELEASED,
            bodies = listOf(
                "الموسم $seasonNumber من \"$name\" متاح الآن. نتمنى لك مشاهدة ممتعة! ✨",
                "خبر رائع! الموسم $seasonNumber من \"$name\" بدأ عرضه الآن 🎬",
                "عدنا! موسم جديد ($seasonNumber) من مسلسل \"$name\" في انتظارك 🍿",
            ),
            subscription = subscription,
        )
    }

    /** `new_season_announced_{id}_{n}` — the season exists but has not aired yet. */
    fun announcedSeason(
        subscription: NotificationSubscription,
        seasonNumber: Int,
        airDate: String,
    ): NotificationCandidate {
        val name = subscription.title
        return candidate(
            key = "new_season_announced_${subscription.mediaId}_$seasonNumber",
            type = NotificationType.NEW_SEASON,
            title = NotificationTitles.SEASON_ANNOUNCED,
            bodies = listOf(
                "تم الإعلان عن موسم جديد (الموسم $seasonNumber) من مسلسل \"$name\"! " +
                    "سيبدأ عرضه بتاريخ $airDate. ✨",
            ),
            subscription = subscription,
        )
    }

    /** `complete_{id}_S{n}` — the season's last episode just aired. */
    fun seasonComplete(
        subscription: NotificationSubscription,
        seasonNumber: Int,
        airingSuffix: String,
    ): NotificationCandidate {
        val name = subscription.title
        return candidate(
            key = "complete_${subscription.mediaId}_S$seasonNumber",
            type = NotificationType.SEASON_COMPLETE,
            title = NotificationTitles.SEASON_COMPLETE,
            bodies = listOf(
                "الموسم $seasonNumber من \"$name\" متوفر الآن بالكامل. استمتع بالمشاهدة!$airingSuffix",
                "اكتمال الموسم! 🎉 أصبح بإمكانك مشاهدة الموسم $seasonNumber كاملاً من \"$name\"$airingSuffix",
                "جاهز للماراثون؟ 🍿 الموسم $seasonNumber من \"$name\" متاح بالكامل الآن!$airingSuffix",
            ),
            subscription = subscription,
        )
    }

    /** `new_episodes_{id}_S{s}E{e}` — a single new episode. */
    fun newEpisode(
        subscription: NotificationSubscription,
        seasonNumber: Int,
        episodeNumber: Int,
        airingSuffix: String,
    ): NotificationCandidate {
        val name = subscription.title
        val code = NotificationRules.episodeCode(seasonNumber, episodeNumber)
        return candidate(
            key = "new_episodes_${subscription.mediaId}_$code",
            type = NotificationType.NEW_EPISODES,
            title = NotificationTitles.NEW_EPISODE,
            bodies = listOf(
                "الحلقة الجديدة ($episodeNumber) من \"$name\" أصبحت متوفرة الآن.$airingSuffix",
                "الحلقة $episodeNumber من \"$name\" وصلت! هل أنت جاهز؟ 🍿$airingSuffix",
                "لا تفوّتها! \"$name\" الحلقة $episodeNumber متاحة الآن.$airingSuffix",
            ),
            subscription = subscription,
        )
    }

    /** `status_change_{id}_{status}` — TMDB status transition. */
    fun statusChange(
        subscription: NotificationSubscription,
        status: String,
    ): NotificationCandidate = candidate(
        key = "status_change_${subscription.mediaId}_$status",
        type = NotificationType.NEW_SEASON,
        title = NotificationTitles.STATUS_CHANGED,
        bodies = listOf(
            "حالة مسلسل \"${subscription.title}\" تغيرت إلى: ${NotificationRules.statusLabel(status)}",
        ),
        subscription = subscription,
    )

    /** `countdown_{id}_S{s}E{e}_{bucket}h` — one alert per countdown bucket. */
    fun countdown(
        subscription: NotificationSubscription,
        episode: EpisodeSnapshot,
        bucketHours: Int,
        timeLeft: String,
        airingSuffix: String,
    ): NotificationCandidate {
        val code = NotificationRules.episodeCode(episode.season, episode.number)
        return candidate(
            key = "countdown_${subscription.mediaId}_${code}_${bucketHours}h",
            type = NotificationType.COUNTDOWN,
            title = NotificationTitles.COUNTDOWN,
            bodies = listOf(
                "يتبقى حوالي $timeLeft على عرض الحلقة القادمة من \"${subscription.title}\".$airingSuffix",
            ),
            subscription = subscription,
        ).copy(
            priority = if (bucketHours <= HIGH_PRIORITY_BUCKET_HOURS) {
                NotificationPriority.HIGH
            } else {
                NotificationPriority.NORMAL
            },
        )
    }

    @Suppress("LongParameterList") // a thin constructor wrapper for the builders above.
    private fun candidate(
        key: String,
        type: NotificationType,
        title: String,
        bodies: List<String>,
        subscription: NotificationSubscription,
    ): NotificationCandidate = NotificationCandidate(
        dedupKey = key,
        type = type,
        title = title,
        body = NotificationRules.pickTemplate(bodies, key),
        mediaId = subscription.mediaId,
        mediaType = subscription.mediaType,
        posterPath = subscription.posterPath,
    )
}
