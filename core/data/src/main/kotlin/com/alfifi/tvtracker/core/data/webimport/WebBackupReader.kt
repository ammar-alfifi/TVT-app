package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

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
)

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

/**
 * The web's poster-key precedence, copied from `lists-manager.js` (`getCustomPosterForId` /
 * the secondary-poster branch): a list-scoped poster wins, then the shared-link key, then the
 * per-kind key. Missing keys simply return `null` — an item without a poster is normal.
 */
internal object WebImageKeys {

    private const val LIST_POSTER = "listPoster_"
    private const val LIST_POSTER_SHARED = "listPoster_shared_"
    private const val LIST_SECONDARY = "listSecondaryPoster_"
    private const val LIST_SECONDARY_SHARED = "listSecondaryPoster_shared_"
    private const val CUSTOM_SECONDARY = "customSecondaryPoster_"
    private const val CHARACTER_POSTER = "characterPoster_"

    fun primary(images: Map<String, String>, listSourceId: String, itemKey: String): String? {
        image(images, "$LIST_POSTER${listSourceId}_$itemKey")?.let { return it }
        image(images, "$LIST_POSTER_SHARED$itemKey")?.let { return it }
        val ref = parseListItemKey(itemKey)
        val id = ref?.let(::mediaIdOf)
        return when (ref) {
            is ListItemRef.Character -> {
                image(images, "$CHARACTER_POSTER$itemKey")
                    ?: id?.let { image(images, "$CHARACTER_POSTER$it") }
                    ?: id?.let { image(images, "moviePoster_$it") }
            }

            is ListItemRef.Movie -> id?.let {
                image(images, "moviePoster_$it") ?: image(images, "seriesPoster_$it")
            }

            is ListItemRef.Person -> {
                image(images, "$CHARACTER_POSTER$itemKey")
                    ?: id?.let { image(images, "$CHARACTER_POSTER$it") }
                    ?: id?.let { image(images, "moviePoster_$it") }
            }

            is ListItemRef.Episode -> id?.let {
                image(images, "seriesPoster_${it}_s${ref.seasonNumber}_e${ref.episodeNumber}")
                    ?: image(images, "seriesPoster_${it}_s${ref.seasonNumber}")
                    ?: image(images, "seriesPoster_$it")
            }

            is ListItemRef.Season -> id?.let {
                image(images, "seriesPoster_${it}_s${ref.seasonNumber}")
                    ?: image(images, "seriesPoster_$it")
            }

            is ListItemRef.Series -> id?.let { image(images, "seriesPoster_$it") }

            null -> null
        }
    }

    fun secondary(images: Map<String, String>, listSourceId: String, itemKey: String): String? =
        image(images, "$LIST_SECONDARY${listSourceId}_$itemKey")
            ?: image(images, "$LIST_SECONDARY_SHARED$itemKey")
            ?: image(images, "$CUSTOM_SECONDARY$itemKey")

    /** Blank values are clear tombstones, not usable artwork. */
    private fun image(images: Map<String, String>, key: String): String? =
        images[key]?.takeIf { it.isNotBlank() }

    private fun mediaIdOf(ref: ListItemRef): Long = when (ref) {
        is ListItemRef.Movie -> ref.mediaId
        is ListItemRef.Series -> ref.mediaId
        is ListItemRef.Season -> ref.showId
        is ListItemRef.Episode -> ref.showId
        is ListItemRef.Person -> ref.personId
        is ListItemRef.Character -> ref.personId
    }
}

/**
 * Reads both payload shapes the web can produce into one [WebBackup]:
 *
 * 1. **The backup file** — a JSON object mapping every `localStorage` key to its string value
 *    (`js/database.js` `backup()`), with `_profile` added alongside.
 * 2. **A share link** — the `?data=` base64 payload built by `list.js` (`toBase64Unicode`), which
 *    carries one list plus an `extraData` map of the personal state and posters.
 *
 * Parsing never throws on user data: unreadable parts are skipped and recorded in
 * [WebBackup.warnings], because a partial import that says what it dropped beats a crash.
 */
internal object WebBackupReader {

    /** `%2B`/`%2F`/`%3D` are the three characters base64 needs back before decoding. */
    private fun String.percentDecoded(): String = this
        .replace("%2B", "+")
        .replace("%2F", "/")
        .replace("%3D", "=")
        .replace("%2b", "+")
        .replace("%2f", "/")
        .replace("%3d", "=")

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private const val KEY_TABS = "customTabs"
    private const val KEY_ITEMS_PREFIX = "customTabItems_"
    private const val KEY_PERSONAL_PREFIX = "personalRating_"
    private const val KEY_RATING_SCALE = "personalRatingScale"
    private const val KEY_FAVORITE_PEOPLE = "favorite_people"
    private const val KEY_SUBSCRIPTIONS = "notification_subscriptions"
    private const val KEY_WATCHLIST_MOVIES = WebPayloadRules.KEY_WATCHLIST_MOVIES
    private const val KEY_WATCHLIST_SERIES = WebPayloadRules.KEY_WATCHLIST_SERIES
    private const val KEY_DATA_PREFIX = "data="

    /** Entry point: accepts a backup file body, a share link, or a bare base64 payload. */
    fun read(payload: String): WebBackup? {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{")) {
            return readBackupObject(trimmed)
        }
        return readShareLink(trimmed)
    }

    /** The `backup.json` body: a flat `key → stringValue` map. */
    fun readBackupObject(body: String): WebBackup? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        // A backup stores every value as the string localStorage held; anything else is ignored.
        val values = root.mapNotNull { (key, element) -> element.stringValue()?.let { key to it } }.toMap()
        val warnings = mutableListOf<String>()

        val tabs = parseTabs(values[KEY_TABS], warnings)
        val itemsByTab = values
            .filterKeys { it.startsWith(KEY_ITEMS_PREFIX) }
            .mapKeys { (key, _) -> key.removePrefix(KEY_ITEMS_PREFIX) }

        val lists = mutableListOf<WebListRecord>()
        val folders = mutableListOf<WebFolderRecord>()
        // A list written before the web introduced UUIDs is addressed by its position, in the tab
        // array *and* in its personal keys (`js/list.js:1419-1424`), so both spellings must resolve.
        val legacyIndexes = tabs.mapIndexedNotNull { index, tab ->
            if (tab.id == null) index.toString() else null
        }.toSet()
        tabs.forEachIndexed { index, tab ->
            // The web's own migration: an entry without a UUID is addressed by its position.
            val sourceId = tab.id ?: "legacy-$index"
            if (tab.isFolder) {
                folders += WebFolderRecord(
                    sourceId = sourceId,
                    name = tab.name,
                    parentSourceId = tab.parentId,
                    createdAt = tab.createdAt,
                )
                return@forEachIndexed
            }
            val rawItems = itemsByTab[sourceId] ?: itemsByTab[index.toString()]
            lists += WebListRecord(
                sourceId = sourceId,
                name = tab.name.ifBlank { "قائمة" },
                viewType = tab.viewType,
                contentType = tab.contentType,
                details = tab.details,
                itemKeys = parseItemKeys(rawItems, warnings),
                parentSourceId = tab.parentId?.takeIf { it.isNotBlank() },
                createdAt = tab.createdAt,
            )
        }

        val personal = parsePersonalKeys(values, warnings, legacyIndexes)
        return WebBackup(
            lists = lists,
            folders = folders,
            listPersonal = personal.first,
            globalPersonal = personal.second,
            images = parseImages(values),
            titlePersonal = parseTitlePersonal(values),
            favoritePeople = parseFavoritePeople(values[KEY_FAVORITE_PEOPLE]),
            subscriptions = parseSubscriptions(values[KEY_SUBSCRIPTIONS]),
            ratingScale = values[KEY_RATING_SCALE]?.toIntOrNull() ?: 5,
            watchlistMovieIds = parseIdList(values[KEY_WATCHLIST_MOVIES]),
            watchlistSeriesIds = parseIdList(values[KEY_WATCHLIST_SERIES]),
            episodes = parseEpisodes(values[WebPayloadRules.KEY_EPISODE_PROGRESS], warnings),
            raw = root.filterKeys { key -> !WebPayloadRules.isModelled(key) },
            warnings = warnings,
        )
    }

    /** A `?data=` link (or the bare payload): base64(UTF-8 JSON) of one list. */
    @OptIn(ExperimentalEncodingApi::class)
    fun readShareLink(payload: String): WebBackup? {
        val encoded = payload.substringAfter(KEY_DATA_PREFIX, payload)
            .substringBefore('&')
            .trim()
        // The link is percent-encoded so `+` survives the query string; the app can be handed
        // either form, so both are tried rather than rejecting a link the web itself accepts.
        val decoded = runCatching {
            Base64.decode(encoded.percentDecoded()).decodeToString()
        }.getOrNull() ?: runCatching {
            Base64.decode(encoded).decodeToString()
        }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(decoded).jsonObject }.getOrNull() ?: return null
        val warnings = mutableListOf<String>()

        val sourceId = root["id"].stringValue()?.takeIf { it.isNotBlank() } ?: "shared"
        val details = (root["details"] as? JsonObject)
        // A key may arrive bare (`"tv:1399"`, the web's shape) or as the app's own object
        // (`{"k":"tv:1399","t":…,"p":…}`, which also carries what the list view draws).
        val itemKeys = (root["items"] as? JsonArray)
            .orEmpty()
            .mapNotNull { element ->
                element.stringValue() ?: (element as? JsonObject)?.get("k")?.stringValue()
            }
            .filter { it.isNotBlank() }

        val list = WebListRecord(
            sourceId = sourceId,
            name = root["name"].stringValue()?.ifBlank { null } ?: "قائمة مشتركة",
            viewType = root["viewType"].stringValue() ?: "cards",
            // The app's own link writes `contentType`, the web's writes `type`.
            contentType = root["contentType"].stringValue() ?: root["type"].stringValue(),
            details = details,
            itemKeys = itemKeys,
            parentSourceId = null,
            createdAt = 0L,
        )

        // The share payload carries the personal state and posters inside `extraData`.
        val extra = (root["extraData"] as? JsonObject)
            ?.mapNotNull { (key, element) -> element.stringValue()?.let { key to it } }
            ?.toMap() ?: emptyMap()
        val personal = parsePersonalKeys(extra, warnings)
        return WebBackup(
            lists = listOf(list),
            folders = emptyList(),
            listPersonal = personal.first,
            globalPersonal = personal.second,
            images = parseImages(extra),
            // A share link carries one list and its `extraData`; the other two stores are not in it.
            titlePersonal = emptyMap(),
            favoritePeople = emptyList(),
            subscriptions = emptyList(),
            ratingScale = 10,
            warnings = warnings,
        )
    }

    private fun parseTabs(raw: String?, warnings: MutableList<String>): List<TabRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull()
        if (array == null) {
            warnings += "تعذّرت قراءة إحدى القوائم."
            return emptyList()
        }
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val type = obj["type"].stringValue()
            TabRecord(
                id = obj["id"].stringValue()?.takeIf { it.isNotBlank() },
                name = obj["tabName"].stringValue().orEmpty(),
                isFolder = type.equals("folder", ignoreCase = true),
                parentId = obj["parentId"].stringValue()?.takeIf { it.isNotBlank() && it != "null" },
                viewType = obj["viewType"].stringValue() ?: "cards",
                contentType = obj["contentType"].stringValue(),
                details = obj["details"] as? JsonObject,
                createdAt = obj["createdAt"].longValue() ?: 0L,
            )
        }
    }

    private fun parseItemKeys(raw: String?, warnings: MutableList<String>): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull()
        if (array == null) {
            warnings += "تعذّر قراءة عناصر إحدى القوائم."
            return emptyList()
        }
        return array.mapNotNull { it.stringValue()?.takeIf { key -> key.isNotBlank() } }
    }

    /**
     * The app-owned `episodeProgress` block: `{ "tv:1396": [ {s,e,w,at,r,ra,l,rv,st} ] }`.
     *
     * Reading is deliberately forgiving — one broken entry must not cost the whole history, so an
     * unreadable block is reported and skipped, and an entry without a season/episode pair (the two
     * keys that identify the row) is dropped.
     */
    private fun parseEpisodes(raw: String?, warnings: MutableList<String>): List<WebEpisodeRecord> {
        val text = raw?.takeIf { it.isNotBlank() }
        val root = text?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        if (root == null) {
            if (text != null) warnings += "تعذّرت قراءة سجل الحلقات."
            return emptyList()
        }
        return root.flatMap { (key, element) -> parseEpisodeSeries(key, element) }
    }

    /** One `"tv:1396": [...]` entry of the block. */
    private fun parseEpisodeSeries(key: String, element: JsonElement): List<WebEpisodeRecord> {
        val separator = key.indexOf(':')
        val showId = if (separator > 0) key.substring(separator + 1).toLongOrNull() else null
        val entries = element as? JsonArray
        if (separator <= 0 || showId == null || entries == null) return emptyList()
        val mediaType = key.substring(0, separator)
        return entries.mapNotNull { entry -> parseEpisode(showId, mediaType, entry) }
    }

    /** One episode of the block; null when it lacks the season/episode pair that identifies it. */
    private fun parseEpisode(showId: Long, mediaType: String, entry: JsonElement): WebEpisodeRecord? =
        (entry as? JsonObject)?.let { obj ->
            val season = obj["s"].intValue()
            val episode = obj["e"].intValue()
            if (season == null || episode == null) {
                null
            } else {
                WebEpisodeRecord(
                    showId = showId,
                    mediaType = mediaType,
                    season = season,
                    episode = episode,
                    isWatched = obj["w"].booleanValue() ?: false,
                    watchedAt = obj["at"].longValue(),
                    userRating = obj["r"].doubleValue(),
                    ratedAt = obj["ra"].longValue(),
                    isLiked = obj["l"].booleanValue() ?: false,
                    review = obj["rv"]?.stringValue()?.takeIf { it.isNotBlank() },
                    seasonTotal = obj["st"].intValue(),
                )
            }
        }

    /** Splits `personalRating_*` keys into the list-scoped map and the global fallback map. */
    private fun parsePersonalKeys(
        values: Map<String, String>,
        warnings: MutableList<String>,
        legacyIndexes: Set<String> = emptySet(),
    ): Pair<Map<String, WebPersonalRecord>, Map<String, WebPersonalRecord>> {
        val scoped = mutableMapOf<String, WebPersonalRecord>()
        val global = mutableMapOf<String, WebPersonalRecord>()
        values.forEach { (key, value) ->
            if (!key.startsWith(KEY_PERSONAL_PREFIX)) return@forEach
            val record = parsePersonal(value)
            if (record == null) {
                warnings += "قيمة غير مفهومة: $key"
                return@forEach
            }
            val remainder = key.removePrefix(KEY_PERSONAL_PREFIX)
            val separator = remainder.indexOf('_')
            val candidateList = if (separator > 0) remainder.substring(0, separator) else null
            val candidateKey = if (separator > 0) remainder.substring(separator + 1) else remainder
            val isScoped = candidateList != null &&
                candidateList != "shared" &&
                parseListItemKey(candidateKey) != null
            if (isScoped) {
                val listId = candidateList
                    ?.let { id -> if (id in legacyIndexes) "legacy-$id" else id }
                    .orEmpty()
                scoped["$listId|$candidateKey"] = record
            } else if (parseListItemKey(remainder) != null) {
                global[remainder] = record
            }
        }
        return scoped to global
    }

    private fun parsePersonal(raw: String): WebPersonalRecord? {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val rating = obj["rating"].doubleValue()
        return WebPersonalRecord(
            rating = rating?.takeIf { it > 0.0 && it.isFinite() },
            liked = obj["liked"].booleanValue() ?: false,
            review = obj["review"].stringValue()?.takeIf { it.isNotBlank() },
            reviewed = obj["reviewed"].booleanValue() ?: false,
            watchedDate = obj["watchedDate"].longValue(),
        )
    }

    /** Which field of [WebTitlePersonal] a flat key carries. */
    private enum class FlatField { RATING, LIKE, REVIEW, WATCHED, WATCHED_DATE }

    private enum class FlatKind { SERIES, MOVIE }

    private data class FlatPrefix(val prefix: String, val field: FlatField, val kind: FlatKind)

    /**
     * Order is load-bearing: `watched_date_tv_` must be matched before `watched_tv_`, and both
     * before `watched_`, or a date would be read as a boolean and a series id as a movie id.
     */
    private val FLAT_PREFIXES = listOf(
        FlatPrefix("rating_tv_", FlatField.RATING, FlatKind.SERIES),
        FlatPrefix("rating_", FlatField.RATING, FlatKind.MOVIE),
        FlatPrefix("like_tv_", FlatField.LIKE, FlatKind.SERIES),
        FlatPrefix("like_", FlatField.LIKE, FlatKind.MOVIE),
        FlatPrefix("review_tv_", FlatField.REVIEW, FlatKind.SERIES),
        FlatPrefix("review_", FlatField.REVIEW, FlatKind.MOVIE),
        FlatPrefix("watched_date_tv_", FlatField.WATCHED_DATE, FlatKind.SERIES),
        FlatPrefix("watched_tv_", FlatField.WATCHED, FlatKind.SERIES),
        FlatPrefix("watched_", FlatField.WATCHED, FlatKind.MOVIE),
        FlatPrefix("watch_date_", FlatField.WATCHED_DATE, FlatKind.MOVIE),
    )

    /**
     * Reads the details pages' flat keys into one record per title.
     *
     * The id is validated through [parseListItemKey], so an unrelated key that happens to share a
     * prefix (`watched_episodes`, say) cannot become a phantom title.
     */
    private fun parseTitlePersonal(values: Map<String, String>): Map<String, WebTitlePersonal> {
        val out = mutableMapOf<String, WebTitlePersonal>()
        values.forEach { (key, value) ->
            val match = FLAT_PREFIXES.firstOrNull { key.startsWith(it.prefix) } ?: return@forEach
            val rest = key.removePrefix(match.prefix)
            val itemKey = when (match.kind) {
                FlatKind.SERIES -> "tv:$rest"
                FlatKind.MOVIE -> "movie:$rest"
            }
            if (parseListItemKey(itemKey) == null) return@forEach
            val current = out[itemKey] ?: WebTitlePersonal()
            out[itemKey] = when (match.field) {
                FlatField.RATING -> current.copy(
                    rating = value.toDoubleOrNull()?.takeIf { it > 0.0 && it.isFinite() },
                )

                FlatField.LIKE -> current.copy(liked = value == "true")
                FlatField.REVIEW -> current.copy(review = value.takeIf { it.isNotBlank() })
                FlatField.WATCHED -> current.copy(watched = value == "true")
                FlatField.WATCHED_DATE -> current.copy(watchedDate = value.takeIf { it.isNotBlank() })
            }
        }
        return out.filterValues { it.hasSignal }
    }

    /** The web's `favorite_people` array; an entry without an id or a name is skipped. */
    private fun parseFavoritePeople(raw: String?): List<WebFavoritePerson> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj["id"].longValue() ?: return@mapNotNull null
            val name = obj["name"].stringValue()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            WebFavoritePerson(
                personId = id,
                name = name,
                profilePath = obj["profile_path"].stringValue()?.takeIf { it.isNotBlank() },
                lastCheckedWorkIds = (obj["last_checked_work_ids"] as? JsonArray)?.toString() ?: "[]",
            )
        }
    }

    /** The web's `notification_subscriptions` map, keyed by `tv_<id>` / `movie_<id>`. */
    private fun parseSubscriptions(raw: String?): List<WebSubscription> {
        if (raw.isNullOrBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        return root.mapNotNull { (_, element) ->
            val entry = element as? JsonObject ?: return@mapNotNull null
            val id = entry["id"].stringValue()?.toLongOrNull() ?: return@mapNotNull null
            val type = entry["type"].stringValue()?.takeIf { it == "tv" || it == "movie" }
                ?: return@mapNotNull null
            val name = entry["name"].stringValue()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            WebSubscription(
                mediaId = id,
                mediaType = type,
                title = name,
                posterPath = entry["poster_path"].stringValue()?.takeIf { it.isNotBlank() },
                lastKnownSeason = entry["last_known_season"].intValue(),
                lastKnownEpisode = entry["last_known_episode"].stringValue()?.takeIf { it.isNotBlank() },
                lastAnnouncedSeason = entry["last_announced_season"].intValue(),
                notifyNewSeason = entry["notify_new_season"].booleanValue() ?: true,
                notifyNewEpisodes = entry["notify_new_episodes"].booleanValue() ?: true,
                subscribedAt = entry["subscribed_at"].stringValue()?.takeIf { it.isNotBlank() },
            )
        }
    }

    /** `mlate` / `tvlate`: a JSON array of numeric or string ids; malformed entries are skipped. */
    private fun parseIdList(raw: String?): Set<Long> {
        val array = raw?.takeIf { it.isNotBlank() }
            ?.let { text -> runCatching { json.parseToJsonElement(text).jsonArray }.getOrNull() }
            ?: return emptySet()
        return array.mapNotNull { it.stringValue()?.toLongOrNull() }.toSet()
    }

    /** Every non-personal, non-tab key that looks like a poster value; blanks are clear tombstones. */
    private fun parseImages(values: Map<String, String>): Map<String, String> = values
        .filterKeys { key ->
            POSTER_PREFIXES.any { key.startsWith(it) }
        }

    private val POSTER_PREFIXES = listOf(
        "listPoster_",
        "listSecondaryPoster_",
        "customSecondaryPoster_",
        "moviePoster_",
        "seriesPoster_",
        "characterPoster_",
    )

    private fun kotlinx.serialization.json.JsonElement?.stringValue(): String? = when (this) {
        null -> null
        is JsonPrimitive -> if (isString) content else content.takeIf { it != "null" }
        else -> null
    }

    // `JsonElement.jsonPrimitive` is an unchecked cast: a web value that arrived as an object or an
    // array would throw ClassCastException out of the reader. The cloud path (sign-in → restore)
    // has no handler, so one malformed field in the stored document used to crash the app.
    private fun JsonElement?.longValue(): Long? = (this as? JsonPrimitive)?.longOrNull

    private fun JsonElement?.intValue(): Int? = (this as? JsonPrimitive)?.intOrNull

    private fun JsonElement?.doubleValue(): Double? = (this as? JsonPrimitive)?.doubleOrNull

    private fun JsonElement?.booleanValue(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull

    private data class TabRecord(
        val id: String?,
        val name: String,
        val isFolder: Boolean,
        val parentId: String?,
        val viewType: String,
        val contentType: String?,
        val details: JsonObject?,
        val createdAt: Long,
    )
}
