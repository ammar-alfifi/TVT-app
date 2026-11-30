package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * BUG-09: a rejected image response used to leave its `HttpURLConnection` open, because the
 * `return null` inside `runCatching` was a non-local return that skipped `disconnect()`.
 *
 * BUG-11: the TLS-only rule is enforced on the first URL, so redirects are followed by hand —
 * `instanceFollowRedirects` would happily walk an `https → http` hop.
 *
 * The fake connection is the observation point: no network, and `disconnected` is the assertion.
 */
class WebImageStoreDownloadTest {

    private val store = WebImageStore(FakeContext())

    @Test
    fun `a rejected response returns null and still disconnects`() {
        val connection = FakeConnection(status = 404)

        val bytes = store.download("https://example.invalid/poster.jpg") { connection }

        assertThat(bytes).isNull()
        assertThat(connection.disconnected).isTrue()
    }

    @Test
    fun `a successful response is read and disconnects`() {
        val body = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        val connection = FakeConnection(status = 200, body = body)

        val bytes = store.download("https://example.invalid/poster.jpg") { connection }

        assertThat(bytes).isEqualTo(body)
        assertThat(connection.streamClosed).isTrue()
        assertThat(connection.disconnected).isTrue()
    }

    @Test
    fun `an opener failure returns null without a connection to leak`() {
        val bytes = store.download("https://example.invalid/poster.jpg") {
            throw IllegalStateException("no route")
        }

        assertThat(bytes).isNull()
    }

    @Test
    fun `a redirect to cleartext is refused instead of followed`() {
        val redirect = FakeConnection(status = 302, location = "http://cdn.invalid/poster.jpg")
        val opened = mutableListOf<String>()

        val bytes = store.download("https://example.invalid/poster.jpg") { url ->
            opened += url
            redirect
        }

        assertThat(bytes).isNull()
        // The cleartext hop was never requested: the scheme is checked before opening it.
        assertThat(opened).containsExactly("https://example.invalid/poster.jpg")
        assertThat(redirect.disconnected).isTrue()
    }

    @Test
    fun `a redirect to another https host is followed`() {
        val body = byteArrayOf(1, 2, 3)
        val redirect = FakeConnection(status = 301, location = "https://cdn.invalid/poster.jpg")
        val final = FakeConnection(status = 200, body = body)
        val opened = mutableListOf<String>()

        val bytes = store.download("https://example.invalid/poster.jpg") { url ->
            opened += url
            if (url == "https://example.invalid/poster.jpg") redirect else final
        }

        assertThat(bytes).isEqualTo(body)
        assertThat(opened).containsExactly(
            "https://example.invalid/poster.jpg",
            "https://cdn.invalid/poster.jpg",
        ).inOrder()
        assertThat(redirect.disconnected).isTrue()
        assertThat(final.disconnected).isTrue()
    }

    @Test
    fun `a relative redirect is resolved against the current url`() {
        val redirect = FakeConnection(status = 307, location = "/other/poster.jpg")
        val final = FakeConnection(status = 200, body = byteArrayOf(7))
        val opened = mutableListOf<String>()

        store.download("https://example.invalid/a/poster.jpg") { url ->
            opened += url
            if (url == "https://example.invalid/a/poster.jpg") redirect else final
        }

        assertThat(opened.last()).isEqualTo("https://example.invalid/other/poster.jpg")
    }

    @Test
    fun `a redirect loop stops at the hop limit`() {
        var opened = 0

        val bytes = store.download("https://example.invalid/poster.jpg") {
            opened++
            FakeConnection(status = 302, location = "https://example.invalid/poster.jpg")
        }

        assertThat(bytes).isNull()
        // The first request plus MAX_REDIRECTS hops, never an unbounded chain.
        assertThat(opened).isEqualTo(4)
    }

    private class FakeConnection(
        private val status: Int,
        private val body: ByteArray = ByteArray(0),
        private val location: String? = null,
    ) : HttpURLConnection(URL("https://example.invalid/poster.jpg")) {

        var disconnected = false
            private set
        var streamClosed = false
            private set

        override fun connect() = Unit

        override fun disconnect() {
            disconnected = true
        }

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int = status

        override fun getHeaderField(name: String?): String? =
            if (name.equals("Location", ignoreCase = true)) location else null

        override fun getInputStream(): InputStream =
            object : ByteArrayInputStream(body) {
                override fun close() {
                    streamClosed = true
                    super.close()
                }
            }
    }
}
