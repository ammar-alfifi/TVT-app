package com.alfifi.tvtracker.feature.library.ui

import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.personId
import com.alfifi.tvtracker.core.domain.model.toSummary
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SharedListPayloadTest {

    @Test
    fun `a tmdb relative poster path survives`() {
        assertThat(sanitizedPoster("/abc123.jpg")).isEqualTo("/abc123.jpg")
        assertThat(sanitizedPoster("  /abc123.jpg ")).isEqualTo("/abc123.jpg")
    }

    @Test
    fun `a tmdb cdn url is reduced to its path`() {
        assertThat(sanitizedPoster("https://image.tmdb.org/t/p/w342/abc123.jpg"))
            .isEqualTo("/abc123.jpg")
    }

    @Test
    fun `a poster from any other origin is dropped`() {
        // Opening a link must never make the device fetch from the sender's host,
        // and local schemes are not pictures a recipient may be handed either.
        assertThat(sanitizedPoster("https://attacker.example/track.gif")).isNull()
        assertThat(sanitizedPoster("http://image.tmdb.org/t/p/w342/abc123.jpg")).isNull()
        assertThat(sanitizedPoster("//attacker.example/track.gif")).isNull()
        assertThat(sanitizedPoster("file:///data/poster.jpg")).isNull()
        assertThat(sanitizedPoster("content://media/external/poster")).isNull()
        assertThat(sanitizedPoster("data:image/png;base64,iVBORw0KGgo=")).isNull()
        assertThat(sanitizedPoster(null)).isNull()
        assertThat(sanitizedPoster("")).isNull()
    }

    @Test
    fun `a movie row opens its details summary`() {
        val row = SharedContentItem(key = "movie:603", title = "المصفوفة", posterPath = "/f89.jpg", year = 1999)

        val summary = row.toSummary()

        assertThat(summary?.mediaId).isEqualTo(603L)
        assertThat(summary?.mediaType).isEqualTo("movie")
        assertThat(summary?.title).isEqualTo("المصفوفة")
        assertThat(summary?.posterPath).isEqualTo("/f89.jpg")
        assertThat(summary?.releaseDate).isEqualTo("1999")
        assertThat(row.personId()).isNull()
    }

    @Test
    fun `season and episode rows open their series`() {
        val season = SharedContentItem(key = "tv:1396:s2", title = "مسلسل")
        val episode = SharedContentItem(key = "tv:1396:s2:e4", title = "مسلسل")

        assertThat(season.toSummary()?.mediaId).isEqualTo(1396L)
        assertThat(season.toSummary()?.mediaType).isEqualTo("tv")
        assertThat(episode.toSummary()?.mediaId).isEqualTo(1396L)
        assertThat(episode.toSummary()?.mediaType).isEqualTo("tv")
    }

    @Test
    fun `person and character rows point at the person, not a title page`() {
        val person = SharedContentItem(key = "person:31", title = "ممثل")
        val character = SharedContentItem(key = "character:31:603", title = "ممثل")

        assertThat(person.toSummary()).isNull()
        assertThat(person.personId()).isEqualTo(31L)
        assertThat(character.personId()).isEqualTo(31L)
    }

    @Test
    fun `a malformed key opens nothing`() {
        val row = SharedContentItem(key = "movie:abc", title = "وهمي")

        assertThat(row.toSummary()).isNull()
        assertThat(row.personId()).isNull()
    }

    @Test
    @OptIn(ExperimentalEncodingApi::class)
    fun `a url-safe unpadded link decodes to the same rows`() {
        val json = """{"name":"قائمة","items":[{"k":"movie:603","t":"المصفوفة","p":"/f89.jpg","y":1999}]} """.trim()
        val encoded = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
            .encode(json.encodeToByteArray())

        val decoded = decodeSharedList("https://shownow.pages.dev/list?data=$encoded")

        assertThat(decoded?.name).isEqualTo("قائمة")
        assertThat(decoded?.rows?.map { it.key }).containsExactly("movie:603")
        assertThat(decoded?.rows?.single()?.posterPath).isEqualTo("/f89.jpg")
    }
}
