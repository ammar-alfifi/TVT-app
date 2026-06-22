package com.ammar.tvtracker.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.ammar.tvtracker.core.database.dao.*
import com.ammar.tvtracker.core.database.entity.*

@Database(
    entities = [
        RatingEntity::class,
        WatchLaterEntity::class,
        BadgeEntity::class,
        NotificationEntity::class,
        UserEntity::class,
        BrowseCacheEntity::class,
        CustomListEntity::class,
        MediaPosterEntity::class,
    ],
    version = 17,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun ratingDao(): RatingDao
    abstract fun watchLaterDao(): WatchLaterDao
    abstract fun badgeDao(): BadgeDao
    abstract fun notificationDao(): NotificationDao
    abstract fun userDao(): UserDao
    abstract fun browseCacheDao(): BrowseCacheDao
    abstract fun customListDao(): CustomListDao
    abstract fun mediaPosterDao(): MediaPosterDao
}
