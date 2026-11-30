package com.alfifi.tvtracker.core.domain.model

/**
 * What a smart list narrows the catalog to, as picked by the user.
 *
 * A smart list is a saved rule set, not a saved set of items: the list is evaluated on every read,
 * so an item enters it the moment it matches and leaves it the moment it stops matching.
 *
 * Every field is optional, and `null` means "this rule is off" — the empty rule set is therefore
 * the widest list (every work the app knows), which is exactly what a new smart list starts as.
 */
data class SmartListRules(
    /** `movie`, `tv`, or null for both kinds. */
    val mediaType: String? = null,
    /** First release year, inclusive. */
    val yearFrom: Int? = null,
    /** Last release year, inclusive. */
    val yearTo: Int? = null,
    /** Public (IMDb) score floor. A work with no score never satisfies it. */
    val minImdbRating: Double? = null,
    /** The user's own score floor; only rated works can satisfy it. */
    val minUserRating: Double? = null,
    val status: SmartListStatus = SmartListStatus.ANY,
) {
    /** True when no rule is set, so the list is simply the whole catalog. */
    val isWideOpen: Boolean
        get() = mediaType == null && yearFrom == null && yearTo == null &&
            minImdbRating == null && minUserRating == null && status == SmartListStatus.ANY

    /** Years in the order the range reads, so a reversed pick still means the same window. */
    val yearRange: IntRange?
        get() {
            val from = yearFrom ?: return yearTo?.let { it..it }
            val to = yearTo ?: return from..from
            return minOf(from, to)..maxOf(from, to)
        }

    /**
     * The default name of a list built from these rules, as language-free parts
     * («لم أشاهدها · 2000–2016 · IMDb ≥ 8» becomes four parts the UI localizes).
     *
     * The name is only a suggestion: the user may rename the list, and renaming never touches the
     * rules. Keeping the parts language-free is what lets the English UI produce an English name;
     * the text lives in the library module's resources.
     */
    fun nameParts(): List<SmartListNamePart> {
        val parts = buildList {
            when (status) {
                SmartListStatus.UNWATCHED -> add(SmartListNamePart.Unwatched)
                SmartListStatus.WATCHED -> add(SmartListNamePart.Watched)
                SmartListStatus.WATCHLIST -> add(SmartListNamePart.Watchlist)
                SmartListStatus.LIKED -> add(SmartListNamePart.Liked)
                SmartListStatus.ANY -> Unit
            }
            when (mediaType) {
                MEDIA_TYPE_MOVIE -> add(SmartListNamePart.Movies)
                MEDIA_TYPE_TV -> add(SmartListNamePart.Series)
                MEDIA_TYPE_EPISODE -> add(SmartListNamePart.Episodes)
                else -> Unit
            }
            yearPart()?.let(::add)
            minImdbRating?.let { add(SmartListNamePart.ImdbFloor(it)) }
            minUserRating?.let { add(SmartListNamePart.MyRatingFloor(it)) }
        }
        return parts.ifEmpty { listOf(SmartListNamePart.Everything) }
    }

    private fun yearPart(): SmartListNamePart? {
        val from = yearFrom
        val to = yearTo
        return when {
            from == null && to == null -> null
            from == null -> SmartListNamePart.YearUntil(to!!)
            to == null -> SmartListNamePart.YearFrom(from)
            from == to -> SmartListNamePart.Year(from)
            else -> SmartListNamePart.YearRange(minOf(from, to), maxOf(from, to))
        }
    }

    companion object {
        const val MEDIA_TYPE_MOVIE = "movie"
        const val MEDIA_TYPE_TV = "tv"

        /** A smart list of episodes, read from the tracked `episodes` instead of the catalog. */
        const val MEDIA_TYPE_EPISODE = "episode"

        /** The separator of the generated name; also the one the list screens use. */
        const val NAME_SEPARATOR = " · "

        /** The widest rule set: every work the app knows about. */
        val ALL: SmartListRules = SmartListRules()

        /** `8.0` reads as `8`, `7.5` stays `7.5`. */
        fun ratingText(value: Double): String =
            if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
    }
}

/**
 * One language-free piece of a smart list's suggested name. The UI maps each part to a resource;
 * the domain never holds user-visible text (BUG-03).
 */
sealed interface SmartListNamePart {
    /** No rule at all: «كل الأعمال» / «Everything». */
    data object Everything : SmartListNamePart
    data object Unwatched : SmartListNamePart
    data object Watched : SmartListNamePart
    data object Watchlist : SmartListNamePart
    data object Liked : SmartListNamePart
    data object Movies : SmartListNamePart
    data object Series : SmartListNamePart
    data object Episodes : SmartListNamePart
    data class Year(val year: Int) : SmartListNamePart
    data class YearFrom(val year: Int) : SmartListNamePart
    data class YearUntil(val year: Int) : SmartListNamePart
    data class YearRange(val from: Int, val to: Int) : SmartListNamePart
    data class ImdbFloor(val rating: Double) : SmartListNamePart
    data class MyRatingFloor(val rating: Double) : SmartListNamePart
}

/** A rule set's current size and first poster, shown to the user while they edit the rules. */
data class SmartListPreview(val itemCount: Int, val coverPath: String?)

/**
 * The watch-state rule of a smart list.
 *
 * [UNWATCHED] is the one that reads past the library: it keeps every work without a watched flag,
 * including works the user has no `user_media` row for at all.
 */
enum class SmartListStatus(val code: Int) {
    ANY(0),
    UNWATCHED(1),
    WATCHED(2),
    WATCHLIST(3),
    LIKED(4),
    ;

    companion object {
        /** Unknown codes (a newer build wrote them) fall back to the widest rule. */
        fun fromCode(code: Int): SmartListStatus = entries.firstOrNull { it.code == code } ?: ANY
    }
}
