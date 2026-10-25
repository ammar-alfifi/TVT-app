package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Writes the app's lists back into the web's own storage shape — the reverse of [WebBackupReader].
 *
 * The output is a `backup.json`-shaped object: a flat map of `localStorage` key → string value, so
 * the web's restore path accepts it without any conversion. Three details make the trip lossless:
 *
 * - **Identity.** A list/folder keeps its `sourceId` when it came from the web, so restoring this
 *   payload updates the same rows instead of duplicating them.
 * - **Scale.** `personalRatingScale` is always written as `"10"`, the app's single scale.
 * - **Posters.** Only a poster that originally came from the web (`customImageSource`) is written
 *   back; a picture picked inside the app has no web value to restore, and inventing one would
 *   corrupt the web's storage.
 */
internal data class WebListRow(
    val id: Long,
    val sourceId: String?,
    val name: String,
    val folderId: Long?,
    val viewMode: String,
    val contentType: String?,
    val fieldsConfig: String?,
    val sortOrder: Int,
    val createdAt: Long,
)

internal data class WebFolderRow(
    val id: Long,
    val sourceId: String?,
    val name: String,
    val parentId: Long?,
    val sortOrder: Int,
    val createdAt: Long,
)

internal data class WebItemRow(
    val listId: Long,
    val itemKey: String,
    val position: Int,
    val personalRating: Double?,
    val isLiked: Boolean,
    val review: String?,
    val watchedDate: Long?,
    val reviewed: Boolean,
    val customImageSource: String?,
    val secondaryImageSource: String?,
)

/** One title of the personal library, written back as the details pages' flat keys. */
internal data class WebTitleRow(
    val mediaId: Long,
    val mediaType: String,
    val userRating: Double?,
    val isLiked: Boolean,
    val review: String?,
    val isWatched: Boolean,
    val watchedAt: Long?,
)

internal data class WebFavoritePersonRow(
    val personId: Long,
    val name: String,
    val profilePath: String?,
    val lastCheckedWorkIds: String,
)

internal data class WebSubscriptionRow(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val lastKnownSeason: Int?,
    val lastKnownEpisode: String?,
    val lastAnnouncedSeason: Int?,
    val notifyNewSeason: Boolean,
    val notifyNewEpisodes: Boolean,
    val createdAt: Long,
)

internal object WebBackupWriter {

    private val json = Json { isLenient = true }

    private const val KEY_TABS = "customTabs"
    private const val KEY_ITEMS_PREFIX = "customTabItems_"
    private const val KEY_PERSONAL_PREFIX = "personalRating_"
    private const val KEY_RATING_SCALE = "personalRatingScale"
    private const val KEY_LIST_POSTER = "listPoster_"
    private const val KEY_LIST_SECONDARY = "listSecondaryPoster_"
    private const val KEY_FAVORITE_PEOPLE = "favorite_people"
    private const val KEY_SUBSCRIPTIONS = "notification_subscriptions"

    /**
     * @param items the items of [lists] only; anything else is ignored.
     * @param titles the personal library, written as the flat keys the details pages own.
     */
    fun write(
        folders: List<WebFolderRow>,
        lists: List<WebListRow>,
        items: List<WebItemRow>,
        titles: List<WebTitleRow> = emptyList(),
        favoritePeople: List<WebFavoritePersonRow> = emptyList(),
        subscriptions: List<WebSubscriptionRow> = emptyList(),
    ): String {
        val folderIds = folders.associate { folder -> folder.id to webId(folder.sourceId, folder.id) }
        val listIds = lists.associate { list -> list.id to webId(list.sourceId, list.id) }

        val tabs = buildList {
            folders.sortedBy { it.sortOrder }.forEach { folder ->
                add(
                    buildJsonObject {
                        put("id", folderIds.getValue(folder.id))
                        put("type", "folder")
                        put("tabName", folder.name)
                        folder.parentId?.let { parent -> folderIds[parent]?.let { put("parentId", it) } }
                        put("createdAt", folder.createdAt)
                    },
                )
            }
            lists.sortedBy { it.sortOrder }.forEach { list ->
                add(
                    buildJsonObject {
                        put("id", listIds.getValue(list.id))
                        put("type", "list")
                        put("tabName", list.name)
                        list.folderId?.let { parent -> folderIds[parent]?.let { put("parentId", it) } }
                        put("viewType", list.viewMode)
                        list.contentType?.let { put("contentType", it) }
                        put("details", webDetails(list.fieldsConfig))
                        put("createdAt", list.createdAt)
                    },
                )
            }
        }

        val payload = buildMap {
            put(KEY_TABS, tabs.toString())
            put(KEY_RATING_SCALE, "10")
            lists.forEach { list ->
                val id = listIds.getValue(list.id)
                val listItems = items.filter { it.listId == list.id }.sortedBy { it.position }
                put(KEY_ITEMS_PREFIX + id, listItems.map { it.itemKey }.toJsonArray())
                listItems.forEach { item ->
                    personalObject(item)?.let { personal ->
                        put("$KEY_PERSONAL_PREFIX${id}_${item.itemKey}", personal.toString())
                    }
                    item.customImageSource?.let { source ->
                        put("$KEY_LIST_POSTER${id}_${item.itemKey}", source)
                    }
                    item.secondaryImageSource?.let { source ->
                        put("$KEY_LIST_SECONDARY${id}_${item.itemKey}", source)
                    }
                }
            }
            titles.forEach { title -> writeTitle(title, this) }
            if (favoritePeople.isNotEmpty()) {
                put(KEY_FAVORITE_PEOPLE, favoritePeopleJson(favoritePeople).toString())
            }
            if (subscriptions.isNotEmpty()) {
                put(KEY_SUBSCRIPTIONS, subscriptionsJson(subscriptions).toString())
            }
        }

        return buildJsonObject {
            payload.forEach { (key, value) -> put(key, value) }
        }.toString()
    }

    /**
     * One title as the details pages store it: `rating_tv_1396`, `like_tv_1396`, … Only the values
     * that carry a decision are written — the web reads a missing key as `false`, and writing
     * `like=false` for every title it has ever opened is exactly the noise a real backup carries.
     */
    private fun writeTitle(title: WebTitleRow, target: MutableMap<String, String>) {
        val series = title.mediaType == "tv"
        fun flat(base: String) = if (series) "${base}_tv_${title.mediaId}" else "${base}_${title.mediaId}"

        title.userRating?.takeIf { it > 0.0 }?.let { target[flat("rating")] = formatRating(it) }
        if (title.isLiked) target[flat("like")] = "true"
        title.review?.takeIf { it.isNotBlank() }?.let { target[flat("review")] = it }
        if (title.isWatched) {
            target[flat("watched")] = "true"
            // Movies and series use different date keys in the web: `watch_date_` vs
            // `watched_date_tv_`, so the same value travels under two names.
            WebDates.formatDay(title.watchedAt)?.let { day ->
                target[if (series) "watched_date_tv_${title.mediaId}" else "watch_date_${title.mediaId}"] = day
            }
        }
    }

    /** `9.0` → `"9"`, `8.5` → `"8.5"`: the web's own input holds plain numbers, not `9.0`. */
    private fun formatRating(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()

    private fun favoritePeopleJson(people: List<WebFavoritePersonRow>): JsonArray = JsonArray(
        people.map { person ->
            buildJsonObject {
                put("id", person.personId)
                put("name", person.name)
                person.profilePath?.let { put("profile_path", it) }
                put("last_checked_work_ids", parseWorkIds(person.lastCheckedWorkIds))
            }
        },
    )

    private fun parseWorkIds(raw: String): JsonArray =
        runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: JsonArray(emptyList())

    private fun subscriptionsJson(subscriptions: List<WebSubscriptionRow>): JsonObject =
        buildJsonObject {
            subscriptions.forEach { subscription ->
                put(
                    "${subscription.mediaType}_${subscription.mediaId}",
                    buildJsonObject {
                        put("id", subscription.mediaId.toString())
                        put("name", subscription.title)
                        put("type", subscription.mediaType)
                        subscription.posterPath?.let { put("poster_path", it) }
                        subscription.lastKnownSeason?.let { put("last_known_season", it) }
                        subscription.lastKnownEpisode?.let { put("last_known_episode", it) }
                        subscription.lastAnnouncedSeason?.let { put("last_announced_season", it) }
                        put("subscribed_at", Instant.ofEpochMilli(subscription.createdAt).toString())
                        put("notify_new_season", subscription.notifyNewSeason)
                        put("notify_new_episodes", subscription.notifyNewEpisodes)
                    },
                )
            }
        }

    /** The web's `details` object, restricted to the flags it actually understands. */
    private fun webDetails(fieldsConfig: String?): JsonObject {
        val fields = ListFieldsCodec.parse(fieldsConfig)
        return buildJsonObject {
            fields.filter { it.webFlag }.forEach { field -> put(field.raw, true) }
        }
    }

    /** The web's `personalRating_*` object, or null when the item carries no personal state. */
    private fun personalObject(item: WebItemRow): JsonObject? {
        val hasState = item.personalRating != null || item.isLiked || item.review != null ||
            item.watchedDate != null || item.reviewed
        if (!hasState) return null
        return buildJsonObject {
            put("rating", item.personalRating ?: 0.0)
            put("reviewed", item.reviewed)
            put("liked", item.isLiked)
            put("review", item.review.orEmpty())
            if (item.watchedDate == null) {
                put("watchedDate", kotlinx.serialization.json.JsonNull)
            } else {
                put("watchedDate", item.watchedDate)
            }
        }
    }

    private fun List<String>.toJsonArray(): String =
        joinToString(prefix = "[", postfix = "]") { key ->
            "\"" + key.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        }

    /** A web id when the row has one, otherwise a stable app-scoped id the web can hold. */
    private fun webId(sourceId: String?, id: Long): String = sourceId ?: "app-$id"
}
