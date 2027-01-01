package com.alfifi.tvtracker.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room 38 → 39: a hidden smart-list exception keeps the title/poster snapshot captured when it
 * was hidden, so «المخفي» can show a recognisable work instead of its storage key.
 *
 * Both columns are nullable: existing rows (and keys restored from a backup payload) stay valid
 * with no snapshot and fall back to the localized «عمل غير متاح» label. No row is dropped or
 * rewritten; the migration only adds the two columns.
 */
val MIGRATION_38_39 = object : Migration(38, 39) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `smart_list_exclusions` ADD COLUMN `title` TEXT")
        db.execSQL("ALTER TABLE `smart_list_exclusions` ADD COLUMN `imagePath` TEXT")
    }
}
