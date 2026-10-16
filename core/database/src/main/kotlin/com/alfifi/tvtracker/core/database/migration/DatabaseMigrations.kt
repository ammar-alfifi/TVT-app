package com.alfifi.tvtracker.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Drops every TMDB community statistic from the browse cache: `browse_items` loses its TMDB score
 * column and gains `imdbVotes` (the IMDb vote count behind the IMDb score).
 *
 * The table is a disposable cache — the mediator refills it on the next load — so the migration
 * simply rebuilds it. The statement below is copied verbatim from Room's generated
 * `TvDatabase_Impl.createAllTables`, so the reopened database validates cleanly. Every user-owned
 * table (library, ratings, subscriptions, …) is untouched.
 */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `browse_items`")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `browse_items` (`label` TEXT NOT NULL, " +
                "`orderIndex` INTEGER NOT NULL, `mediaId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `posterPath` TEXT, `backdropPath` TEXT, `overview` TEXT, " +
                "`releaseDate` TEXT, `imdbRating` REAL, `imdbVotes` INTEGER, `ratingSource` TEXT, " +
                "`isAdult` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`label`, `mediaType`, `mediaId`))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_browse_items_label_orderIndex` " +
                "ON `browse_items` (`label`, `orderIndex`)",
        )
    }
}
