package com.alfifi.tvtracker.core.domain.model

/**
 * The one canonical anime classification (ANIME_SUPPORT §2) — a derived predicate over the
 * existing movie/series identity, never a third kind and never a sync key.
 *
 * What is classified is the *raw origin* stored on a row ([originCountries] +
 * [originalLanguage]); the effective answer depends on the user's «include donghua» setting, so
 * toggling it reclassifies every row immediately with no re-enrichment and no new writes.
 *
 * Unknown origin is explicitly `false`: animation of unknown origin is never claimed as anime.
 */
object AnimeClassification {

    /** TMDB animation genre — the gate every anime predicate starts from. */
    const val ANIMATION_GENRE_ID = 16

    private val JAPANESE_COUNTRIES = setOf("JP")
    private val JAPANESE_LANGUAGES = setOf("ja")
    private val ASIAN_COUNTRIES = setOf("JP", "CN", "KR")
    private val ASIAN_LANGUAGES = setOf("ja", "zh", "ko")

    /** Japanese animation only (genre 16 ∧ JP/ja) — the D1-off default. */
    fun isJapaneseAnimation(
        genreIds: Collection<Int>,
        originCountries: Collection<String>,
        originalLanguage: String?,
    ): Boolean = ANIMATION_GENRE_ID in genreIds &&
        (
            originCountries.any { it.uppercase() in JAPANESE_COUNTRIES } ||
                originalLanguage?.lowercase() in JAPANESE_LANGUAGES
            )

    /** Japanese, Chinese or Korean animation (genre 16 ∧ JP/CN/KR or ja/zh/ko) — the D1-on set. */
    fun isAsianAnimation(
        genreIds: Collection<Int>,
        originCountries: Collection<String>,
        originalLanguage: String?,
    ): Boolean = ANIMATION_GENRE_ID in genreIds &&
        (
            originCountries.any { it.uppercase() in ASIAN_COUNTRIES } ||
                originalLanguage?.lowercase() in ASIAN_LANGUAGES
            )

    /** The effective classification under the current «include donghua» setting. */
    fun isAnime(
        genreIds: Collection<Int>,
        originCountries: Collection<String>,
        originalLanguage: String?,
        includeDonghua: Boolean,
    ): Boolean = if (includeDonghua) {
        isAsianAnimation(genreIds, originCountries, originalLanguage)
    } else {
        isJapaneseAnimation(genreIds, originCountries, originalLanguage)
    }
}

/** Effective anime classification of this summary under the current setting. */
fun MediaSummary.isAnime(includeDonghua: Boolean): Boolean = AnimeClassification.isAnime(
    genreIds = genreIds,
    originCountries = originCountries,
    originalLanguage = originalLanguage,
    includeDonghua = includeDonghua,
)
