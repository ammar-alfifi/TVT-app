package com.alfifi.tvtracker.core.network

import android.content.Context
import com.chuckerteam.chucker.api.ChuckerCollector
import com.chuckerteam.chucker.api.ChuckerInterceptor
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val TIMEOUT = 30L

/** Path segment of Telegram-hosted backup-document downloads (`telegram-file/{path}`). */
private const val TELEGRAM_FILE_PATH = "telegram-file"

/** On-disk HTTP cache: serves the published rating shards, `version.json` and Cinemeta. */
private const val HTTP_CACHE_SIZE_BYTES = 25L * 1024 * 1024
private const val HTTP_CACHE_DIR = "http_cache"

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
        .addInterceptor(telegramCacheBypassInterceptor)
        .addInterceptor(TmdbLanguageInterceptor())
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
 * Backup/index/public documents fetched via `telegram-file/{path}` must never be persisted
 * to (or served from) the shared on-disk HTTP cache: they carry session/backup content and a
 * cached copy would outlive logout and could be served after the document changed upstream.
 * Rewriting those requests with `Cache-Control: no-store` makes OkHttp's CacheInterceptor
 * neither read nor write the cache for the call, regardless of any `max-age` the origin sends.
 * Every other host/path (TMDB, Cinemeta, version.json, ...) is passed through untouched so
 * its caching is unchanged. Application interceptor: registered in BaseHttpClient, it runs
 * before the cache interceptor.
 */
internal val telegramCacheBypassInterceptor: Interceptor = object : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.encodedPath.contains(TELEGRAM_FILE_PATH)) {
            return chain.proceed(request)
        }
        val bypass = request.newBuilder()
            .header("Cache-Control", "no-store")
            .build()
        return chain.proceed(bypass)
    }
}
