package com.alfifi.tvtracker.core.data.webimport

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * A list as the web stored it (`customTabs[]` + `customTabItems_<id>`).
 *
 * [sourceId] is the web UUID — the identity that makes a re-import idempotent. An entry written
 * before the web introduced UUIDs keeps its position instead (`legacy-<index>`), matching the same
 * migration the web performs on itself.
 */
internal data class WebListRecord(
    val sourceId: String,
    val name: String,
    val viewType: String,
    val contentType: String?,
    val details: JsonObject?,
    val itemKeys: List<String>,
    val parentSourceId: String?,
    val createdAt: Long,
)

/** A web folder (`customTabs[]` entry with `type = 'folder'`). */
internal data class WebFolderRecord(
    val sourceId: String,
    val name: String,
    val parentSourceId: String?,
    val createdAt: Long,
)

/** The web's `personalRating_*` object: `{ rating, reviewed, liked, review, watchedDate }`. */
internal data class WebPersonalRecord(
    val rating: Double?,
    val liked: Boolean,
    val review: String?,
    val reviewed: Boolean,
    val watchedDate: Long?,
) {
    /**
     * True when the record records something the user decided, rather than the all-default object
     * a writer emits for an item it merely knows about. The importers use it to drop those rows.
     */
    val hasDecision: Boolean
        get() = rating != null || liked || review != null || reviewed || watchedDate != null
}

/**
 * The web's **flat** per-title personal state — `rating_tv_1396`, `like_1396`, `review_tv_1396`,
 * `watched_tv_1396`, `watched_date_tv_1396`, `watch_date_1396`.
 *
 * This is a second store, not a duplicate of [WebPersonalRecord]: the lists view writes
 * `personalRating_*` (`js/list.js` `savePersonalData`), while the details pages write these flat
 * keys. A title the user rated from its details page therefore has no `personalRating_*` at all,
 * which is why reading only one of the two stores silently drops most of a real library.
 */
internal data class WebTitlePersonal(
    val rating: Double? = null,
    val liked: Boolean = false,
    val review: String? = null,
    val watched: Boolean = false,
    /** The web's `'yyyy-MM-dd'` text; [WebDates] turns it into millis on the way out. */
    val watchedDate: String? = null,
    /** App-owned rating timestamp from [WebPayloadRules.KEY_TITLE_RATING_DATES]; null when absent. */
    val ratedAt: Long? = null,
) {
    /**
     * True when the row records a decision. The web also writes `rating=0, liked=false,
     * watched=false` for titles that were merely opened, and importing those would fill the
     * library with empty rows that no screen asked for.
     */
    val hasSignal: Boolean
        get() = rating != null || liked || review != null || watched || watchedDate != null
}

/** One entry of the web's `favorite_people` array. */
internal data class WebFavoritePerson(
    val personId: Long,
    val name: String,
    val profilePath: String?,
    /** The web's `last_checked_work_ids`, kept verbatim as the JSON array it already is. */
    val lastCheckedWorkIds: String,
)

/** One entry of the web's `notification_subscriptions` map (`tv_76479` → its state). */
internal data class WebSubscription(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val lastKnownSeason: Int?,
    /** An episode **code** (`S5E8`), exactly as the web stores it — not a count. */
    val lastKnownEpisode: String?,
    val lastAnnouncedSeason: Int?,
    val notifyNewSeason: Boolean,
    val notifyNewEpisodes: Boolean,
    /** The web's `subscribed_at`, an ISO timestamp; null when it never carried one. */
    val subscribedAt: String?,
)

/**
 * One episode the app tracks: its watched state, its own rating/like/review, and the season size it
 * was seen against.
 *
 * The web has no block for this — a series is watched or not, never at episode level — so
 * [WebPayloadRules.KEY_EPISODE_PROGRESS] is the app's own key inside the same payload. That keeps
 * one cloud document, and the web stores the unknown key verbatim like any other it does not model.
 */
internal data class WebEpisodeRecord(
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val isWatched: Boolean = false,
    val watchedAt: Long? = null,
    val userRating: Double? = null,
    val ratedAt: Long? = null,
    val isLiked: Boolean = false,
    val review: String? = null,
    val seasonTotal: Int? = null,
)

/**
 * One saved smart list as the app owns it: the versioned definition payload and the works the user
 * pushed out of the list.
 *
 * The web has no concept of a smart list, so this record travels inside the app-owned
 * [WebPayloadRules.KEY_SMART_LISTS] block and is linked back to its list row by the same
 * `sourceId` the tab was written with.
 */
internal data class WebSmartListRecord(
    val sourceId: String,
    val schemaVersion: Int,
    /** The definition payload, exactly as the codec stored it. */
    val payload: String,
    val hidden: List<String>,
)

/** Everything one payload carries, before any of it is written. */
internal data class WebBackup(
    val lists: List<WebListRecord>,
    val folders: List<WebFolderRecord>,
    /** `<listSourceId>|<itemKey>` → the list-scoped personal state. */
    val listPersonal: Map<String, WebPersonalRecord>,
    /** `<itemKey>` → the web's global fallback personal state. */
    val globalPersonal: Map<String, WebPersonalRecord>,
    /** Poster values keyed exactly as the web stored them. */
    val images: Map<String, String>,
    /** `<itemKey>` → the state the details pages wrote for that title. */
    val titlePersonal: Map<String, WebTitlePersonal>,
    val favoritePeople: List<WebFavoritePerson>,
    val subscriptions: List<WebSubscription>,
    val ratingScale: Int,
    /** `mlate` — movie ids the web keeps in «المشاهدة لاحقاً». */
    val watchlistMovieIds: Set<Long> = emptySet(),
    /** `tvlate` — series ids the web keeps in «المشاهدة لاحقاً». */
    val watchlistSeriesIds: Set<Long> = emptySet(),
    /** Per-episode progress, from the app-owned [WebPayloadRules.KEY_EPISODE_PROGRESS] block. */
    val episodes: List<WebEpisodeRecord> = emptyList(),
    /** Smart-list definitions and their exceptions, from [WebPayloadRules.KEY_SMART_LISTS]. */
    val smartLists: List<WebSmartListRecord> = emptyList(),
    /**
     * Every payload key the codec does not model — settings, badges, notification history,
     * `_profile`, and keys a future web version adds — kept as the exact JSON element that arrived.
     * Writing them back untouched is what makes a restore→backup cycle lossless without teaching
     * this app the meaning of each key.
     */
    val raw: Map<String, JsonElement> = emptyMap(),
    val warnings: List<String> = emptyList(),
) {
    val itemCount: Int get() = lists.sumOf { it.itemKeys.size }

    fun personalFor(listSourceId: String, itemKey: String): WebPersonalRecord? =
        listPersonal["$listSourceId|$itemKey"] ?: globalPersonal[itemKey]

    fun primaryImage(listSourceId: String, itemKey: String): String? =
        WebImageKeys.primary(images, listSourceId, itemKey)

    fun secondaryImage(listSourceId: String, itemKey: String): String? =
        WebImageKeys.secondary(images, listSourceId, itemKey)
}
