package com.alfifi.tvtracker.core.common.di

import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import com.alfifi.tvtracker.core.common.preference.EpisodeRatingPromptSettings
import com.alfifi.tvtracker.core.common.preference.FirstRunTourSettings
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSettings
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSource
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionStore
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
    abstract fun bindFirstRunTourSettings(store: AppPreferencesStore): FirstRunTourSettings

    @Binds
    abstract fun bindSpoilerProtectionSource(store: SpoilerProtectionStore): SpoilerProtectionSource

    @Binds
    abstract fun bindSpoilerProtectionSettings(
        store: SpoilerProtectionStore,
    ): SpoilerProtectionSettings
}
