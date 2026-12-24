package com.alfifi.tvtracker.core.network

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Dedicated OkHttp client for Google Drive/OAuth: no on-disk cache, no request logger and
 * `Cache-Control: no-store` on every call, so tokens and encrypted backups never persist in a
 * shared HTTP cache or leak through Chucker/logcat.
 */
@Singleton
class GoogleHttpClient @Inject constructor() {

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(sensitiveCacheBypassInterceptor)
        .callTimeout(180L, TimeUnit.SECONDS)
        .connectTimeout(30L, TimeUnit.SECONDS)
        .readTimeout(30L, TimeUnit.SECONDS)
        .writeTimeout(60L, TimeUnit.SECONDS)
        .build()
}
