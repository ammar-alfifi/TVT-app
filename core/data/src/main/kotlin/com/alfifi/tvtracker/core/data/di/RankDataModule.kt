package com.alfifi.tvtracker.core.data.di

import com.alfifi.tvtracker.core.data.repository.AssetRankSeedSource
import com.alfifi.tvtracker.core.data.repository.RankRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.RankSeedSource
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Global-ranking bindings, split from [RepositoryModule] to keep each module small. */
@Module
@InstallIn(SingletonComponent::class)
abstract class RankDataModule {

    @Binds
    @Singleton
    abstract fun bindRankRepository(impl: RankRepositoryImpl): RankRepository

    @Binds
    @Singleton
    abstract fun bindRankSeedSource(impl: AssetRankSeedSource): RankSeedSource
}
