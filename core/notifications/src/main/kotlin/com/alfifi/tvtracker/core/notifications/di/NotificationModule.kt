package com.alfifi.tvtracker.core.notifications.di

import com.alfifi.tvtracker.core.domain.notification.NotificationRenderer
import com.alfifi.tvtracker.core.notifications.AndroidNotificationRenderer
import com.alfifi.tvtracker.core.notifications.NotificationPoster
import com.alfifi.tvtracker.core.notifications.NotificationSchedule
import com.alfifi.tvtracker.core.notifications.NotificationTestSender
import com.alfifi.tvtracker.core.notifications.NotificationTester
import com.alfifi.tvtracker.core.notifications.NotificationTray
import com.alfifi.tvtracker.core.notifications.WorkManagerNotificationSchedule
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Binds the WorkManager-backed scheduler. */
@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationModule {

    @Binds
    @Singleton
    abstract fun bindNotificationSchedule(
        impl: WorkManagerNotificationSchedule,
    ): NotificationSchedule

    @Binds
    @Singleton
    abstract fun bindNotificationTestSender(impl: NotificationTester): NotificationTestSender

    @Binds
    @Singleton
    abstract fun bindNotificationTray(impl: NotificationPoster): NotificationTray

    @Binds
    @Singleton
    abstract fun bindNotificationRenderer(impl: AndroidNotificationRenderer): NotificationRenderer
}
