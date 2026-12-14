package com.alfifi.tvtracker.core.network

import android.content.Context
import com.chuckerteam.chucker.api.ChuckerCollector
import com.chuckerteam.chucker.api.ChuckerInterceptor
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val TIMEOUT = 30L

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
        .addInterceptor(TmdbLanguageInterceptor())
        .cache(Cache(File(appContext.cacheDir, HTTP_CACHE_DIR), HTTP_CACHE_SIZE_BYTES))
        .callTimeout(180L, TimeUnit.SECONDS)
        .connectTimeout(TIMEOUT, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT, TimeUnit.SECONDS)
        .build()
}
