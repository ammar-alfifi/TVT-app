package com.alfifi.tvtracker.core.data.di

import com.alfifi.tvtracker.core.data.repository.BrowseRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.ContentFilterStore
import com.alfifi.tvtracker.core.data.repository.DetailsRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.LibraryRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.NotificationRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.NotificationSettingsDataStore
import com.alfifi.tvtracker.core.data.repository.NotificationSettingsStore
import com.alfifi.tvtracker.core.data.repository.ProfileHeaderStore
import com.alfifi.tvtracker.core.data.repository.ProfileRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.ProfileStore
import com.alfifi.tvtracker.core.data.repository.RatingsRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.RoomTransactionRunner
import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.NotificationRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindBrowseRepository(impl: BrowseRepositoryImpl): BrowseRepository

    @Binds
    @Singleton
    abstract fun bindDetailsRepository(impl: DetailsRepositoryImpl): DetailsRepository

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindProfileRepository(impl: ProfileRepositoryImpl): ProfileRepository

    @Binds
    @Singleton
    abstract fun bindRatingsRepository(impl: RatingsRepositoryImpl): RatingsRepository

    @Binds
    @Singleton
    abstract fun bindContentFilterSettings(impl: ContentFilterStore): ContentFilterSettings

    @Binds
    @Singleton
    abstract fun bindProfileHeaderStore(impl: ProfileStore): ProfileHeaderStore

    @Binds
    @Singleton
    abstract fun bindNotificationRepository(impl: NotificationRepositoryImpl): NotificationRepository

    @Binds
    @Singleton
    abstract fun bindNotificationSettingsStore(
        impl: NotificationSettingsDataStore,
    ): NotificationSettingsStore

    @Binds
    @Singleton
    abstract fun bindTransactionRunner(impl: RoomTransactionRunner): TransactionRunner
}
