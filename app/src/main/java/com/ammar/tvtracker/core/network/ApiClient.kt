package com.ammar.tvtracker.core.network

import com.ammar.tvtracker.BuildConfig
import com.ammar.tvtracker.core.util.TVTrackerLogger
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

object ApiConfig {
    const val PROXY_BASE = "https://shownow.pages.dev/api"
    const val TMDB_PATH = "/tmdb"
    const val OMDB_PATH = "/omdb"
    const val TVMAZE_PATH = "/tvmaze"
    const val TRAKT_PATH = "/trakt"
    const val TELEGRAM_PATH = "/telegram"
    const val TELEGRAM_FILE_PATH = "telegram-file"
    const val RATINGS_BASE = "https://shownow.pages.dev/"
    const val IMGBB_PATH = "/imgbb"
    const val SHORTEN_PATH = "/shorten"
}

val apiJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    isLenient = true
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .addHeader("User-Agent", "TVTracker/1.0 (Android)")
                    .build()
                TVTrackerLogger.d("HTTP ${request.method} ${request.url}")
                chain.proceed(request)
            }
            .also {
                if (BuildConfig.DEBUG) {
                    it.addInterceptor(HttpLoggingInterceptor { msg ->
                        TVTrackerLogger.d(msg)
                    }.apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                    })
                }
            }
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl("${ApiConfig.PROXY_BASE}/")
            .client(client)
            .addConverterFactory(apiJson.asConverterFactory("application/json".toMediaType()))
            .build()
    }

    @Provides
    @Singleton
    fun provideJson(): Json = apiJson
}
