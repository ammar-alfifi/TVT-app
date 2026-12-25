package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.io.encoding.Base64

/**
 * BUG-10 (allocation before the size cap) and BUG-11 (cleartext image downloads).
 *
 * The download path needs a server, but both rejected branches return before any I/O, so they are
 * asserted directly; the data-URI decoder is pure Kotlin now.
 */
class WebImageStoreTest {

    private val store = WebImageStore(FakeContext())

    @Test
    fun `a cleartext image url is refused without touching the network`() = runTest {
        assertThat(store.store("http://example.invalid/poster.jpg")).isNull()
    }

    @Test
    fun `a plain non-image source is refused`() = runTest {
        assertThat(store.store("ftp://example.invalid/poster.jpg")).isNull()
        assertThat(store.store("   ")).isNull()
    }

    @Test
    fun `a base64 data uri decodes`() {
        val bytes = Base64.encode(byteArrayOf(1, 2, 3, 4))

        assertThat(store.decodeDataUri("data:image/png;base64,$bytes"))
            .isEqualTo(byteArrayOf(1, 2, 3, 4))
    }

    @Test
    fun `line breaks inside a data uri are tolerated`() {
        val bytes = Base64.encode(byteArrayOf(9, 8, 7, 6, 5))
        val wrapped = bytes.chunked(4).joinToString("\n")

        assertThat(store.decodeDataUri("data:image/jpeg;base64,$wrapped"))
            .isEqualTo(byteArrayOf(9, 8, 7, 6, 5))
    }

    @Test
    fun `an over-cap payload is refused before decoding`() {
        // ~2.8M characters is past the 2 MB decoded ceiling; it must not allocate the decoded array.
        val huge = "A".repeat(2_800_000)

        assertThat(store.decodeDataUri("data:image/png;base64,$huge")).isNull()
    }

    @Test
    fun `portable data uri uses the detected mime and standard base64`() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)

        assertThat(store.encodeDataUri(png)).isEqualTo("data:image/png;base64,iVBORwECAw==")
        assertThat(store.encodeDataUri(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0)))
            .startsWith("data:image/jpeg;base64,")
    }

    @Test
    fun `a malformed data uri decodes to null`() {
        assertThat(store.decodeDataUri("data:image/png;base64")).isNull()
        assertThat(store.decodeDataUri("data:image/png;base64,***")).isNull()
    }
}
