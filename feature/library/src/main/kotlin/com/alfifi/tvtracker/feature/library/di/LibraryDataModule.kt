package com.alfifi.tvtracker.feature.library.di

import com.alfifi.tvtracker.feature.library.data.ContinueWatchingPreferences
import com.alfifi.tvtracker.feature.library.data.DataStoreContinueWatchingPreferences
import com.alfifi.tvtracker.feature.library.data.DataStorePinnedListPreferences
import com.alfifi.tvtracker.feature.library.data.PinnedListPreferences
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LibraryDataModule {

    @Binds
    @Singleton
    abstract fun bindContinueWatchingPreferences(
        impl: DataStoreContinueWatchingPreferences,
    ): ContinueWatchingPreferences

    @Binds
    @Singleton
    abstract fun bindPinnedListPreferences(
        impl: DataStorePinnedListPreferences,
    ): PinnedListPreferences
}
