package com.alfifi.tvtracker.core.domain.model

/**
 * The one canonical anime classification.
 *
 * Anime is an independent category over the app's own content: Japanese animation **series only**
 * (TMDB kind `tv`, genre 16, and origin `JP` or original language `ja`). Japanese animation films
 * are ordinary animation movies, never anime: the medium is the same, but the category is not.
 *
 * The identity stored and synced stays the ordinary `tv` key; the category is derived from the
 * raw fields every row already carries, so classification is offline-first and never needs a
 * migration or a new sync key.
 */
object AnimeClassification {

    /** TMDB animation genre — the gate every anime predicate starts from. */
    const val ANIMATION_GENRE_ID = 16

    /** The only media kind anime may be: a series, never a film. */
    const val ANIME_MEDIA_TYPE = "tv"

    private val JAPANESE_COUNTRIES = setOf("JP")
    private val JAPANESE_LANGUAGES = setOf("ja")

    /** Japanese animation series (kind tv ∧ genre 16 ∧ JP/ja). */
    @Suppress("LongParameterList")
    fun isAnime(
        mediaType: String?,
        genreIds: Collection<Int>,
        originCountries: Collection<String>,
        originalLanguage: String?,
    ): Boolean = mediaType == ANIME_MEDIA_TYPE &&
        ANIMATION_GENRE_ID in genreIds &&
        (
            originCountries.any { it.uppercase() in JAPANESE_COUNTRIES } ||
                originalLanguage?.lowercase() in JAPANESE_LANGUAGES
            )

    /** True for any Japanese animation (series or film) — the broader animation facet. */
    fun isJapaneseAnimation(
        genreIds: Collection<Int>,
        originCountries: Collection<String>,
        originalLanguage: String?,
    ): Boolean = ANIMATION_GENRE_ID in genreIds &&
        (
            originCountries.any { it.uppercase() in JAPANESE_COUNTRIES } ||
                originalLanguage?.lowercase() in JAPANESE_LANGUAGES
            )
}

/** Whether this summary is Japanese anime (anime series only; anime films are animation). */
fun MediaSummary.isAnime(): Boolean = AnimeClassification.isAnime(
    mediaType = mediaType,
    genreIds = genreIds,
    originCountries = originCountries,
    originalLanguage = originalLanguage,
)

/** Whether this tracked library row is Japanese anime. */
fun LibraryEntry.isAnime(): Boolean = AnimeClassification.isAnime(
    mediaType = mediaType,
    genreIds = genreIds,
    originCountries = originCountries,
    originalLanguage = originalLanguage,
)
