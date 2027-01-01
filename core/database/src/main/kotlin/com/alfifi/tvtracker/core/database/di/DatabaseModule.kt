package com.alfifi.tvtracker.core.database.di

import android.content.Context
import androidx.room.Room
import com.alfifi.tvtracker.core.database.TvDatabase
import com.alfifi.tvtracker.core.database.dao.ApiCacheDao
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.NotificationCursorDao
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.database.dao.NotificationStoreDao
import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.migration.MIGRATION_10_11
import com.alfifi.tvtracker.core.database.migration.MIGRATION_11_12
import com.alfifi.tvtracker.core.database.migration.MIGRATION_12_13
import com.alfifi.tvtracker.core.database.migration.MIGRATION_13_14
import com.alfifi.tvtracker.core.database.migration.MIGRATION_14_15
import com.alfifi.tvtracker.core.database.migration.MIGRATION_15_16
import com.alfifi.tvtracker.core.database.migration.MIGRATION_16_17
import com.alfifi.tvtracker.core.database.migration.MIGRATION_17_18
import com.alfifi.tvtracker.core.database.migration.MIGRATION_18_19
import com.alfifi.tvtracker.core.database.migration.MIGRATION_19_20
import com.alfifi.tvtracker.core.database.migration.MIGRATION_20_21
import com.alfifi.tvtracker.core.database.migration.MIGRATION_21_22
import com.alfifi.tvtracker.core.database.migration.MIGRATION_22_23
import com.alfifi.tvtracker.core.database.migration.MIGRATION_23_24
import com.alfifi.tvtracker.core.database.migration.MIGRATION_24_25
import com.alfifi.tvtracker.core.database.migration.MIGRATION_25_26
import com.alfifi.tvtracker.core.database.migration.MIGRATION_26_27
import com.alfifi.tvtracker.core.database.migration.MIGRATION_27_28
import com.alfifi.tvtracker.core.database.migration.MIGRATION_28_29
import com.alfifi.tvtracker.core.database.migration.MIGRATION_29_30
import com.alfifi.tvtracker.core.database.migration.MIGRATION_30_31
import com.alfifi.tvtracker.core.database.migration.MIGRATION_31_32
import com.alfifi.tvtracker.core.database.migration.MIGRATION_32_33
import com.alfifi.tvtracker.core.database.migration.MIGRATION_33_34
import com.alfifi.tvtracker.core.database.migration.MIGRATION_34_35
import com.alfifi.tvtracker.core.database.migration.MIGRATION_35_36
import com.alfifi.tvtracker.core.database.migration.MIGRATION_36_37
import com.alfifi.tvtracker.core.database.migration.MIGRATION_37_38
import com.alfifi.tvtracker.core.database.migration.MIGRATION_38_39
import com.alfifi.tvtracker.core.database.migration.SmartListDerivedSchema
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
        // No destructive fallback: a missing migration must fail loudly instead of wiping user lists.
    ).addMigrations(
        MIGRATION_10_11,
        MIGRATION_11_12,
        MIGRATION_12_13,
        MIGRATION_13_14,
        MIGRATION_14_15,
        MIGRATION_15_16,
        MIGRATION_16_17,
        MIGRATION_17_18,
        MIGRATION_18_19,
        MIGRATION_19_20,
        MIGRATION_20_21,
        MIGRATION_21_22,
        MIGRATION_22_23,
        MIGRATION_23_24,
        MIGRATION_24_25,
        MIGRATION_25_26,
        MIGRATION_26_27,
        MIGRATION_27_28,
        MIGRATION_28_29,
        MIGRATION_29_30,
        MIGRATION_30_31,
        MIGRATION_31_32,
        MIGRATION_32_33,
        MIGRATION_33_34,
        MIGRATION_34_35,
        MIGRATION_35_36,
        MIGRATION_36_37,
        MIGRATION_37_38,
        MIGRATION_38_39,
    ).addCallback(SmartListDerivedSchema.callback).build()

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
    fun smartListDao(db: TvDatabase): SmartListDao = db.smartListDao()

    @Provides
    @Singleton
    fun listFolderDao(db: TvDatabase): ListFolderDao = db.listFolderDao()

    @Provides
    @Singleton
    fun favoritePersonDao(db: TvDatabase): FavoritePersonDao = db.favoritePersonDao()

    @Provides
    @Singleton
    fun notificationStoreDao(db: TvDatabase): NotificationStoreDao = db.notificationStoreDao()

    @Provides
    @Singleton
    fun notificationFollowDao(db: TvDatabase): NotificationFollowDao =
        db.notificationFollowDao()

    @Provides
    @Singleton
    fun notificationCursorDao(db: TvDatabase): NotificationCursorDao =
        db.notificationCursorDao()

    @Provides
    @Singleton
    fun ratingsDao(db: TvDatabase): RatingsDao = db.ratingsDao()

    @Provides
    @Singleton
    fun seasonNumberingDao(db: TvDatabase): SeasonNumberingDao = db.seasonNumberingDao()
}
