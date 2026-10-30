package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The [WebIndexCodec] members `WebIndexCodecTest` does not reach: account removal, the empty-list
 * skip in [WebIndexCodec.encode], and [WebIndexCodec.rotate] meeting a message id it already has.
 * The rotation window itself is a web constant («الأحدث,السابق») and is pinned here too.
 */
class WebIndexCodecEdgeCasesTest {

    @Test
    fun `without removes only the named account`() {
        val index = mapOf("a" to listOf(1L), "b" to listOf(2L))

        assertThat(WebIndexCodec.without(index, "a")).isEqualTo(mapOf("b" to listOf(2L)))
        assertThat(WebIndexCodec.without(index, "nobody")).isEqualTo(index)
    }

    @Test
    fun `encode skips an account with no ids`() {
        assertThat(WebIndexCodec.encode(mapOf("a" to emptyList(), "b" to listOf(1L, 2L))))
            .isEqualTo("{\"b\":\"1,2\"}")
    }

    @Test
    fun `rotate keeps its window and does not churn when the newest id is already there`() {
        // The web re-announces its latest backup id; rotation must be a no-op for it.
        assertThat(WebIndexCodec.HISTORY).isEqualTo(2)

        val rotated = WebIndexCodec.rotate(mapOf("u" to listOf(7L, 6L)), "u", 7L)

        assertThat(rotated.first).isEqualTo(mapOf("u" to listOf(7L, 6L)))
        assertThat(rotated.second).isNull()
    }

    @Test
    fun `decode trims id text and skips entries without usable ids`() {
        assertThat(WebIndexCodec.decode("{\"u\":\"1, x , 2\",\"v\":\"[]\"}"))
            .isEqualTo(mapOf("u" to listOf(1L, 2L)))
        assertThat(WebIndexCodec.decode("   ")).isEmpty()
    }
}
