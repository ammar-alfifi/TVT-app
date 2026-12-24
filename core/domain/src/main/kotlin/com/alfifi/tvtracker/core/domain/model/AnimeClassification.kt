package com.alfifi.tvtracker.core.domain.model

/**
 * The one canonical anime classification (ANIME_SUPPORT §2) — a derived predicate over the
 * existing movie/series identity, never a third kind and never a sync key.
 *
 * Anime is Japanese animation only: genre 16 ∧ (origin JP or original language ja), read from
 * the raw origin stored on a row. Unknown origin is explicitly `false`: animation of unknown
 * origin is never claimed as anime.
 */
object AnimeClassification {

    /** TMDB animation genre — the gate every anime predicate starts from. */
    const val ANIMATION_GENRE_ID = 16

    private val JAPANESE_COUNTRIES = setOf("JP")
    private val JAPANESE_LANGUAGES = setOf("ja")

    /** Japanese animation (genre 16 ∧ JP/ja). */
    fun isAnime(
        genreIds: Collection<Int>,
        originCountries: Collection<String>,
        originalLanguage: String?,
    ): Boolean = ANIMATION_GENRE_ID in genreIds &&
        (
            originCountries.any { it.uppercase() in JAPANESE_COUNTRIES } ||
                originalLanguage?.lowercase() in JAPANESE_LANGUAGES
            )
}

/** Whether this summary is Japanese anime. */
fun MediaSummary.isAnime(): Boolean = AnimeClassification.isAnime(
    genreIds = genreIds,
    originCountries = originCountries,
    originalLanguage = originalLanguage,
)
