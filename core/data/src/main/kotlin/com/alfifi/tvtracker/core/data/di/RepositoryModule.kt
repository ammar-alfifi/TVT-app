package com.alfifi.tvtracker.core.data.di

import com.alfifi.tvtracker.core.data.notification.DataStoreNotificationSettings
import com.alfifi.tvtracker.core.data.notification.MovieReleaseSource
import com.alfifi.tvtracker.core.data.notification.NetworkShowSnapshotSource
import com.alfifi.tvtracker.core.data.notification.NotificationSettingsStore
import com.alfifi.tvtracker.core.data.notification.RoomMovieReleaseSource
import com.alfifi.tvtracker.core.data.notification.RoomWatchedEpisodeSource
import com.alfifi.tvtracker.core.data.notification.ShowSnapshotSource
import com.alfifi.tvtracker.core.data.notification.WatchedEpisodeSource
import com.alfifi.tvtracker.core.data.recommendation.DataStoreRecommendationFeedback
import com.alfifi.tvtracker.core.data.recommendation.RecommendationFeedback
import com.alfifi.tvtracker.core.data.repository.BrowseRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.CharacterCastRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.ContentFilterStore
import com.alfifi.tvtracker.core.data.repository.CustomPosterStore
import com.alfifi.tvtracker.core.data.repository.DetailsRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.DetailsTitleSnapshotSource
import com.alfifi.tvtracker.core.data.repository.ExploreRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.ImageChoicesRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.LibraryMaintenanceRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.LibraryRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.ListEnrichmentRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.LocalizationRefresher
import com.alfifi.tvtracker.core.data.repository.NotificationRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.ProfileHeaderStore
import com.alfifi.tvtracker.core.data.repository.ProfileRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.ProfileStore
import com.alfifi.tvtracker.core.data.repository.RatingsRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.RoomLibraryChangeTracker
import com.alfifi.tvtracker.core.data.repository.RoomLibrarySnapshotStore
import com.alfifi.tvtracker.core.data.repository.RoomTransactionRunner
import com.alfifi.tvtracker.core.data.repository.SmartListRepositoryImpl
import com.alfifi.tvtracker.core.data.repository.TmdbLanguageStoreImpl
import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.data.resolver.EpisodeAirDateResolver
import com.alfifi.tvtracker.core.data.resolver.EpisodeAirDateSource
import com.alfifi.tvtracker.core.data.resolver.TmdbListItemResolver
import com.alfifi.tvtracker.core.data.webimport.WebExportRepositoryImpl
import com.alfifi.tvtracker.core.data.webimport.WebImportRepositoryImpl
import com.alfifi.tvtracker.core.domain.notification.NotificationRepository
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.CharacterCastRepository
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.ExploreRepository
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryChangeTracker
import com.alfifi.tvtracker.core.domain.repository.LibraryMaintenanceRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.LibrarySnapshotStore
import com.alfifi.tvtracker.core.domain.repository.ListEnrichmentRepository
import com.alfifi.tvtracker.core.domain.repository.ListItemResolver
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import com.alfifi.tvtracker.core.domain.repository.TitleLocalizationRepository
import com.alfifi.tvtracker.core.domain.repository.TitleSnapshotSource
import com.alfifi.tvtracker.core.domain.repository.TmdbLanguageStore
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
@Suppress("TooManyFunctions") // one binding per repository
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindBrowseRepository(impl: BrowseRepositoryImpl): BrowseRepository

    @Binds
    @Singleton
    abstract fun bindDetailsRepository(impl: DetailsRepositoryImpl): DetailsRepository

    @Binds
    @Singleton
    abstract fun bindCharacterCastRepository(
        impl: CharacterCastRepositoryImpl,
    ): CharacterCastRepository

    @Binds
    @Singleton
    abstract fun bindTitleLocalizationRepository(
        impl: LocalizationRefresher,
    ): TitleLocalizationRepository

    @Binds
    @Singleton
    abstract fun bindLibrarySnapshotStore(impl: RoomLibrarySnapshotStore): LibrarySnapshotStore

    @Binds
    @Singleton
    abstract fun bindTitleSnapshotSource(impl: DetailsTitleSnapshotSource): TitleSnapshotSource

    @Binds
    @Singleton
    abstract fun bindExploreRepository(impl: ExploreRepositoryImpl): ExploreRepository

    @Binds
    @Singleton
    abstract fun bindRecommendationFeedback(
        impl: DataStoreRecommendationFeedback,
    ): RecommendationFeedback

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindSmartListRepository(impl: SmartListRepositoryImpl): SmartListRepository

    @Binds
    @Singleton
    abstract fun bindImageChoicesRepository(impl: ImageChoicesRepositoryImpl): ImageChoicesRepository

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
    abstract fun bindCustomPosterRepository(impl: CustomPosterStore): CustomPosterRepository

    @Binds
    @Singleton
    abstract fun bindProfileHeaderStore(impl: ProfileStore): ProfileHeaderStore

    @Binds
    @Singleton
    abstract fun bindNotificationRepository(impl: NotificationRepositoryImpl): NotificationRepository

    @Binds
    @Singleton
    abstract fun bindNotificationSettingsStore(
        impl: DataStoreNotificationSettings,
    ): NotificationSettingsStore

    @Binds
    @Singleton
    abstract fun bindShowSnapshotSource(impl: NetworkShowSnapshotSource): ShowSnapshotSource

    @Binds
    @Singleton
    abstract fun bindEpisodeAirDateSource(impl: EpisodeAirDateResolver): EpisodeAirDateSource

    @Binds
    @Singleton
    abstract fun bindMovieReleaseSource(impl: RoomMovieReleaseSource): MovieReleaseSource

    @Binds
    @Singleton
    abstract fun bindWatchedEpisodeSource(impl: RoomWatchedEpisodeSource): WatchedEpisodeSource

    @Binds
    @Singleton
    abstract fun bindTransactionRunner(impl: RoomTransactionRunner): TransactionRunner

    @Binds
    @Singleton
    abstract fun bindLibraryChangeTracker(impl: RoomLibraryChangeTracker): LibraryChangeTracker

    @Binds
    @Singleton
    abstract fun bindLibraryMaintenanceRepository(
        impl: LibraryMaintenanceRepositoryImpl,
    ): LibraryMaintenanceRepository

    @Binds
    @Singleton
    abstract fun bindTmdbLanguageStore(impl: TmdbLanguageStoreImpl): TmdbLanguageStore

    @Binds
    @Singleton
    abstract fun bindWebImportRepository(impl: WebImportRepositoryImpl): WebImportRepository

    @Binds
    @Singleton
    abstract fun bindWebExportRepository(impl: WebExportRepositoryImpl): WebExportRepository

    @Binds
    @Singleton
    abstract fun bindListItemResolver(impl: TmdbListItemResolver): ListItemResolver

    @Binds
    @Singleton
    abstract fun bindListEnrichmentRepository(
        impl: ListEnrichmentRepositoryImpl,
    ): ListEnrichmentRepository
}
