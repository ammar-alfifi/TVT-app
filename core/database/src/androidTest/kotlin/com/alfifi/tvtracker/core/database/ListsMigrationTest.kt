package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alfifi.tvtracker.core.database.migration.MIGRATION_11_12
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The migration that must never lose a list.
 *
 * A real v11 database is built with the exact SQL that shipped, filled like a user's, and then
 * upgraded by running [MIGRATION_11_12] on it. The assertions read raw rows and raw table metadata,
 * so they prove both halves of the promise: **no row is lost**, and the new columns get the intended
 * values (`viewMode = cards`, `updatedAt = createdAt`, personal flags off).
 *
 * The test talks to SQLite directly instead of through Room, so it does not have to recreate the
 * seventeen unrelated v11 tables; Room's whole-database validation runs on every real app launch.
 */
@RunWith(AndroidJUnit4::class)
class ListsMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "lists-migration-test.db"

    @Before
    fun removeOldDatabase() {
        context.deleteDatabase(databaseName)
    }

    @After
    fun cleanUp() {
        context.deleteDatabase(databaseName)
    }

    @Test
    fun migrate11To12_keepsListsAndItems() {
        createVersion11Database()

        openVersion12 { db ->
            db.query(
                "SELECT `name`, `viewMode`, `folderId`, `sourceId`, `updatedAt`, `createdAt`, " +
                    "`fieldsConfig` FROM `custom_lists` WHERE `id` = $LIST_ID",
            ).use { cursor ->
                assertTrue("the list must survive the migration", cursor.moveToFirst())
                assertEquals("قائمتي", cursor.getString(0))
                assertEquals("cards", cursor.getString(1))
                assertTrue(cursor.isNull(2))
                assertTrue(cursor.isNull(3))
                assertEquals(CREATED_AT, cursor.getLong(4))
                assertEquals(CREATED_AT, cursor.getLong(5))
                assertEquals("image,subtitle,workTitle,rating", cursor.getString(6))
            }

            db.query(
                "SELECT `itemKey`, `personalRating`, `isLiked`, `reviewed`, `review`, " +
                    "`watchedDate`, `secondaryImagePath`, `customImageSource` " +
                    "FROM `custom_list_items` ORDER BY `position`",
            ).use { cursor ->
                assertEquals(2, cursor.count)
                cursor.moveToFirst()
                assertEquals("movie:603", cursor.getString(0))
                assertEquals(8.0, cursor.getDouble(1), 0.0)
                assertEquals(0, cursor.getInt(2))
                assertEquals(0, cursor.getInt(3))
                assertTrue(cursor.isNull(4))
                assertTrue(cursor.isNull(5))
                assertTrue(cursor.isNull(6))
                assertTrue(cursor.isNull(7))

                cursor.moveToNext()
                assertEquals("tv:1396", cursor.getString(0))
                assertTrue("an unrated item stays unrated", cursor.isNull(1))
            }

            db.query("SELECT COUNT(*) FROM `list_folders`").use { cursor ->
                cursor.moveToFirst()
                assertEquals("the folder table exists and starts empty", 0, cursor.getInt(0))
            }

            // The new picture columns must exist even before anything fills them.
            db.query("SELECT `customImagePath`, `imageKind` FROM `custom_list_items` LIMIT 1")
                .use { cursor -> assertTrue(cursor.moveToFirst()) }

            val indexes = db.query("PRAGMA index_list(`custom_lists`)").use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getString(1))
                }
            }
            assertTrue(indexes.contains("index_custom_lists_folderId"))
            assertTrue(indexes.contains("index_custom_lists_sourceId"))
        }
    }

    /** Builds the shipped v11 schema by hand, then fills it like a real user would have. */
    private fun createVersion11Database() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(databaseName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(11) {
                        override fun onCreate(db: SupportSQLiteDatabase) = db.createVersion11Schema()

                        override fun onUpgrade(db: SupportSQLiteDatabase, old: Int, new: Int) = Unit
                    },
                )
                .build(),
        )
        helper.writableDatabase.use { db -> db.insertVersion11Rows() }
        helper.close()
    }

    /** Re-opens the same file as v12, letting the upgrade callback run the real migration. */
    private fun openVersion12(block: (SupportSQLiteDatabase) -> Unit) {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(databaseName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(12) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit

                        override fun onUpgrade(db: SupportSQLiteDatabase, old: Int, new: Int) {
                            if (old == 11 && new == 12) MIGRATION_11_12.migrate(db)
                        }
                    },
                )
                .build(),
        )
        helper.writableDatabase.use(block)
        helper.close()
    }

    private fun SupportSQLiteDatabase.createVersion11Schema() {
        execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_lists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `description` TEXT, `coverUrl` TEXT, `createdAt` INTEGER NOT NULL, " +
                "`sortOrder` INTEGER NOT NULL, `fieldsConfig` TEXT)",
        )
        execSQL("CREATE INDEX IF NOT EXISTS `index_custom_lists_sortOrder` ON `custom_lists` (`sortOrder`)")
        execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_list_items` (`listId` INTEGER NOT NULL, " +
                "`itemKey` TEXT NOT NULL, `itemType` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
                "`title` TEXT NOT NULL, `subtitle` TEXT, `workTitle` TEXT, `imagePath` TEXT, " +
                "`imageKind` TEXT NOT NULL, `personalRating` REAL, `customImagePath` TEXT, " +
                "`addedAt` INTEGER NOT NULL, PRIMARY KEY(`listId`, `itemKey`))",
        )
        execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_list_items_listId` " +
                "ON `custom_list_items` (`listId`)",
        )
        execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_list_items_listId_position` " +
                "ON `custom_list_items` (`listId`, `position`)",
        )
    }

    private fun SupportSQLiteDatabase.insertVersion11Rows() {
        execSQL(
            "INSERT INTO `custom_lists` (`id`, `name`, `description`, `coverUrl`, `createdAt`, " +
                "`sortOrder`, `fieldsConfig`) VALUES " +
                "($LIST_ID, 'قائمتي', NULL, NULL, $CREATED_AT, 0, 'image,subtitle,workTitle,rating')",
        )
        execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, `title`, " +
                "`subtitle`, `workTitle`, `imagePath`, `imageKind`, `personalRating`, " +
                "`customImagePath`, `addedAt`) VALUES " +
                "($LIST_ID, 'movie:603', 'MOVIE', 0, 'The Matrix', '1999', NULL, '/m.jpg', 'POSTER', 8.0, NULL, $CREATED_AT)",
        )
        execSQL(
            "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, `title`, " +
                "`subtitle`, `workTitle`, `imagePath`, `imageKind`, `personalRating`, " +
                "`customImagePath`, `addedAt`) VALUES " +
                "($LIST_ID, 'tv:1396', 'TV', 1, 'Breaking Bad', NULL, NULL, '/b.jpg', 'POSTER', NULL, NULL, $CREATED_AT)",
        )
    }

    private companion object {
        const val LIST_ID = 1L
        const val CREATED_AT = 1_700_000_000_000L
    }
}
