package com.alfifi.tvtracker.core.domain.model

import com.alfifi.tvtracker.core.domain.R

/**
 * Achievement tier — mirrors the web's `TIER_COLORS` keys.
 *
 * [titleRes] is the tier's own name, the one a sentence can use («شارة فضّية»). The raw key is
 * wire/DB data and must never reach a sentence: the achievement notification used to print it, so
 * an Arabic body read «فتحت شارة عاشق السينما (silver)».
 */
enum class BadgeTier(val raw: String, val titleRes: Int) {
    BRONZE("bronze", R.string.badge_tier_bronze),
    SILVER("silver", R.string.badge_tier_silver),
    GOLD("gold", R.string.badge_tier_gold),
    PLATINUM("platinum", R.string.badge_tier_platinum),
    ;

    companion object {
        fun fromRaw(raw: String): BadgeTier = fromRawOrNull(raw) ?: BRONZE

        /** The tier [raw] names, or `null` for a value this build does not know. */
        fun fromRawOrNull(raw: String): BadgeTier? = entries.firstOrNull { it.raw == raw }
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
    /** `R.string.badge_<id>_title`; the catalog is the only place the text lives. */
    val titleRes: Int,
    /** `R.string.badge_<id>_description`. */
    val descriptionRes: Int,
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
 * - `hasCloud` ← a cloud session exists (the live session's username is non-blank).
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
    /** Stable key the UI resolves to a localized name; the shared payload carries it too. */
    val id: String = "",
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
    /** Episodes the user scored themselves, counted beside [rated] (which is titles only). */
    val ratedEpisodes: Int = 0,
    val watchlist: Int = 0,
    val liked: Int = 0,
    val lists: Int = 0,
    val episodes: Int = 0,
    val badges: Int = 0,
)

/**
 * One title a shared profile (or a shared list) lets the recipient open: the item key it
 * carries (`movie:603`, `tv:1396:s2:e4`, `person:31`) plus the display snapshot its source
 * knew — a title, a TMDB poster path and a year, each null when the source had none. The
 * details screen a tap lands on re-fetches everything, so a missing snapshot only costs
 * the poster tile its art, never the destination.
 */
data class SharedContentItem(
    val key: String,
    val title: String? = null,
    val posterPath: String? = null,
    val year: Int? = null,
    /** The owner's own rating where the source knew one — the line the wide row draws under the score. */
    val rating: Double? = null,
    /** The work's landscape art behind the wide row, when the source knew it. */
    val backdropPath: String? = null,
    /** The public IMDb score where the source knew one — the wide row's labelled score line. */
    val imdbRating: Double? = null,
    /** TMDB genre ids, resolved to labels by the UI in the app's language. */
    val genreIds: List<Int> = emptyList(),
    /** Localized age classification («+16») where the source knew one. */
    val ageRating: String? = null,
    /** Runtime in minutes where the source knew one. */
    val runtimeMinutes: Int? = null,
    /**
     * The work a season, episode or character item belongs to, for its subtitle line —
     * filled by enrichment from the work's own details; null for plain works.
     */
    val workTitle: String? = null,
    /** The owner's written review of this item, where the source recorded one. */
    val review: String? = null,
    /** The second stored poster (an episode's other still), split under the primary. */
    val secondaryPosterPath: String? = null,
    /** Whether the owner liked this exact item, heart and all, as the lists draw it. */
    val isLiked: Boolean = false,
)

/**
 * The work this item points at, for opening its details page — season and episode items
 * open their series, as list items do everywhere; person and character items have no
 * title page and return null (see [SharedContentItem.personId]).
 */
fun SharedContentItem.toSummary(): MediaSummary? {
    val (mediaId, mediaType) = when (val ref = parseListItemKey(key)) {
        is ListItemRef.Movie -> ref.mediaId to "movie"
        is ListItemRef.Series -> ref.mediaId to "tv"
        is ListItemRef.Season -> ref.showId to "tv"
        is ListItemRef.Episode -> ref.showId to "tv"
        else -> return null
    }
    return MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        // An unenriched cloud item has no title yet; an empty line beats showing the raw
        // storage key (`movie:603`) that no reader of this screen should ever see.
        title = title.orEmpty(),
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = null,
        overview = null,
        releaseDate = year?.toString(),
    )
}

/**
 * The library entry this item draws as: exactly the model every lists grid hands to its
 * card, so a shared title and a shelved title are the same card — poster, owner's rating
 * badge and title, nothing else. Person rows borrow the card shape with the person id.
 */
fun SharedContentItem.toLibraryEntry(): LibraryEntry {
    val summary = toSummary()
    return if (summary != null) {
        LibraryEntry(
            mediaId = summary.mediaId,
            mediaType = summary.mediaType,
            title = summary.title,
            posterPath = summary.posterPath,
            backdropPath = backdropPath,
            userRating = rating,
            imdbRating = imdbRating,
            genreIds = genreIds,
            review = review,
            isLiked = isLiked,
            isInWatchlist = false,
            isWatched = false,
            watchedAt = null,
            updatedAt = 0L,
        )
    } else {
        LibraryEntry(
            mediaId = personId() ?: 0L,
            mediaType = "person",
            title = title.orEmpty(),
            posterPath = posterPath,
            backdropPath = null,
            userRating = rating,
            review = review,
            isLiked = isLiked,
            isInWatchlist = false,
            isWatched = false,
            watchedAt = null,
            updatedAt = 0L,
        )
    }
}

/** The person item points at (a person or character row), or null for a work row. */
fun SharedContentItem.personId(): Long? = when (val ref = parseListItemKey(key)) {
    is ListItemRef.Person -> ref.personId
    is ListItemRef.Character -> ref.personId
    else -> null
}

/** Compact snapshot embedded in a self-contained share link. */
data class ProfileShare(
    val name: String,
    val points: Int,
    val level: String,
    val stats: ProfileStats,
    val badgeIds: List<String>,
    /**
     * When this snapshot was taken, in epoch milliseconds. A snapshot is frozen by design, so
     * the recipient must be able to see its age instead of mistaking it for the live profile.
     * Zero for links written before snapshots carried a date.
     */
    val createdAtMillis: Long = 0L,
    /**
     * The owner's avatar as a TMDB path, when the link can carry one — a picked local
     * picture or a data URI never travels in a snapshot link (it would burst the size
     * ceiling a QR code imposes), so those snapshots simply keep the initial tile.
     */
    val imageUrl: String? = null,
    /**
     * Titles the recipient can open from the card — liked first, then the rest of what
     * the owner rated — frozen with the snapshot like every other number on it.
     */
    val highlights: List<SharedContentItem> = emptyList(),
)

/**
 * How much of the cloud document a shared profile link reveals. The web already understands
 * both forms through the token's `nolists` flag; each scope owns its own token so changing the
 * scope never silently changes what a link already handed out reveals.
 */
enum class ProfileShareScope(val nolists: Boolean) {
    FULL(nolists = false),
    NO_LISTS(nolists = true),
}

/**
 * A cloud profile another account chose to share, as the recipient's app renders it: the
 * counters and list names its token allows. Lists stay empty when the token hides them
 * ([listsHidden]) — the same strip the web page applies before rendering.
 */
data class SharedCloudProfile(
    val username: String,
    val ratedCount: Int,
    val likedCount: Int,
    val watchlistCount: Int,
    val lists: List<SharedCloudList>,
    val listsHidden: Boolean,
    /** The owner's avatar as the document carries it (a data URI or a TMDB path), if any. */
    val imageUrl: String? = null,
    /** Titles the owner liked, best rated first; keys only until enriched for display. */
    val likedItems: List<SharedContentItem> = emptyList(),
    /** Titles the owner rated without liking, best rated first. */
    val ratedItems: List<SharedContentItem> = emptyList(),
    /** Titles on the owner's watchlist. */
    val watchlistItems: List<SharedContentItem> = emptyList(),
    /**
     * True when the token behind this link reveals one list only — counters and the wider
     * shelves stay out of the view, so the screen must not show empty profile numbers.
     */
    val listScoped: Boolean = false,
)

/**
 * One list in a shared cloud profile: its name, how many titles it holds in total, and
 * the first of them as openable items — the recipient browses the list, not just its name.
 */
data class SharedCloudList(
    val name: String,
    val itemCount: Int,
    val items: List<SharedContentItem> = emptyList(),
    /** The web/App identity this list was stored under; the stable key for a share token. */
    val listId: String? = null,
)

/**
 * A fetched public account document plus what its token allows. The text is the whole backup
 * payload (the caller parses counts from it in memory and discards it) — never persisted.
 */
data class PublicProfileDocument(
    /**
     * The part of the owner's backup the token permits — never the whole raw document: the
     * transport strips secrets, hidden lists and every other list before handing this over.
     */
    val text: String,
    val noLists: Boolean,
    /**
     * The one list this link reveals, when the token is a list token; `null` for a profile
     * token. The recipient renders only that list — the token itself scopes the grant.
     */
    val listName: String? = null,
    /** The stable identity of the one list this link reveals, alongside its display name. */
    val listId: String? = null,
)

/** How long a minted share link stays valid unless revoked or rotated. */
const val SHARE_LINK_TTL_DAYS: Long = 90

/** One live cloud profile token as stored in the account document. */
data class ProfileTokenInfo(
    val scope: ProfileShareScope,
    val createdAtMillis: Long = 0L,
    /** When the link stops working (90 days after minting); 0 = expiry unknown. */
    val expiresAtMillis: Long = 0L,
)

/**
 * A share link prepared for one scope. [isCloud] is the live document form; `false` is the
 * dated snapshot card — the UI must name which one it is handing out, never swap them silently.
 */
data class PreparedProfileShare(
    val link: String,
    val isCloud: Boolean,
    val scope: ProfileShareScope,
)

/** One genre in the taste map (MODIFICATIONS §6); the display name comes from `genreLabel(id)`. */
data class GenreTaste(val genreId: Int, val count: Int)

/** One frequently-watched person (director or cast). */
data class PersonTaste(val personId: Long, val name: String, val count: Int)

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
    /** Episodes scored this month — the month page names them instead of hiding them. */
    val monthEpisodeRatings: Int = 0,
    val topRated: List<MediaSummary> = emptyList(),
    val recentlyWatched: List<MediaSummary> = emptyList(),
    /**
     * TMDB wordmark per tracked title (`"movie:1396"` → `/logo.png`), read from the cached details
     * so the account cards can draw the cover with its logo baked in — no extra network call.
     */
    val coverLogos: Map<String, String> = emptyMap(),
    /**
     * Watched-or-rated effective anime (ANIME_SUPPORT Card 7): an independent taste category
     * beside the genre map, classified from each row's stored raw origin under the current
     * «include donghua» setting. Watch hours already include these titles via their runtimes.
     */
    val animeCount: Int = 0,
) {
    /** Estimated watch hours (runtimes are not known for every title). */
    val watchHours: Double get() = watchMinutes / 60.0

    val isEmpty: Boolean get() = genres.isEmpty() && topRated.isEmpty() && recentlyWatched.isEmpty()
}

const val DEFAULT_PROFILE_NAME = "زائر"
