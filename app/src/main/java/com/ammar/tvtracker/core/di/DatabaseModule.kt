package com.ammar.tvtracker.core.di

import android.content.Context
import androidx.room.Room
import com.ammar.tvtracker.core.database.AppDatabase
import com.ammar.tvtracker.core.database.dao.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "tvtracker.db",
        ).fallbackToDestructiveMigration(dropAllTables = true).build()
    }

    @Provides fun provideRatingDao(db: AppDatabase) = db.ratingDao()
    @Provides fun provideWatchLaterDao(db: AppDatabase) = db.watchLaterDao()
    @Provides fun provideBadgeDao(db: AppDatabase) = db.badgeDao()
    @Provides fun provideNotificationDao(db: AppDatabase) = db.notificationDao()
    @Provides fun provideUserDao(db: AppDatabase) = db.userDao()
    @Provides fun provideBrowseCacheDao(db: AppDatabase) = db.browseCacheDao()
    @Provides fun provideCustomListDao(db: AppDatabase) = db.customListDao()
    @Provides fun provideMediaPosterDao(db: AppDatabase) = db.mediaPosterDao()
}
