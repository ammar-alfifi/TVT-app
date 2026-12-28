package com.alfifi.tvtracker.core.domain.model

/**
 * A title the user tracks, projected from a `user_media` row. Used by every library tab, so it
 * carries the whole personal state (rating/liked/watched/watchlist) plus the date the user last
 * touched it — enough to render cards without another round-trip to TMDB.
 */
data class LibraryEntry(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val userRating: Double?,
    val review: String?,
    val isLiked: Boolean,
    val isInWatchlist: Boolean,
    val isWatched: Boolean,
    val watchedAt: Long?,
    val updatedAt: Long,
    /** When the title joined the library — the «قائمة الانتظار» row dates itself by it. */
    val createdAt: Long = 0,
    /** When the public rating was last written — the «تقييماتي» row dates itself by it. */
    val ratedAt: Long? = null,
    /** IMDb rating snapshot (see MODIFICATIONS §1). */
    val imdbRating: Double? = null,
    val ratingSource: RatingSource? = null,
    /** Raw origin countries — the anime classification input for the offline library filter. */
    val originCountries: List<String> = emptyList(),
    /** Raw original language; null when unknown. */
    val originalLanguage: String? = null,
    /** TMDB genre ids — the other classification input (16 = animation). */
    val genreIds: List<Int> = emptyList(),
) {

    val isSeries: Boolean get() = mediaType == "tv"

    /** Stable key for LazyList items and custom-list membership. */
    val key: String get() = libraryKey(mediaType, mediaId)

    /** Detached snapshot for the details screen and custom-list rows. */
    fun toSummary(): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = backdropPath,
        overview = null,
        releaseDate = null,
        imdbRating = imdbRating,
        ratingSource = ratingSource,
        genreIds = genreIds,
        originCountries = originCountries,
        originalLanguage = originalLanguage,
    )
}

/** How the list renders its items — the web's `viewType`. */
enum class ListViewMode(val raw: String) {
    CARDS("cards"),
    LIST("list"),
    ;

    companion object {
        fun fromRaw(raw: String?): ListViewMode =
            entries.firstOrNull { it.raw.equals(raw, ignoreCase = true) } ?: CARDS
    }
}

/** How the hub draws a list's cover — app-only (`auto` mosaic, a custom image, or one item's art). */
enum class ListCoverMode(val raw: String) {
    AUTO("auto"),
    CUSTOM("custom"),
    ITEM("item"),
    ;

    companion object {
        fun fromRaw(raw: String?): ListCoverMode =
            entries.firstOrNull { it.raw.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

/**
 * How a list's items are ordered, saved per list.
 *
 * [MANUAL] is the user's own order — the one the drag handle writes. Every other mode is a read-only
 * view over the same rows, so switching back to [MANUAL] always restores the order the user built
 * (docs/LISTS_REFERENCE_PROJECTS.md §4 — the ordering knob of the reference apps).
 */
enum class ListSortMode(val raw: String) {
    MANUAL("manual"),

    /** The smart list's own deterministic order; never offered for a manual list. */
    RELEVANCE("relevance"),
    NAME("name"),
    ADDED("added"),
    RATING("rating"),

    /** The public score (IMDb/TMDB), independent of the user's own rating. */
    PUBLIC_RATING("public_rating"),
    YEAR("year"),
    ;

    companion object {
        fun fromRaw(raw: String?): ListSortMode =
            entries.firstOrNull { it.raw.equals(raw, ignoreCase = true) } ?: MANUAL
    }
}

/**
 * Which kind of item a list shows, saved per list.
 *
 * The filter is applied to what the list actually holds, so a chip that matches nothing simply
 * leaves the list empty rather than reaching for the network.
 */
enum class ListTypeFilter(val raw: String) {
    ALL("all"),
    MOVIE("movie"),
    TV("tv"),
    SEASON("season"),
    EPISODE("episode"),
    PERSON("person"),
    CHARACTER("character"),
    ;

    /** True when this filter keeps [itemType]. */
    fun matches(itemType: ListItemType): Boolean = when (this) {
        ALL -> true
        MOVIE -> itemType == ListItemType.MOVIE
        TV -> itemType == ListItemType.TV
        SEASON -> itemType == ListItemType.SEASON
        EPISODE -> itemType == ListItemType.EPISODE
        PERSON -> itemType == ListItemType.PERSON
        CHARACTER -> itemType == ListItemType.CHARACTER
    }

    companion object {
        fun fromRaw(raw: String?): ListTypeFilter =
            entries.firstOrNull { it.raw.equals(raw, ignoreCase = true) } ?: ALL
    }
}

/** A user-built list with its cheap item count, as shown in the lists grid. */
data class CustomList(
    val id: Long,
    val name: String,
    val description: String?,
    val coverUrl: String?,
    val itemCount: Int,
    val createdAt: Long,
    val sortOrder: Int,
    /** Which row fields the list shows. Defaults to the four layout toggles. */
    val fields: Set<ListField> = ListField.DEFAULT,
    /** Parent folder id, or null at the library root. */
    val folderId: Long? = null,
    val viewMode: ListViewMode = ListViewMode.CARDS,
    /** The web's `contentType`, kept verbatim so the list round-trips. */
    val contentType: String? = null,
    val coverMode: ListCoverMode = ListCoverMode.AUTO,
    val coverItemKey: String? = null,
    /** The web UUID this list came from, when it was imported. */
    val sourceId: String? = null,
    val updatedAt: Long = 0,
    /** The poster a hub tile draws when no custom cover is set — the web's `updateCardPoster`. */
    val coverImagePath: String? = null,
    /** How the list's items are ordered (saved per list). Manual is invalid for a smart list. */
    val sortMode: ListSortMode = ListSortMode.MANUAL,
    /** Which kind of item the list shows (saved per list). */
    val typeFilter: ListTypeFilter = ListTypeFilter.ALL,
    /**
     * The poster of [coverItemKey], resolved when the list's cover is one of its own items
     * (`coverMode = item`). Null when the list keeps its automatic cover.
     */
    val coverItemPath: String? = null,
    /** Manual rows, a valid smart definition, or a migrated definition that needs repair. */
    val kind: CustomListKind = CustomListKind.Manual,
) {
    /**
     * The id this list carries inside the web backup document: its imported web UUID when it
     * has one, otherwise the stable app-scoped id the writer emits. Share tokens key on it so
     * renaming a list or duplicating its name never re-points an existing link.
     */
    val shareId: String get() = sourceId ?: "app-$id"

    /**
     * The image the hub tile paints: the custom cover first, then the item the user pinned as the
     * cover, then a list item's own poster.
     */
    val effectiveCoverPath: String?
        get() = coverUrl?.takeIf { it.isNotBlank() }
            ?: coverItemPath?.takeIf { it.isNotBlank() }
            ?: coverImagePath
}

/**
 * A display field a custom list can show.
 *
 * The first three entries are app-only layout toggles. The rest carry the web's `details` flag
 * names verbatim, so an imported web list keeps every switch it
 * had — including the two flags the web's own editor does not expose (`still`, `adult`).
 *
 * Note the two rating flags, which the web keeps apart: [RATING] is the public score
 * (IMDb/TMDB, «التقييم العام»), while [PERSONAL_RATING] is the user's own chip («تقييمك») — the one
 * the app's rows have always shown.
 */
enum class ListField(val raw: String, val webFlag: Boolean) {
    /** App-only: show the item's image column. */
    IMAGE("image", false),

    /**
     * App-only: show the descriptive line under the title. Only a person still has one (the
     * department TMDB reports); a title's year, season and episode numbers are chips, because that
     * is where the web puts them.
     */
    SUBTITLE("subtitle", false),

    /** App-only: show «في: <العمل>» for seasons, episodes and characters. */
    WORK_TITLE("workTitle", false),
    TITLE("title", true),
    CHARACTER_NAME("characterName", true),
    CHARACTER_WORK_NAME("characterWorkName", true),
    ACTOR_NAME("actorName", true),
    SUMMARY("summary", true),

    /** The public rating (IMDb/TMDB). */
    RATING("rating", true),
    DURATION("duration", true),

    /** The user's own rating — the app's `RatingChip`. */
    PERSONAL_RATING("personalRating", true),
    DATE("date", true),
    GENRES("genres", true),
    AUDIENCE("audience", true),
    NETWORK("network", true),
    SEASON_NUMBER("seasonNumber", true),
    EPISODE_NUMBER("episodeNumber", true),
    SHOW_SERIES_NAME("showSeriesName", true),
    EPISODE_COUNT("episodeCount", true),
    SEASON_COUNT("seasonCount", true),
    ORDER("order", true),
    STILL("still", true),
    ADULT("adult", true),
    ;

    companion object {
        /**
         * What a list created in the app shows, matching the web's own defaults
         * (`js/list.js` → the `Object.assign` block: title, rating, duration, personalRating,
         * date, showSeriesName, network, characterName, actorName, characterWorkName on;
         * summary, genres, order, still and the counters off).
         *
         * [IMAGE] joins them because the web always drew the poster column and had no flag for it.
         */
        val DEFAULT: Set<ListField> = setOf(
            IMAGE,
            TITLE,
            CHARACTER_NAME,
            ACTOR_NAME,
            RATING,
            DURATION,
            PERSONAL_RATING,
            DATE,
            SHOW_SERIES_NAME,
            NETWORK,
        )

        /** The web keys that count as on when the stored object omits them. */
        val WEB_IMPLICIT_ON: Set<ListField> = setOf(TITLE)

        /** The app's pre-v12 comma list; `rating` meant the personal chip back then. */
        private val LEGACY_TOKENS: Map<String, ListField> = mapOf(
            IMAGE.raw to IMAGE,
            SUBTITLE.raw to SUBTITLE,
            WORK_TITLE.raw to WORK_TITLE,
            "rating" to PERSONAL_RATING,
        )

        fun fromRaw(raw: String): ListField? = entries.firstOrNull { it.raw == raw }

        /** Reads the legacy comma list (the app's own pre-12 format). */
        fun parseLegacy(config: String?): Set<ListField> {
            if (config.isNullOrBlank()) return DEFAULT
            val parsed = config.split(',')
                .mapNotNull { LEGACY_TOKENS[it.trim()] ?: fromRaw(it.trim()) }
                .toSet()
            return parsed.ifEmpty { DEFAULT }
        }
    }
}

/**
 * One folder of the lists hub. The web stores folders as `customTabs` rows with
 * `type = 'folder'`, so [parentId] nestles them to any depth.
 */
data class ListFolder(
    val id: Long,
    val name: String,
    val parentId: Long?,
    val sortOrder: Int,
    val createdAt: Long,
    val updatedAt: Long = 0,
    val sourceId: String? = null,
)

/** One hub level: the folder (null for the root) plus the folders and lists it contains. */
data class ListsHubNode(
    val folder: ListFolder?,
    val childFolders: List<ListsHubNode> = emptyList(),
    val lists: List<CustomList> = emptyList(),
) {
    val isEmpty: Boolean get() = childFolders.isEmpty() && lists.isEmpty()
}

// Beyond this nesting a corrupt import is promoted back to the root instead of recursing on.
private const val MAX_HUB_DEPTH = 32

/**
 * Builds the hub hierarchy from flat rows. Parents are matched by id; a row whose parent is missing
 * (or forms a cycle with its ancestors) is promoted to the root rather than dropped, so a corrupt
 * web export can never hide a user's list.
 */

fun buildListsHub(folders: List<ListFolder>, lists: List<CustomList>): ListsHubNode {
    val byParent = folders.groupBy { it.parentId }
    val listsByFolder = lists.groupBy { it.folderId }
    val known = folders.mapTo(HashSet()) { it.id }
    val visited = HashSet<Long>()

    fun node(folder: ListFolder, depth: Int = 0): ListsHubNode {
        visited += folder.id
        val children = if (depth >= MAX_HUB_DEPTH) {
            emptyList()
        } else {
            byParent[folder.id].orEmpty()
                .sortedWith(compareBy<ListFolder> { it.sortOrder }.thenBy { it.id })
                .filter { it.id !in visited }
                .map { node(it, depth + 1) }
        }
        return ListsHubNode(
            folder = folder,
            childFolders = children,
            lists = listsByFolder[folder.id].orEmpty()
                .sortedWith(compareBy<CustomList> { it.sortOrder }.thenBy { it.id }),
        )
    }

    val rootNodes = byParent[null].orEmpty()
        .sortedWith(compareBy<ListFolder> { it.sortOrder }.thenBy { it.id }).map { node(it) }
    // A folder whose parent vanished, or that sits in a parent cycle, is promoted to the root:
    // a corrupt web export must never make a list unreachable.
    val orphanNodes = folders.sortedWith(compareBy<ListFolder> { it.sortOrder }.thenBy { it.id })
        .filter { it.id !in visited }
        .map { node(it) }

    return ListsHubNode(
        folder = null,
        childFolders = rootNodes + orphanNodes,
        lists = lists.filter { it.folderId == null || it.folderId !in known }
            .sortedWith(compareBy<CustomList> { it.sortOrder }.thenBy { it.id }),
    )
}

/** A watched/rated episode, projected from an `episodes` row for the history log. */
data class WatchedEpisode(
    val episodeId: Long?,
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val title: String?,
    val watchedAt: Long?,
    val userRating: Double?,
    /** The episode's own TMDB still, captured when it was marked watched. */
    val stillPath: String? = null,
)

/**
 * One episode the user scored, projected for the «تقييماتي» episodes tab and the profile's
 * activity rail.
 *
 * An episode rating is not tied to a watch: the row can be scored from the series screen before
 * (or without) marking it watched. The show supplies the artwork and the identity the card opens;
 * the episode supplies its own still, S/E pair and name.
 */
data class RatedEpisode(
    val episodeId: Long?,
    val showId: Long,
    val mediaType: String,
    val showTitle: String,
    val posterPath: String?,
    val backdropPath: String?,
    val season: Int,
    val episode: Int,
    val episodeTitle: String?,
    val stillPath: String?,
    /** The user's own score; null when only a <heart> or a review was written. */
    val rating: Double? = null,
    val isLiked: Boolean = false,
    val review: String? = null,
    /** When the score was last written; null for rows that predate the column. */
    val ratedAt: Long? = null,
    /** When the episode was watched, if it was; the display date falls back to it. */
    val watchedAt: Long? = null,
    /** The show's raw classification inputs, so an episode row can answer the anime filter. */
    val showGenreIds: List<Int> = emptyList(),
    val showOriginCountries: List<String> = emptyList(),
    val showOriginalLanguage: String? = null,
) {

    /** The key of a list item of this episode (`tv:<show>:s<n>:e<m>`), reused by both surfaces. */
    val key: String get() = "tv:$showId:s$season:e$episode"

    /** The date the row shows: the score's own date first, then the viewing's. */
    val date: Long? get() = ratedAt ?: watchedAt

    /** Opens the show behind the episode, never the episode itself. */
    fun toSummary(): MediaSummary = MediaSummary(
        mediaId = showId,
        mediaType = mediaType,
        title = showTitle.ifBlank { episodeTitle.orEmpty() },
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = backdropPath,
        overview = null,
        releaseDate = null,
        genreIds = showGenreIds,
        originCountries = showOriginCountries,
        originalLanguage = showOriginalLanguage,
    )
}

/**
 * One dated viewing in the watch log.
 *
 * A title-level entry (movie or whole series) has no [season]/[episode]; an episode entry carries
 * them plus the episode name, while [title] and [posterPath] belong to the show. The log is derived
 * from the watched flags, so a single source of truth records it: marking a title or episode
 * watched adds a dated entry, changing its date moves it, and clearing the flag removes it.
 */
data class WatchLogEntry(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    /** Wide cover of the work; the profile renders the log as landscape cards. */
    val backdropPath: String? = null,
    /** The episode's own still (16:9), set only on episode entries — never the show's poster. */
    val stillPath: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val watchedAt: Long,
    /** Classification inputs of the show/work, so the log can split the Anime category offline. */
    val genreIds: List<Int> = emptyList(),
    val originCountries: List<String> = emptyList(),
    val originalLanguage: String? = null,
) {

    val isEpisode: Boolean get() = season != null && episode != null

    val isMovie: Boolean get() = !isEpisode && mediaType == "movie"

    val isSeries: Boolean get() = !isEpisode && mediaType == "tv"

    /** True only for a Japanese animation series; an anime film is an ordinary movie. */
    val isAnime: Boolean get() = AnimeClassification.isAnime(
        mediaType = mediaType,
        genreIds = genreIds,
        originCountries = originCountries,
        originalLanguage = originalLanguage,
    )

    /** Stable LazyList key: one viewing target can appear only once in this derived log. */
    val key: String
        get() = if (isEpisode) {
            "episode:$mediaType:$mediaId:$season:$episode"
        } else {
            "title:$mediaType:$mediaId"
        }

    /** Opens the title behind the entry (the show for an episode). */
    fun toSummary(): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title.ifBlank { episodeTitle.orEmpty() },
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = backdropPath,
        overview = null,
        releaseDate = null,
    )
}

/**
 * A series with watched episodes but no completed flag: the "continue watching" rail.
 *
 * [watchedEpisodes] counts every watched episode; [lastSeason]/[lastEpisode] are the most recently
 * watched pair, which is the point the user should resume from. A completed series never appears
 * here (it lives in the watched grid and the log as one entry).
 */
data class ContinueWatchingShow(
    val mediaId: Long,
    val title: String,
    val posterPath: String?,
    /** Wide cover of the show; the profile's progress rail is landscape. */
    val backdropPath: String? = null,
    /**
     * Still of the episode the user stopped at: "continue watching" is about that episode, so its
     * own image wins over the show's cover. Null when the mark predates stills.
     */
    val lastEpisodeStillPath: String? = null,
    val watchedEpisodes: Int,
    val lastSeason: Int,
    val lastEpisode: Int,
    /**
     * Where to resume: the first episode of the run that is still unwatched — the hole the user
     * left behind, or the one after the latest viewing. Not [lastSeason]/[lastEpisode], which only
     * say where the user stopped.
     */
    val nextSeason: Int = lastSeason,
    val nextEpisode: Int = lastEpisode,
    val lastWatchedAt: Long = 0L,
) {
    fun toSummary(): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = "tv",
        title = title,
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = backdropPath,
        overview = null,
        releaseDate = null,
    )
}

/** Live counters for the library header, recomputed from Room on every write. */
data class LibraryStats(
    val rated: Int = 0,
    val watched: Int = 0,
    val watchlist: Int = 0,
    val liked: Int = 0,
    /** Liked episodes, reported beside the liked titles instead of being folded into them. */
    val likedEpisodes: Int = 0,
    val watchedEpisodes: Int = 0,
    val completedSeasons: Int = 0,
    /** Episodes the user scored themselves — «تقييماتي» counts them beside the titles. */
    val ratedEpisodes: Int = 0,
)

/** Snapshot handed to the export dialog: the list plus its ordered items. */
data class CustomListExport(
    val listName: String,
    val description: String?,
    val items: List<ListItem>,
    val exportedAt: Long,
    /**
     * True for a smart list: its rows are a **snapshot** of the rules' answer at [exportedAt], not
     * stored rows. The export says so, because the same rules may answer differently tomorrow.
     */
    val isSnapshot: Boolean = false,
    /** True when the list held more rows than the export cap, so the file is the first slice. */
    val isTruncated: Boolean = false,
)

/** Shared key format so Room rows and UI state agree on identity. */
fun libraryKey(mediaType: String, mediaId: Long): String = "$mediaType:$mediaId"
