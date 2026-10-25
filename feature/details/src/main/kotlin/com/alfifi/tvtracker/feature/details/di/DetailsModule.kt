package com.alfifi.tvtracker.feature.details.di

import com.alfifi.tvtracker.feature.details.MediaPosterFiles
import com.alfifi.tvtracker.feature.details.PosterFileStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DetailsModule {

    @Binds
    @Singleton
    abstract fun bindPosterFileStore(impl: MediaPosterFiles): PosterFileStore
}
