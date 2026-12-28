package com.alfifi.tvtracker.core.data.webimport

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The wire format of the web's `localStorage`, in one place.
 *
 * Both writers — the export path ([WebBackupWriter], from database rows) and the sync path
 * ([WebBackupEncoder], from a decoded payload) — must emit identical bytes for the same value, so
 * every primitive that defines that shape lives here instead of being repeated next to each caller.
 */
internal object WebWire {

    val json = Json { isLenient = true }

    /** A JSON array of strings with the web's escaping (`JSON.stringify`). */
    fun arrayOfStrings(keys: List<String>): String =
        keys.joinToString(separator = ",", prefix = "[", postfix = "]") { key ->
            "\"" + key.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        }

    /** `9.0` → `"9"`, `8.5` → `"8.5"`: the web's own input holds plain numbers, not `9.0`. */
    fun formatRating(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

    /** One `personalRating_*` value, in the web's field order. */
    fun personalJson(
        rating: Double?,
        reviewed: Boolean,
        liked: Boolean,
        review: String?,
        watchedDate: Long?,
    ): JsonObject = buildJsonObject {
        put("rating", rating ?: 0.0)
        put("reviewed", reviewed)
        put("liked", liked)
        put("review", review.orEmpty())
        if (watchedDate == null) {
            put("watchedDate", JsonNull)
        } else {
            put("watchedDate", watchedDate)
        }
    }

    fun favoritePeopleJson(people: List<WebFavoritePersonRow>): JsonArray = JsonArray(
        people.map { person ->
            buildJsonObject {
                put("id", person.personId)
                put("name", person.name)
                person.profilePath?.let { put("profile_path", it) }
                put("last_checked_work_ids", workIds(person.lastCheckedWorkIds))
            }
        },
    )

    /** One entry of `notification_subscriptions`; [subscribedAt] is the ISO text the web stores. */
    fun subscriptionJson(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        lastKnownSeason: Int?,
        lastKnownEpisode: String?,
        lastAnnouncedSeason: Int?,
        subscribedAt: String?,
        notifyNewSeason: Boolean,
        notifyNewEpisodes: Boolean,
    ): JsonObject = buildJsonObject {
        put("id", mediaId.toString())
        put("name", title)
        put("type", mediaType)
        posterPath?.let { put("poster_path", it) }
        lastKnownSeason?.let { put("last_known_season", it) }
        lastKnownEpisode?.let { put("last_known_episode", it) }
        lastAnnouncedSeason?.let { put("last_announced_season", it) }
        subscribedAt?.let { put("subscribed_at", it) }
        put("notify_new_season", notifyNewSeason)
        put("notify_new_episodes", notifyNewEpisodes)
    }

    private fun workIds(raw: String): JsonArray =
        runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: JsonArray(emptyList())

    /** One smart-list block entry: the stored definition, its schema version and the hidden keys. */
    internal data class WebSmartListRow(
        val sourceId: String,
        val payload: String,
        val hidden: List<String>,
    )

    /**
     * The app's `smartLists` block: `<tabId>` → `{ "v": 1, "definition": {…}, "hidden": […] }`.
     *
     * `tabId` is the very id the same writer puts on the tab, which is what lets a restore link the
     * definition back to its list instead of guessing by name. The definition travels as the JSON
     * object the codec stored, so the app's own reader gets back exactly what it wrote.
     */
    fun smartListsJson(rows: List<WebSmartListRow>): String = JsonObject(
        rows.associate { row ->
            row.sourceId to buildJsonObject {
                put("v", SMART_LISTS_BLOCK_VERSION)
                put(
                    "definition",
                    runCatching { Json.parseToJsonElement(row.payload) }
                        .getOrElse { JsonPrimitive(row.payload) },
                )
                put("hidden", JsonArray(row.hidden.map(::JsonPrimitive)))
            }
        },
    ).toString()

    private const val SMART_LISTS_BLOCK_VERSION = 1

    /**
     * The app's `episodeProgress` block: one array per title, in the order the rows were read.
     *
     * Only non-default fields are written, so a plain watched episode costs `{"s":2,"e":5,"w":true}`
     * rather than a full record — a library of thousands of episodes stays a few hundred kilobytes.
     * Both writers go through here, which is what keeps an export and a relayed payload byte-equal.
     */
    fun episodeProgressJson(records: List<WebEpisodeRecord>): String {
        val byTitle = records.groupBy { record -> "${record.mediaType}:${record.showId}" }
        return JsonObject(
            byTitle.mapValues { (_, episodes) ->
                JsonArray(episodes.map(::episodeJson))
            },
        ).toString()
    }

    /** The app's `titleRatingDates` block: `<mediaType>:<mediaId>` → epoch millis, sorted. */
    fun titleRatingDatesJson(dates: Map<String, Long>): String = JsonObject(
        dates.toSortedMap().mapValues { (_, stamp) -> JsonPrimitive(stamp) },
    ).toString()

    private fun episodeJson(record: WebEpisodeRecord): JsonObject = buildJsonObject {
        put("s", record.season)
        put("e", record.episode)
        if (record.isWatched) put("w", true)
        record.watchedAt?.let { put("at", it) }
        record.userRating?.let { put("r", it) }
        record.ratedAt?.let { put("ra", it) }
        if (record.isLiked) put("l", true)
        record.review?.takeIf { it.isNotBlank() }?.let { put("rv", it) }
        record.seasonTotal?.let { put("st", it) }
    }
}
