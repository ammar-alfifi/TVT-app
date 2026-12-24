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
 * Google Drive/OAuth requests must never be persisted to (or served from) an on-disk HTTP cache.
 * The interceptor rewrites them with `Cache-Control: no-store`; every other host/path passes
 * through untouched so ratings shards, version.json and Cinemeta caching stays unchanged.
 */
class GoogleCacheBypassTest {

    @Test
    fun `google drive and oauth requests emerge with Cache-Control no-store`() {
        listOf(
            "https://www.googleapis.com/drive/v3/files?q=test",
            "https://www.googleapis.com/upload/drive/v3/files",
            "https://oauth2.googleapis.com/token",
            "https://openidconnect.googleapis.com/v1/userinfo",
            "https://drive.google.com/uc?export=download&id=abc",
        ).forEach { url ->
            val chain = CapturingChain(Request.Builder().url(url).build())
            val response = sensitiveCacheBypassInterceptor.intercept(chain)
            assertThat(chain.proceededRequest?.header("Cache-Control")).contains("no-store")
            assertThat(response.code).isEqualTo(200)
        }
    }

    @Test
    fun `other hosts pass through untouched`() {
        listOf(
            "https://shownow.pages.dev/api/version.json",
            "https://api.themoviedb.org/3/movie/42",
            "https://v3-cinemeta.strem.io/meta/movie.json",
        ).forEach { url ->
            val chain = CapturingChain(Request.Builder().url(url).build())
            sensitiveCacheBypassInterceptor.intercept(chain)
            assertThat(chain.proceededRequest?.header("Cache-Control")).isNull()
        }
    }

    @Test
    fun `only google sensitive paths are classified as sensitive`() {
        assertThat(isSensitiveGoogleRequest("www.googleapis.com", "/drive/v3/files")).isTrue()
        assertThat(isSensitiveGoogleRequest("www.googleapis.com", "/upload/drive/v3/files")).isTrue()
        assertThat(isSensitiveGoogleRequest("www.googleapis.com", "/discovery/v1/apis")).isFalse()
        assertThat(isSensitiveGoogleRequest("api.themoviedb.org", "/3/movie/42")).isFalse()
    }

    private class CapturingChain(private val request: Request) : Interceptor.Chain {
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
        override fun call(): Call = throw UnsupportedOperationException()
        override fun connectTimeoutMillis(): Int = 0
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 0
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 0
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }
}
