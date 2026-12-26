package com.alfifi.tvtracker.core.database.migration

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The derived smart-list tables and the one signal that tells whether they are out of date.
 *
 * `smart_list_results` mirrors the columns a list row draws (plus the row's rank in the list's saved
 * order and the folded text the search scans); `smart_list_stats` holds the counts and the automatic
 * cover; `smart_list_meta` is a single row whose `revision` every relevant write bumps.
 *
 * **Why triggers and not an observer.** The freshness contract is "no reader ever sees a row older
 * than the last write", and it must hold for writes made by raw SQL (an import, a test) as well as
 * by the app. A trigger bumps the revision *inside the writing transaction*, so the very next read
 * compares against the new value with nothing to schedule and no window in which an observer has not
 * fired yet. Room runs these statements on the write connection, exactly like the table triggers it
 * creates for its own invalidation.
 *
 * The derived tables are not part of any backup payload. They are rebuilt from the plan on demand,
 * which is also why they can be dropped at any time without losing a user fact.
 */
object SmartListDerivedSchema {

    /**
     * Tables whose writes can change what a smart list answers, with the events that change it.
     *
     * `custom_lists` is here for one column only: a list's `sortMode` decides the order the rows are
     * ranked in, and a rename must not cost every list a refresh.
     */
    private val WATCHED: List<Pair<String, String>> = listOf(
        "browse_items" to "INSERT",
        "browse_items" to "UPDATE",
        "browse_items" to "DELETE",
        "user_media" to "INSERT",
        "user_media" to "UPDATE",
        "user_media" to "DELETE",
        "episodes" to "INSERT",
        "episodes" to "UPDATE",
        "episodes" to "DELETE",
        "episode_ratings" to "INSERT",
        "episode_ratings" to "UPDATE",
        "episode_ratings" to "DELETE",
        "external_ids_cache" to "INSERT",
        "external_ids_cache" to "UPDATE",
        "external_ids_cache" to "DELETE",
        "custom_list_items" to "INSERT",
        "custom_list_items" to "UPDATE",
        "custom_list_items" to "DELETE",
        "smart_list_definitions" to "INSERT",
        "smart_list_definitions" to "UPDATE",
        "smart_list_definitions" to "DELETE",
        "smart_list_exclusions" to "INSERT",
        "smart_list_exclusions" to "UPDATE",
        "smart_list_exclusions" to "DELETE",
    )

    /** Every trigger this schema owns; created with the tables, recreated by every migration. */
    fun triggers(): List<String> = triggerStatements().map { it.second }

    /**
     * Names and statements first, so [create] can drop a trigger written by an older build before
     * recreating it — `CREATE TRIGGER IF NOT EXISTS` alone would leave the old body forever.
     */
    private fun triggerStatements(): List<Pair<String, String>> = buildList {
        WATCHED.forEach { (table, event) ->
            val name = "smart_list_rev_${table}_${event.lowercase()}"
            add(name to "CREATE TRIGGER IF NOT EXISTS `$name` AFTER $event ON `$table` BEGIN $BUMP_BODY END")
        }
        // One column of one table: the saved order, which the ranks are built from.
        add(
            "smart_list_rev_custom_lists_sort" to
                "CREATE TRIGGER IF NOT EXISTS `smart_list_rev_custom_lists_sort` " +
                "AFTER UPDATE OF `sortMode` ON `custom_lists` " +
                "BEGIN ${BUMP_BODY} END",
        )
    }

    /**
     * One upsert, not two statements.
     *
     * The earlier `INSERT OR IGNORE ...; UPDATE ...` body broke under Room's `Insert(onConflict =
     * REPLACE)`: SQLite applies the outer statement's REPLACE conflict policy inside its triggers,
     * so the seed insert replaced the existing revision row with 0 before the update made it 1 —
     * every `INSERT OR REPLACE` reset the counter instead of bumping it, and a stale snapshot with
     * revision 1 looked fresh forever. `ON CONFLICT(id) DO UPDATE` both seeds a missing row and
     * increments an existing one, and is not overridden by the outer REPLACE policy.
     */
    private const val BUMP_BODY =
        "INSERT INTO `smart_list_meta` (`id`, `revision`) VALUES (1, 1) " +
            "ON CONFLICT(`id`) DO UPDATE SET `revision` = `revision` + 1;"

    /**
     * The callback every database build must install: a fresh install creates the tables from the
     * entities, so the triggers and their seed row are created here as well as in migrations.
     */
    val callback: RoomDatabase.Callback = object : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) = create(db)

        /** Idempotent: a database restored from a backup learns the signal on first open. */
        override fun onOpen(db: SupportSQLiteDatabase) = create(db)
    }

    /** Idempotent: safe on a fresh install (callback) and on every upgrade (migration). */
    fun create(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT OR IGNORE INTO `smart_list_meta` (`id`, `revision`) VALUES (1, 0)")
        triggerStatements().forEach { (name, sql) ->
            // Drop first so an installed database picks up the current trigger body on open; drop
            // and create run in the same callback transaction, so there is no live gap.
            db.execSQL("DROP TRIGGER IF EXISTS `$name`")
            db.execSQL(sql)
        }
    }
}

/**
 * Room 28 → 29: the smart lists stop being evaluated on every read.
 *
 * Adds the three derived tables **without filling them**: a list with no stats row is a list that
 * has never been read, and the first read refreshes it. Nothing here touches a user row, and a
 * rollback loses only derived data.
 *
 * The `CREATE TABLE` statements are copied verbatim from Room's generated `TvDatabase_Impl`, so a
 * reopened database validates against the entity schema byte for byte.
 */
val MIGRATION_28_29 = object : Migration(28, 29) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `smart_list_results` (`listId` INTEGER NOT NULL, " +
                "`targetKey` TEXT NOT NULL, `itemType` TEXT NOT NULL, `sortRank` INTEGER NOT NULL, " +
                "`title` TEXT NOT NULL, `subtitle` TEXT, `workTitle` TEXT, `imagePath` TEXT, " +
                "`imageKind` TEXT NOT NULL, `personalRating` REAL, `customImagePath` TEXT, " +
                "`addedAt` INTEGER NOT NULL, `isLiked` INTEGER NOT NULL, `review` TEXT, " +
                "`watchedDate` INTEGER, `ratedAt` INTEGER, `reviewed` INTEGER NOT NULL, " +
                "`secondaryImagePath` TEXT, `customImageSource` TEXT, " +
                "`secondaryImageSource` TEXT, `metaJson` TEXT, `searchText` TEXT, " +
                "PRIMARY KEY(`listId`, `targetKey`), FOREIGN KEY(`listId`) REFERENCES " +
                "`custom_lists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_smart_list_results_listId_sortRank` " +
                "ON `smart_list_results` (`listId`, `sortRank`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `smart_list_stats` (`listId` INTEGER NOT NULL, " +
                "`totalCount` INTEGER NOT NULL, `movieCount` INTEGER NOT NULL, " +
                "`seriesCount` INTEGER NOT NULL, `episodeCount` INTEGER NOT NULL, " +
                "`coverPath` TEXT, `refreshedAt` INTEGER NOT NULL, `revision` INTEGER NOT NULL, " +
                "`hideAdult` INTEGER NOT NULL, PRIMARY KEY(`listId`), FOREIGN KEY(`listId`) " +
                "REFERENCES `custom_lists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `smart_list_meta` (`id` INTEGER NOT NULL, " +
                "`revision` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        SmartListDerivedSchema.create(db)
    }
}

/**
 * Room 29 → 30: the shared enrichment of one target, for the smart rows that need it.
 *
 * The table is derived and disposable, so the migration only creates it — no row to carry over,
 * and no trigger: a snapshot does not change what a list *contains*, only how an existing row is
 * drawn, and the page flow reads this table directly.
 */
val MIGRATION_29_30 = object : Migration(29, 30) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `smart_item_snapshots` (`targetKey` TEXT NOT NULL, " +
                "`title` TEXT, `subtitle` TEXT, `workTitle` TEXT, `imagePath` TEXT, " +
                "`imageKind` TEXT NOT NULL, `metaJson` TEXT, `titleLang` TEXT, " +
                "`fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`targetKey`))",
        )
    }
}
