package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The §2 edge cases of the canonical classification, pinned in both states of the
 * «include donghua» setting (D1). Anime is a derived predicate over the existing
 * movie/series identity — these tests also prove no third kind is involved: every case
 * is expressed purely through genre ids + raw origin.
 */
class AnimeClassificationTest {

    private fun classify(
        genres: List<Int>,
        countries: List<String>,
        language: String?,
        includeDonghua: Boolean,
    ): Boolean = AnimeClassification.isAnime(genres, countries, language, includeDonghua)

    @Test
    fun `japanese animation is anime in both states`() {
        assertThat(classify(listOf(16, 10759), listOf("JP"), "ja", includeDonghua = false)).isTrue()
        assertThat(classify(listOf(16, 10759), listOf("JP"), "ja", includeDonghua = true)).isTrue()
    }

    @Test
    fun `american cartoon is never anime`() {
        assertThat(classify(listOf(16, 35), listOf("US"), "en", includeDonghua = false)).isFalse()
        assertThat(classify(listOf(16, 35), listOf("US"), "en", includeDonghua = true)).isFalse()
    }

    @Test
    fun `chinese donghua is out by default and in when donghua is included`() {
        assertThat(classify(listOf(16), listOf("CN"), "zh", includeDonghua = false)).isFalse()
        assertThat(classify(listOf(16), listOf("CN"), "zh", includeDonghua = true)).isTrue()
    }

    @Test
    fun `korean animation follows the donghua setting`() {
        assertThat(classify(listOf(16), listOf("KR"), "ko", includeDonghua = false)).isFalse()
        assertThat(classify(listOf(16), listOf("KR"), "ko", includeDonghua = true)).isTrue()
    }

    @Test
    fun `live action japanese drama is not anime`() {
        assertThat(classify(listOf(18), listOf("JP"), "ja", includeDonghua = false)).isFalse()
        assertThat(classify(listOf(18), listOf("JP"), "ja", includeDonghua = true)).isFalse()
    }

    @Test
    fun `a ghibli film is anime`() {
        assertThat(classify(listOf(16, 12), listOf("JP"), "ja", includeDonghua = false)).isTrue()
    }

    @Test
    fun `a japanese american co production is anime`() {
        assertThat(classify(listOf(16), listOf("US", "JP"), "en", includeDonghua = false)).isTrue()
    }

    @Test
    fun `unknown genre or unknown origin is never claimed as anime`() {
        assertThat(classify(emptyList(), listOf("JP"), "ja", includeDonghua = true)).isFalse()
        assertThat(classify(listOf(16), emptyList(), null, includeDonghua = false)).isFalse()
        assertThat(classify(listOf(16), emptyList(), null, includeDonghua = true)).isFalse()
        assertThat(classify(listOf(16), listOf("FR"), "fr", includeDonghua = true)).isFalse()
    }

    @Test
    fun `language alone carries the classification when the country list is empty`() {
        assertThat(classify(listOf(16), emptyList(), "ja", includeDonghua = false)).isTrue()
        assertThat(classify(listOf(16), emptyList(), "zh", includeDonghua = false)).isFalse()
        assertThat(classify(listOf(16), emptyList(), "zh", includeDonghua = true)).isTrue()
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
        val donghua = anime.copy(originCountries = listOf("CN"), originalLanguage = "zh")
        val cartoon = anime.copy(originCountries = listOf("US"), originalLanguage = "en")

        assertThat(anime.isAnime(includeDonghua = false)).isTrue()
        assertThat(donghua.isAnime(includeDonghua = false)).isFalse()
        assertThat(donghua.isAnime(includeDonghua = true)).isTrue()
        assertThat(cartoon.isAnime(includeDonghua = true)).isFalse()
    }
}
