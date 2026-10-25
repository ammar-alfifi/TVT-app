package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * `metaJson` is what lets a card draw the chips the web resolves live, so it has to survive a
 * round-trip exactly and to fail soft: a column written by an older or newer build must never stop
 * a list from opening.
 */
class ListMetaCodecTest {

    @Test
    fun `round trips every chip`() {
        val meta = ListMeta(
            rating = 8.7,
            votes = 25_431,
            year = 1999,
            runtimeMinutes = 136,
            network = "AMC",
            episodeCount = 62,
            seasonCount = 5,
            genres = listOf("حركة", "خيال علمي"),
            overview = "ملخص",
            stillPath = "/still.jpg",
            isAdult = true,
            ageRating = "+18",
        )

        val decoded = ListMetaCodec.decode(ListMetaCodec.encode(meta))

        assertThat(decoded).isEqualTo(meta)
    }

    @Test
    fun `an empty meta is stored as the resolved marker rather than an empty object`() {
        assertThat(ListMetaCodec.encode(ListMeta.EMPTY)).isEqualTo(ListMetaCodec.NONE)
        assertThat(ListMetaCodec.encode(null)).isEqualTo(ListMetaCodec.NONE)
        // The marker means "resolved, nothing to keep" — it must not decode back into a value.
        assertThat(ListMetaCodec.decode(ListMetaCodec.NONE)).isNull()
    }

    @Test
    fun `unreadable or absent json degrades to null`() {
        assertThat(ListMetaCodec.decode(null)).isNull()
        assertThat(ListMetaCodec.decode("")).isNull()
        assertThat(ListMetaCodec.decode("not json")).isNull()
        assertThat(ListMetaCodec.decode("[1,2,3]")).isNull()
    }

    @Test
    fun `unknown keys written by a newer build are ignored`() {
        val decoded = ListMetaCodec.decode("""{"rating":9.0,"somethingNew":true}""")

        assertThat(decoded?.rating).isEqualTo(9.0)
        assertThat(decoded?.genres).isEmpty()
        assertThat(decoded?.isAdult).isFalse()
    }
}
