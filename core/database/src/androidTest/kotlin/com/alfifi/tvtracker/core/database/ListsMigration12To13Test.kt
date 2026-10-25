package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_12_13
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The upgrade a phone that ran the **unreleased version 12** build must survive.
 *
 * That build wrote a narrower lists schema — no `contentType`/`sourceId` on a list, no
 * `watchedDate`/`reviewed`/`customImageSource`/`secondaryImageSource` on an item, and SQL `DEFAULT`
 * clauses Room does not expect — while still stamping the file as version 12. Room treats a
 * same-version file as current and refuses to open it (`Room cannot verify the data integrity`),
 * which is the crash this migration removes.
 *
 * Two things are proven separately, because they fail differently:
 * 1. **Room accepts the result** — [v12SchemaMigratesAndValidates] starts from the exported
 *    version-12 schema and lets Room validate the migrated database against version 13.
 * 2. **The unreleased shape keeps its data** — [unreleasedV12KeepsItsRows] starts from the exact
 *    schema that build left on a device (copied column for column from one) and checks every row.
 */
@RunWith(AndroidJUnit4::class)
class ListsMigration12To13Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TvDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val rawDatabaseName = "lists-migration-12-13-raw.db"

    @Before
    fun removeOldDatabase() {
        context.deleteDatabase(rawDatabaseName)
    }

    @After
    fun cleanUp() {
        context.deleteDatabase(rawDatabaseName)
    }

    @Test
    fun v12SchemaMigratesAndValidates() {
        helper.createDatabase(TEST_DB, 12).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `fieldsConfig`, " +
                    "`viewMode`, `coverMode`, `updatedAt`) VALUES " +
                    "(1, 'قائمتي', $CREATED_AT, 0, 'image,rating', 'list', 'auto', $CREATED_AT)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `review`, " +
                    "`reviewed`, `secondaryImagePath`) VALUES " +
                    "(1, 'movie:603', 'MOVIE', 0, 'The Matrix', 'POSTER', 8.0, $CREATED_AT, 1, 'رائع', 1, '/sec.jpg')",
            )
        }

        // Room validates the migrated file against the exported version-13 schema; a mismatch here
        // is exactly what would crash a user's phone.
        helper.runMigrationsAndValidate(TEST_DB, 13, true, MIGRATION_12_13).use { db ->
            db.query("SELECT `name`, `viewMode` FROM `custom_lists`").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("قائمتي", cursor.getString(0))
                assertEquals("list", cursor.getString(1))
            }
            db.query(
                "SELECT `itemKey`, `personalRating`, `isLiked`, `review`, `secondaryImagePath` " +
                    "FROM `custom_list_items`",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("movie:603", cursor.getString(0))
                assertEquals(8.0, cursor.getDouble(1), 0.0)
                assertEquals(1, cursor.getInt(2))
                assertEquals("رائع", cursor.getString(3))
                assertEquals("/sec.jpg", cursor.getString(4))
            }
        }
    }

    @Test
    fun unreleasedV12KeepsItsRows() {
        createUnreleasedV12Database()

        openWithMigration { db ->
            db.query(
                "SELECT `name`, `viewMode`, `contentType`, `sourceId`, `updatedAt` FROM `custom_lists`",
            ).use { cursor ->
                assertTrue("the list must survive", cursor.moveToFirst())
                assertEquals("قائمتي", cursor.getString(0))
                assertEquals("cards", cursor.getString(1))
                assertTrue("the new column exists", cursor.isNull(2))
                assertTrue(cursor.isNull(3))
                assertEquals(CREATED_AT, cursor.getLong(4))
            }
            db.query(
                "SELECT `itemKey`, `personalRating`, `isLiked`, `review`, `secondaryImagePath`, " +
                    "`reviewed`, `watchedDate`, `customImageSource` FROM `custom_list_items`",
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("movie:603", cursor.getString(0))
                assertEquals(8.0, cursor.getDouble(1), 0.0)
                assertEquals(1, cursor.getInt(2))
                assertEquals("رائع", cursor.getString(3))
                assertEquals("/sec.jpg", cursor.getString(4))
                assertEquals("the new flags default to off", 0, cursor.getInt(5))
                assertTrue(cursor.isNull(6))
                assertTrue(cursor.isNull(7))
            }
            db.query("SELECT `name`, `sourceId` FROM `list_folders`").use { cursor ->
                assertTrue("the folder keeps its row", cursor.moveToFirst())
                assertEquals("مجلد", cursor.getString(0))
                assertTrue(cursor.isNull(1))
            }
            db.query("SELECT COUNT(*) FROM `custom_lists`").use { cursor ->
                cursor.moveToFirst()
                assertEquals("no row is duplicated by the rebuild", 1, cursor.getInt(0))
            }
        }
    }

    /** Builds the exact schema the unreleased version-12 build created, then fills it. */
    private fun createUnreleasedV12Database() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(rawDatabaseName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(12) {
                        override fun onCreate(db: SupportSQLiteDatabase) = db.createUnreleasedSchema()

                        override fun onUpgrade(db: SupportSQLiteDatabase, old: Int, new: Int) = Unit
                    },
                )
                .build(),
        )
        helper.writableDatabase.use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, `fieldsConfig`, " +
                    "`folderId`, `viewMode`, `coverMode`, `coverItemKey`, `updatedAt`) VALUES " +
                    "(1, 'قائمتي', $CREATED_AT, 0, 'image,rating', NULL, 'cards', 'auto', NULL, $CREATED_AT)",
            )
            db.execSQL(
                "INSERT INTO `list_folders` (`id`, `name`, `sortOrder`, `parentId`, `createdAt`, " +
                    "`updatedAt`) VALUES (1, 'مجلد', 0, NULL, $CREATED_AT, $CREATED_AT)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_items` (`listId`, `itemKey`, `itemType`, `position`, " +
                    "`title`, `imageKind`, `personalRating`, `addedAt`, `isLiked`, `review`, " +
                    "`secondaryImagePath`) VALUES " +
                    "(1, 'movie:603', 'MOVIE', 0, 'The Matrix', 'POSTER', 8.0, $CREATED_AT, 1, 'رائع', '/sec.jpg')",
            )
        }
        helper.close()
    }

    private fun openWithMigration(block: (SupportSQLiteDatabase) -> Unit) {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(rawDatabaseName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(13) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit

                        override fun onUpgrade(db: SupportSQLiteDatabase, old: Int, new: Int) {
                            if (old == 12 && new == 13) MIGRATION_12_13.migrate(db)
                        }
                    },
                )
                .build(),
        )
        helper.writableDatabase.use(block)
        helper.close()
    }

    private fun SupportSQLiteDatabase.createUnreleasedSchema() {
        execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_lists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `description` TEXT, `coverUrl` TEXT, `createdAt` INTEGER NOT NULL, " +
                "`sortOrder` INTEGER NOT NULL, `fieldsConfig` TEXT, `folderId` INTEGER, " +
                "`viewMode` TEXT NOT NULL DEFAULT 'cards', `coverMode` TEXT NOT NULL DEFAULT 'auto', " +
                "`coverItemKey` TEXT, `updatedAt` INTEGER NOT NULL DEFAULT 0)",
        )
        execSQL("CREATE INDEX IF NOT EXISTS `index_custom_lists_sortOrder` ON `custom_lists` (`sortOrder`)")
        execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_list_items` (`listId` INTEGER NOT NULL, " +
                "`itemKey` TEXT NOT NULL, `itemType` TEXT NOT NULL, `position` INTEGER NOT NULL, " +
                "`title` TEXT NOT NULL, `subtitle` TEXT, `workTitle` TEXT, `imagePath` TEXT, " +
                "`imageKind` TEXT NOT NULL, `personalRating` REAL, `customImagePath` TEXT, " +
                "`addedAt` INTEGER NOT NULL, `isLiked` INTEGER NOT NULL DEFAULT 0, `review` TEXT, " +
                "`secondaryImagePath` TEXT, PRIMARY KEY(`listId`, `itemKey`))",
        )
        execSQL(
            "CREATE INDEX IF NOT EXISTS `index_custom_list_items_listId` " +
                "ON `custom_list_items` (`listId`)",
        )
        execSQL(
            "CREATE TABLE IF NOT EXISTS `list_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `parentId` INTEGER, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)",
        )
    }

    private companion object {
        const val TEST_DB = "lists-migration-12-13.db"
        const val CREATED_AT = 1_700_000_000_000L
    }
}
