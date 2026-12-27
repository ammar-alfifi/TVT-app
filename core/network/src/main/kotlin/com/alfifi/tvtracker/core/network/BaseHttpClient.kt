package com.alfifi.tvtracker.core.network

import android.content.Context
import com.chuckerteam.chucker.api.ChuckerCollector
import com.chuckerteam.chucker.api.ChuckerInterceptor
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val TIMEOUT = 30L

/** On-disk HTTP cache: serves the published rating shards, `version.json`, Cinemeta and API JSON. */
private const val HTTP_CACHE_SIZE_BYTES = 50L * 1024 * 1024
private const val HTTP_CACHE_DIR = "http_cache"

/**
 * Caps raised above OkHttp's defaults (64 / 5 per host): a details open fires details + reviews +
 * providers + rating together, and enrichment fans out batches, so five queued calls per host was
 * a real serialization point behind the proxy.
 */
private const val MAX_REQUESTS = 64
private const val MAX_REQUESTS_PER_HOST = 16
private const val CONNECTION_POOL_SIZE = 8
private const val KEEP_ALIVE_MINUTES = 5L

@Singleton
class BaseHttpClient @Inject constructor(
    @ApplicationContext appContext: Context,
    chuckerCollector: ChuckerCollector
) {

    private val chuckerInterceptor = ChuckerInterceptor.Builder(appContext)
        .collector(chuckerCollector)
        .maxContentLength(0L) // bodies can carry backup documents (password hashes); headers/status only
        .redactHeaders(setOf("Authorization", "Cookie"))
        .build()

    val okHttpClient = OkHttpClient()
        .newBuilder()
        // Debug-only: the logging-interceptor artifact is a debugImplementation, and the
        // release source set supplies a pass-through with the same call site. Chucker
        // already captures full bodies in debug, so BASIC (with query values redacted
        // by the debug factory) is enough — BODY would re-serialise every payload.
        .addInterceptor(debugHttpLoggingInterceptor())
        .addInterceptor(chuckerInterceptor)
        .addInterceptor(sensitiveCacheBypassInterceptor)
        .addInterceptor(TmdbLanguageInterceptor())
        .dispatcher(
            Dispatcher().apply {
                maxRequests = MAX_REQUESTS
                maxRequestsPerHost = MAX_REQUESTS_PER_HOST
            },
        )
        .connectionPool(ConnectionPool(CONNECTION_POOL_SIZE, KEEP_ALIVE_MINUTES, TimeUnit.MINUTES))
        .cache(Cache(File(appContext.cacheDir, HTTP_CACHE_DIR), HTTP_CACHE_SIZE_BYTES))
        .callTimeout(180L, TimeUnit.SECONDS)
        .connectTimeout(TIMEOUT, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT, TimeUnit.SECONDS)
        .build()

    init {
        // BaseHttpClient is a @Singleton, so whenever the shared client exists this points at
        // its cache. SessionStore (core:sync) invokes it on logout; see HttpCacheEvictor.
        HttpCacheEvictor.evictAll = { clearCache() }
    }

    /**
     * Evicts every entry from the shared on-disk HTTP cache via OkHttp's own [Cache.evictAll]
     * (never by deleting files under an open cache). Throws on IO failure; callers that must
     * not fail (logout) swallow it — see SessionStore.clear().
     */
    fun clearCache() {
        okHttpClient.cache?.evictAll()
    }
}

/**
 * Seam for evicting the shared HTTP cache on logout, without core:sync depending on the
 * concrete client instance. [BaseHttpClient] is a @Singleton, so its init sets [evictAll]
 * to its own `clearCache()` whenever the shared client exists; before that (or in JVM unit
 * tests) it is a no-op and can be substituted with a counter. The lambda itself may throw
 * (cache IO); the logout caller in SessionStore.clear() is responsible for swallowing
 * everything except CancellationException so logout never fails on an eviction hiccup.
 */
object HttpCacheEvictor {
    @Volatile
    var evictAll: () -> Unit = {}
}

/**
 * Google OAuth/Drive requests carry tokens and encrypted backup bodies and must never be
 * persisted to (or served from) an on-disk HTTP cache. Rewriting them with
 * `Cache-Control: no-store` makes OkHttp's CacheInterceptor neither read nor write the cache,
 * while every other host/path (TMDB, Cinemeta, version.json, ...) passes through untouched.
 * Defense in depth: [GoogleHttpClient] has no cache at all and does not attach the logger.
 */
internal val sensitiveCacheBypassInterceptor: Interceptor = object : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!isSensitiveGoogleRequest(request.url.host, request.url.encodedPath)) {
            return chain.proceed(request)
        }
        val bypass = request.newBuilder()
            .header("Cache-Control", "no-store")
            .build()
        return chain.proceed(bypass)
    }
}

@Suppress("ReturnCount")
internal fun isSensitiveGoogleRequest(host: String, encodedPath: String): Boolean {
    if (host.equals("drive.google.com", ignoreCase = true)) return true
    if (host.equals("oauth2.googleapis.com", ignoreCase = true)) return true
    if (host.equals("openidconnect.googleapis.com", ignoreCase = true)) return true
    if (!host.equals("www.googleapis.com", ignoreCase = true)) return false
    return encodedPath.startsWith("/drive/") ||
        encodedPath.startsWith("/upload/drive/") ||
        encodedPath.startsWith("/oauth2/")
}
