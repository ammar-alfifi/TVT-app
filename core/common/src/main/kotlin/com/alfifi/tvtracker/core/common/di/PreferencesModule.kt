package com.alfifi.tvtracker.core.common.di

import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.common.preference.EpisodeRatingPromptSettings
import com.alfifi.tvtracker.core.common.preference.OnboardingSettings
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Read-only preference observers get the one store instance the writers use. */
@Module
@InstallIn(SingletonComponent::class)
abstract class PreferencesModule {

    @Binds
    abstract fun bindAppPreferencesSource(store: AppPreferencesStore): AppPreferencesSource

    @Binds
    abstract fun bindEpisodeRatingPromptSettings(
        store: AppPreferencesStore,
    ): EpisodeRatingPromptSettings

    @Binds
    abstract fun bindOnboardingSettings(store: AppPreferencesStore): OnboardingSettings
}
