package com.alfifi.tvtracker.core.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The one percent-decoder behind every share-payload reader: spellings in, payload out. */
class SharePayloadDecodingTest {

    @Test
    fun `plain payloads and literal pluses pass through untouched`() {
        assertThat(SharePayloadDecoding.percentDecoded("abc+/DEF=")).isEqualTo("abc+/DEF=")
        assertThat(SharePayloadDecoding.percentDecoded("")).isEqualTo("")
    }

    @Test
    fun `percent escapes decode in either hex case`() {
        assertThat(SharePayloadDecoding.percentDecoded("a%2Bb%2Fc%2Fd%3D"))
            .isEqualTo("a+b/c/d=")
        assertThat(SharePayloadDecoding.percentDecoded("a%2bb%2fc%3d")).isEqualTo("a+b/c=")
        assertThat(SharePayloadDecoding.percentDecoded("%25")).isEqualTo("%")
    }

    @Test
    fun `a twice-encoded escape decodes fully`() {
        // Messaging apps re-encode the `%` of an already-encoded payload; the base64 alphabet
        // has no `%`, so peeling every layer can only restore what the sender wrote.
        assertThat(SharePayloadDecoding.percentDecoded("a%252Bb")).isEqualTo("a+b")
        assertThat(SharePayloadDecoding.percentDecoded("a%25252Bb")).isEqualTo("a+b")
    }

    @Test
    fun `one pass is enough when the caller decodes a name`() {
        assertThat(SharePayloadDecoding.percentDecoded("%2520", maxPasses = 1)).isEqualTo("%20")
    }

    @Test
    fun `utf-8 escapes and malformed escapes behave`() {
        assertThat(SharePayloadDecoding.percentDecoded("%D8%B9%D9%85%D8%A7%D8%B1"))
            .isEqualTo("عمار")
        assertThat(SharePayloadDecoding.percentDecoded("a%2")).isEqualTo("a%2")
        assertThat(SharePayloadDecoding.percentDecoded("a%zz")).isEqualTo("a%zz")
        assertThat(SharePayloadDecoding.percentDecoded("100%")).isEqualTo("100%")
    }
}
