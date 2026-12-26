package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The canonical anime category: Japanese animation series only. Japanese animation films are
 * ordinary animation movies and never anime, even though they share the same medium.
 */
class AnimeClassificationTest {

    private fun classify(
        mediaType: String?,
        genres: List<Int>,
        countries: List<String>,
        language: String?,
    ): Boolean = AnimeClassification.isAnime(mediaType, genres, countries, language)

    @Test
    fun `japanese animation series is anime`() {
        assertThat(classify("tv", listOf(16, 10759), listOf("JP"), "ja")).isTrue()
    }

    @Test
    fun `japanese animation films are animation, never anime`() {
        assertThat(classify("movie", listOf(16, 12), listOf("JP"), "ja")).isFalse()
        // The broader animation facet still recognises the film.
        assertThat(
            AnimeClassification.isJapaneseAnimation(listOf(16, 12), listOf("JP"), "ja"),
        ).isTrue()
    }

    @Test
    fun `american cartoon is never anime`() {
        assertThat(classify("tv", listOf(16, 35), listOf("US"), "en")).isFalse()
    }

    @Test
    fun `chinese and korean animation are never anime`() {
        assertThat(classify("tv", listOf(16), listOf("CN"), "zh")).isFalse()
        assertThat(classify("tv", listOf(16), listOf("KR"), "ko")).isFalse()
    }

    @Test
    fun `live action japanese drama is not anime`() {
        assertThat(classify("tv", listOf(18), listOf("JP"), "ja")).isFalse()
    }

    @Test
    fun `a japanese american co production series is anime`() {
        assertThat(classify("tv", listOf(16), listOf("US", "JP"), "en")).isTrue()
    }

    @Test
    fun `unknown genre kind or origin is never claimed as anime`() {
        assertThat(classify("tv", emptyList(), listOf("JP"), "ja")).isFalse()
        assertThat(classify("tv", listOf(16), emptyList(), null)).isFalse()
        assertThat(classify("tv", listOf(16), listOf("FR"), "fr")).isFalse()
        assertThat(classify(null, listOf(16), listOf("JP"), "ja")).isFalse()
    }

    @Test
    fun `language alone carries the classification when the country list is empty`() {
        assertThat(classify("tv", listOf(16), emptyList(), "ja")).isTrue()
        assertThat(classify("tv", listOf(16), emptyList(), "zh")).isFalse()
    }

    @Test
    fun `media summary extension reads the stored raw fields and its kind`() {
        val anime = MediaSummary(
            mediaId = 37854,
            mediaType = "tv",
            title = "ون بيس",
            originalTitle = null,
            posterPath = null,
            backdropPath = null,
            overview = null,
            releaseDate = null,
            genreIds = listOf(16, 10759),
            originCountries = listOf("JP"),
            originalLanguage = "ja",
        )
        val chinese = anime.copy(originCountries = listOf("CN"), originalLanguage = "zh")
        val cartoon = anime.copy(originCountries = listOf("US"), originalLanguage = "en")
        val animeFilm = anime.copy(mediaType = "movie")

        assertThat(anime.isAnime()).isTrue()
        assertThat(chinese.isAnime()).isFalse()
        assertThat(cartoon.isAnime()).isFalse()
        assertThat(animeFilm.isAnime()).isFalse()
    }
}
