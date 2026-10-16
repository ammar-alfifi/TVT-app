package com.alfifi.tvtracker.core.domain.notification

import com.alfifi.tvtracker.core.domain.model.DiscoverSnapshot
import com.alfifi.tvtracker.core.domain.model.NotificationCandidate
import com.alfifi.tvtracker.core.domain.model.NotificationPriority
import com.alfifi.tvtracker.core.domain.model.NotificationType

/**
 * Body copy for the personal notification families that are not tied to a subscription check:
 * favourite-people works, the backlog reminder and badge achievements (MODIFICATIONS §7).
 */
object DiscoveryNotificationBodies {

    /** `person_work_{personId}_{workId}`. */
    fun personWork(
        personId: Long,
        personName: String,
        item: DiscoverSnapshot,
    ): NotificationCandidate = NotificationCandidate(
        dedupKey = "person_work_${personId}_${item.mediaId}",
        type = NotificationType.FAVORITE_PEOPLE,
        title = NotificationTitles.personWork(personName),
        body = NotificationRules.pickTemplate(
            listOf("يشارك $personName في عمل جديد بعنوان \"${item.title}\"."),
            "person_work_${personId}_${item.mediaId}",
        ),
        mediaId = item.mediaId,
        mediaType = item.mediaType,
        posterPath = item.posterPath,
        priority = NotificationPriority.LOW,
    )

    /** `backlog_{mediaId}_{airedCode}` — "you have unwatched episodes". */
    fun backlogReminder(
        mediaId: Long,
        title: String,
        posterPath: String?,
        airedCode: String,
    ): NotificationCandidate = NotificationCandidate(
        dedupKey = "backlog_${mediaId}_$airedCode",
        type = NotificationType.BACKLOG_REMINDER,
        title = NotificationTitles.BACKLOG,
        body = "لديك حلقات غير مشاهدة من \"$title\".",
        mediaId = mediaId,
        mediaType = "tv",
        posterPath = posterPath,
        priority = NotificationPriority.LOW,
    )

    /** `badge_{badgeId}` — a badge/level achievement, always silent. */
    fun badgeLevel(badgeId: String, tier: String): NotificationCandidate = NotificationCandidate(
        dedupKey = "badge_$badgeId",
        type = NotificationType.BADGE_LEVEL,
        title = NotificationTitles.BADGE,
        body = "وصلت إلى شارة جديدة ($tier).",
        mediaId = null,
        mediaType = null,
        posterPath = null,
        priority = NotificationPriority.LOW,
    )
}
