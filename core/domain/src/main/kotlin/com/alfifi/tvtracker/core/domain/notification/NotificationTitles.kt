package com.alfifi.tvtracker.core.domain.notification

/**
 * Notification titles — the exact strings of `js/notifications.js`.
 *
 * The notification copy stays Arabic on purpose: it is product content shipped by the web as a
 * single Arabic catalogue (same call as `BadgesCatalog`), not localised UI chrome.
 */
object NotificationTitles {
    const val SEASON_ANNOUNCED = "تم الإعلان عن موسم جديد! 📅"
    const val SEASON_RELEASED = "عودة الموسم! ✨"
    const val STATUS_CHANGED = "تغير في حالة المسلسل! 🏷️"
    const val SEASON_COMPLETE = "الموسم أصبح مكتملاً! 🍿"
    const val NEW_EPISODE = "لا تفوت المتعة! 🎬"
    const val COUNTDOWN = "اقترب الموعد! ⏳"
    const val TRENDING_SHOW = "رائج في السعودية 🇸🇦"
    const val TRENDING_MOVIE = "فيلم رائج بالسعودية 🎬"
    const val RECOMMENDATION = "اقتراح مخصص لك! ✨"
    const val DAILY_DISCOVERY = "اكتشاف اليوم ✨"
    const val PASSIVE_SEASON = "موسم جديد لمسلسل شاهدته 📺"

    /** The only title that interpolates (the web's `عمل جديد لـ ${name}! 🎭`). */
    fun personWork(personName: String): String = "عمل جديد لـ $personName! 🎭"
}
