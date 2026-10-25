package com.alfifi.tvtracker.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.alfifi.tvtracker.core.database.dao.ApiCacheDao
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.CustomListExclusionDao
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.NotificationCheckpointDao
import com.alfifi.tvtracker.core.database.dao.NotificationInboxDao
import com.alfifi.tvtracker.core.database.dao.NotificationSubscriptionDao
import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.database.dao.SearchHistoryDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeRatingEntity
import com.alfifi.tvtracker.core.database.entity.ExternalIdEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.ImdbRatingEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.NotificationCheckpointEntity
import com.alfifi.tvtracker.core.database.entity.NotificationInboxEntity
import com.alfifi.tvtracker.core.database.entity.NotificationSubscriptionEntity
import com.alfifi.tvtracker.core.database.entity.RemoteKeyEntity
import com.alfifi.tvtracker.core.database.entity.SearchHistoryEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity

@Suppress("TooManyFunctions") // Room databases legitimately expose one accessor per DAO.
@Database(
    entities = [
        BrowseItemEntity::class,
        ApiCacheEntity::class,
        RemoteKeyEntity::class,
        UserMediaEntity::class,
        EpisodeEntity::class,
        CustomListEntity::class,
        CustomListItemEntity::class,
        CustomListExclusionEntity::class,
        ListFolderEntity::class,
        DetailCacheEntity::class,
        FavoritePersonEntity::class,
        NotificationInboxEntity::class,
        NotificationSubscriptionEntity::class,
        NotificationCheckpointEntity::class,
        BadgeEntity::class,
        SearchHistoryEntity::class,
        ImdbRatingEntity::class,
        ExternalIdEntity::class,
        EpisodeRatingEntity::class,
    ],
    version = 19,
    exportSchema = true,
)
abstract class TvDatabase : RoomDatabase() {
    abstract fun apiCacheDao(): ApiCacheDao
    abstract fun browseDao(): BrowseDao
    abstract fun remoteKeyDao(): RemoteKeyDao
    abstract fun detailCacheDao(): DetailCacheDao
    abstract fun userMediaDao(): UserMediaDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun customListDao(): CustomListDao
    abstract fun smartListDao(): SmartListDao
    abstract fun customListExclusionDao(): CustomListExclusionDao
    abstract fun listFolderDao(): ListFolderDao
    abstract fun favoritePersonDao(): FavoritePersonDao
    abstract fun notificationInboxDao(): NotificationInboxDao
    abstract fun notificationSubscriptionDao(): NotificationSubscriptionDao
    abstract fun notificationCheckpointDao(): NotificationCheckpointDao
    abstract fun badgeDao(): BadgeDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun ratingsDao(): RatingsDao
}
