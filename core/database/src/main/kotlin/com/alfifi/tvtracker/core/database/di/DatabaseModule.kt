package com.alfifi.tvtracker.core.database.di

import android.content.Context
import androidx.room.Room
import com.alfifi.tvtracker.core.database.TvDatabase
import com.alfifi.tvtracker.core.database.dao.ApiCacheDao
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationHistoryDao
import com.alfifi.tvtracker.core.database.dao.NotificationStateDao
import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.database.dao.SearchHistoryDao
import com.alfifi.tvtracker.core.database.dao.SubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.migration.MIGRATION_10_11
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Suppress("TooManyFunctions") // Hilt provider objects are descriptors, not business logic.
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private const val DB_NAME = "tvt.db"

    @Provides
    @Singleton
    fun tvDatabase(@ApplicationContext context: Context): TvDatabase = Room.databaseBuilder(
        context,
        TvDatabase::class.java,
        DB_NAME,
    ).addMigrations(MIGRATION_10_11).fallbackToDestructiveMigration().build()

    @Provides
    @Singleton
    fun apiCacheDao(db: TvDatabase): ApiCacheDao = db.apiCacheDao()

    @Provides
    @Singleton
    fun browseDao(db: TvDatabase): BrowseDao = db.browseDao()

    @Provides
    @Singleton
    fun remoteKeyDao(db: TvDatabase): RemoteKeyDao = db.remoteKeyDao()

    @Provides
    @Singleton
    fun detailCacheDao(db: TvDatabase): DetailCacheDao = db.detailCacheDao()

    @Provides
    @Singleton
    fun userMediaDao(db: TvDatabase): UserMediaDao = db.userMediaDao()

    @Provides
    @Singleton
    fun episodeDao(db: TvDatabase): EpisodeDao = db.episodeDao()

    @Provides
    @Singleton
    fun customListDao(db: TvDatabase): CustomListDao = db.customListDao()

    @Provides
    @Singleton
    fun favoritePersonDao(db: TvDatabase): FavoritePersonDao = db.favoritePersonDao()

    @Provides
    @Singleton
    fun subscriptionDao(db: TvDatabase): SubscriptionDao = db.subscriptionDao()

    @Provides
    @Singleton
    fun notificationHistoryDao(db: TvDatabase): NotificationHistoryDao = db.notificationHistoryDao()

    @Provides
    @Singleton
    fun notificationStateDao(db: TvDatabase): NotificationStateDao = db.notificationStateDao()

    @Provides
    @Singleton
    fun badgeDao(db: TvDatabase): BadgeDao = db.badgeDao()

    @Provides
    @Singleton
    fun searchHistoryDao(db: TvDatabase): SearchHistoryDao = db.searchHistoryDao()

    @Provides
    @Singleton
    fun ratingsDao(db: TvDatabase): RatingsDao = db.ratingsDao()
}
