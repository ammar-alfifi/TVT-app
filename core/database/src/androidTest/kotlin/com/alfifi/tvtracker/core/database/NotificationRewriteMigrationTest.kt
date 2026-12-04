package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_25_26
import com.alfifi.tvtracker.core.database.migration.MIGRATION_26_27
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The 26 → 27 swap must keep history, reading, delivery and follows without re-posting old rows. */
@RunWith(AndroidJUnit4::class)
class NotificationRewriteMigrationTest {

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
    fun historyArrivesAsEventsStatesAndDeliveries() {
        helper.createDatabase(TEST_DB, 25).use { db ->
            db.execSQL(
                "INSERT INTO `notification_inbox` (`eventKey`, `kind`, `title`, `body`, " +
                    "`mediaId`, `mediaType`, `posterPath`, `priority`, `createdAt`, `readAt`, " +
                    "`snoozedUntil`, `deliveredAt`) VALUES " +
                    "('episode_12_S2E4', 'new_episode', 'old', 'old body', 12, 'tv', " +
                    "'/p.jpg', 'normal', 100, 200, NULL, 300)",
            )
            db.execSQL(
                "INSERT INTO `notification_subscriptions` (`mediaId`, `mediaType`, `title`, " +
                    "`posterPath`, `createdAt`, `notifyEpisodes`, `notifyPremieres`, " +
                    "`notifyUpcoming`, `primed`, `lastSeenSeason`, `lastSeenEpisode`, `nextAirAt`) " +
                    "VALUES (12, 'tv', 'show', '/p.jpg', 1, 1, 1, 1, 0, 2, 3, 999)",
            )
            db.execSQL(
                "INSERT INTO `notification_checkpoints` (`key`, `value`, `updatedAt`) " +
                    "VALUES ('notification.backlog.at', '123', 5)",
            )
        }

        helper.runMigrationsAndValidate(
            TEST_DB,
            27,
            true,
            MIGRATION_25_26,
            MIGRATION_26_27,
        ).use { db ->
            db.query("SELECT * FROM notification_events").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("episode_12_S2E4", cursor.getString(cursor.getColumnIndexOrThrow("eventKey")))
                assertEquals("old", cursor.getString(cursor.getColumnIndexOrThrow("legacyTitle")))
                assertEquals(100L, cursor.getLong(cursor.getColumnIndexOrThrow("occurredAt")))
                assertFalse(cursor.moveToNext())
            }
            db.query("SELECT * FROM notification_inbox_state").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(200L, cursor.getLong(cursor.getColumnIndexOrThrow("readAt")))
            }
            db.query("SELECT * FROM notification_deliveries").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("POSTED", cursor.getString(cursor.getColumnIndexOrThrow("status")))
                assertEquals(300L, cursor.getLong(cursor.getColumnIndexOrThrow("postedAt")))
            }
            db.query("SELECT `primed`, `lastSeenSeason` FROM notification_follows").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
                assertEquals(2, cursor.getInt(1))
            }
            db.query("SELECT `primed` FROM notification_cursors").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
            }
            db.query(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name IN " +
                    "('notification_inbox','notification_subscriptions','notification_checkpoints')",
            ).use { cursor -> assertFalse(cursor.moveToFirst()) }
        }
    }

    private companion object {
        const val TEST_DB = "notification-rewrite-26-27.db"
    }
}
