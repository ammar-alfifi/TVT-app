package com.alfifi.tvtracker.core.domain.model

/** The six item kinds a custom list can hold (MODIFICATIONS §2.1). */
enum class ListItemType(val raw: String) {
    MOVIE("movie"),
    TV("tv"),
    SEASON("season"),
    EPISODE("episode"),
    PERSON("person"),
    CHARACTER("character"),
    ;

    companion object {
        fun fromRaw(raw: String): ListItemType? = entries.firstOrNull { it.raw == raw }
    }
}

/** Which image slot an item shows; drives the heterogeneous row rendering (MODIFICATIONS §2.3). */
enum class ListImageKind {
    POSTER,
    STILL,
    PROFILE,
    BACKDROP,
}

/**
 * A typed reference to one list item. [itemKey] follows the web's exact key rules so a Stage 7
 * Telegram sync passes lists between web and app without translation (MODIFICATIONS §2.1).
 */
sealed interface ListItemRef {

    val itemKey: String
    val itemType: ListItemType

    data class Movie(val mediaId: Long) : ListItemRef {
        override val itemKey: String get() = "movie:$mediaId"
        override val itemType: ListItemType get() = ListItemType.MOVIE
    }

    data class Series(val mediaId: Long) : ListItemRef {
        override val itemKey: String get() = "tv:$mediaId"
        override val itemType: ListItemType get() = ListItemType.TV
    }

    data class Season(val showId: Long, val seasonNumber: Int) : ListItemRef {
        override val itemKey: String get() = "tv:$showId:s$seasonNumber"
        override val itemType: ListItemType get() = ListItemType.SEASON
    }

    data class Episode(val showId: Long, val seasonNumber: Int, val episodeNumber: Int) : ListItemRef {
        override val itemKey: String get() = "tv:$showId:s$seasonNumber:e$episodeNumber"
        override val itemType: ListItemType get() = ListItemType.EPISODE
    }

    data class Person(val personId: Long) : ListItemRef {
        override val itemKey: String get() = "person:$personId"
        override val itemType: ListItemType get() = ListItemType.PERSON
    }

    data class Character(
        val personId: Long,
        val workId: Long,
        val isMovie: Boolean = false,
    ) : ListItemRef {
        override val itemKey: String
            get() = "character:$personId:$workId" + if (isMovie) ":movie" else ""
        override val itemType: ListItemType get() = ListItemType.CHARACTER
    }
}

/**
 * The public metadata a card shows next to its poster — the same chips the web fills from TMDB and
 * OMDb at render time.
 *
 * The web fetches this live for every card; the app captures it once during enrichment and stores
 * it, so an offline list still draws the full card. Every field is optional: a resolver that only
 * knows the title produces [EMPTY], and the card simply omits the chips it cannot fill.
 */
data class ListMeta(
    /** The public rating out of 10 (IMDb through OMDb, or TMDB's vote average). */
    val rating: Double? = null,
    /** How many people voted — the web's «الجمهور» chip. */
    val votes: Int? = null,
    val year: Int? = null,
    val runtimeMinutes: Int? = null,
    /** The producing network, or the first production company for a film. */
    val network: String? = null,
    val episodeCount: Int? = null,
    val seasonCount: Int? = null,
    val genres: List<String> = emptyList(),
    /**
     * The same genres as TMDB ids, so a row can name one in the app's language instead of the
     * wording the payload happened to carry. A row that only has [genres] names stays readable.
     */
    val genreIds: List<Int> = emptyList(),
    /** The short synopsis; the card clamps it, exactly like the web's 150-character slice. */
    val overview: String? = null,
    /** A landscape still for the episode/backdrop slot. */
    val stillPath: String? = null,
    /** TMDB's adult flag — drives the web's `+18` badge. */
    val isAdult: Boolean = false,
    /** The age classification when TMDB has one. */
    val ageRating: String? = null,
    /** Raw origin countries (`JP`/`CN`/…) — the anime classification input, stored raw (§2). */
    val originCountries: List<String> = emptyList(),
    /** Raw original language (`ja`/`zh`/`ko`/…); null when unknown. */
    val originalLanguage: String? = null,
) {
    /** True when there is nothing worth persisting. */
    val isEmpty: Boolean
        get() = rating == null && votes == null && year == null && runtimeMinutes == null &&
            network == null && episodeCount == null && seasonCount == null && genres.isEmpty() &&
            genreIds.isEmpty() && overview == null && stillPath == null && !isAdult && ageRating == null &&
            originCountries.isEmpty() && originalLanguage == null

    companion object {
        val EMPTY = ListMeta()
    }
}

/** Display data captured at add time so the list renders offline without a fetch (MODIFICATIONS §2.2). */
data class ListItemSnapshot(
    val title: String,
    val subtitle: String? = null,
    val workTitle: String? = null,
    val imagePath: String? = null,
    val imageKind: ListImageKind = ListImageKind.POSTER,
    /** The public chips the card draws; null for a person, who has no rating or runtime. */
    val meta: ListMeta? = null,
)

/**
 * The snapshot a list write takes from a row that is already on screen.
 *
 * A smart list's rows come from a query, so a personal edit has to write this list's own row first;
 * this is the shape it stores, and it is the same snapshot `addToList` takes from any other caller.
 */
fun ListItem.toSnapshot(): ListItemSnapshot = ListItemSnapshot(
    title = title,
    subtitle = subtitle,
    workTitle = workTitle,
    imagePath = imagePath,
    imageKind = imageKind,
    meta = meta,
)

/** One rendered row of a custom list. */
data class ListItem(
    val itemKey: String,
    val itemType: ListItemType,
    val title: String,
    val subtitle: String?,
    val workTitle: String?,
    val imagePath: String?,
    val imageKind: ListImageKind,
    val personalRating: Double?,
    val customImagePath: String?,
    val position: Int,
    /** When the item joined the list — the «تاريخ الإضافة» sort and the undo of a removal. */
    val addedAt: Long = 0,
    /** «أعجبني» — the web's `liked`. */
    val isLiked: Boolean = false,
    /** The web's free-text review. */
    val review: String? = null,
    /** When the user watched it, as the web recorded it. */
    val watchedDate: Long? = null,
    /** When the user last set the public rating; a pinned «تقييماتي» row dates itself by it. */
    val ratedAt: Long? = null,
    val reviewed: Boolean = false,
    /** The web's second (stacked) poster, downloaded locally. */
    val secondaryImagePath: String? = null,
    /** The web's raw poster value (`data:` URI or URL), kept so the data can travel back. */
    val customImageSource: String? = null,
    val secondaryImageSource: String? = null,
    /** The public chips (rating, year, genres, runtime…) captured at enrichment time. */
    val meta: ListMeta? = null,
) {
    val key: String get() = itemKey

    val isPersonLike: Boolean
        get() = itemType == ListItemType.PERSON || itemType == ListItemType.CHARACTER

    /** The effective image: a user-picked one wins over the captured snapshot. */
    val effectiveImagePath: String? get() = customImagePath ?: imagePath

    /**
     * Only an episode card stacks a second picture; every other kind keeps one image even if an
     * imported list still carries a `secondaryPoster` from the web.
     */
    val supportsSecondaryImage: Boolean get() = itemType == ListItemType.EPISODE

    /** The row splits its poster stack (primary on top, secondary below) when a second image exists. */
    val showsSecondaryPoster: Boolean
        get() = supportsSecondaryImage && !secondaryImagePath.isNullOrBlank()

    /** Detached snapshot for the details screen (media kinds only). */
    fun toSummary(): MediaSummary? = when (val ref = parseListItemKey(itemKey)) {
        is ListItemRef.Movie -> summary(ref.mediaId, "movie")
        is ListItemRef.Series -> summary(ref.mediaId, "tv")
        is ListItemRef.Season -> summary(ref.showId, "tv")
        is ListItemRef.Episode -> summary(ref.showId, "tv")
        is ListItemRef.Person, is ListItemRef.Character, null -> null
    }

    private fun summary(mediaId: Long, mediaType: String): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = workTitle ?: title,
        originalTitle = null,
        posterPath = effectiveImagePath,
        backdropPath = null,
        overview = null,
        releaseDate = null,
    )
}

/** Parses an item key back into its typed reference, or `null` when malformed. */
fun parseListItemKey(key: String): ListItemRef? {
    val parts = key.split(":")
    return when (parts.firstOrNull()) {
        "movie" -> parts.toMovieRef()
        "tv" -> parts.toTvRef()
        "person" -> if (parts.size == 2) {
            parts.getOrNull(1)?.toPositiveLongOrNull()?.let(ListItemRef::Person)
        } else {
            null
        }
        "character" -> parts.toCharacterRef()
        else -> null
    }
}

private fun List<String>.toMovieRef(): ListItemRef? =
    if (size == 2) getOrNull(1)?.toPositiveLongOrNull()?.let(ListItemRef::Movie) else null

/** `tv:<showId>`, `tv:<showId>:s<n>` and `tv:<showId>:s<n>:e<m>`. */
private fun List<String>.toTvRef(): ListItemRef? {
    val showId = getOrNull(1)?.toPositiveLongOrNull()
    return when (size) {
        2 -> showId?.let(ListItemRef::Series)
        3 -> showId?.let { id -> seasonNumber(this[2])?.let { ListItemRef.Season(id, it) } }
        4 -> showId?.let { id ->
            val season = seasonNumber(this[2])
            val episode = episodeNumber(this[3])
            if (season != null && episode != null) ListItemRef.Episode(id, season, episode) else null
        }
        else -> null
    }
}

private fun List<String>.toCharacterRef(): ListItemRef? {
    if (size !in 3..4) return null
    val personId = getOrNull(1)?.toPositiveLongOrNull()
    val workId = getOrNull(2)?.toPositiveLongOrNull()
    val kind = getOrNull(3)
    val kindKnown = kind == null || kind == "movie" || kind == "tv"
    return if (personId != null && workId != null && kindKnown) {
        ListItemRef.Character(personId, workId, isMovie = kind == "movie")
    } else {
        null
    }
}

private fun String.toPositiveLongOrNull(): Long? = toLongOrNull()?.takeIf { it > 0 }

private fun seasonNumber(part: String): Int? =
    if (part.startsWith("s")) part.removePrefix("s").toIntOrNull()?.takeIf { it >= 0 } else null

private fun episodeNumber(part: String): Int? =
    if (part.startsWith("e")) part.removePrefix("e").toIntOrNull()?.takeIf { it > 0 } else null

/**
 * The one personal-rating scale of the app:
 * 10 points in tenth-of-a-point steps (0.1).
 *
 * The web allowed 5 or 10 (`personalRatingScale`) with quarter/half steps; a 5-point value is
 * doubled on import and every rating we export back announces `personalRatingScale = 10`, so no
 * precision is lost in either direction. Ratings stored before the 0.1 grid existed are
 * multiples of 0.5, which are already points of the tenth grid — no migration is needed.
 */
object RatingScale {

    const val MAX = 10.0

    const val STEP = 0.1

    /** The scale the app writes back into a web backup. */
    const val WEB_SCALE = 10

    /** The legacy web scale whose values must be doubled. */
    const val LEGACY_WEB_SCALE = 5

    /** Snaps a value onto the 0–10 tenth-point grid; null stays null. */
    fun normalize(value: Double?): Double? = value?.takeIf { it.isFinite() }?.let {
        val steps = kotlin.math.round(it.coerceIn(0.0, MAX) / STEP)
        // Divide by ten rather than multiplying by 0.1: 83 * 0.1 is 8.300000000000001 while
        // 83 / 10.0 is the same double the literal 8.3 denotes, so a snapped rating reads back
        // exactly and compares equal everywhere it is stored, shown and re-saved.
        (steps / STEP_INVERSE).coerceIn(0.0, MAX)
    }

    /** A web personal rating on the unified scale (5-point lists are doubled). */
    fun fromWeb(value: Double?, webScale: Int): Double? {
        if (value == null || !value.isFinite() || value <= 0.0) return null
        return normalize(if (webScale == LEGACY_WEB_SCALE) value * 2 else value)
    }

    /**
     * The input step of [scale], expressed on the stored 0–10 grid.
     *
     * A five-point scale offers half stars (0.5 / 5 = 1.0 stored); the ten-point scale — the
     * app's own — offers tenths (0.1 stored). Storage never changes — only what the control allows.
     */
    fun stepFor(scale: Int): Double = if (scale == LEGACY_WEB_SCALE) 1.0 else STEP

    /** [value] snapped to the grid of [scale]. */
    fun normalizeTo(value: Double?, scale: Int): Double? = value?.takeIf { it.isFinite() }?.let {
        val step = stepFor(scale)
        if (step == STEP) return@let normalize(it)
        val steps = kotlin.math.round(it.coerceIn(0.0, MAX) / step)
        (steps * step).coerceIn(0.0, MAX)
    }

    /** Steps per point on the stored grid: dividing by it keeps tenth snaps exact (see [normalize]). */
    private const val STEP_INVERSE = 10.0

    /** The stored value as it reads on [scale]: 8.0 stored shows 4.0 on a five-point scale. */
    fun display(value: Double, scale: Int): Double =
        if (!value.isFinite() || scale <= 0) 0.0 else value.coerceIn(0.0, MAX) / MAX * scale

    /** A value entered on [scale], back on the stored grid. */
    fun fromDisplay(displayed: Double, scale: Int): Double =
        if (scale <= 0) {
            normalize(displayed) ?: 0.0
        } else {
            normalizeTo(displayed / scale * MAX, scale) ?: 0.0
        }
}
