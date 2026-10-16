package com.alfifi.tvtracker.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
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
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeRatingEntity
import com.alfifi.tvtracker.core.database.entity.ExternalIdEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.ImdbRatingEntity
import com.alfifi.tvtracker.core.database.entity.NotificationHistoryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationStateEntity
import com.alfifi.tvtracker.core.database.entity.RemoteKeyEntity
import com.alfifi.tvtracker.core.database.entity.SearchHistoryEntity
import com.alfifi.tvtracker.core.database.entity.SubscriptionEntity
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
        DetailCacheEntity::class,
        FavoritePersonEntity::class,
        SubscriptionEntity::class,
        NotificationHistoryEntity::class,
        NotificationStateEntity::class,
        BadgeEntity::class,
        SearchHistoryEntity::class,
        ImdbRatingEntity::class,
        ExternalIdEntity::class,
        EpisodeRatingEntity::class,
    ],
    version = 10,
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
    abstract fun favoritePersonDao(): FavoritePersonDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun notificationHistoryDao(): NotificationHistoryDao
    abstract fun notificationStateDao(): NotificationStateDao
    abstract fun badgeDao(): BadgeDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun ratingsDao(): RatingsDao
}
