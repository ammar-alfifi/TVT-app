package com.alfifi.tvtracker.core.network.di

import com.alfifi.tvtracker.core.network.api.ImdbRatingApi
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.api.WatchmodeApi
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
    fun watchmodeApi(retrofit: Retrofit): WatchmodeApi = retrofit.create(WatchmodeApi::class.java)
}
