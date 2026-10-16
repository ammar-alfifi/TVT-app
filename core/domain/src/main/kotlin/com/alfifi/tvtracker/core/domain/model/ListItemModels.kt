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

/** Display data captured at add time so the list renders offline without a fetch (MODIFICATIONS §2.2). */
data class ListItemSnapshot(
    val title: String,
    val subtitle: String? = null,
    val workTitle: String? = null,
    val imagePath: String? = null,
    val imageKind: ListImageKind = ListImageKind.POSTER,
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
) {
    val key: String get() = itemKey

    val isPersonLike: Boolean
        get() = itemType == ListItemType.PERSON || itemType == ListItemType.CHARACTER

    /** The effective image: a user-picked one wins over the captured snapshot. */
    val effectiveImagePath: String? get() = customImagePath ?: imagePath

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
        voteAverage = null,
        releaseDate = null,
    )
}

/** Parses an item key back into its typed reference, or `null` when malformed. */
fun parseListItemKey(key: String): ListItemRef? {
    val parts = key.split(":")
    return when (parts.firstOrNull()) {
        "movie" -> parts.getOrNull(1)?.toLongOrNull()?.let(ListItemRef::Movie)
        "tv" -> when {
            parts.size == 2 -> parts.getOrNull(1)?.toLongOrNull()?.let(ListItemRef::Series)
            parts.size == 3 -> parts.getOrNull(1)?.toLongOrNull()?.let { showId ->
                seasonNumber(parts[2])?.let { season -> ListItemRef.Season(showId, season) }
            }
            parts.size == 4 -> parts.getOrNull(1)?.toLongOrNull()?.let { showId ->
                val season = seasonNumber(parts[2]) ?: return null
                val episode = episodeNumber(parts[3]) ?: return null
                ListItemRef.Episode(showId, season, episode)
            }
            else -> null
        }
        "person" -> parts.getOrNull(1)?.toLongOrNull()?.let(ListItemRef::Person)
        "character" -> {
            val personId = parts.getOrNull(1)?.toLongOrNull()
            val workId = parts.getOrNull(2)?.toLongOrNull()
            if (personId != null && workId != null) {
                ListItemRef.Character(personId, workId, isMovie = parts.getOrNull(3) == "movie")
            } else {
                null
            }
        }
        else -> null
    }
}

private fun seasonNumber(part: String): Int? = part.removePrefix("s").toIntOrNull()

private fun episodeNumber(part: String): Int? = part.removePrefix("e").toIntOrNull()
