package com.alfifi.tvtracker.core.network.di

import com.alfifi.tvtracker.core.network.api.CinemetaApi
import com.alfifi.tvtracker.core.network.api.DbApi
import com.alfifi.tvtracker.core.network.api.ImdbParentsGuideApi
import com.alfifi.tvtracker.core.network.api.ImdbRatingApi
import com.alfifi.tvtracker.core.network.api.ImdbShardApi
import com.alfifi.tvtracker.core.network.api.TelegramApi
import com.alfifi.tvtracker.core.network.api.TelegramFileApi
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.api.TvMazeApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/** Exposes Retrofit-created API services on the unified proxy (`shownow.pages.dev/api`). */
@Module
@InstallIn(SingletonComponent::class)
object ApiServiceModule {

    @Provides
    @Singleton
    fun tmdbApi(retrofit: Retrofit): TmdbApi = retrofit.create(TmdbApi::class.java)

    @Provides
    @Singleton
    fun imdbRatingApi(retrofit: Retrofit): ImdbRatingApi = retrofit.create(ImdbRatingApi::class.java)

    @Provides
    @Singleton
    fun dbApi(retrofit: Retrofit): DbApi = retrofit.create(DbApi::class.java)

    @Provides
    @Singleton
    fun imdbShardApi(retrofit: Retrofit): ImdbShardApi = retrofit.create(ImdbShardApi::class.java)

    @Provides
    @Singleton
    fun cinemetaApi(retrofit: Retrofit): CinemetaApi = retrofit.create(CinemetaApi::class.java)

    @Provides
    @Singleton
    fun imdbParentsGuideApi(retrofit: Retrofit): ImdbParentsGuideApi =
        retrofit.create(ImdbParentsGuideApi::class.java)

    @Provides
    @Singleton
    fun tvMazeApi(retrofit: Retrofit): TvMazeApi = retrofit.create(TvMazeApi::class.java)

    @Provides
    @Singleton
    fun telegramApi(retrofit: Retrofit): TelegramApi = retrofit.create(TelegramApi::class.java)

    @Provides
    @Singleton
    fun telegramFileApi(retrofit: Retrofit): TelegramFileApi =
        retrofit.create(TelegramFileApi::class.java)
}
