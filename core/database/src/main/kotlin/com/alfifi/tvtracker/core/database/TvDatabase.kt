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
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.NotificationCursorDao
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.database.dao.NotificationStoreDao
import com.alfifi.tvtracker.core.database.dao.RatingsDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.ApiCacheEntity
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeRatingEntity
import com.alfifi.tvtracker.core.database.entity.ExternalIdEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.ImdbRatingEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.NotificationCursorEntity
import com.alfifi.tvtracker.core.database.entity.NotificationDeliveryEntity
import com.alfifi.tvtracker.core.database.entity.NotificationEventEntity
import com.alfifi.tvtracker.core.database.entity.NotificationFollowEntity
import com.alfifi.tvtracker.core.database.entity.RemoteKeyEntity
import com.alfifi.tvtracker.core.database.entity.SearchHistoryEntity
import com.alfifi.tvtracker.core.database.entity.SeasonNumberingEntity
import com.alfifi.tvtracker.core.database.entity.SmartItemSnapshotEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListMetaEntity
import com.alfifi.tvtracker.core.database.entity.SmartListResultEntity
import com.alfifi.tvtracker.core.database.entity.SmartListStatsEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity

// The v10/v11 schema JSON files were generated from historical commits 90163590 (v10) and
// 261db6d8 (v11), whose builds passed room.schemaLocation via annotationProcessorOptions that
// KSP ignores — so they are Room exports of those exact trees, recovered for migration tests,
// not hand-written files. Versions 12+ are exported directly by the current build.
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
        SmartListDefinitionEntity::class,
        SmartListExclusionEntity::class,
        SmartListResultEntity::class,
        SmartListStatsEntity::class,
        SmartListMetaEntity::class,
        SmartItemSnapshotEntity::class,
        ListFolderEntity::class,
        DetailCacheEntity::class,
        FavoritePersonEntity::class,
        NotificationEventEntity::class,
        NotificationDeliveryEntity::class,
        NotificationFollowEntity::class,
        NotificationCursorEntity::class,
        BadgeEntity::class,
        SearchHistoryEntity::class,
        ImdbRatingEntity::class,
        ExternalIdEntity::class,
        EpisodeRatingEntity::class,
        EpisodeNumberEntity::class,
        SeasonNumberingEntity::class,
    ],
    version = 35,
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
    abstract fun listFolderDao(): ListFolderDao
    abstract fun favoritePersonDao(): FavoritePersonDao
    abstract fun notificationStoreDao(): NotificationStoreDao
    abstract fun notificationFollowDao(): NotificationFollowDao
    abstract fun notificationCursorDao(): NotificationCursorDao
    abstract fun badgeDao(): BadgeDao
    abstract fun ratingsDao(): RatingsDao
    abstract fun seasonNumberingDao(): SeasonNumberingDao
}
