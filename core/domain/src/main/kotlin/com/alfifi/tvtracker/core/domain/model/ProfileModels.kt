package com.alfifi.tvtracker.core.domain.model

/** Achievement tier — mirrors the web's `TIER_COLORS` keys. */
enum class BadgeTier(val raw: String) {
    BRONZE("bronze"),
    SILVER("silver"),
    GOLD("gold"),
    PLATINUM("platinum"),
    ;

    companion object {
        fun fromRaw(raw: String): BadgeTier = entries.firstOrNull { it.raw == raw } ?: BRONZE
    }
}

/** Catalog grouping — mirrors the web's `CATEGORY_NAMES`. */
enum class BadgeCategory(val raw: String) {
    WATCHING("watching"),
    RATING("rating"),
    LIKING("liking"),
    LISTS("lists"),
    SPECIAL("special"),
}

/** Icon slot of a badge; `core:ui` maps each to a Material icon. */
enum class BadgeIcon {
    FILM,
    VIDEO,
    TICKET,
    TV,
    COUCH,
    STAR,
    STAR_HALF,
    MEGAPHONE,
    PEPPER,
    HEART,
    HEARTBEAT,
    LIST,
    LAYERS,
    CLOUD,
    BELL,
}

/**
 * One catalog entry: identity, presentation and its unlock criterion.
 *
 * [criteria] is a lambda over [BadgeStats] so the catalog reads exactly like the web's
 * `BADGES_CATALOG` (same ids, tiers, points and thresholds).
 */
data class BadgeDefinition(
    val id: String,
    val category: BadgeCategory,
    val title: String,
    val description: String,
    val icon: BadgeIcon,
    val tier: BadgeTier,
    val points: Int,
    val criteria: (BadgeStats) -> Boolean,
)

/** A badge the user has already unlocked. */
data class UnlockedBadge(
    val badgeId: String,
    val tier: BadgeTier,
    val unlockedAt: Long,
)

/**
 * The projection the badge criteria are evaluated against — a 1:1 port of the web's
 * `BadgeManager.gatherStats()`.
 *
 * Web parity notes (all offline here, unlike the web's async classic-movie scan):
 * - `moviesWatched`/`seriesWatched` ← `user_media.isWatched` split by kind.
 * - `totalRatings`/`totalLikes` ← rated/liked rows (the web counts raw keys).
 * - `perfectRatings` ← ratings at the top of the personal scale.
 * - `hasLowRating` ← any rating in `(0, 1]`.
 * - `classicMoviesCount` ← watched movies with `releaseDate < 1990-01-01`.
 * - `hasCloud` ← a cloud username exists (Stage 7 fills it; false until then).
 */
data class BadgeStats(
    val moviesWatched: Int = 0,
    val seriesWatched: Int = 0,
    val totalRatings: Int = 0,
    val perfectRatings: Int = 0,
    val totalLikes: Int = 0,
    val customLists: Int = 0,
    val maxItemsInList: Int = 0,
    val hasCloud: Boolean = false,
    val hasFavoritePerson: Boolean = false,
    val hasNotificationSub: Boolean = false,
    val hasLowRating: Boolean = false,
    val classicMoviesCount: Int = 0,
) {

    val watchedTotal: Int get() = moviesWatched + seriesWatched
}

/** Level derived from badge points — mirrors the web's `getLevelInfo()`. */
data class ProfileLevel(
    val name: String,
    val next: Int?,
    val progress: Float,
)

/** Editable profile header (local until cloud sync lands in Stage 7). */
data class UserProfile(
    val name: String = DEFAULT_PROFILE_NAME,
    val imageUrl: String? = null,
    val coverUrl: String? = null,
) {
    val hasName: Boolean get() = name.isNotBlank()
}

/** The header stat cards of the profile screen. */
data class ProfileStats(
    val watched: Int = 0,
    val rated: Int = 0,
    val watchlist: Int = 0,
    val liked: Int = 0,
    val lists: Int = 0,
    val episodes: Int = 0,
    val badges: Int = 0,
)

/** Compact snapshot embedded in a share link. */
data class ProfileShare(
    val name: String,
    val points: Int,
    val level: String,
    val stats: ProfileStats,
    val badgeIds: List<String>,
)

const val DEFAULT_PROFILE_NAME = "زائر"

/** The personal rating scale the web reads from `personalRatingScale` (default 5). */
const val PERSONAL_RATING_SCALE = 5.0
