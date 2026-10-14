package com.alfifi.tvtracker.core.data.di

import com.alfifi.tvtracker.core.data.repository.BrowseRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.DetailsRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.LibraryRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.RoomTransactionRunner
import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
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
    abstract fun bindTransactionRunner(impl: RoomTransactionRunner): TransactionRunner
}
