package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The §2 edge cases of the canonical classification: anime is Japanese animation only, a
 * derived predicate over the existing movie/series identity. These tests also prove no third
 * kind is involved: every case is expressed purely through genre ids + raw origin.
 */
class AnimeClassificationTest {

    private fun classify(
        genres: List<Int>,
        countries: List<String>,
        language: String?,
    ): Boolean = AnimeClassification.isAnime(genres, countries, language)

    @Test
    fun `japanese animation is anime`() {
        assertThat(classify(listOf(16, 10759), listOf("JP"), "ja")).isTrue()
    }

    @Test
    fun `american cartoon is never anime`() {
        assertThat(classify(listOf(16, 35), listOf("US"), "en")).isFalse()
    }

    @Test
    fun `chinese and korean animation are never anime`() {
        assertThat(classify(listOf(16), listOf("CN"), "zh")).isFalse()
        assertThat(classify(listOf(16), listOf("KR"), "ko")).isFalse()
    }

    @Test
    fun `live action japanese drama is not anime`() {
        assertThat(classify(listOf(18), listOf("JP"), "ja")).isFalse()
    }

    @Test
    fun `a ghibli film is anime`() {
        assertThat(classify(listOf(16, 12), listOf("JP"), "ja")).isTrue()
    }

    @Test
    fun `a japanese american co production is anime`() {
        assertThat(classify(listOf(16), listOf("US", "JP"), "en")).isTrue()
    }

    @Test
    fun `unknown genre or unknown origin is never claimed as anime`() {
        assertThat(classify(emptyList(), listOf("JP"), "ja")).isFalse()
        assertThat(classify(listOf(16), emptyList(), null)).isFalse()
        assertThat(classify(listOf(16), listOf("FR"), "fr")).isFalse()
    }

    @Test
    fun `language alone carries the classification when the country list is empty`() {
        assertThat(classify(listOf(16), emptyList(), "ja")).isTrue()
        assertThat(classify(listOf(16), emptyList(), "zh")).isFalse()
    }

    @Test
    fun `media summary extension reads the stored raw fields`() {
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

        assertThat(anime.isAnime()).isTrue()
        assertThat(chinese.isAnime()).isFalse()
        assertThat(cartoon.isAnime()).isFalse()
    }
}
