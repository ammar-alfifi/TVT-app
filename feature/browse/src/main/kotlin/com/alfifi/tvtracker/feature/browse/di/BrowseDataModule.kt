package com.alfifi.tvtracker.feature.browse.di

import com.alfifi.tvtracker.feature.browse.data.BrowsePreferences
import com.alfifi.tvtracker.feature.browse.data.DataStoreBrowsePreferences
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BrowseDataModule {

    @Binds
    @Singleton
    abstract fun bindBrowsePreferences(impl: DataStoreBrowsePreferences): BrowsePreferences
}
