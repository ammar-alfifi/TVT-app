package com.alfifi.tvtracker.core.network.model

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * The list payload really carries `origin_country` (array) and `original_language` (Card 0,
 * verified live against the proxy): the DTO must keep both — dropping them made classification
 * from list payloads impossible. The sample mirrors the live One Piece record.
 */
class TmdbAnimeFieldsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `list payload decodes origin language and popularity`() {
        val payload = """{"page":1,"total_pages":276,"results":[{""" +
            """"id":37854,"name":"One Piece","original_name":"ワンピース","genre_ids":[16,10759],""" +
            """"origin_country":["JP"],"original_language":"ja","popularity":163.1805,"vote_count":5685}]}"""

        val dto = json.decodeFromString<TmdbPagedResponse>(payload).results.single()

        assertThat(dto.originCountry).containsExactly("JP")
        assertThat(dto.originalLanguage).isEqualTo("ja")
        assertThat(dto.popularity).isEqualTo(163.1805)
        assertThat(dto.voteCount).isEqualTo(5685)
    }

    @Test
    fun `missing origin fields decode as unknown, never guessed`() {
        val payload = """{"id":999,"name":"Unknown","genre_ids":[16]}"""

        val dto = json.decodeFromString<TmdbMediaDto>(payload)

        assertThat(dto.originCountry).isEmpty()
        assertThat(dto.originalLanguage).isNull()
    }

    @Test
    fun `details payload decodes the title level origin array`() {
        val payload = """{"id":37854,"name":"One Piece","origin_country":["JP"],""" +
            """"original_language":"ja","production_companies":[{"id":270,"name":"Toei","origin_country":"JP"}]}"""

        val dto = json.decodeFromString<TmdbDetailsResponse>(payload)

        assertThat(dto.originCountry).containsExactly("JP")
        assertThat(dto.originalLanguage).isEqualTo("ja")
    }
}
