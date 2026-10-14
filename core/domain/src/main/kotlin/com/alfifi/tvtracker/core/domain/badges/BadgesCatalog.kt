package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.model.BadgeCategory
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeIcon
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.BadgeTier

/**
 * The achievement catalog — a faithful port of the web's `BADGES_CATALOG` (`js/badges.js`):
 * identical ids, categories, tiers, points and unlock thresholds, in the same order.
 *
 * The Arabic titles/descriptions are product content (the web ships a single Arabic catalog), so
 * they are data rather than localized UI strings.
 */
object BadgesCatalog {

    /** All badges, in catalog order (watching → rating → liking → lists → special). */
    val all: List<BadgeDefinition> = listOf(
        // === فئة المشاهدة ===
        badge(
            id = "watch_first_movie",
            category = BadgeCategory.WATCHING,
            title = "بداية المشوار",
            description = "شاهد أول فيلم لك",
            icon = BadgeIcon.FILM,
            tier = BadgeTier.BRONZE,
            points = 10,
        ) { it.moviesWatched >= 1 },
        badge(
            id = "watch_10_movies",
            category = BadgeCategory.WATCHING,
            title = "عاشق السينما",
            description = "شاهد 10 أفلام",
            icon = BadgeIcon.VIDEO,
            tier = BadgeTier.SILVER,
            points = 20,
        ) { it.moviesWatched >= 10 },
        badge(
            id = "watch_50_movies",
            category = BadgeCategory.WATCHING,
            title = "خبير سينمائي",
            description = "شاهد 50 فيلم",
            icon = BadgeIcon.TICKET,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.moviesWatched >= 50 },
        badge(
            id = "watch_100_movies",
            category = BadgeCategory.WATCHING,
            title = "موسوعة سينمائية",
            description = "شاهد 100 فيلم",
            icon = BadgeIcon.FILM,
            tier = BadgeTier.PLATINUM,
            points = 100,
        ) { it.moviesWatched >= 100 },
        badge(
            id = "watch_first_tv",
            category = BadgeCategory.WATCHING,
            title = "حلقة تلو الأخرى",
            description = "شاهد أول مسلسل لك",
            icon = BadgeIcon.TV,
            tier = BadgeTier.BRONZE,
            points = 10,
        ) { it.seriesWatched >= 1 },
        badge(
            id = "watch_10_tv",
            category = BadgeCategory.WATCHING,
            title = "متابع نهم",
            description = "شاهد 10 مسلسلات",
            icon = BadgeIcon.COUCH,
            tier = BadgeTier.SILVER,
            points = 20,
        ) { it.seriesWatched >= 10 },
        badge(
            id = "watch_50_tv",
            category = BadgeCategory.WATCHING,
            title = "مدمن مسلسلات",
            description = "شاهد 50 مسلسل",
            icon = BadgeIcon.TV,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.seriesWatched >= 50 },
        badge(
            id = "old_school",
            category = BadgeCategory.WATCHING,
            title = "عاشق الكلاسيكيات",
            description = "شاهد 5 أعمال صدرت قبل عام 1990",
            icon = BadgeIcon.FILM,
            tier = BadgeTier.SILVER,
            points = 30,
        ) { it.classicMoviesCount >= 5 },
        // === فئة التقييم ===
        badge(
            id = "first_rating",
            category = BadgeCategory.RATING,
            title = "أول رأي",
            description = "قم بتقييم عمل واحد",
            icon = BadgeIcon.STAR,
            tier = BadgeTier.BRONZE,
            points = 10,
        ) { it.totalRatings >= 1 },
        badge(
            id = "rating_10_perfect",
            category = BadgeCategory.RATING,
            title = "تقييم كامل",
            description = "قيّم عمل بتقييم كامل",
            icon = BadgeIcon.STAR_HALF,
            tier = BadgeTier.SILVER,
            points = 15,
        ) { it.perfectRatings >= 1 },
        badge(
            id = "rating_25",
            category = BadgeCategory.RATING,
            title = "ناقد",
            description = "قم بتقييم 25 عمل",
            icon = BadgeIcon.MEGAPHONE,
            tier = BadgeTier.SILVER,
            points = 30,
        ) { it.totalRatings >= 25 },
        badge(
            id = "perfect_10",
            category = BadgeCategory.RATING,
            title = "ذوق رفيع",
            description = "قيّم 10 أعمال بتقييم كامل",
            icon = BadgeIcon.STAR_HALF,
            tier = BadgeTier.GOLD,
            points = 30,
        ) { it.perfectRatings >= 10 },
        badge(
            id = "rating_100",
            category = BadgeCategory.RATING,
            title = "ناقد مخضرم",
            description = "قم بتقييم 100 عمل",
            icon = BadgeIcon.MEGAPHONE,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.totalRatings >= 100 },
        badge(
            id = "harsh_critic",
            category = BadgeCategory.RATING,
            title = "الناقد اللاذع",
            description = "أعطِ تقييم نجمة واحدة لعمل ما",
            icon = BadgeIcon.PEPPER,
            tier = BadgeTier.BRONZE,
            points = 15,
        ) { it.hasLowRating },
        // === فئة الإعجاب ===
        badge(
            id = "first_like",
            category = BadgeCategory.LIKING,
            title = "قلب نابض",
            description = "سجل إعجابك بعمل واحد",
            icon = BadgeIcon.HEART,
            tier = BadgeTier.BRONZE,
            points = 10,
        ) { it.totalLikes >= 1 },
        badge(
            id = "like_25",
            category = BadgeCategory.LIKING,
            title = "محب كبير",
            description = "سجل إعجابك بـ 25 عمل",
            icon = BadgeIcon.HEARTBEAT,
            tier = BadgeTier.SILVER,
            points = 25,
        ) { it.totalLikes >= 25 },
        badge(
            id = "like_100",
            category = BadgeCategory.LIKING,
            title = "موزع الحب",
            description = "سجل إعجابك بـ 100 عمل",
            icon = BadgeIcon.HEART,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.totalLikes >= 100 },
        // === فئة القوائم ===
        badge(
            id = "first_list",
            category = BadgeCategory.LISTS,
            title = "منظم",
            description = "قم بإنشاء قائمة مخصصة",
            icon = BadgeIcon.LIST,
            tier = BadgeTier.BRONZE,
            points = 15,
        ) { it.customLists >= 1 },
        badge(
            id = "list_10_items",
            category = BadgeCategory.LISTS,
            title = "مجموعة مختارة",
            description = "أضف 10 عناصر لقائمة واحدة",
            icon = BadgeIcon.LAYERS,
            tier = BadgeTier.SILVER,
            points = 20,
        ) { it.maxItemsInList >= 10 },
        badge(
            id = "list_10",
            category = BadgeCategory.LISTS,
            title = "أمين مكتبة",
            description = "قم بإنشاء 10 قوائم مخصصة",
            icon = BadgeIcon.LIST,
            tier = BadgeTier.SILVER,
            points = 30,
        ) { it.customLists >= 10 },
        badge(
            id = "list_25_items",
            category = BadgeCategory.LISTS,
            title = "قائمة ضخمة",
            description = "أضف 25 عنصر لقائمة واحدة",
            icon = BadgeIcon.LAYERS,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.maxItemsInList >= 25 },
        // === فئة خاص ===
        badge(
            id = "cloud_sync",
            category = BadgeCategory.SPECIAL,
            title = "في السحاب",
            description = "قم بتسجيل حساب لحفظ بياناتك",
            icon = BadgeIcon.CLOUD,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.hasCloud },
        badge(
            id = "favorite_actor",
            category = BadgeCategory.SPECIAL,
            title = "نجم مفضل",
            description = "أضف شخصاً إلى مفضلتك",
            icon = BadgeIcon.STAR,
            tier = BadgeTier.BRONZE,
            points = 15,
        ) { it.hasFavoritePerson },
        badge(
            id = "notification_sub",
            category = BadgeCategory.SPECIAL,
            title = "دائماً على اطلاع",
            description = "فعل الإشعارات لمسلسل واحد",
            icon = BadgeIcon.BELL,
            tier = BadgeTier.BRONZE,
            points = 15,
        ) { it.hasNotificationSub },
    )

    /** Lookup by id (used to score already-unlocked badges). */
    fun byId(id: String): BadgeDefinition? = all.firstOrNull { it.id == id }

    /** Total points of the given unlocked badge ids. */
    fun pointsOf(unlockedIds: Collection<String>): Int = unlockedIds.sumOf { byId(it)?.points ?: 0 }

    /** Badges of one category (or all when [category] is null). */
    fun byCategory(category: BadgeCategory?): List<BadgeDefinition> =
        if (category == null) all else all.filter { it.category == category }
}

@Suppress("LongParameterList") // a catalog row reads better with named fields.
private fun badge(
    id: String,
    category: BadgeCategory,
    title: String,
    description: String,
    icon: BadgeIcon,
    tier: BadgeTier,
    points: Int,
    criteria: (BadgeStats) -> Boolean,
): BadgeDefinition = BadgeDefinition(
    id = id,
    category = category,
    title = title,
    description = description,
    icon = icon,
    tier = tier,
    points = points,
    criteria = criteria,
)
