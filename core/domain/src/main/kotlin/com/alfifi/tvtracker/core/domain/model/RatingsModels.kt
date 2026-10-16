package com.alfifi.tvtracker.core.domain.model

/** Which service a displayed rating came from — drives the visual source distinction. */
enum class RatingSource(val raw: String) {
    IMDB("IMDB"),
    ;

    companion object {
        fun fromRaw(raw: String?): RatingSource? = entries.firstOrNull { it.raw == raw }
    }
}

/** A community score ready to render, with its provenance. */
data class RatingValue(
    val value: Double,
    val votes: Int? = null,
    val source: RatingSource,
)

/** Identity of a title in the rating cache: its media type (`movie`/`tv`) and TMDB id. */
data class MediaRef(val mediaType: String, val mediaId: Long)
