package com.alfifi.tvtracker.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

/**
 * The app clock. Everything time-dependent (the notification engine, its cooldowns and the air-date
 * math) reads the time and the zone from here, so tests can pin both with `Clock.fixed(...)`.
 */
@Module
@InstallIn(SingletonComponent::class)
object TimeModule {

    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.systemDefaultZone()
}
