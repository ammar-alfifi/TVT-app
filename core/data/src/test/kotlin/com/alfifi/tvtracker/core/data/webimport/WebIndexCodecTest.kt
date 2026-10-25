package com.alfifi.tvtracker.core.data.webimport

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The index is the only pointer to a user's backups; a wrong rotation orphans the newest message. */
class WebIndexCodecTest {

    @Test
    fun `reads single, rotated and array values`() {
        val index = WebIndexCodec.decode(
            """{"newuser":"175163","rotated":"175999,175163","legacy":[175999,175163],"broken":{}}""",
        )

        assertThat(index["newuser"]).containsExactly(175163L)
        assertThat(index["rotated"]).containsExactly(175999L, 175163L).inOrder()
        assertThat(index["legacy"]).containsExactly(175999L, 175163L).inOrder()
        assertThat(index).doesNotContainKey("broken")
    }

    @Test
    fun `rotation keeps two ids and reports the dropped one`() {
        val (first, nothingDropped) = WebIndexCodec.rotate(emptyMap(), "ammar", 100)
        assertThat(first["ammar"]).containsExactly(100L)
        assertThat(nothingDropped).isNull()

        val (second, none) = WebIndexCodec.rotate(first, "ammar", 200)
        assertThat(second["ammar"]).containsExactly(200L, 100L).inOrder()
        assertThat(none).isNull()

        val (third, dropped) = WebIndexCodec.rotate(second, "ammar", 300)
        assertThat(third["ammar"]).containsExactly(300L, 200L).inOrder()
        assertThat(dropped).isEqualTo(100L)
    }

    @Test
    fun `encode produces the web's comma-separated string`() {
        assertThat(WebIndexCodec.encode(mapOf("ammar" to listOf(300L, 200L))))
            .isEqualTo("""{"ammar":"300,200"}""")
        assertThat(WebIndexCodec.decode(WebIndexCodec.encode(mapOf("a" to listOf(7L))))["a"])
            .containsExactly(7L)
    }

    @Test
    fun `restore target is the newest id`() {
        val index = WebIndexCodec.decode("""{"ammar":"300,200"}""")
        assertThat(WebIndexCodec.current(index, "ammar")).isEqualTo(300L)
        assertThat(WebIndexCodec.current(index, "missing")).isNull()
    }

    @Test
    fun `garbage decodes to an empty index instead of throwing`() {
        assertThat(WebIndexCodec.decode("not json")).isEmpty()
        assertThat(WebIndexCodec.decode(null)).isEmpty()
        assertThat(WebIndexCodec.decode("[]")).isEmpty()
    }
}
