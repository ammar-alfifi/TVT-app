package com.alfifi.tvtracker.core.network

import android.content.Context
import com.alfifi.tvtracker.core.network.BuildConfig.DEBUG
import com.chuckerteam.chucker.api.ChuckerCollector
import com.chuckerteam.chucker.api.ChuckerInterceptor
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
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
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                // Chucker already captures full bodies in debug, so the interceptor only needs the
                // cheap BASIC level — BODY re-serialises every payload and slows scrolling.
                level =
                    if (DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
            }
        )
        .addInterceptor(chuckerInterceptor)
        .addInterceptor(TmdbLanguageInterceptor())
        .cache(Cache(File(appContext.cacheDir, HTTP_CACHE_DIR), HTTP_CACHE_SIZE_BYTES))
        .callTimeout(180L, TimeUnit.SECONDS)
        .connectTimeout(TIMEOUT, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT, TimeUnit.SECONDS)
        .build()
}
