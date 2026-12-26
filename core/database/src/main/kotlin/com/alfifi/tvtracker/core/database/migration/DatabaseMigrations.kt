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

/**
 * Room 11 → 12: the "lists world" (spec in Git history).
 *
 * Adds, without touching a single user row:
 * - `custom_lists`: `folderId`, `viewMode`, `contentType`, `coverMode`, `coverItemKey`, `sourceId`,
 *   `updatedAt` — the web's `parentId`/`viewType`/`contentType` and the import identity.
 * - `custom_list_items`: `isLiked`, `review`, `watchedDate`, `reviewed`, `secondaryImagePath`,
 *   `customImageSource`, `secondaryImageSource` — the web personal object + both image copies.
 * - the `list_folders` table — the web's `type = 'folder'` rows, nestable to any depth.
 *
 * Both existing tables are rebuilt (create → copy → drop → rename) instead of
 * `ALTER TABLE ADD COLUMN`, so the new NOT NULL columns carry no SQL default and the reopened
 * database validates against Room's generated schema byte for byte. `createdAt` seeds the new
 * `updatedAt`, and `viewMode`/`coverMode` seed to the only values that existed before.
 *
 * Existing `fieldsConfig` values stay untouched: they are the legacy 4-field CSV, which the domain
 * parser still reads and upgrades to the web's 20-flag JSON on the first write.
 */
@Suppress("LongMethod") // one migration = one atomic script; splitting it would obscure the order.
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        createFolders(db)
        rebuildLists(db)
        rebuildItems(db)
    }

    private fun createFolders(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `list_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `parentId` INTEGER, `sortOrder` INTEGER NOT NULL, `sourceId` TEXT, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_list_folders_sortOrder` ON `list_folders` (`sortOrder`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_list_folders_parentId` ON `list_folders` (`parentId`)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_list_folders_sourceId` ON `list_folders` (`sourceId`)",
        )
    }

    private fun rebuildLists(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_lists_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `description` TEXT, `coverUrl` TEXT, `createdAt` INTEGER NOT NULL, " +
                "`sortOrder` INTEGER NOT NULL, `fieldsConfig` TEXT, `folderId` INTEGER, " +
                "`viewMode` TEXT NOT NULL, `contentType` TEXT, `coverMode` TEXT NOT NULL, " +
                "`coverItemKey` TEXT, `sourceId` TEXT, `updatedAt` INTEGER NOT NULL)",
        )
        db.execSQL(
            "INSERT INTO `custom_lists_new` (`id`, `name`, `description`, `coverUrl`, `createdAt`, " +
                "`sortOrder`, `fieldsConfig`, `folderId`, `viewMode`, `contentType`, `coverMode`, " +
                "`coverItemKey`, `sourceId`, `updatedAt`) " +
                "SELECT `id`, `name`, `description`, `coverUrl`, `createdAt`, `sortOrder`, " +
                "`fieldsConfig`, NULL, 'cards', NULL, 'auto', NULL, NULL, `createdAt` FROM `custom_lists`",
        )
        db.execSQL("DROP TABLE `custom_lists`")
        db.execSQL("ALTER TABLE `custom_lists_new` RENAME TO `custom_lists`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_lists_sortOrder` ON `custom_lists` (`sortOrder`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_lists_folderId` ON `custom_lists` (`folderId`)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_custom_lists_sourceId` ON `custom_lists` (`sourceId`)",
        )
    }

    private fun rebuildItems(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_list_items_new` (`listId` INTEGER NOT NULL, " +
                "`itemKey` TEXT NOT NULL, `itemType` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
                "`title` TEXT NOT NULL, `subtitle` TEXT, `workTitle` TEXT, `imagePath` TEXT, " +
                "`imageKind` TEXT NOT NULL, `personalRating` REAL, `customImagePath` TEXT, " +
                "`addedAt` INTEGER NOT NULL, `isLiked` INTEGER NOT NULL, `review` TEXT, " +
                "`watchedDate` INTEGER, `reviewed` INTEGER NOT NULL, `secondaryImagePath` TEXT, " +
                "`customImageSource` TEXT, `secondaryImageSource` TEXT, " +
                "PRIMARY KEY(`listId`, `itemKey`))",
        )
        db.execSQL(
            "INSERT INTO `custom_list_items_new` (`listId`, `itemKey`, `itemType`, `position`, `title`, " +
                "`subtitle`, `workTitle`, `imagePath`, `imageKind`, `personalRating`, `customImagePath`, " +
                "`addedAt`, `isLiked`, `review`, `watchedDate`, `reviewed`, `secondaryImagePath`, " +
                "`customImageSource`, `secondaryImageSource`) " +
                "SELECT `listId`, `itemKey`, `itemType`, `position`, `title`, `subtitle`, `workTitle`, " +
                "`imagePath`, `imageKind`, `personalRating`, `customImagePath`, `addedAt`, " +
                "0, NULL, NULL, 0, NULL, NULL, NULL FROM `custom_list_items`",
        )
        db.execSQL("DROP TABLE `custom_list_items`")
        db.execSQL("ALTER TABLE `custom_list_items_new` RENAME TO `custom_list_items`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_list_items_listId` " +
                "ON `custom_list_items` (`listId`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_list_items_listId_position` " +
                "ON `custom_list_items` (`listId`, `position`)",
        )
    }
}

/**
 * Room 12 → 13: makes any version-12 database land on the final lists schema.
 *
 * A build that was never released shipped a version 12 with a **narrower** lists schema (no
 * `contentType`/`sourceId` on a list, no `watchedDate`/`reviewed`/`customImageSource`/
 * `secondaryImageSource` on an item, and SQL `DEFAULT` clauses Room does not expect). Room treats a
 * same-version database as "already current" and refuses to open it — the app dies on launch with
 * `Room cannot verify the data integrity`.
 *
 * This migration rebuilds the three lists tables into the final shape, copying whichever columns the
 * database actually has and seeding the rest, so a phone that ran that build keeps every list,
 * folder, item, rating and poster. It is equally safe for the version 12 this repo produces: the
 * rebuild is by column name, and the data is copied verbatim.
 */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.rebuildLists()
        db.rebuildItems()
        db.rebuildFolders()
    }

    private fun SupportSQLiteDatabase.rebuildLists() {
        rebuildTable(
            table = "custom_lists",
            finalColumns = LIST_COLUMNS,
            createSql = "CREATE TABLE IF NOT EXISTS `custom_lists_new` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`description` TEXT, `coverUrl` TEXT, `createdAt` INTEGER NOT NULL, " +
                "`sortOrder` INTEGER NOT NULL, `fieldsConfig` TEXT, `folderId` INTEGER, " +
                "`viewMode` TEXT NOT NULL, `contentType` TEXT, `coverMode` TEXT NOT NULL, " +
                "`coverItemKey` TEXT, `sourceId` TEXT, `updatedAt` INTEGER NOT NULL)",
            fallback = { column ->
                when (column) {
                    "viewMode" -> "'cards'"
                    "coverMode" -> "'auto'"
                    "updatedAt" -> "`createdAt`"
                    else -> "NULL"
                }
            },
            indices = listOf(
                "CREATE INDEX IF NOT EXISTS `index_custom_lists_sortOrder` ON `custom_lists` (`sortOrder`)",
                "CREATE INDEX IF NOT EXISTS `index_custom_lists_folderId` ON `custom_lists` (`folderId`)",
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_custom_lists_sourceId` " +
                    "ON `custom_lists` (`sourceId`)",
            ),
        )
    }

    private fun SupportSQLiteDatabase.rebuildItems() {
        rebuildTable(
            table = "custom_list_items",
            finalColumns = ITEM_COLUMNS,
            createSql = "CREATE TABLE IF NOT EXISTS `custom_list_items_new` (" +
                "`listId` INTEGER NOT NULL, `itemKey` TEXT NOT NULL, `itemType` TEXT NOT NULL, " +
                "`position` INTEGER NOT NULL, `title` TEXT NOT NULL, `subtitle` TEXT, " +
                "`workTitle` TEXT, `imagePath` TEXT, `imageKind` TEXT NOT NULL, " +
                "`personalRating` REAL, `customImagePath` TEXT, `addedAt` INTEGER NOT NULL, " +
                "`isLiked` INTEGER NOT NULL, `review` TEXT, `watchedDate` INTEGER, " +
                "`reviewed` INTEGER NOT NULL, `secondaryImagePath` TEXT, " +
                "`customImageSource` TEXT, `secondaryImageSource` TEXT, " +
                "PRIMARY KEY(`listId`, `itemKey`))",
            fallback = { column ->
                when (column) {
                    "isLiked", "reviewed" -> "0"
                    else -> "NULL"
                }
            },
            indices = listOf(
                "CREATE INDEX IF NOT EXISTS `index_custom_list_items_listId` " +
                    "ON `custom_list_items` (`listId`)",
                "CREATE INDEX IF NOT EXISTS `index_custom_list_items_listId_position` " +
                    "ON `custom_list_items` (`listId`, `position`)",
            ),
        )
    }

    private fun SupportSQLiteDatabase.rebuildFolders() {
        if (hasTable("list_folders")) {
            rebuildTable(
                table = "list_folders",
                finalColumns = FOLDER_COLUMNS,
                createSql = "CREATE TABLE IF NOT EXISTS `list_folders_new` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                    "`parentId` INTEGER, `sortOrder` INTEGER NOT NULL, `sourceId` TEXT, " +
                    "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
                fallback = { column ->
                    when (column) {
                        "sortOrder" -> "0"
                        "createdAt" -> "0"
                        "updatedAt" -> "`createdAt`"
                        else -> "NULL"
                    }
                },
                indices = listOf(
                    "CREATE INDEX IF NOT EXISTS `index_list_folders_sortOrder` " +
                        "ON `list_folders` (`sortOrder`)",
                    "CREATE INDEX IF NOT EXISTS `index_list_folders_parentId` " +
                        "ON `list_folders` (`parentId`)",
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_list_folders_sourceId` " +
                        "ON `list_folders` (`sourceId`)",
                ),
            )
        } else {
            // A version-12 file that never had the folder table (only the unreleased shape is
            // known to do this): create it empty rather than failing the whole upgrade.
            execSQL(
                "CREATE TABLE IF NOT EXISTS `list_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT " +
                    "NOT NULL, `name` TEXT NOT NULL, `parentId` INTEGER, `sortOrder` INTEGER NOT NULL, " +
                    "`sourceId` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
            )
            execSQL(
                "CREATE INDEX IF NOT EXISTS `index_list_folders_sortOrder` " +
                    "ON `list_folders` (`sortOrder`)",
            )
            execSQL(
                "CREATE INDEX IF NOT EXISTS `index_list_folders_parentId` " +
                    "ON `list_folders` (`parentId`)",
            )
            execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_list_folders_sourceId` " +
                    "ON `list_folders` (`sourceId`)",
            )
        }
    }

    /**
     * create → copy → drop → rename. [fallback] supplies a value for a column the old table does
     * not have, so the same code absorbs every historical shape.
     */
    private fun SupportSQLiteDatabase.rebuildTable(
        table: String,
        finalColumns: List<String>,
        createSql: String,
        fallback: (String) -> String,
        indices: List<String>,
    ) {
        val existing = columnsOf(table)
        val newTable = "${table}_new"
        execSQL(createSql)
        val target = finalColumns.joinToString(", ") { "`$it`" }
        val source = finalColumns.joinToString(", ") { column ->
            if (column in existing) "`$column`" else fallback(column)
        }
        execSQL("INSERT INTO `$newTable` ($target) SELECT $source FROM `$table`")
        execSQL("DROP TABLE `$table`")
        execSQL("ALTER TABLE `$newTable` RENAME TO `$table`")
        indices.forEach(::execSQL)
    }

    private fun SupportSQLiteDatabase.hasTable(table: String): Boolean =
        query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table))
            .use { cursor -> cursor.moveToFirst() }

    private fun SupportSQLiteDatabase.columnsOf(table: String): Set<String> =
        query("PRAGMA table_info(`$table`)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(nameIndex))
            }
        }

    private val LIST_COLUMNS = listOf(
        "id", "name", "description", "coverUrl", "createdAt", "sortOrder", "fieldsConfig",
        "folderId", "viewMode", "contentType", "coverMode", "coverItemKey", "sourceId", "updatedAt",
    )

    private val ITEM_COLUMNS = listOf(
        "listId", "itemKey", "itemType", "position", "title", "subtitle", "workTitle", "imagePath",
        "imageKind", "personalRating", "customImagePath", "addedAt", "isLiked", "review",
        "watchedDate", "reviewed", "secondaryImagePath", "customImageSource", "secondaryImageSource",
    )

    private val FOLDER_COLUMNS = listOf(
        "id",
        "name",
        "parentId",
        "sortOrder",
        "sourceId",
        "createdAt",
        "updatedAt",
    )
}

/**
 * Version 13 → 14 adds `custom_list_items.metaJson`, the captured public metadata a card draws
 * (rating, year, genres, runtime, network, counts, synopsis, still, adult flag).
 *
 * The web reads those live from TMDB/OMDb for every card, so it never had to store them. The app
 * captures them once while enriching and keeps them, which is what lets an offline list render the
 * same card the web shows.
 *
 * This is a plain additive `ALTER TABLE`: version 13 is a shape this repo produced itself, so the
 * column is the only difference and no rebuild is needed. Existing rows keep `NULL` and simply draw
 * a card without chips until the next enrichment pass fills them.
 */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `custom_list_items` ADD COLUMN `metaJson` TEXT")
    }
}

/**
 * Version 14 → 15 adds the saved view of a list: `sortMode` (how its items are ordered) and
 * `typeFilter` (which kind of item it shows).
 *
 * Both are app-only knobs — the web has no equivalent — and both default to the behaviour the app
 * already had: the user's own order (`manual`) and every kind of item (`all`). So an existing row
 * keeps working exactly as before and only a list the user re-sorts changes.
 *
 * The columns are additive with a default, which keeps the migration a plain `ALTER TABLE`: no
 * table rebuild, no copy of the user's lists.
 */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE `custom_lists` ADD COLUMN `sortMode` TEXT NOT NULL DEFAULT 'manual'",
        )
        db.execSQL(
            "ALTER TABLE `custom_lists` ADD COLUMN `typeFilter` TEXT NOT NULL DEFAULT 'all'",
        )
    }
}

/**
 * Version 15 → 16 re-captures the list chips of every **episode**.
 *
 * Episodes used to borrow their series' IMDb score, so a list drew the same number on every
 * episode. The resolver now asks the details screen's own IMDb chain (`RatingsRepository
 * .episodeRatings`, keyed by episode number) for each episode, which is a value the old cached
 * meta cannot contain. Clearing the episode metas makes the next enrichment pass rewrite them
 * from that source; titles, seasons, people and characters keep their chips, and every user row
 * keeps its key, title, images and personal data.
 *
 * `itemType` stores [ListItemType.raw] (`"episode"`, lowercase), which is what every write path
 * uses — not the enum constant name.
 */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "UPDATE `custom_list_items` SET `metaJson` = NULL WHERE `itemType` = 'episode'",
        )
    }
}

/**
 * Version 16 → 17 replaces the notification system.
 *
 * The old tables were an append-only log plus a loose `localStorage` mirror; the new system owns an
 * inbox, a subscription ledger and explicit scan checkpoints. None of the old rows are read by the
 * new code. The user's subscriptions are the one thing worth carrying over, so they are copied into
 * `notification_subscriptions` **unprimed**: the first scan records a baseline instead of
 * re-announcing episodes that aired months ago.
 */
val MIGRATION_16_17 = object : Migration(16, 17) {
    @Suppress("LongMethod") // one atomic migration script: splitting it would obscure the order.
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `notification_inbox` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`eventKey` TEXT NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`body` TEXT NOT NULL, `mediaId` INTEGER, `mediaType` TEXT, `posterPath` TEXT, " +
                "`priority` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `readAt` INTEGER, " +
                "`snoozedUntil` INTEGER, `deliveredAt` INTEGER, `episodeId` INTEGER, " +
                "`episodeTitle` TEXT, `seasonNumber` INTEGER, `episodeNumber` INTEGER, " +
                "`seasonTotal` INTEGER)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_inbox_eventKey` " +
                "ON `notification_inbox` (`eventKey`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_notification_inbox_createdAt` " +
                "ON `notification_inbox` (`createdAt`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_notification_inbox_readAt` " +
                "ON `notification_inbox` (`readAt`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_notification_inbox_deliveredAt` " +
                "ON `notification_inbox` (`deliveredAt`)",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `notification_subscriptions` (" +
                "`mediaId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`posterPath` TEXT, `createdAt` INTEGER NOT NULL, `notifyEpisodes` INTEGER NOT NULL, " +
                "`notifyPremieres` INTEGER NOT NULL, `notifyUpcoming` INTEGER NOT NULL, " +
                "`primed` INTEGER NOT NULL, `lastSeenSeason` INTEGER, `lastSeenEpisode` INTEGER, " +
                "`nextAirAt` INTEGER, PRIMARY KEY(`mediaId`, `mediaType`))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_notification_subscriptions_mediaType` " +
                "ON `notification_subscriptions` (`mediaType`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_notification_subscriptions_nextAirAt` " +
                "ON `notification_subscriptions` (`nextAirAt`)",
        )

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `notification_checkpoints` (" +
                "`key` TEXT NOT NULL, `value` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`key`))",
        )

        if (db.hasTable("subscriptions")) {
            db.execSQL(
                "INSERT OR IGNORE INTO `notification_subscriptions` (" +
                    "`mediaId`, `mediaType`, `title`, `posterPath`, `createdAt`, " +
                    "`notifyEpisodes`, `notifyPremieres`, `notifyUpcoming`, `primed`, " +
                    "`lastSeenSeason`, `lastSeenEpisode`, `nextAirAt`) " +
                    "SELECT `mediaId`, `mediaType`, `title`, `posterPath`, `createdAt`, " +
                    "`notifyNewEpisodes`, `notifyNewSeason`, 1, 0, NULL, NULL, NULL " +
                    "FROM `subscriptions`",
            )
        }

        db.execSQL("DROP TABLE IF EXISTS `subscriptions`")
        db.execSQL("DROP TABLE IF EXISTS `notification_history`")
        db.execSQL("DROP TABLE IF EXISTS `notification_state`")
    }

    private fun SupportSQLiteDatabase.hasTable(table: String): Boolean =
        query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table))
            .use { cursor -> cursor.moveToFirst() }
}

/**
 * Version 17 → 18 adds the smart lists: one nullable column on `custom_lists`.
 *
 * `rulesJson` holds the rule set of a smart list; `NULL` — every row that exists today — means a
 * plain list the user fills by hand. Nothing else changes: no table is rebuilt, no item moves, and
 * a smart list owns no `custom_list_items` rows at all, so an old backup still restores untouched.
 */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `custom_lists` ADD COLUMN `rulesJson` TEXT")
    }
}

/**
 * Version 18 → 19 adds the smart lists' exclusions: the works the user pushed out of one list.
 *
 * A new table only — no existing row is touched, so a plain list and every stored item survive
 * unchanged. The shape below matches what Room generates for
 * [com.alfifi.tvtracker.core.database.entity.CustomListExclusionEntity], so the reopened database
 * validates without a rebuild.
 */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_list_exclusions` (" +
                "`listId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, " +
                "`mediaId` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`listId`, `mediaType`, `mediaId`))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_list_exclusions_listId` " +
                "ON `custom_list_exclusions` (`listId`)",
        )
    }
}

/**
 * Version 19 → 20 records the language every stored title was captured in.
 *
 * `user_media` holds the library's title and artwork, and `custom_list_items` holds each card's
 * snapshot; both were frozen in whichever language was active when the row was written. The new
 * columns let the app tell a current snapshot from a stale one and refresh only the latter, in
 * place — no row is rewritten or dropped by the migration itself.
 */
val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_media` ADD COLUMN `lang` TEXT")
        db.execSQL("ALTER TABLE `custom_list_items` ADD COLUMN `titleLang` TEXT")
    }
}

/**
 * Version 20 → 21 forgets the rating dates previous imports fabricated.
 *
 * The web backup has no rating timestamp; the old importer stamped every imported rating with the
 * import time, which put an entire web history into «هذا الشهر». Imported rows carry the same
 * value in `createdAt` and `ratedAt` (both that stamp), while a rating made inside the app writes
 * a later `ratedAt`, so only the fabricated dates are cleared. All-time counts are untouched.
 */
val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "UPDATE `user_media` SET `ratedAt` = NULL " +
                "WHERE `ratedAt` IS NOT NULL AND `ratedAt` = `createdAt`",
        )
    }
}

/**
 * Version 21 → 22 gives an episode the whole personal record, not just its rating.
 *
 * The web already stored `liked`/`review` in the episode's `personalRating_*` record; the app kept
 * only the rating, so the episode sheet could not mirror the list item sheet. The table is rebuilt
 * (create → copy → drop → rename) so the new `NOT NULL` column carries no SQL default and
 * Room's generated schema validates byte for byte. Existing rows keep every value and start with
 * `isLiked = 0`; the indices are recreated with their canonical names.
 */
val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `episodes_new` (`episodeId` INTEGER NOT NULL, " +
                "`showId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, `season` INTEGER NOT NULL, " +
                "`episode` INTEGER NOT NULL, `title` TEXT, `isWatched` INTEGER NOT NULL, " +
                "`watchedAt` INTEGER, `userRating` REAL, `isLiked` INTEGER NOT NULL, " +
                "`review` TEXT, `seasonTotal` INTEGER, " +
                "PRIMARY KEY(`episodeId`, `showId`, `mediaType`))",
        )
        db.execSQL(
            "INSERT INTO `episodes_new` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                "`title`, `isWatched`, `watchedAt`, `userRating`, `isLiked`, `review`, `seasonTotal`) " +
                "SELECT `episodeId`, `showId`, `mediaType`, `season`, `episode`, `title`, " +
                "`isWatched`, `watchedAt`, `userRating`, 0, NULL, `seasonTotal` FROM `episodes`",
        )
        db.execSQL("DROP TABLE `episodes`")
        db.execSQL("ALTER TABLE `episodes_new` RENAME TO `episodes`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_episodes_watchedAt` ON `episodes` (`watchedAt`)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_episodes_showId` ON `episodes` (`showId`)")
    }
}

/**
 * Version 22 → 23 gives an episode its own image.
 *
 * The profile renders an episode with its still (16:9), not the show's poster, so the still has to
 * survive offline: it is written when the episode is marked watched. Existing rows keep every
 * value and start with `stillPath = NULL`, which the log falls back to the show's backdrop for.
 */
val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `episodes` ADD COLUMN `stillPath` TEXT")
    }
}

/**
 * Version 23 → 24 gives an episode's rating its own date.
 *
 * «تقييماتي» shows a rated episode with the date it was scored and orders the episodes tab by
 * that date, exactly as the title rows do. A rating can be written without watching the episode,
 * so the watched date cannot stand in for it. Existing rows keep every value and start with
 * `ratedAt = NULL`; the list then falls back to the watched date for the display only.
 */
val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `episodes` ADD COLUMN `ratedAt` INTEGER")
    }
}

/**
 * Version 24 → 25 makes an episode's identity its season/episode pair.
 *
 * Rows used to be keyed by TMDB's `episodeId`, while every read looked them up by
 * (show, season, episode). When TMDB reissued an id the same episode could exist twice, and a
 * write that arrived without an id (bulk un-checking, import) collided with itself. The primary
 * key now matches how the app addresses an episode; `episodeId` stays a plain column.
 *
 * Duplicates are merged column by column rather than picked: one row may carry the watched tick and
 * the other the rating, the review, the like or the still (a score can be written without watching).
 * Each field keeps its surviving value, so nothing the user recorded is dropped by the merge. A row
 * with no duplicate comes through unchanged — `MAX` over one value is that value.
 */
val MIGRATION_24_25 = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `episodes_new` (`episodeId` INTEGER NOT NULL, " +
                "`showId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, " +
                "`season` INTEGER NOT NULL, `episode` INTEGER NOT NULL, `title` TEXT, " +
                "`isWatched` INTEGER NOT NULL, `watchedAt` INTEGER, `userRating` REAL, " +
                "`ratedAt` INTEGER, `isLiked` INTEGER NOT NULL, `review` TEXT, " +
                "`seasonTotal` INTEGER, `stillPath` TEXT, " +
                "PRIMARY KEY(`showId`, `mediaType`, `season`, `episode`))",
        )
        db.execSQL(
            "INSERT OR REPLACE INTO `episodes_new` (`episodeId`, `showId`, `mediaType`, `season`, " +
                "`episode`, `title`, `isWatched`, `watchedAt`, `userRating`, `ratedAt`, `isLiked`, " +
                "`review`, `seasonTotal`, `stillPath`) " +
                // One winning row per identity (the latest rating, then latest watch) supplies the
                // catalog fields; every user field is merged across the duplicates instead: watched
                // state is their union, and rating/review/like/still fall back to the newest
                // duplicate that actually has one — otherwise the winner's nulls silently erase
                // a like, a review or a still a sibling row carried.
                "SELECT `episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                "`title`, " +
                "(SELECT MAX(`isWatched`) FROM `episodes` x WHERE x.`showId` = episodes.`showId` " +
                "AND x.`mediaType` = episodes.`mediaType` AND x.`season` = episodes.`season` " +
                "AND x.`episode` = episodes.`episode`), " +
                "(SELECT MAX(`watchedAt`) FROM `episodes` x WHERE x.`showId` = episodes.`showId` " +
                "AND x.`mediaType` = episodes.`mediaType` AND x.`season` = episodes.`season` " +
                "AND x.`episode` = episodes.`episode`), " +
                "(SELECT x.`userRating` FROM `episodes` x WHERE x.`showId` = episodes.`showId` " +
                "AND x.`mediaType` = episodes.`mediaType` AND x.`season` = episodes.`season` " +
                "AND x.`episode` = episodes.`episode` AND x.`userRating` IS NOT NULL " +
                "ORDER BY x.`ratedAt` DESC, x.`watchedAt` DESC, x.`rowid` DESC LIMIT 1), " +
                "(SELECT x.`ratedAt` FROM `episodes` x WHERE x.`showId` = episodes.`showId` " +
                "AND x.`mediaType` = episodes.`mediaType` AND x.`season` = episodes.`season` " +
                "AND x.`episode` = episodes.`episode` AND x.`ratedAt` IS NOT NULL " +
                "ORDER BY x.`ratedAt` DESC, x.`watchedAt` DESC, x.`rowid` DESC LIMIT 1), " +
                "(SELECT MAX(`isLiked`) FROM `episodes` x WHERE x.`showId` = episodes.`showId` " +
                "AND x.`mediaType` = episodes.`mediaType` AND x.`season` = episodes.`season` " +
                "AND x.`episode` = episodes.`episode`), " +
                "(SELECT x.`review` FROM `episodes` x WHERE x.`showId` = episodes.`showId` " +
                "AND x.`mediaType` = episodes.`mediaType` AND x.`season` = episodes.`season` " +
                "AND x.`episode` = episodes.`episode` AND x.`review` IS NOT NULL " +
                "ORDER BY x.`ratedAt` DESC, x.`watchedAt` DESC, x.`rowid` DESC LIMIT 1), " +
                "(SELECT MAX(`seasonTotal`) FROM `episodes` x WHERE x.`showId` = episodes.`showId` " +
                "AND x.`mediaType` = episodes.`mediaType` AND x.`season` = episodes.`season` " +
                "AND x.`episode` = episodes.`episode`), " +
                "(SELECT x.`stillPath` FROM `episodes` x WHERE x.`showId` = episodes.`showId` " +
                "AND x.`mediaType` = episodes.`mediaType` AND x.`season` = episodes.`season` " +
                "AND x.`episode` = episodes.`episode` AND x.`stillPath` IS NOT NULL " +
                "ORDER BY x.`rowid` DESC LIMIT 1) " +
                "FROM `episodes` " +
                "WHERE `rowid` = (SELECT y.`rowid` FROM `episodes` y " +
                "WHERE y.`showId` = episodes.`showId` AND y.`mediaType` = episodes.`mediaType` " +
                "AND y.`season` = episodes.`season` AND y.`episode` = episodes.`episode` " +
                "ORDER BY y.`ratedAt` DESC, y.`watchedAt` DESC, y.`rowid` DESC LIMIT 1)",
        )
        db.execSQL("DROP TABLE `episodes`")
        db.execSQL("ALTER TABLE `episodes_new` RENAME TO `episodes`")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_episodes_watchedAt` ON `episodes` (`watchedAt`)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_episodes_showId` ON `episodes` (`showId`)")
    }
}

/**
 * 27 → 28 adds the two indices the smart-list plan asked for, and the genre column the genre rule
 * reads (D8: one migration, one schema version — the column and its indices are one release).
 *
 * The two indices came from the plan's own `EXPLAIN QUERY PLAN`.
 *
 * The measurement probe (`SmartListQueryPerformanceProbeTest`) showed the plan scanning
 * `browse_items` and ending in a temporary B-tree for its `GROUP BY (mediaType, mediaId)`, plus a
 * keyless lookup per result row on `custom_list_items` (`SEARCH i2` with no index). These two
 * indices answer exactly those two accesses; nothing else about the schema changed.
 *
 * Creating an index rewrites nothing: the rows stay byte-for-byte as they were.
 */
val MIGRATION_27_28 = object : Migration(27, 28) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Unknown genres stay NULL: an old row does not match a genre rule until it is re-fetched.
        db.execSQL("ALTER TABLE `browse_items` ADD COLUMN `genreIds` TEXT")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_browse_items_mediaType_mediaId` " +
                "ON `browse_items` (`mediaType`, `mediaId`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_list_items_itemKey` " +
                "ON `custom_list_items` (`itemKey`)",
        )
    }
}

/**
 * 31 → 32 turns the three `SCAN`s the query-plan guard found into index reads.
 *
 * `EXPLAIN QUERY PLAN` on the hot reads of the library and the profile said `SCAN user_media` for
 * the profile counters (`WHERE isWatched = 1 AND mediaType = ?`) and `SCAN episodes` for the
 * artwork-repair pass (`WHERE … AND isWatched = 1`) — both filter on a flag that had no index, so
 * every open of the profile walked the user's whole library. The `liked` and `rated` shelves read
 * the same two tables through the same two columns.
 *
 * Five indices, no column and no row touched: creating an index copies nothing, and the rows stay
 * byte-for-byte as they were.
 */
val MIGRATION_31_32 = object : Migration(31, 32) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf("isWatched", "isLiked", "userRating").forEach { column ->
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_user_media_$column` ON `user_media` (`$column`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_episodes_$column` ON `episodes` (`$column`)",
            )
        }
    }
}

/**
 * 32 → 33 lays the numbering spine next to the user's marks.
 *
 * Three things happen, in this order, and none of them changes a counter the user can see:
 *
 * 1. `episode_numbers` — the season's spine, one row per (show, season, episode) and nothing else.
 *    The composite primary key is the whole table: it is what a later membership probe reads, so no
 *    extra column may dilute it.
 * 2. `season_numbering` — one seal per season: where the numbers came from, how many there are,
 *    and when the answer may be trusted again. **No row is written here**: an unsealed season keeps
 *    every counter exactly as it was before the upgrade.
 * 3. `episodes` is rebuilt so `episodeId` can finally be NULL. A negative id was what an import had
 *    to invent before any listing was ever consulted (it could not collide with TMDB's positive
 *    ids); the honest value for «we never knew it» is NULL, so the copy maps every non-positive id
 *    to NULL. The new `noMetadataAt` column records that a numbering source had nothing to show for
 *    the episode. Every other column — `seasonTotal` included, which the web wire still writes and
 *    reads — is copied verbatim, and the five indices are recreated under their canonical names.
 *
 * The spine is then seeded from the rows that exist, so a season the user already tracks has its
 * numbers on day one without a network call.
 */
@Suppress("LongMethod") // one migration = one atomic script; splitting it would obscure the order.
val MIGRATION_32_33 = object : Migration(32, 33) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `episode_numbers` (`showId` INTEGER NOT NULL, " +
                "`mediaType` TEXT NOT NULL, `season` INTEGER NOT NULL, `episode` INTEGER NOT NULL, " +
                "PRIMARY KEY(`showId`, `mediaType`, `season`, `episode`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `season_numbering` (`showId` INTEGER NOT NULL, " +
                "`mediaType` TEXT NOT NULL, `season` INTEGER NOT NULL, `showImdbId` TEXT, " +
                "`source` TEXT NOT NULL, `count` INTEGER NOT NULL, `state` TEXT, `digest` TEXT, " +
                "`alignment` INTEGER, `sealedAt` INTEGER, `recheckAt` INTEGER, " +
                "PRIMARY KEY(`showId`, `mediaType`, `season`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `episodes_new` (`episodeId` INTEGER, " +
                "`showId` INTEGER NOT NULL, `mediaType` TEXT NOT NULL, `season` INTEGER NOT NULL, " +
                "`episode` INTEGER NOT NULL, `title` TEXT, `isWatched` INTEGER NOT NULL, " +
                "`watchedAt` INTEGER, `userRating` REAL, `ratedAt` INTEGER, `isLiked` INTEGER NOT NULL, " +
                "`review` TEXT, `seasonTotal` INTEGER, `stillPath` TEXT, `noMetadataAt` INTEGER, " +
                "PRIMARY KEY(`showId`, `mediaType`, `season`, `episode`))",
        )
        db.execSQL(
            "INSERT INTO `episodes_new` (`episodeId`, `showId`, `mediaType`, `season`, `episode`, " +
                "`title`, `isWatched`, `watchedAt`, `userRating`, `ratedAt`, `isLiked`, `review`, " +
                "`seasonTotal`, `stillPath`, `noMetadataAt`) " +
                "SELECT CASE WHEN `episodeId` > 0 THEN `episodeId` ELSE NULL END, `showId`, " +
                "`mediaType`, `season`, `episode`, `title`, `isWatched`, `watchedAt`, `userRating`, " +
                "`ratedAt`, `isLiked`, `review`, `seasonTotal`, `stillPath`, NULL FROM `episodes`",
        )
        db.execSQL("DROP TABLE `episodes`")
        db.execSQL("ALTER TABLE `episodes_new` RENAME TO `episodes`")
        listOf("watchedAt", "showId", "isWatched", "isLiked", "userRating").forEach { column ->
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_episodes_$column` ON `episodes` (`$column`)",
            )
        }
        db.execSQL(
            "INSERT OR IGNORE INTO `episode_numbers` (`showId`, `mediaType`, `season`, `episode`) " +
                "SELECT DISTINCT `showId`, `mediaType`, `season`, `episode` FROM `episodes`",
        )
    }
}

/**
 * Room 33 → 34: the spine learns each episode's air date.
 *
 * Completion means «every **aired** spine episode is watched». Without the date the only possible
 * rule was «every spine episode is watched», which an episode ticked before it airs would satisfy
 * for the wrong reason. The column is nullable and seeded NULL for existing spines: an unknown date
 * is treated as aired (TMDB leaves the date empty for announced episodes), so no season becomes
 * incomplete on upgrade day. Only `episode_numbers` changes; no user row is touched.
 */
val MIGRATION_33_34 = object : Migration(33, 34) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `episode_numbers` ADD COLUMN `airDate` TEXT")
    }
}

/**
 * Room 34 → 35: the raw anime-classification inputs on the rows that are filtered or aggregated.
 *
 * `browse_items` (the browse grid / smart-list catalog) and `user_media` (the library, the
 * profile taste map) each gain `originCountries` (comma-separated codes, like `genreIds`) and
 * `originalLanguage`. What is stored is the RAW origin, never the derived anime flag, so the
 * one classification predicate can classify every row from the stored input (ANIME_SUPPORT §2).
 * Existing rows start NULL — unknown origin classifies as not-anime —
 * and the ordinary enrichment that already refills titles on open fills these in gradually; no
 * mass rewrite at migration time, no user row touched.
 */
val MIGRATION_34_35 = object : Migration(34, 35) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `browse_items` ADD COLUMN `originCountries` TEXT")
        db.execSQL("ALTER TABLE `browse_items` ADD COLUMN `originalLanguage` TEXT")
        db.execSQL("ALTER TABLE `user_media` ADD COLUMN `originCountries` TEXT")
        db.execSQL("ALTER TABLE `user_media` ADD COLUMN `originalLanguage` TEXT")
    }
}

/**
 * Room 35 → 36: the achievement-badges feature is removed, so its ledger table goes with it.
 * No user content row is touched; the badge rows only describe the deleted feature.
 */
val MIGRATION_35_36 = object : Migration(35, 36) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `badges`")
    }
}

/**
 * Room 36 → 37: the row's own rating timestamp for the smart-list «قيّمتها خلال» rule.
 *
 * An additive nullable column only: every existing list row stays untouched and its `ratedAt`
 * starts NULL (no rating date known). Like `addedAt`, it is local-only and never enters the backup
 * payload; user data is not rewritten at migration time.
 */
val MIGRATION_36_37 = object : Migration(36, 37) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `custom_list_items` ADD COLUMN `ratedAt` INTEGER")
        // The same open also replaces the old two-statement revision trigger body: Room's
        // INSERT OR REPLACE had reset the counter to 1 instead of bumping it.
        SmartListDerivedSchema.create(db)
    }
}

/**
 * Room 37 → 38: refresh the derived smart-list triggers so episode IMDb cache and external-id
 * mapping writes bump the list revision too. No table or user row changes; the derived tables are
 * rebuilt on demand from the same query plan.
 */
val MIGRATION_37_38 = object : Migration(37, 38) {
    override fun migrate(db: SupportSQLiteDatabase) {
        SmartListDerivedSchema.create(db)
    }
}
