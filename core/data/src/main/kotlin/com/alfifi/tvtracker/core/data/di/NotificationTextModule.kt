package com.alfifi.tvtracker.core.data.di

import com.alfifi.tvtracker.core.data.notification.AndroidNotificationText
import com.alfifi.tvtracker.core.domain.notification.NotificationText
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * The engine and the inbox store ask for copy, not for the Android class that produces it: a JVM
 * test can then hand them fixed text instead of a `Context` that android.jar refuses to serve.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationTextModule {

    @Binds
    @Singleton
    abstract fun bindNotificationText(impl: AndroidNotificationText): NotificationText
}
