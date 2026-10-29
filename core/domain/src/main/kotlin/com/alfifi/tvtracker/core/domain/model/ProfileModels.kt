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
    /** Stable key the UI resolves to a localized name; [name] stays for the shared payload. */
    val id: String = "",
    val name: String,
    val next: Int?,
    val progress: Float,
)

/** Local profile artwork. The display name comes from the cloud session, not from this model. */
data class UserProfile(
    val imageUrl: String? = null,
)

/** The header stat cards of the profile screen. */
data class ProfileStats(
    val watched: Int = 0,
    /** Watched titles split by kind, so the account header can mirror Trakt's three chips. */
    val movies: Int = 0,
    val series: Int = 0,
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

/** One genre in the taste map (MODIFICATIONS §6); the display name comes from `genreLabel(id)`. */
data class GenreTaste(val genreId: Int, val count: Int)

/** One frequently-watched person (director or cast). */
data class PersonTaste(val personId: Long, val name: String, val count: Int)

/**
 * One episode carrying the user's own score, projected for the profile's ratings rail.
 *
 * The show supplies the artwork and the title; the episode supplies its S/E pair and own name, so a
 * card can say «الحلقة» exactly like the history rail does. [showTitle] falls back to the episode
 * name when the show row was never created (an episode can be logged before its series is tracked).
 */
data class RatedEpisode(
    val showId: Long,
    val showTitle: String,
    val posterPath: String?,
    val season: Int,
    val episode: Int,
    val episodeTitle: String?,
    val rating: Double,
    val watchedAt: Long?,
) {
    /** The card's stable key inside the rail. */
    val key: String get() = "rated:$showId:$season:$episode"

    /** The title the card opens: the show, never the episode. */
    fun toSummary(): MediaSummary = MediaSummary(
        mediaId = showId,
        mediaType = "tv",
        title = showTitle.ifBlank { episodeTitle.orEmpty() },
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = null,
        overview = null,
        releaseDate = null,
    )
}

/** The "depth" dashboard of the profile screen (MODIFICATIONS §6.3). */
data class ProfileDashboard(
    val watchMinutes: Long = 0,
    val genres: List<GenreTaste> = emptyList(),
    val topDirectors: List<PersonTaste> = emptyList(),
    val topActors: List<PersonTaste> = emptyList(),
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val monthWatched: Int = 0,
    /** Ratings made in the app; imported web ratings have no date and count only all-time. */
    val monthRated: Int = 0,
    /** This month's titles and episodes, split the way the account header presents them. */
    val monthMovies: Int = 0,
    val monthSeries: Int = 0,
    val monthEpisodes: Int = 0,
    val yearWatched: Int = 0,
    val yearRated: Int = 0,
    val topRated: List<MediaSummary> = emptyList(),
    val recentlyWatched: List<MediaSummary> = emptyList(),
    /** Episodes the user scored themselves — the only per-episode ratings the app records. */
    val ratedEpisodes: Int = 0,
    /** Mean of [episodeRatings] on the 0–10 scale; null when nothing is rated. */
    val averageEpisodeRating: Double? = null,
    /** Counts per half-star bucket, keyed by the rounded score×2 step (1..20). */
    val episodeRatingHistogram: Map<Int, Int> = emptyMap(),
    /** Highest-scored episodes, newest first among equals. */
    val topRatedEpisodes: List<RatedEpisode> = emptyList(),
) {
    /** Estimated watch hours (runtimes are not known for every title). */
    val watchHours: Double get() = watchMinutes / 60.0

    val dominantGenre: GenreTaste? get() = genres.maxByOrNull { it.count }

    val isEmpty: Boolean get() = genres.isEmpty() && topRated.isEmpty() && recentlyWatched.isEmpty()
}

const val DEFAULT_PROFILE_NAME = "زائر"

/** The personal rating scale the web reads from `personalRatingScale` (default 5). */
const val PERSONAL_RATING_SCALE = 5.0
