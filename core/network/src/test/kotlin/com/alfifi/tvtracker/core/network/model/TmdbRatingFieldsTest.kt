package com.alfifi.tvtracker.core.network.model

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import org.junit.Test

/**
 * Every community statistic the app shows is IMDb-sourced, so TMDB's own rating fields are gone from
 * the DTOs. The proxy still ships them, so the converter's `Json { ignoreUnknownKeys = true }` must
 * tolerate them — while the image-level `vote_average` (the poster/logo quality score) stays mapped.
 */
@OptIn(ExperimentalSerializationApi::class)
class TmdbRatingFieldsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `a media payload carrying TMDB statistics still parses`() {
        val payload =
            """
            {"id":278,"title":"The Shawshank Redemption","vote_average":8.7,
             "vote_count":27000,"popularity":95.3,"release_date":"1994-09-23"}
            """.trimIndent()

        val media = json.decodeFromString(TmdbMediaDto.serializer(), payload)

        assertThat(media.id).isEqualTo(278)
        assertThat(media.title).isEqualTo("The Shawshank Redemption")
        assertThat(media.releaseDate).isEqualTo("1994-09-23")
    }

    @Test
    fun `the title and episode DTOs no longer expose a TMDB score or vote count`() {
        // `popularity` and (on the list DTO only) `vote_count` are deliberate exceptions
        // (ANIME_SUPPORT Cards 2/7 follow-up): read only as merge/order keys of the anime
        // scopes and charts, never displayed — every shown statistic stays IMDb-sourced,
        // and vote_average remains unmapped everywhere.
        assertThat(TmdbMediaDto.serializer().descriptor.elementNames.toList())
            .doesNotContain("vote_average")
        assertThat(TmdbDetailsResponse.serializer().descriptor.elementNames.toList())
            .containsNoneOf("vote_average", "vote_count")
        assertThat(TmdbEpisodeDto.serializer().descriptor.elementNames.toList())
            .containsNoneOf("vote_average", "vote_count")
    }

    @Test
    fun `the image DTO keeps its quality vote_average`() {
        assertThat(TmdbImageDto.serializer().descriptor.elementNames.toList())
            .contains("vote_average")
    }
}
