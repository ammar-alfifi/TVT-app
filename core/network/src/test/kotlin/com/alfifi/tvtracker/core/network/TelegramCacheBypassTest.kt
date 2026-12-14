package com.alfifi.tvtracker.core.network

import com.google.common.truth.Truth.assertThat
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Telegram-hosted backup documents (downloaded via `telegram-file/{path}`) must never be
 * persisted to — or served from — the shared on-disk HTTP cache, even when the origin sends
 * a cacheable `Cache-Control: max-age`. The protection has to come from the request side:
 * the interceptor rewrites those requests with `Cache-Control: no-store`, which makes
 * OkHttp's CacheInterceptor neither read nor write the cache for the call. Every other
 * host/path must pass through untouched, so TMDB/Cinemeta/version.json caching stays.
 */
class TelegramCacheBypassTest {

    @Test
    fun `a telegram-file request emerges with Cache-Control no-store`() {
        val chain = CapturingChain(
            Request.Builder()
                .url("https://shownow.pages.dev/api/telegram-file/documents/file-1.json")
                .build()
        )

        val response = telegramCacheBypassInterceptor.intercept(chain)

        assertThat(chain.proceededRequest?.header("Cache-Control")).contains("no-store")
        // The canned origin response is explicitly cacheable, proving the request rewrite —
        // not the origin headers — is what keeps this document out of the cache.
        assertThat(response.code).isEqualTo(200)
        assertThat(response.header("Cache-Control")).isEqualTo("max-age=3600")
    }

    @Test
    fun `a non-telegram request emerges without the no-store header added`() {
        val versionChain = CapturingChain(
            Request.Builder()
                .url("https://shownow.pages.dev/api/version.json")
                .build()
        )

        telegramCacheBypassInterceptor.intercept(versionChain)

        assertThat(versionChain.proceededRequest?.header("Cache-Control")).isNull()

        val tmdbChain = CapturingChain(
            Request.Builder()
                .url("https://api.themoviedb.org/3/movie/42")
                .build()
        )

        telegramCacheBypassInterceptor.intercept(tmdbChain)

        assertThat(tmdbChain.proceededRequest?.header("Cache-Control")).isNull()
    }

    /**
     * Fake [Interceptor.Chain] capturing the request handed to `proceed` and answering with a
     * canned cacheable 200. No MockWebServer (not in the catalog); the methods the interceptor
     * under test never calls throw or return this chain.
     */
    private class CapturingChain(
        private val request: Request,
    ) : Interceptor.Chain {

        var proceededRequest: Request? = null
            private set

        override fun request(): Request = request

        override fun proceed(request: Request): Response {
            proceededRequest = request
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Cache-Control", "max-age=3600")
                .body("""{"ok":true}""".toResponseBody("application/json".toMediaType()))
                .build()
        }

        override fun connection(): Connection? = null

        override fun call(): Call =
            throw UnsupportedOperationException("call() is not used by the interceptor under test")

        override fun connectTimeoutMillis(): Int = 0

        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

        override fun readTimeoutMillis(): Int = 0

        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

        override fun writeTimeoutMillis(): Int = 0

        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }
}
