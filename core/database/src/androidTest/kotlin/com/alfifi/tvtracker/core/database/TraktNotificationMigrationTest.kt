package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_30_31
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Trakt swap: table and column names must land exactly where the new entities expect them.
 *
 * Deleted on purpose: the inbox state and the badge outbox, plus the search text and the legacy copy
 * columns of the removed feed. Kept: the semantic key of every already-delivered event, so an
 * upgraded device is never sent a historical batch again.
 */
@RunWith(AndroidJUnit4::class)
class TraktNotificationMigrationTest {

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
    fun v30SchemaMigratesToReleaseOnlyLedger() {
        helper.createDatabase(TEST_DB, 30).use { db ->
            db.execSQL(
                "INSERT INTO `notification_events` (`id`, `eventKey`, `kind`, `targetType`, " +
                    "`targetId`, `mediaType`, `payloadVersion`, `payload`, `searchText`, " +
                    "`occurredAt`, `detectedAt`, `status`) VALUES " +
                    "(1, 'episode_7_S1E1', 'new_episode', 'media', '7', 'tv', 1, '{}', 'show s1e1', " +
                    "1000, 1000, 'ACTIVE')",
            )
            db.execSQL(
                "INSERT INTO `notification_deliveries` (`eventId`, `status`, `androidId`, " +
                    "`channel`, `postedAt`) VALUES (1, 'POSTED', 42, 'tvt_episode_updates_v1', 1000)",
            )
            db.execSQL(
                "INSERT INTO `notification_events` (`id`, `eventKey`, `kind`, `targetType`, " +
                    "`targetId`, `mediaType`, `payloadVersion`, `payload`, `searchText`, " +
                    "`occurredAt`, `detectedAt`, `status`) VALUES " +
                    "(2, 'upcoming_7_S1E2', 'upcoming_episode', 'media', '7', 'tv', 1, '{}', 'up', " +
                    "2000, 2000, 'ACTIVE')",
            )
            db.execSQL(
                "INSERT INTO `notification_deliveries` (`eventId`, `status`) VALUES (2, 'PENDING')",
            )
            db.execSQL(
                "INSERT INTO `notification_inbox_state` (`eventId`, `readAt`) VALUES (1, 1000)",
            )
        }

        val db = helper.runMigrationsAndValidate(TEST_DB, 31, true, MIGRATION_30_31)

        // Only the delivered event survives: its key blocks a second announcement, and nothing
        // that was never shown is delivered late.
        db.query("SELECT eventKey, mediaId, mediaType FROM notification_events").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("episode_7_S1E1", cursor.getString(0))
            assertEquals(7L, cursor.getLong(1))
            assertEquals("tv", cursor.getString(2))
        }
        db.query("SELECT COUNT(*) FROM notification_deliveries").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        listOf("notification_inbox_state", "notification_outbox").forEach { table ->
            db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name = '$table'")
                .use { cursor -> assertFalse("$table must be dropped", cursor.moveToFirst()) }
        }
    }

    private companion object {
        const val TEST_DB = "trakt-migration-test.db"
    }
}
