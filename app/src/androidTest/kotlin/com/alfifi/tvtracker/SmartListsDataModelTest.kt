package com.alfifi.tvtracker

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.alfifi.tvtracker.core.data.mapper.SmartListDefinitionCodec
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The screen, predicted from the data — one query instead of a walk through the UI.
 *
 * Opens the **device's own** database (WAL connection, nothing written) and prints, per saved list,
 * the four facts a screen check looks for: the count the header and the tile must show, the rows the
 * snapshot holds, the first row's title and type, and the rules line's language-free parts. A
 * `scripts/emu.sh texts` check then compares against a printed line instead of exploring.
 *
 * The assertions are the invariants the UI silently depends on, and they hold for the user's own
 * data — not only for a seeded fixture in a test database.
 */
@RunWith(AndroidJUnit4::class)
class SmartListsDataModelTest {

    // The app under test, not the test APK: its data directory is where the lists live.
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun each_saved_list_has_exactly_one_model() {
        val file = File(context.getDatabasePath(DB_NAME).path)
        if (!file.exists()) {
            println("MODEL skipped: no database on this device")
            return
        }
        // Read-write so SQLite can see the write-ahead log; nothing here executes a write.
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            val models = mutableListOf<Model>()
            db.rawQuery(
                "SELECT l.id, l.name, d.payload, d.needsRepair, " +
                    "(SELECT COUNT(*) FROM custom_list_items i WHERE i.listId = l.id) " +
                    "FROM custom_lists l LEFT JOIN smart_list_definitions d ON d.listId = l.id " +
                    "ORDER BY l.id",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val payload = cursor.getString(2)
                    val needsRepair = cursor.getInt(3) == 1
                    models += Model(
                        id = id,
                        name = cursor.getString(1).orEmpty(),
                        manualRows = cursor.getLong(4).toInt(),
                        needsRepair = needsRepair,
                        definition = if (needsRepair) null else SmartListDefinitionCodec.decode(payload),
                        payloadVersion = SmartListDefinitionCodec.versionOf(payload),
                        stats = int(db, "SELECT totalCount FROM smart_list_stats WHERE listId = ?", id),
                        rows = int(db, "SELECT COUNT(*) FROM smart_list_results WHERE listId = ?", id),
                        firstTitle = text(db, "SELECT title FROM smart_list_results WHERE listId = ? ORDER BY sortRank LIMIT 1", id),
                        firstType = text(db, "SELECT itemType FROM smart_list_results WHERE listId = ? ORDER BY sortRank LIMIT 1", id),
                    )
                }
            }
            models.forEach { println(it.describe()) }
            models.forEach { model -> check(model) }
            println("MODEL lists=${models.size} smart=${models.count { it.definition != null }}")
        }
    }

    /** One line per list: what its tile, header, rows and empty state must be able to show. */
    private fun check(model: Model) {
        if (model.definition == null) {
            assertEquals("a repair row has no snapshot: ${model.name}", 0, model.rows)
            return
        }
        assertTrue(
            "payload version for ${model.name}",
            model.payloadVersion in 1..com.alfifi.tvtracker.core.domain.model.SMART_LIST_SCHEMA_VERSION,
        )
        assertEquals(
            "current schema in storage: ${model.name}",
            com.alfifi.tvtracker.core.domain.model.SMART_LIST_SCHEMA_VERSION,
            model.definition.schemaVersion,
        )
        assertEquals("stats vs rows: ${model.name}", model.stats, model.rows)
        assertEquals("a row iff the count is positive: ${model.name}", model.stats > 0, model.firstTitle != null)
        if (model.definition.scope.isEpisodes) {
            assertEquals("an episode list holds episodes: ${model.name}", "episode", model.firstType)
        } else {
            assertTrue(
                "a works list holds no episode rows: ${model.name}=${model.firstType}",
                model.firstType != "episode",
            )
        }
    }

    private fun int(db: SQLiteDatabase, sql: String, id: Long): Int =
        db.rawQuery(sql, arrayOf(id.toString())).use { c -> if (c.moveToFirst()) c.getInt(0) else -1 }

    private fun text(db: SQLiteDatabase, sql: String, id: Long): String? =
        db.rawQuery(sql, arrayOf(id.toString())).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }

    private data class Model(
        val id: Long,
        val name: String,
        val manualRows: Int,
        val needsRepair: Boolean,
        val definition: SmartListDefinition?,
        val payloadVersion: Int,
        val stats: Int,
        val rows: Int,
        val firstTitle: String?,
        val firstType: String?,
    ) {
        fun describe(): String {
            val kind = when {
                needsRepair -> "needsRepair"
                definition != null -> "smart"
                else -> "manual"
            }
            val rules = definition?.nameParts()?.joinToString(" · ").orEmpty()
            val count = if (definition != null) stats else manualRows
            return "MODEL id=$id kind=$kind count=$count rows=$rows " +
                "first=${firstTitle.orEmpty()} type=${firstType.orEmpty()} " +
                "name=«$name» rules=«$rules»"
        }
    }

    private companion object {
        const val DB_NAME = "tvt.db"
    }
}
