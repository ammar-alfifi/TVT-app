package com.ammar.tvtracker.core.di

import com.ammar.tvtracker.core.network.*
import com.ammar.tvtracker.core.network.ApiConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkApiModule {

    @Provides @Singleton
    fun provideTMDBApi(retrofit: Retrofit): TMDBApi = retrofit.create(TMDBApi::class.java)

    @Provides @Singleton
    fun provideOMDBApi(retrofit: Retrofit): OMDBApi = retrofit.create(OMDBApi::class.java)

    @Provides @Singleton
    fun provideTVMazeApi(retrofit: Retrofit): TVMazeApi = retrofit.create(TVMazeApi::class.java)

    @Provides @Singleton
    fun provideTraktApi(retrofit: Retrofit): TraktApi = retrofit.create(TraktApi::class.java)

    @Provides @Singleton
    fun provideTelegramApi(retrofit: Retrofit): TelegramApi = retrofit.create(TelegramApi::class.java)

    @Provides @Singleton
    fun provideImgBBApi(retrofit: Retrofit): ImgBBApi = retrofit.create(ImgBBApi::class.java)

    @Provides @Singleton
    fun provideIMDbRatingsApi(client: OkHttpClient, json: kotlinx.serialization.json.Json): IMDbRatingsApi {
        val ratingsRetrofit = Retrofit.Builder()
            .baseUrl(ApiConfig.RATINGS_BASE)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        return ratingsRetrofit.create(IMDbRatingsApi::class.java)
    }
}
