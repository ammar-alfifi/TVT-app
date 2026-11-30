package com.alfifi.tvtracker.core.domain.badges

import com.alfifi.tvtracker.core.domain.R
import com.alfifi.tvtracker.core.domain.model.BadgeCategory
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeIcon
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.BadgeTier

/**
 * The achievement catalog — a faithful port of the web's `BADGES_CATALOG` (`js/badges.js`):
 * identical ids, categories, tiers, points and unlock thresholds, in the same order.
 *
 * Titles and descriptions are resource ids, not literals: the app ships an Arabic and an English
 * locale, and the same catalog feeds the badges screen, the share card and the achievement
 * notification, so the text lives in one place (`core/domain/src/main/res`).
 */
object BadgesCatalog {

    /** All badges, in catalog order (watching → rating → liking → lists → special). */
    val all: List<BadgeDefinition> = listOf(
        // === فئة المشاهدة ===
        badge(
            id = "watch_first_movie",
            category = BadgeCategory.WATCHING,
            titleRes = R.string.badge_watch_first_movie_title,
            descriptionRes = R.string.badge_watch_first_movie_description,
            icon = BadgeIcon.FILM,
            tier = BadgeTier.BRONZE,
            points = 10,
        ) { it.moviesWatched >= 1 },
        badge(
            id = "watch_10_movies",
            category = BadgeCategory.WATCHING,
            titleRes = R.string.badge_watch_10_movies_title,
            descriptionRes = R.string.badge_watch_10_movies_description,
            icon = BadgeIcon.VIDEO,
            tier = BadgeTier.SILVER,
            points = 20,
        ) { it.moviesWatched >= 10 },
        badge(
            id = "watch_50_movies",
            category = BadgeCategory.WATCHING,
            titleRes = R.string.badge_watch_50_movies_title,
            descriptionRes = R.string.badge_watch_50_movies_description,
            icon = BadgeIcon.TICKET,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.moviesWatched >= 50 },
        badge(
            id = "watch_100_movies",
            category = BadgeCategory.WATCHING,
            titleRes = R.string.badge_watch_100_movies_title,
            descriptionRes = R.string.badge_watch_100_movies_description,
            icon = BadgeIcon.FILM,
            tier = BadgeTier.PLATINUM,
            points = 100,
        ) { it.moviesWatched >= 100 },
        badge(
            id = "watch_first_tv",
            category = BadgeCategory.WATCHING,
            titleRes = R.string.badge_watch_first_tv_title,
            descriptionRes = R.string.badge_watch_first_tv_description,
            icon = BadgeIcon.TV,
            tier = BadgeTier.BRONZE,
            points = 10,
        ) { it.seriesWatched >= 1 },
        badge(
            id = "watch_10_tv",
            category = BadgeCategory.WATCHING,
            titleRes = R.string.badge_watch_10_tv_title,
            descriptionRes = R.string.badge_watch_10_tv_description,
            icon = BadgeIcon.COUCH,
            tier = BadgeTier.SILVER,
            points = 20,
        ) { it.seriesWatched >= 10 },
        badge(
            id = "watch_50_tv",
            category = BadgeCategory.WATCHING,
            titleRes = R.string.badge_watch_50_tv_title,
            descriptionRes = R.string.badge_watch_50_tv_description,
            icon = BadgeIcon.TV,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.seriesWatched >= 50 },
        badge(
            id = "old_school",
            category = BadgeCategory.WATCHING,
            titleRes = R.string.badge_old_school_title,
            descriptionRes = R.string.badge_old_school_description,
            icon = BadgeIcon.FILM,
            tier = BadgeTier.SILVER,
            points = 30,
        ) { it.classicMoviesCount >= 5 },
        // === فئة التقييم ===
        badge(
            id = "first_rating",
            category = BadgeCategory.RATING,
            titleRes = R.string.badge_first_rating_title,
            descriptionRes = R.string.badge_first_rating_description,
            icon = BadgeIcon.STAR,
            tier = BadgeTier.BRONZE,
            points = 10,
        ) { it.totalRatings >= 1 },
        badge(
            id = "rating_10_perfect",
            category = BadgeCategory.RATING,
            titleRes = R.string.badge_rating_10_perfect_title,
            descriptionRes = R.string.badge_rating_10_perfect_description,
            icon = BadgeIcon.STAR_HALF,
            tier = BadgeTier.SILVER,
            points = 15,
        ) { it.perfectRatings >= 1 },
        badge(
            id = "rating_25",
            category = BadgeCategory.RATING,
            titleRes = R.string.badge_rating_25_title,
            descriptionRes = R.string.badge_rating_25_description,
            icon = BadgeIcon.MEGAPHONE,
            tier = BadgeTier.SILVER,
            points = 30,
        ) { it.totalRatings >= 25 },
        badge(
            id = "perfect_10",
            category = BadgeCategory.RATING,
            titleRes = R.string.badge_perfect_10_title,
            descriptionRes = R.string.badge_perfect_10_description,
            icon = BadgeIcon.STAR_HALF,
            tier = BadgeTier.GOLD,
            points = 30,
        ) { it.perfectRatings >= 10 },
        badge(
            id = "rating_100",
            category = BadgeCategory.RATING,
            titleRes = R.string.badge_rating_100_title,
            descriptionRes = R.string.badge_rating_100_description,
            icon = BadgeIcon.MEGAPHONE,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.totalRatings >= 100 },
        badge(
            id = "harsh_critic",
            category = BadgeCategory.RATING,
            titleRes = R.string.badge_harsh_critic_title,
            descriptionRes = R.string.badge_harsh_critic_description,
            icon = BadgeIcon.PEPPER,
            tier = BadgeTier.BRONZE,
            points = 15,
        ) { it.hasLowRating },
        // === فئة الإعجاب ===
        badge(
            id = "first_like",
            category = BadgeCategory.LIKING,
            titleRes = R.string.badge_first_like_title,
            descriptionRes = R.string.badge_first_like_description,
            icon = BadgeIcon.HEART,
            tier = BadgeTier.BRONZE,
            points = 10,
        ) { it.totalLikes >= 1 },
        badge(
            id = "like_25",
            category = BadgeCategory.LIKING,
            titleRes = R.string.badge_like_25_title,
            descriptionRes = R.string.badge_like_25_description,
            icon = BadgeIcon.HEARTBEAT,
            tier = BadgeTier.SILVER,
            points = 25,
        ) { it.totalLikes >= 25 },
        badge(
            id = "like_100",
            category = BadgeCategory.LIKING,
            titleRes = R.string.badge_like_100_title,
            descriptionRes = R.string.badge_like_100_description,
            icon = BadgeIcon.HEART,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.totalLikes >= 100 },
        // === فئة القوائم ===
        badge(
            id = "first_list",
            category = BadgeCategory.LISTS,
            titleRes = R.string.badge_first_list_title,
            descriptionRes = R.string.badge_first_list_description,
            icon = BadgeIcon.LIST,
            tier = BadgeTier.BRONZE,
            points = 15,
        ) { it.customLists >= 1 },
        badge(
            id = "list_10_items",
            category = BadgeCategory.LISTS,
            titleRes = R.string.badge_list_10_items_title,
            descriptionRes = R.string.badge_list_10_items_description,
            icon = BadgeIcon.LAYERS,
            tier = BadgeTier.SILVER,
            points = 20,
        ) { it.maxItemsInList >= 10 },
        badge(
            id = "list_10",
            category = BadgeCategory.LISTS,
            titleRes = R.string.badge_list_10_title,
            descriptionRes = R.string.badge_list_10_description,
            icon = BadgeIcon.LIST,
            tier = BadgeTier.SILVER,
            points = 30,
        ) { it.customLists >= 10 },
        badge(
            id = "list_25_items",
            category = BadgeCategory.LISTS,
            titleRes = R.string.badge_list_25_items_title,
            descriptionRes = R.string.badge_list_25_items_description,
            icon = BadgeIcon.LAYERS,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.maxItemsInList >= 25 },
        // === فئة خاص ===
        badge(
            id = "cloud_sync",
            category = BadgeCategory.SPECIAL,
            titleRes = R.string.badge_cloud_sync_title,
            descriptionRes = R.string.badge_cloud_sync_description,
            icon = BadgeIcon.CLOUD,
            tier = BadgeTier.GOLD,
            points = 50,
        ) { it.hasCloud },
        badge(
            id = "favorite_actor",
            category = BadgeCategory.SPECIAL,
            titleRes = R.string.badge_favorite_actor_title,
            descriptionRes = R.string.badge_favorite_actor_description,
            icon = BadgeIcon.STAR,
            tier = BadgeTier.BRONZE,
            points = 15,
        ) { it.hasFavoritePerson },
        badge(
            id = "notification_sub",
            category = BadgeCategory.SPECIAL,
            titleRes = R.string.badge_notification_sub_title,
            descriptionRes = R.string.badge_notification_sub_description,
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
    titleRes: Int,
    descriptionRes: Int,
    icon: BadgeIcon,
    tier: BadgeTier,
    points: Int,
    criteria: (BadgeStats) -> Boolean,
): BadgeDefinition = BadgeDefinition(
    id = id,
    category = category,
    titleRes = titleRes,
    descriptionRes = descriptionRes,
    icon = icon,
    tier = tier,
    points = points,
    criteria = criteria,
)
