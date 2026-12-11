package com.alfifi.tvtracker.feature.library.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Redirects are followed by hand in [openHttpsFollowingRedirects], mirroring `WebImageStore`
 * in core/data: the TLS-only rule is enforced on the first URL, so an `https -> http` hop must
 * be refused before it is ever opened.
 *
 * The fake connection is the observation point: no network, and `disconnected` plus the opened
 * URLs are the assertions.
 */
class StoredImageRedirectTest {

    @Test
    fun `a successful 200 response is accepted`() {
        val body = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())
        val connection = FakeConnection(status = 200, body = body)

        val opened = openHttpsFollowingRedirects("https://example.invalid/poster.jpg") { connection }

        assertThat(opened?.first).isSameInstanceAs(connection)
        assertThat(opened?.second).isEqualTo("https://example.invalid/poster.jpg")
        assertThat(connection.getInputStream().readBytes()).isEqualTo(body)
        // The final connection is the caller's to disconnect; the helper must not have.
        assertThat(connection.disconnected).isFalse()
        assertThat(connection.instanceFollowRedirects).isFalse()
    }

    @Test
    fun `a redirect from https to http is refused and never opened`() {
        val redirect = FakeConnection(status = 302, location = "http://cdn.invalid/poster.jpg")
        val openedUrls = mutableListOf<String>()

        val result = openHttpsFollowingRedirects("https://example.invalid/poster.jpg") { url ->
            openedUrls += url
            redirect
        }

        assertThat(result).isNull()
        // The cleartext hop was never requested: the scheme is checked before opening it.
        assertThat(openedUrls).containsExactly("https://example.invalid/poster.jpg")
        assertThat(redirect.disconnected).isTrue()
    }

    @Test
    fun `a redirect from https to https is followed`() {
        val body = byteArrayOf(1, 2, 3)
        val redirect = FakeConnection(status = 301, location = "https://cdn.invalid/poster.jpg")
        val final = FakeConnection(status = 200, body = body)
        val openedUrls = mutableListOf<String>()

        val result = openHttpsFollowingRedirects("https://example.invalid/poster.jpg") { url ->
            openedUrls += url
            if (url == "https://example.invalid/poster.jpg") redirect else final
        }

        assertThat(result?.first).isSameInstanceAs(final)
        assertThat(result?.second).isEqualTo("https://cdn.invalid/poster.jpg")
        assertThat(openedUrls).containsExactly(
            "https://example.invalid/poster.jpg",
            "https://cdn.invalid/poster.jpg",
        ).inOrder()
        assertThat(redirect.disconnected).isTrue()
        assertThat(final.getInputStream().readBytes()).isEqualTo(body)
    }

    @Test
    fun `a redirect loop is refused after the hop limit`() {
        val connections = mutableListOf<FakeConnection>()

        val result = openHttpsFollowingRedirects("https://example.invalid/poster.jpg") {
            FakeConnection(status = 302, location = "https://example.invalid/poster.jpg")
                .also(connections::add)
        }

        assertThat(result).isNull()
        // The first request plus MAX_REDIRECTS hops, never an unbounded chain.
        assertThat(connections).hasSize(4)
        assertThat(connections.all(FakeConnection::disconnected)).isTrue()
    }

    @Test
    fun `a relative redirect is resolved against the current url`() {
        val redirect = FakeConnection(status = 307, location = "/other/poster.jpg")
        val final = FakeConnection(status = 200, body = byteArrayOf(7))
        val openedUrls = mutableListOf<String>()

        val result = openHttpsFollowingRedirects("https://example.invalid/a/poster.jpg") { url ->
            openedUrls += url
            if (url == "https://example.invalid/a/poster.jpg") redirect else final
        }

        assertThat(result?.second).isEqualTo("https://example.invalid/other/poster.jpg")
        assertThat(openedUrls.last()).isEqualTo("https://example.invalid/other/poster.jpg")
    }

    private class FakeConnection(
        private val status: Int,
        private val body: ByteArray = ByteArray(0),
        private val location: String? = null,
    ) : HttpURLConnection(URL("https://example.invalid/poster.jpg")) {

        var disconnected = false
            private set

        override fun connect() = Unit

        override fun disconnect() {
            disconnected = true
        }

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int = status

        override fun getHeaderField(name: String?): String? =
            if (name.equals("Location", ignoreCase = true)) location else null

        override fun getInputStream(): InputStream = ByteArrayInputStream(body)
    }
}
