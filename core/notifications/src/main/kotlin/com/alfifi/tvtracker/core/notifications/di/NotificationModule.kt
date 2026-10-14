package com.alfifi.tvtracker.core.notifications

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Binds the WorkManager-backed notification schedule. */
@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationModule {

    @Binds
    @Singleton
    abstract fun bindNotificationSchedule(
        impl: WorkManagerNotificationSchedule,
    ): NotificationSchedule
}
