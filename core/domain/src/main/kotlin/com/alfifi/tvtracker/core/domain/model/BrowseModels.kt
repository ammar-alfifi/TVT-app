package com.alfifi.tvtracker.core.domain.model

/** A TMDB genre (localized name comes from the requested language). */
data class Genre(
    val id: Int,
    val name: String,
)

/** A TMDB watch provider (streaming service) filtered to the configured region. */
data class WatchProvider(
    val id: Int,
    val name: String,
    val logoPath: String?,
)

/** Lightweight person used in search results and favorites. */
data class PersonSummary(
    val id: Long,
    val name: String,
    val profilePath: String?,
    val knownForDepartment: String?,
)

/** Full person payload for the person screen (bio + known-for credits). */
data class PersonDetail(
    val person: PersonSummary,
    val biography: String?,
    val birthday: String?,
    val placeOfBirth: String?,
    val credits: List<MediaSummary>,
)

/** Unified search result (multi-search returns mixed media and people). */
sealed interface SearchResult {
    val id: Long

    data class Media(val summary: MediaSummary) : SearchResult {
        override val id: Long get() = summary.mediaId
    }

    data class Person(val summary: PersonSummary) : SearchResult {
        override val id: Long get() = summary.id
    }
}
