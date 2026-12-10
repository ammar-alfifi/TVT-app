package com.alfifi.tvtracker.core.data.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Singleton

/**
 * The app clock. Everything time-dependent (the notification engine, its cooldowns and the air-date
 * math) reads the time and the zone from here, so tests can pin both with `Clock.fixed(...)`.
 *
 * The zone is read fresh on every access (owner-decided): `Clock.systemDefaultZone()` snapshots
 * it once at creation, so after the user changes timezone mid-process (travel) the engine's
 * "today" disagreed with the fresh `ZoneId.systemDefault()` reads elsewhere around midnight.
 */
@Module
@InstallIn(SingletonComponent::class)
object TimeModule {

    @Provides
    @Singleton
    fun provideClock(): Clock = LiveZoneClock()

    /** A system clock whose zone is never cached: each read re-asks the device default. */
    private class LiveZoneClock : Clock() {

        override fun getZone(): ZoneId = ZoneId.systemDefault()

        override fun instant(): Instant = Instant.now()

        override fun withZone(zone: ZoneId): Clock = Clock.system(zone)

        override fun millis(): Long = System.currentTimeMillis()
    }
}
