package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_16_17
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The notification system swap a phone that ran the version-16 build must survive.
 *
 * The old log is disposable, but the follow ledger is user intent: every subscription must arrive
 * in `notification_subscriptions` **unprimed**, so the first scan records a baseline instead of
 * re-announcing the last episode the user already saw.
 */
@RunWith(AndroidJUnit4::class)
class NotificationsMigration16To17Test {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        TvDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun removeOldDatabase() {
        context.deleteDatabase(TEST_DB)
    }

    @After
    fun cleanUp() {
        context.deleteDatabase(TEST_DB)
    }

    @Test
    fun v16SchemaMigratesAndKeepsSubscriptions() {
        helper.createDatabase(TEST_DB, 16).use { db ->
            db.execSQL(
                "INSERT INTO `subscriptions` (`mediaId`, `mediaType`, `title`, `posterPath`, " +
                    "`lastKnownSeason`, `lastKnownEpisode`, `lastAnnouncedSeason`, " +
                    "`notifyNewSeason`, `notifyNewEpisodes`, `createdAt`) VALUES " +
                    "(1399, 'tv', 'Game of Thrones', '/poster.jpg', 8, 'S8E6', 8, 1, 1, 123)",
            )
            db.execSQL(
                "INSERT INTO `notification_history` (`dedupKey`, `type`, `title`, `body`, " +
                    "`priority`, `receivedAt`, `isRead`) VALUES " +
                    "('old_1', 'new_episodes', 'old', 'old', 'normal', 1, 0)",
            )
            db.execSQL(
                "INSERT INTO `notification_state` (`key`, `value`, `updatedAt`) " +
                    "VALUES ('last_status_1399', 'Ended', 1)",
            )
        }

        // Room validates the migrated file against the exported version-17 schema; a mismatch
        // here would crash on the next launch instead of failing in this test.
        helper.runMigrationsAndValidate(TEST_DB, 17, true, MIGRATION_16_17).use { db ->
            db.query(
                "SELECT `mediaId`, `mediaType`, `title`, `posterPath`, `notifyEpisodes`, " +
                    "`notifyPremieres`, `notifyUpcoming`, `primed` FROM `notification_subscriptions`",
            ).use { cursor ->
                assertEquals(true, cursor.moveToFirst())
                assertEquals(1399L, cursor.getLong(0))
                assertEquals("tv", cursor.getString(1))
                assertEquals("Game of Thrones", cursor.getString(2))
                assertEquals("/poster.jpg", cursor.getString(3))
                assertEquals(1, cursor.getInt(4))
                assertEquals(1, cursor.getInt(5))
                assertEquals(1, cursor.getInt(6))
                assertEquals(0, cursor.getInt(7))
                assertFalse(cursor.moveToNext())
            }

            db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name IN " +
                "('subscriptions', 'notification_history', 'notification_state')").use { cursor ->
                assertFalse("legacy notification tables are gone", cursor.moveToFirst())
            }
        }
    }

    private companion object {
        const val TEST_DB = "notifications-migration-16-17.db"
    }
}
