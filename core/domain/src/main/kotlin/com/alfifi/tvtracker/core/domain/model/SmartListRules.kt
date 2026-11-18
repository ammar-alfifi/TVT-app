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
     * The default name of a list built from these rules («لم أشاهدها · 2000–2016 · IMDb ≥ 8»).
     *
     * The name is only a suggestion: the user may rename the list, and renaming never touches the
     * rules.
     */
    fun suggestedName(): String {
        val parts = buildList {
            status.label?.let(::add)
            mediaTypeLabel()?.let(::add)
            yearLabel()?.let(::add)
            minImdbRating?.let { add("IMDb ≥ ${ratingText(it)}") }
            minUserRating?.let { add("تقييمي ≥ ${ratingText(it)}") }
        }
        return parts.ifEmpty { listOf("كل الأعمال") }.joinToString(NAME_SEPARATOR)
    }

    private fun mediaTypeLabel(): String? = when (mediaType) {
        MEDIA_TYPE_MOVIE -> "أفلام"
        MEDIA_TYPE_TV -> "مسلسلات"
        MEDIA_TYPE_EPISODE -> "حلقات"
        else -> null
    }

    private fun yearLabel(): String? {
        val from = yearFrom
        val to = yearTo
        return when {
            from == null && to == null -> null
            from == null -> "حتى $to"
            to == null -> "من $from"
            from == to -> "$from"
            else -> "${minOf(from, to)}–${maxOf(from, to)}"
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

/** A rule set's current size and first poster, shown to the user while they edit the rules. */
data class SmartListPreview(val itemCount: Int, val coverPath: String?)

/**
 * The watch-state rule of a smart list.
 *
 * [UNWATCHED] is the one that reads past the library: it keeps every work without a watched flag,
 * including works the user has no `user_media` row for at all.
 */
enum class SmartListStatus(val code: Int, val label: String?) {
    ANY(0, null),
    UNWATCHED(1, "لم أشاهدها"),
    WATCHED(2, "شاهدتها"),
    WATCHLIST(3, "في قائمة الانتظار"),
    LIKED(4, "أعجبني"),
    ;

    companion object {
        /** Unknown codes (a newer build wrote them) fall back to the widest rule. */
        fun fromCode(code: Int): SmartListStatus = entries.firstOrNull { it.code == code } ?: ANY
    }
}
