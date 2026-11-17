package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationText

/**
 * اختبار مزدوج لـ[AndroidNotificationText]: المحرّك يطلب النوع الملموس لا الواجهة، وandroid.jar
 * في اختبارات JVM يرمي عند كل استدعاء لـContext.getString. هذه النسخة تُحمّل من مجلد test
 * قبل نسخة main على classpath الاختبار، فتتيح للمحرّك بناء مسوّداته بنصوص ثابتة؛ لا تُغيّر
 * شيئًا في كود الإنتاج ولا تُستخدم outside اختبارات الوحدة.
 */
internal class AndroidNotificationText(
    @Suppress("UNUSED_PARAMETER") private val context: android.content.Context? = null,
) : NotificationText {

    override fun title(kind: NotificationKind): String = "title:$kind"

    override fun episode(
        showTitle: String,
        season: Int,
        episode: Int,
        seasonPremiere: Boolean,
    ): String = "episode:$showTitle:S$season:E$episode"

    override fun announcedSeason(showTitle: String, season: Int, airAt: Long): String =
        "announced:$showTitle:$season"

    override fun upcomingEpisode(
        showTitle: String,
        season: Int,
        episode: Int,
        airAt: Long,
    ): String = "upcoming:$showTitle:S$season:E$episode"

    override fun backlog(showTitle: String, season: Int, episode: Int): String =
        "backlog:$showTitle:S$season:E$episode"

    override fun favoriteWork(personName: String, workTitle: String): String =
        "work:$personName:$workTitle"

    override fun achievement(badgeId: String, tier: String): String = "badge:$badgeId:$tier"

    override fun weeklyDigest(episodesWatched: Int, moviesWatched: Int): String =
        "digest:$episodesWatched:$moviesWatched"

    override fun test(): String = "test"
}
