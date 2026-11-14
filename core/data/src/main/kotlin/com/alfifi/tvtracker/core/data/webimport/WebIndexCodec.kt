package com.alfifi.tvtracker.core.data.webimport

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * The web's cloud index: the pinned `index.json` document that maps a username to its backup
 * message ids, newest first (`js/database.js:271-305`).
 *
 * The stored value is textual, not an array: `"175163,174902"` for a rotated account, `"175163"`
 * for a fresh one. Every rotation keeps exactly two ids and reports the dropped third so the caller
 * can delete that message — that is the only garbage collection in the protocol.
 */
object WebIndexCodec {

    /** How many message ids one username keeps. The web hard-codes «الأحدث,السابق». */
    const val HISTORY: Int = 2

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * `username → ids` (newest first), or `null` when the text is not the JSON object [encode]
     * writes — an empty document and an unreadable one are different answers.
     */
    fun decodeOrNull(raw: String?): Map<String, List<Long>>? = raw
        ?.takeIf { it.isNotBlank() }
        ?.let { text -> runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() }
        ?.mapNotNull { (username, element) ->
            idsOf(element)?.let { ids -> username to ids }
        }
        ?.toMap()

    /** `username → ids` (newest first). Unreadable entries are skipped, never thrown. */
    fun decode(raw: String?): Map<String, List<Long>> = decodeOrNull(raw).orEmpty()

    fun encode(index: Map<String, List<Long>>): String = buildJsonObject {
        index.forEach { (username, ids) ->
            if (ids.isEmpty()) {
                return@forEach
            }
            put(username, ids.joinToString(separator = ","))
        }
    }.toString()

    /** The backup to restore: the newest id the index holds for [username]. */
    fun current(index: Map<String, List<Long>>, username: String): Long? =
        index[username]?.firstOrNull()

    /**
     * The rotation `updateIndex` performs: prepend [messageId], keep [HISTORY] ids, and return the
     * id that fell out so its message can be deleted.
     */
    fun rotate(
        index: Map<String, List<Long>>,
        username: String,
        messageId: Long,
    ): Pair<Map<String, List<Long>>, Long?> {
        val previous = index[username].orEmpty()
        val next = (listOf(messageId) + previous).distinct().take(HISTORY)
        val dropped = previous.firstOrNull { id -> id !in next }
        return (index + (username to next)) to dropped
    }

    fun without(index: Map<String, List<Long>>, username: String): Map<String, List<Long>> =
        index - username

    private fun idsOf(element: JsonElement): List<Long>? {
        val ids = when (element) {
            is JsonPrimitive -> element.content.split(',').mapNotNull { part -> part.trim().toLongOrNull() }
            is JsonArray -> element.mapNotNull { item ->
                (item as? JsonPrimitive)?.content?.toLongOrNull()
            }

            is JsonObject -> emptyList()
        }
        return ids.takeIf { it.isNotEmpty() }
    }
}
