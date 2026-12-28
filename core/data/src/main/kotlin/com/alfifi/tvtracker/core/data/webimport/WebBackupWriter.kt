package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.domain.model.ListField
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * A list as the app stores it, on its way back to the web.
 *
 * [sourceId] is preserved so a restore updates the same list instead of duplicating it.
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
    val isInWatchlist: Boolean = false,
    /** When the score was first set — app-owned, never a web flat key. */
    val ratedAt: Long? = null,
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

/**
 * Writes the app's lists back into the web's own storage shape — the reverse of [WebBackupReader].
 *
 * The output is a `backup.json`-shaped object: a flat map of `localStorage` key → string value, so
 * the web's restore path accepts it without any conversion. Three details make the trip lossless:
 *
 * - **Identity.** A list/folder keeps its `sourceId` when it came from the web, so restoring this
 *   payload updates the same rows instead of duplicating them.
 * - **Scale.** `personalRatingScale` is written from the caller — the app stores 10, but a payload
 *   being relayed keeps the scale it arrived with.
 * - **Posters.** Only a poster that originally came from the web (`customImageSource`) is written
 *   back; a picture picked inside the app has no web value to restore, and inventing one would
 *   corrupt the web's storage.
 */
@Suppress("TooManyFunctions") // one writer per web key; each is a single shape mapping.
internal object WebBackupWriter {

    /** The declared default of the app's single rating scale (stored internally as 10). */
    const val DEFAULT_RATING_SCALE: Int = 10

    /**
     * @param items the items of [lists] only; anything else is ignored.
     * @param titles the personal library, written as the flat keys the details pages own.
     * @param raw keys the caller decoded but does not model; written back untouched.
     */
    fun write(
        folders: List<WebFolderRow>,
        lists: List<WebListRow>,
        items: List<WebItemRow>,
        titles: List<WebTitleRow> = emptyList(),
        favoritePeople: List<WebFavoritePersonRow> = emptyList(),
        subscriptions: List<WebSubscriptionRow> = emptyList(),
        ratingScale: Int = DEFAULT_RATING_SCALE,
        raw: Map<String, JsonElement> = emptyMap(),
        /** `movie_<id>` / `tv_<id>` → web-ready artwork, including empty clear tombstones. */
        titlePosters: Map<String, String> = emptyMap(),
        /** Per-episode progress; the app-owned key the web has no equivalent for. */
        episodes: List<WebEpisodeRecord> = emptyList(),
        /** Smart-list definitions and their exceptions; app-owned, like [episodes]. */
        smartLists: List<WebWire.WebSmartListRow> = emptyList(),
        /** A full backup owns both watchlist arrays; a single-list web copy must not clear them. */
        includeWatchlist: Boolean = true,
    ): String {
        val folderIds = folders.associate { folder -> folder.id to webId(folder.sourceId, folder.id) }
        val listIds = lists.associate { list -> list.id to webId(list.sourceId, list.id) }

        val tabs = buildList {
            folders.sortedBy { it.sortOrder }.forEach { folder ->
                add(folderTab(folder, folderIds.getValue(folder.id), folderIds))
            }
            lists.sortedBy { it.sortOrder }.forEach { list ->
                add(listTab(list, listIds.getValue(list.id), folderIds))
            }
        }

        val payload = buildMap {
            put(WebPayloadRules.KEY_TABS, tabs.joinToString(separator = ",", prefix = "[", postfix = "]"))
            put(WebPayloadRules.KEY_INDEX_SCALE, ratingScale.toString())
            lists.forEach { list -> writeListEntries(list, listIds.getValue(list.id), items, this) }
            titles.forEach { title -> writeTitle(title, this) }
            writeTitleRatingDates(titles, this)
            writeTitlePosters(titlePosters, this)
            if (includeWatchlist) {
                writeWatchlist(titles, this)
            }
            if (favoritePeople.isNotEmpty()) {
                put(WebPayloadRules.KEY_FAVORITE_PEOPLE, WebWire.favoritePeopleJson(favoritePeople).toString())
            }
            if (subscriptions.isNotEmpty()) {
                put(WebPayloadRules.KEY_SUBSCRIPTIONS, subscriptionsJson(subscriptions).toString())
            }
            if (episodes.isNotEmpty()) {
                put(WebPayloadRules.KEY_EPISODE_PROGRESS, WebWire.episodeProgressJson(episodes))
            }
            // Only a payload that actually carries a definition writes the block: an empty map would
            // be a key the web never sees and a reader has to answer for.
            if (smartLists.isNotEmpty()) {
                put(WebPayloadRules.KEY_SMART_LISTS, WebWire.smartListsJson(smartLists))
            }
        }

        return buildJsonObject {
            raw.forEach { (key, value) -> if (!WebPayloadRules.isModelled(key)) put(key, value) }
            payload.forEach { (key, value) -> put(key, value) }
        }.toString()
    }

    private fun folderTab(
        folder: WebFolderRow,
        id: String,
        folderIds: Map<Long, String>,
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("type", "folder")
        put("tabName", folder.name)
        folder.parentId?.let { parent -> folderIds[parent]?.let { put("parentId", it) } }
        put("createdAt", folder.createdAt)
    }

    private fun listTab(
        list: WebListRow,
        id: String,
        folderIds: Map<Long, String>,
    ): JsonObject = buildJsonObject {
        put("id", id)
        put("type", "list")
        put("tabName", list.name)
        list.folderId?.let { parent -> folderIds[parent]?.let { put("parentId", it) } }
        put("viewType", list.viewMode)
        list.contentType?.let { put("contentType", it) }
        put("details", webDetails(list.fieldsConfig))
        put("createdAt", list.createdAt)
    }

    /** `customTabItems_<id>`, the per-item personal state and the two web poster keys. */
    private fun writeListEntries(
        list: WebListRow,
        id: String,
        items: List<WebItemRow>,
        target: MutableMap<String, String>,
    ) {
        val listItems = items.filter { it.listId == list.id }.sortedBy { it.position }
        target[WebPayloadRules.KEY_ITEMS_PREFIX + id] = WebWire.arrayOfStrings(listItems.map { it.itemKey })
        listItems.forEach { item ->
            personalObject(item)?.let { personal ->
                target["${WebPayloadRules.KEY_PERSONAL_PREFIX}${id}_${item.itemKey}"] = personal.toString()
            }
            item.customImageSource?.let { source ->
                target["listPoster_${id}_${item.itemKey}"] = source
            }
            item.secondaryImageSource?.let { source ->
                target["listSecondaryPoster_${id}_${item.itemKey}"] = source
            }
        }
    }

    /**
     * One title as the details pages store it: `rating_tv_1396`, `like_tv_1396`, … Only the values
     * that carry a decision are written — the web reads a missing key as `false`, and writing
     * `like=false` for every title it has ever opened is exactly the noise a real backup carries.
     */
    private fun writeTitle(title: WebTitleRow, target: MutableMap<String, String>) {
        val series = title.mediaType == "tv"
        fun flat(base: String) = if (series) "${base}_tv_${title.mediaId}" else "${base}_${title.mediaId}"

        title.userRating?.takeIf { it > 0.0 }?.let { target[flat("rating")] = WebWire.formatRating(it) }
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

    /** The app-owned rating-date block for the titles that carry a real score date. */
    private fun writeTitleRatingDates(titles: List<WebTitleRow>, target: MutableMap<String, String>) {
        val ratingDates = titles.mapNotNull { title ->
            title.ratedAt?.takeIf { it > 0L && (title.userRating ?: 0.0) > 0.0 }
                ?.let { stamp -> "${title.mediaType}:${title.mediaId}" to stamp }
        }.toMap()
        if (ratingDates.isNotEmpty()) {
            target[WebPayloadRules.KEY_TITLE_RATING_DATES] = WebWire.titleRatingDatesJson(ratingDates)
        }
    }

    /** `movie_<id>` / `tv_<id>` → the web's `moviePoster_*` / `seriesPoster_*`. */
    private fun writeTitlePosters(posters: Map<String, String>, target: MutableMap<String, String>) {
        posters.forEach { (key, value) ->
            val separator = key.indexOf('_')
            if (separator <= 0) return@forEach
            val mediaId = key.substring(separator + 1).toLongOrNull() ?: return@forEach
            val webKey = when (key.substring(0, separator)) {
                "movie" -> "moviePoster_$mediaId"
                "tv" -> "seriesPoster_$mediaId"
                else -> null
            } ?: return@forEach
            target[webKey] = value
        }
    }

    /**
     * The two web watchlist arrays. Ids are written as strings: the details page compares
     * `watchLaterArr.includes(seriesId)` with a string id, so a number would not match.
     */
    private fun writeWatchlist(titles: List<WebTitleRow>, target: MutableMap<String, String>) {
        val movies = titles.filter { it.mediaType == "movie" && it.isInWatchlist }
            .map { it.mediaId }
            .sorted()
            .map(Long::toString)
        val series = titles.filter { it.mediaType == "tv" && it.isInWatchlist }
            .map { it.mediaId }
            .sorted()
            .map(Long::toString)
        target[WebPayloadRules.KEY_WATCHLIST_MOVIES] = WebWire.arrayOfStrings(movies)
        target[WebPayloadRules.KEY_WATCHLIST_SERIES] = WebWire.arrayOfStrings(series)
    }

    private fun subscriptionsJson(subscriptions: List<WebSubscriptionRow>): JsonObject =
        buildJsonObject {
            subscriptions.forEach { subscription ->
                put(
                    "${subscription.mediaType}_${subscription.mediaId}",
                    WebWire.subscriptionJson(
                        mediaId = subscription.mediaId,
                        mediaType = subscription.mediaType,
                        title = subscription.title,
                        posterPath = subscription.posterPath,
                        lastKnownSeason = subscription.lastKnownSeason,
                        lastKnownEpisode = subscription.lastKnownEpisode,
                        lastAnnouncedSeason = subscription.lastAnnouncedSeason,
                        subscribedAt = Instant.ofEpochMilli(subscription.createdAt).toString(),
                        notifyNewSeason = subscription.notifyNewSeason,
                        notifyNewEpisodes = subscription.notifyNewEpisodes,
                    ),
                )
            }
        }

    /** The web's `details` object, restricted to the flags it actually understands. */
    private fun webDetails(fieldsConfig: String?): JsonObject {
        val fields = ListFieldsCodec.parse(fieldsConfig)
        return buildJsonObject {
            fields.filter { it.webFlag }.forEach { field -> put(field.raw, true) }
            // Flags the web reads as ON when absent (title) must say so explicitly when the
            // user turned them off: omitting `title:false` silently re-enabled the column.
            ListField.WEB_IMPLICIT_ON
                .filter { it.webFlag && it !in fields }
                .forEach { field -> put(field.raw, false) }
        }
    }

    /** The web's `personalRating_*` object, or null when the item carries no personal state. */
    private fun personalObject(item: WebItemRow): JsonObject? {
        val hasState = item.personalRating != null || item.isLiked || item.review != null ||
            item.watchedDate != null || item.reviewed
        if (!hasState) return null
        return WebWire.personalJson(
            rating = item.personalRating,
            reviewed = item.reviewed,
            liked = item.isLiked,
            review = item.review,
            watchedDate = item.watchedDate,
        )
    }

    /** A web id when the row has one, otherwise a stable app-scoped id the web can hold. */
    private fun webId(sourceId: String?, id: Long): String = sourceId ?: "app-$id"
}
