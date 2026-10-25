package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.network.model.TmdbCountryDto
import com.alfifi.tvtracker.core.network.model.TmdbCreatorDto
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbLanguageDto
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbNetworkDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import com.alfifi.tvtracker.core.network.model.TmdbReviewAuthorDto
import com.alfifi.tvtracker.core.network.model.TmdbReviewDto
import com.alfifi.tvtracker.core.network.model.TmdbReviewsDto
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Trakt-parity fields must survive the TMDB → domain mapping (and unknown fields must not). */
class DetailsMapperParityTest {

    @Test
    fun `maps reviews with author fallbacks and newest first`() {
        val details = TmdbDetailsResponse(
            id = 1396,
            name = "Breaking Bad",
            reviews = TmdbReviewsDto(
                results = listOf(
                    review(id = "old", createdAt = "2019-01-01T00:00:00Z", rating = 8.0),
                    review(id = "new", createdAt = "2021-01-01T00:00:00Z", rating = null),
                    review(id = "blank", createdAt = "2022-01-01T00:00:00Z", rating = 10.0, content = "  "),
                ),
            ),
        )

        val domain = CachedDetailsPayload(details = details, fetchedAt = 0L).toDomain("tv")

        assertThat(domain.reviews.map { it.id }).containsExactly("new", "old").inOrder()
        assertThat(domain.reviews.first().author).isEqualTo("Display Name")
        assertThat(domain.reviews.first().avatarPath).isEqualTo("avatar.jpg")
        assertThat(domain.reviews.first().rating).isNull()
    }

    @Test
    fun `maps similar titles without the title itself`() {
        val details = TmdbDetailsResponse(
            id = 1396,
            name = "Breaking Bad",
            similar = TmdbPagedResponse(
                results = listOf(
                    TmdbMediaDto(id = 1396, name = "Breaking Bad"),
                    TmdbMediaDto(id = 94605, name = "Arcane"),
                ),
            ),
        )

        val domain = CachedDetailsPayload(details = details, fetchedAt = 0L).toDomain("tv")

        assertThat(domain.similar.map { it.mediaId }).containsExactly(94605L)
    }

    @Test
    fun `maps origin metadata and creators`() {
        val details = TmdbDetailsResponse(
            id = 1396,
            name = "Breaking Bad",
            productionCountries = listOf(
                TmdbCountryDto(code = "US", name = "United States of America"),
                TmdbCountryDto(code = "US", name = "United States of America"),
            ),
            spokenLanguages = listOf(
                TmdbLanguageDto(code = "en", name = "English"),
                TmdbLanguageDto(code = "de", name = "German"),
            ),
            productionCompanies = listOf(
                TmdbNetworkDto(id = 1, name = "Sony Pictures Television"),
            ),
            createdBy = listOf(
                TmdbCreatorDto(id = 66633, name = "Vince Gilligan"),
            ),
        )

        val domain = CachedDetailsPayload(details = details, fetchedAt = 0L).toDomain("tv")

        assertThat(domain.countries).containsExactly("United States of America")
        assertThat(domain.languages).containsExactly("English", "German").inOrder()
        assertThat(domain.studios.map { it.name }).containsExactly("Sony Pictures Television")
        assertThat(domain.creators.map { it.name }).containsExactly("Vince Gilligan")
        assertThat(domain.creators.first().personId).isEqualTo(66633L)
    }

    private fun review(
        id: String,
        createdAt: String,
        rating: Double?,
        content: String = "A review body",
    ) = TmdbReviewDto(
        id = id,
        author = "username",
        authorDetails = TmdbReviewAuthorDto(
            name = "Display Name",
            avatarPath = "/avatar.jpg",
            rating = rating,
        ),
        content = content,
        createdAt = createdAt,
        url = "https://www.themoviedb.org/review/$id",
    )
}
