package com.alfifi.tvtracker.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.alfifi.tvtracker.core.database.dao.ApiCacheDao
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.MediaSnapshotDao
import com.alfifi.tvtracker.core.database.dao.NotificationHistoryDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.database.dao.SearchHistoryDao
import com.alfifi.tvtracker.core.database.dao.SubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.MediaSnapshotEntity
import com.alfifi.tvtracker.core.database.entity.NotificationHistoryEntity
import com.alfifi.tvtracker.core.database.entity.RemoteKeyEntity
import com.alfifi.tvtracker.core.database.entity.SearchHistoryEntity
import com.alfifi.tvtracker.core.database.entity.SubscriptionEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity

@Database(
    entities = [
        MediaSnapshotEntity::class,
        ApiCacheEntity::class,
        RemoteKeyEntity::class,
        UserMediaEntity::class,
        EpisodeEntity::class,
        CustomListEntity::class,
        CustomListItemEntity::class,
        FavoritePersonEntity::class,
        SubscriptionEntity::class,
        NotificationHistoryEntity::class,
        BadgeEntity::class,
        SearchHistoryEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class TvDatabase : RoomDatabase() {
    abstract fun apiCacheDao(): ApiCacheDao
    abstract fun mediaSnapshotDao(): MediaSnapshotDao
    abstract fun remoteKeyDao(): RemoteKeyDao
    abstract fun userMediaDao(): UserMediaDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun customListDao(): CustomListDao
    abstract fun favoritePersonDao(): FavoritePersonDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun notificationHistoryDao(): NotificationHistoryDao
    abstract fun badgeDao(): BadgeDao
    abstract fun searchHistoryDao(): SearchHistoryDao
}
