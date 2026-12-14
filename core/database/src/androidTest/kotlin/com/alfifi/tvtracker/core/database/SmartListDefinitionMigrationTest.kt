package com.alfifi.tvtracker.core.database

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.alfifi.tvtracker.core.database.migration.MIGRATION_25_26
import com.alfifi.tvtracker.core.database.migration.MIGRATION_26_27
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Every path of §4.1: works, episodes, a reversed range, corrupted JSON, a future rule and exceptions. */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class SmartListDefinitionMigrationTest {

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
    fun v25DefinitionsAndExceptionsMigrateWithoutLoss() {
        helper.createDatabase(TEST_DB, 25).use { db ->
            listOf(
                TRIVIA to "{\"mediaType\":\"movie\",\"yearFrom\":2000,\"yearTo\":2016," +
                    "\"minImdbRating\":8.0,\"status\":\"UNWATCHED\"}",
                EPISODES to "{\"mediaType\":\"episode\",\"minUserRating\":7.5," +
                    "\"status\":\"WATCHED\"}",
                REVERSED to "{\"yearFrom\":2016,\"yearTo\":2000}",
                BROKEN to "{not json",
                FUTURE to "{\"ruleFromTheFuture\":true}",
            ).forEach { (id, rules) ->
                db.execSQL(
                    "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, " +
                        "`viewMode`, `coverMode`, `sortMode`, `typeFilter`, `updatedAt`, `rulesJson`) " +
                        "VALUES ($id, 'قائمة $id', 1, $id, 'cards', 'auto', 'manual', 'all', 2, ?)",
                    arrayOf(rules),
                )
            }
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, " +
                    "`viewMode`, `coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (99, 'يدوية', 1, 9, 'cards', 'auto', 'manual', 'all', 2)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_exclusions` (`listId`, `mediaType`, `mediaId`, `createdAt`) " +
                    "VALUES ($TRIVIA, 'movie', 941, 7), ($EPISODES, 'tv', 1399, 8)",
            )
        }

        helper.runMigrationsAndValidate(
            TEST_DB,
            27,
            true,
            MIGRATION_25_26,
            MIGRATION_26_27,
        ).use { db ->
            db.query("SELECT COUNT(*) FROM `custom_lists`").use { cursor ->
                cursor.moveToFirst()
                assertEquals(6, cursor.getInt(0))
            }
            db.query("SELECT COUNT(*) FROM `custom_lists` WHERE `name` = 'يدوية'")
                .use { cursor ->
                    cursor.moveToFirst()
                    assertEquals(1, cursor.getInt(0))
                }
            db.query("SELECT `schemaVersion`, `payload`, `needsRepair`, `sourcePayload` " +
                "FROM `smart_list_definitions` WHERE `listId` = $TRIVIA")
                .use { cursor ->
                    cursor.moveToFirst()
                    // The migration writes the payload at whatever version is current; the reader
                    // upgrades it, so the assertion follows the constant instead of a literal 1.
                    assertEquals(
                        com.alfifi.tvtracker.core.domain.model.SMART_LIST_SCHEMA_VERSION,
                        cursor.getInt(0),
                    )
                    val payload = org.json.JSONObject(cursor.getString(1))
                    assertEquals("movies", payload.getString("scope"))
                    assertEquals("unwatched",
                        payload.getJSONObject("conditions").getString("personalStatus"))
                    assertEquals(8.0,
                        payload.getJSONObject("conditions").getDouble("minImdbRating"), 0.0)
                    assertEquals(0, cursor.getInt(2))
                }
            db.query("SELECT `payload` FROM `smart_list_definitions` WHERE `listId` = $EPISODES")
                .use { cursor ->
                    cursor.moveToFirst()
                    assertEquals("episodes",
                        org.json.JSONObject(cursor.getString(0)).getString("scope"))
                }
            db.query("SELECT `payload` FROM `smart_list_definitions` WHERE `listId` = $REVERSED")
                .use { cursor ->
                    cursor.moveToFirst()
                    val years = org.json.JSONObject(cursor.getString(0)).getJSONObject("conditions")
                    assertEquals(2000, years.getInt("yearFrom"))
                    assertEquals(2016, years.getInt("yearTo"))
                }
            db.query("SELECT `needsRepair`, `sourcePayload` FROM `smart_list_definitions` " +
                "WHERE `listId` IN ($BROKEN, $FUTURE) ORDER BY `listId`")
                .use { cursor ->
                    val repaired = mutableListOf<Long>()
                    while (cursor.moveToNext()) {
                        assertEquals(1, cursor.getInt(0))
                        assertTrue(cursor.getString(1).isNotBlank())
                        repaired += if (cursor.position == 0) BROKEN else FUTURE
                    }
                    assertEquals(listOf(BROKEN, FUTURE), repaired)
                }
            db.query("SELECT `targetKey` FROM `smart_list_exclusions` ORDER BY `targetKey`")
                .use { cursor ->
                    val keys = mutableListOf<String>()
                    while (cursor.moveToNext()) keys += cursor.getString(0)
                    assertEquals(listOf("movie:941", "tv:1399"), keys)
                }
            db.query("PRAGMA table_info(`custom_lists`)").use { cursor ->
                val columns = mutableListOf<String>()
                while (cursor.moveToNext()) columns += cursor.getString(1)
                assertTrue(columns.none { it == "rulesJson" })
            }
        }
    }

    /**
     * An exclusion whose list is gone cannot satisfy the new FK, and no read path can
     * reach it (every read filters by an existing list) — so the migration filters it
     * out instead of failing the whole upgrade on a database that cannot open.
     */
    @Test
    fun orphanExclusionIsFilteredAndValidRowsSurvive() {
        helper.createDatabase(TEST_DB, 25).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, " +
                    "`viewMode`, `coverMode`, `sortMode`, `typeFilter`, `updatedAt`) " +
                    "VALUES (71, 'صالحة', 1, 1, 'cards', 'auto', 'manual', 'all', 2)",
            )
            db.execSQL(
                "INSERT INTO `custom_list_exclusions` (`listId`, `mediaType`, `mediaId`, `createdAt`) " +
                    "VALUES (71, 'movie', 941, 7), (999, 'tv', 1399, 8)",
            )
        }

        helper.runMigrationsAndValidate(
            TEST_DB,
            27,
            true,
            MIGRATION_25_26,
            MIGRATION_26_27,
        ).use { db ->
            db.query("SELECT COUNT(*) FROM `custom_lists` WHERE `id` = 71").use { cursor ->
                cursor.moveToFirst()
                assertEquals(1, cursor.getInt(0))
            }
            db.query("SELECT `targetKey` FROM `smart_list_exclusions`").use { cursor ->
                val keys = mutableListOf<String>()
                while (cursor.moveToNext()) keys += cursor.getString(0)
                assertEquals(listOf("movie:941"), keys)
            }
        }
    }

    /**
     * No device ever held a version-26 database (`TvDatabase` jumped 25 → 27), so there is no
     * `26.json` to validate against: the shipped path is both migrations in one sequence,
     * validated at 27. This pins that sequence so a future edit to either migration cannot
     * silently assume an intermediate schema file exists.
     */
    @Test
    fun v25Reaches27ThroughBothMigrationsWithoutAVersion26Schema() {
        helper.createDatabase(TEST_DB, 25).use { db ->
            db.execSQL(
                "INSERT INTO `custom_lists` (`id`, `name`, `createdAt`, `sortOrder`, " +
                    "`viewMode`, `coverMode`, `sortMode`, `typeFilter`, `updatedAt`, `rulesJson`) " +
                    "VALUES (81, 'تسلسل', 1, 1, 'cards', 'auto', 'manual', 'all', 2, " +
                    "'{\"mediaType\":\"movie\",\"status\":\"ANY\"}')",
            )
        }

        helper.runMigrationsAndValidate(
            TEST_DB,
            27,
            true,
            MIGRATION_25_26,
            MIGRATION_26_27,
        ).use { db ->
            db.query("SELECT COUNT(*) FROM `smart_list_definitions` WHERE `listId` = 81")
                .use { cursor ->
                    cursor.moveToFirst()
                    assertEquals(1, cursor.getInt(0))
                }
            db.query("SELECT COUNT(*) FROM `notification_events`").use { cursor ->
                cursor.moveToFirst()
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    private companion object {
        const val TEST_DB = "migration-smart-lists.db"
        const val TRIVIA = 41L
        const val EPISODES = 42L
        const val REVERSED = 43L
        const val BROKEN = 44L
        const val FUTURE = 45L
    }
}
