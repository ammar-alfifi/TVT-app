package com.alfifi.tvtracker.core.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.alfifi.tvtracker.core.domain.model.SMART_LIST_SCHEMA_VERSION
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import org.json.JSONObject

/**
 * Room 25 → 26 replaces the nullable `custom_lists.rulesJson` column with a versioned definition
 * table and moves exclusions to full identity keys.
 *
 * Room already wraps a migration in one transaction. The work is done in three phases so that no
 * child table points at `custom_lists` while that parent is rebuilt: read the old rows into memory,
 * rebuild the parent without the old column, then create the new child tables and insert. A bad
 * payload is never guessed into a manual list or into «كل الأعمال» — its original text is kept and
 * the row is marked for repair.
 *
 * There is no version-26 database and no `26.json`: `TvDatabase` jumped straight from 25 to 27 in
 * the release that introduced this migration and [MIGRATION_26_27], so a device on 25 runs both in
 * one open (25 → 26 → 27) and no file ever sat at version 26. The shipped path is therefore
 * 25 → 27, which the migration tests exercise as one sequence.
 */
@Suppress("LongMethod") // one atomic schema change: splitting the phases would invite a partial write.
val MIGRATION_25_26 = object : Migration(25, 26) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val definitions = readDefinitions(db)
        val exclusions = readExclusions(db)

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `custom_lists_new` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                "`description` TEXT, `coverUrl` TEXT, `createdAt` INTEGER NOT NULL, " +
                "`sortOrder` INTEGER NOT NULL, `fieldsConfig` TEXT, `folderId` INTEGER, " +
                "`viewMode` TEXT NOT NULL, `contentType` TEXT, `coverMode` TEXT NOT NULL, " +
                "`coverItemKey` TEXT, `sortMode` TEXT NOT NULL, `typeFilter` TEXT NOT NULL, " +
                "`sourceId` TEXT, `updatedAt` INTEGER NOT NULL)",
        )
        val columns = LIST_COLUMNS.joinToString(", ") { "`$it`" }
        db.execSQL(
            "INSERT INTO `custom_lists_new` ($columns) SELECT $columns FROM `custom_lists`",
        )
        db.execSQL("DROP TABLE `custom_lists`")
        db.execSQL("ALTER TABLE `custom_lists_new` RENAME TO `custom_lists`")
        LIST_INDICES.forEach(db::execSQL)
        db.execSQL("DROP TABLE IF EXISTS `custom_list_exclusions`")

        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `smart_list_definitions` (" +
                "`listId` INTEGER NOT NULL, `schemaVersion` INTEGER NOT NULL, " +
                "`payload` TEXT NOT NULL, `needsRepair` INTEGER NOT NULL, " +
                "`sourcePayload` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`listId`), " +
                "FOREIGN KEY(`listId`) REFERENCES `custom_lists`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `smart_list_exclusions` (" +
                "`listId` INTEGER NOT NULL, `targetKey` TEXT NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`listId`, `targetKey`), " +
                "FOREIGN KEY(`listId`) REFERENCES `custom_lists`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE)",
        )

        definitions.forEach { row ->
            db.execSQL(
                "INSERT INTO `smart_list_definitions` (`listId`, `schemaVersion`, `payload`, " +
                    "`needsRepair`, `sourcePayload`, `createdAt`, `updatedAt`) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>(
                    row.listId,
                    SMART_LIST_SCHEMA_VERSION,
                    row.payload,
                    if (row.needsRepair) 1L else 0L,
                    row.sourcePayload,
                    row.createdAt,
                    row.updatedAt,
                ),
            )
        }
        exclusions.forEach { row ->
            db.execSQL(
                "INSERT INTO `smart_list_exclusions` (`listId`, `targetKey`, `createdAt`) " +
                    "VALUES (?, ?, ?)",
                arrayOf<Any?>(row.listId, row.targetKey, row.createdAt),
            )
        }
    }

    private fun readDefinitions(
        db: SupportSQLiteDatabase,
    ): List<DefinitionRow> {
        val rows = mutableListOf<DefinitionRow>()
        db.query(
            "SELECT `id`, `rulesJson`, `createdAt`, `updatedAt` FROM `custom_lists` " +
                "WHERE `rulesJson` IS NOT NULL ORDER BY `id`",
        ).use { cursor ->
            val id = cursor.getColumnIndexOrThrow("id")
            val raw = cursor.getColumnIndexOrThrow("rulesJson")
            val created = cursor.getColumnIndexOrThrow("createdAt")
            val updated = cursor.getColumnIndexOrThrow("updatedAt")
            while (cursor.moveToNext()) {
                rows += DefinitionRow(
                    listId = cursor.getLong(id),
                    payload = convert(cursor.getString(raw) ?: ""),
                    needsRepair = needsRepair(cursor.getString(raw)),
                    sourcePayload = cursor.getString(raw) ?: "",
                    createdAt = cursor.getLong(created),
                    updatedAt = cursor.getLong(updated),
                )
            }
        }
        return rows
    }

    /** Converts one legacy payload into the codec's version-1 shape, preserving what is understood. */
    private fun convert(raw: String?): String {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return EMPTY_PAYLOAD
        fun string(name: String): String? =
            if (json.isNull(name)) null else runCatching { json.getString(name) }.getOrNull()

        fun number(name: String): Number? = when (val value = json.opt(name)) {
            is Number -> value
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }

        val scope = when (string("mediaType")) {
            null, "" -> SmartListScope.WORKS
            "movie" -> SmartListScope.MOVIES
            "tv" -> SmartListScope.SERIES
            "episode" -> SmartListScope.EPISODES
            else -> SmartListScope.WORKS
        }
        // The old enum name maps to the raw spelling the codec reads; the decoder in turn upgrades
        // the legacy single status into the independent v5 dimensions.
        val status = when (string("status") ?: "ANY") {
            "UNWATCHED" -> "unwatched"
            "WATCHED" -> "watched"
            "IN_PROGRESS" -> "in_progress"
            "WATCHLIST" -> "watchlist"
            "LIKED" -> "liked"
            else -> "any"
        }
        val from = number("yearFrom")?.toInt()
        val to = number("yearTo")?.toInt()
        val imdb = number("minImdbRating")?.toDouble()
        val mine = number("minUserRating")?.toDouble()

        // The old build silently sorted a reversed pair; the migration prints it into the
        // equivalent range and the migration test pins that decision.
        val orderedFrom = if (from != null && to != null) minOf(from, to) else from
        val orderedTo = if (from != null && to != null) maxOf(from, to) else to

        val conditions = JSONObject().apply {
            put("yearFrom", orderedFrom)
            put("yearTo", orderedTo)
            put("minImdbRating", imdb)
            put("minMyRating", mine)
            put("personalStatus", status)
        }
        return JSONObject().apply {
            put("schemaVersion", SMART_LIST_SCHEMA_VERSION)
            put("scope", scope.raw)
            put("conditions", conditions)
        }.toString()
    }

    /** A future rule name is not silently reinterpreted: keep the source and ask for a repair. */
    private fun needsRepair(raw: String?): Boolean {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return true
        val media: String? = if (json.isNull("mediaType")) null else json.optString("mediaType")
        val status: String = json.optString("status", "ANY")
        val unknownScope = media != null && media.isNotBlank() &&
            media !in setOf("movie", "tv", "episode")
        val unknownStatus = status !in LEGACY_STATUS_NAMES
        val knownKeys = setOf(
            "mediaType",
            "yearFrom",
            "yearTo",
            "minImdbRating",
            "minUserRating",
            "status",
        )
        val futureRule = json.keys().asSequence().any { it !in knownKeys }
        return unknownScope || unknownStatus || futureRule
    }

    /**
     * Orphan exclusions cannot satisfy the new FK and are unreachable by any read path.
     * Filtering them prevents migration failure.
     */
    private fun readExclusions(db: SupportSQLiteDatabase): List<ExclusionRow> {
        val rows = mutableListOf<ExclusionRow>()
        db.query(
            "SELECT `listId`, `mediaType`, `mediaId`, `createdAt` FROM `custom_list_exclusions` " +
                "WHERE `listId` IN (SELECT `id` FROM `custom_lists`)",
        ).use { cursor ->
            val list = cursor.getColumnIndexOrThrow("listId")
            val type = cursor.getColumnIndexOrThrow("mediaType")
            val id = cursor.getColumnIndexOrThrow("mediaId")
            val created = cursor.getColumnIndexOrThrow("createdAt")
            while (cursor.moveToNext()) {
                rows += ExclusionRow(
                    listId = cursor.getLong(list),
                    targetKey = "${cursor.getString(type)}:${cursor.getLong(id)}",
                    createdAt = cursor.getLong(created),
                )
            }
        }
        return rows
    }
}
private data class DefinitionRow(
    val listId: Long,
    val payload: String,
    val needsRepair: Boolean,
    val sourcePayload: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

private data class ExclusionRow(
    val listId: Long,
    val targetKey: String,
    val createdAt: Long,
)

private const val EMPTY_PAYLOAD = "{}"

/** The status names the v25 payload could carry, before the v5 split. */
private val LEGACY_STATUS_NAMES = setOf("ANY", "UNWATCHED", "WATCHED", "IN_PROGRESS", "WATCHLIST", "LIKED")

private val LIST_COLUMNS = listOf(
    "id", "name", "description", "coverUrl", "createdAt", "sortOrder", "fieldsConfig",
    "folderId", "viewMode", "contentType", "coverMode", "coverItemKey", "sortMode",
    "typeFilter", "sourceId", "updatedAt",
)

private val LIST_INDICES = listOf(
    "CREATE INDEX IF NOT EXISTS `index_custom_lists_sortOrder` " +
        "ON `custom_lists` (`sortOrder`)",
    "CREATE INDEX IF NOT EXISTS `index_custom_lists_folderId` ON `custom_lists` (`folderId`)",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_custom_lists_sourceId` " +
        "ON `custom_lists` (`sourceId`)",
)
