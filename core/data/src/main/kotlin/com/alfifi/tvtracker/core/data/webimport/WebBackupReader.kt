package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.domain.model.SharePayloadDecoding
import com.alfifi.tvtracker.core.domain.model.SharePayloadLimits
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

    fun primary(images: Map<String, String>, listSourceId: String, itemKey: String): String? =
        image(images, "$LIST_POSTER${listSourceId}_$itemKey")
            ?: image(images, "$LIST_POSTER_SHARED$itemKey")
            ?: parseListItemKey(itemKey)?.let { ref -> primaryForRef(images, ref, itemKey) }

    private fun primaryForRef(images: Map<String, String>, ref: ListItemRef, itemKey: String): String? {
        val id = mediaIdOf(ref)
        return when (ref) {
            is ListItemRef.Character, is ListItemRef.Person ->
                image(images, "$CHARACTER_POSTER$itemKey")
                    ?: image(images, "$CHARACTER_POSTER$id")
                    ?: image(images, "moviePoster_$id")

            is ListItemRef.Movie ->
                image(images, "moviePoster_$id") ?: image(images, "seriesPoster_$id")

            is ListItemRef.Episode ->
                image(images, "seriesPoster_${id}_s${ref.seasonNumber}_e${ref.episodeNumber}")
                    ?: image(images, "seriesPoster_${id}_s${ref.seasonNumber}")
                    ?: image(images, "seriesPoster_$id")

            is ListItemRef.Season ->
                image(images, "seriesPoster_${id}_s${ref.seasonNumber}")
                    ?: image(images, "seriesPoster_$id")

            is ListItemRef.Series -> image(images, "seriesPoster_$id")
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

    @OptIn(ExperimentalEncodingApi::class)
    private val SHARE_LINK_DECODERS = listOf(
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL),
        Base64.Default.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL),
    )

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
    private const val KEY_TITLE_RATING_DATES = WebPayloadRules.KEY_TITLE_RATING_DATES
    private const val KEY_DATA_PREFIX = "data="

    /** Entry point: accepts a backup file body, a share link, or a bare base64 payload. */
    fun read(payload: String, text: WebImportText = DefaultWebImportText): WebBackup? {
        val trimmed = payload.trim()
        return when {
            trimmed.isEmpty() -> null
            trimmed.startsWith("{") -> readBackupObject(trimmed, text)
            else -> readShareLink(trimmed, text)
        }
    }

    /** The `backup.json` body: a flat `key → stringValue` map. */
    @Suppress("ReturnCount") // a web backup or the app's own export, then the shared parse exits.
    fun readBackupObject(body: String, text: WebImportText = DefaultWebImportText): WebBackup? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        // "ملف البيانات": the app's own single-list export, not a localStorage dump. It is one
        // object with `items: [{key,…}]`, so without this branch the reader found no `customTabs`
        // and reported the user's own file as invalid — the export promised a re-import.
        appExportedList(root, text)?.let { return it }
        // A backup stores every value as the string localStorage held; anything else is ignored.
        val values = root.mapNotNull { (key, element) -> element.stringValue()?.let { key to it } }.toMap()
        val warnings = mutableListOf<String>()

        val tabs = parseTabs(values[KEY_TABS], warnings, text)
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
                name = tab.name.ifBlank { text.listFallback() },
                viewType = tab.viewType,
                contentType = tab.contentType,
                details = tab.details,
                itemKeys = parseItemKeys(rawItems, warnings, text),
                parentSourceId = tab.parentId?.takeIf { it.isNotBlank() },
                createdAt = tab.createdAt,
            )
        }

        val personal = parsePersonalKeys(values, warnings, legacyIndexes, text)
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
            episodes = parseEpisodes(values[WebPayloadRules.KEY_EPISODE_PROGRESS], warnings, text),
            smartLists = parseSmartLists(values[WebPayloadRules.KEY_SMART_LISTS], warnings, text),
            raw = root.filterKeys { key -> !WebPayloadRules.isModelled(key) },
            warnings = warnings,
        )
    }

    /** A `?data=` link (or the bare payload): base64(UTF-8 JSON) of one list. */
    @OptIn(ExperimentalEncodingApi::class)
    @Suppress("ReturnCount") // size guard, then the decoder attempts and the shape guard.
    fun readShareLink(
        payload: String,
        text: WebImportText = DefaultWebImportText,
    ): WebBackup? {
        // Defence in depth for the same hostile-link case the deep-link router bounds (BUG-10),
        // from the same constant so the two layers can never disagree.
        if (payload.length > SharePayloadLimits.MAX_CHARS) return null
        val encoded = payload.substringAfter(KEY_DATA_PREFIX, payload)
            .substringBefore('&')
            .trim()
        // The link is percent-encoded so `+` survives the query string; the app can be handed
        // either form, so both are tried rather than rejecting a link the web itself accepts.
        // Both alphabets with optional padding, the same leniency the snapshot codec applies:
        // a link written URL-safe and unpadded (the web's own form) must decode here exactly as
        // it decodes on the screen that draws it, or the list would render and then be declared
        // invalid by the very import that is supposed to save it.
        val decoded = listOf(SharePayloadDecoding.percentDecoded(encoded), encoded)
            .firstNotNullOfOrNull { candidate -> decodeShareLink(candidate) }
        val root = decoded
            ?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
            ?: return null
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
            name = root["name"].stringValue()?.ifBlank { null } ?: text.sharedListFallback(),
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
        val personal = parsePersonalKeys(extra, warnings, text = text)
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
            // A web share link may carry its scale in extraData like any localStorage dump;
            // the app's own links carry none and store on 10, so absence keeps 10.
            ratingScale = extra[KEY_RATING_SCALE]?.toIntOrNull() ?: 10,
            warnings = warnings,
        )
    }

    /** Decodes one base64 candidate in either alphabet, padding optional, or null. */
    @OptIn(ExperimentalEncodingApi::class)
    private fun decodeShareLink(candidate: String): String? =
        SHARE_LINK_DECODERS.firstNotNullOfOrNull { decoder ->
            runCatching { decoder.decode(candidate).decodeToString() }.getOrNull()
        }

    /**
     * The app's own list export (`LibraryExportFormatter.toJson`) as the one-list [WebBackup] the
     * importer understands. Triggered only by the shape the exporter owns — no `customTabs`, an
     * `items` array of `{key,…}` — so a web backup can never be mistaken for it.
     *
     * Each item's own state (rating, like, review, watched date) travels as that item's
     * `personalRating_*` record, which is where the importer reads it: the file used to lose all of
     * it, so re-importing an export produced the same titles with nothing about them.
     */
    @Suppress("ReturnCount") // shape guards: not an export file, no items, no usable key.
    private fun appExportedList(
        root: JsonObject,
        text: WebImportText,
    ): WebBackup? {
        if (root.containsKey(KEY_TABS)) return null
        val items = root["items"] as? JsonArray ?: return null
        val name = root["name"].stringValue()?.takeIf { it.isNotBlank() } ?: text.listFallback()
        val sourceId = exportedListSourceId(name)
        val personal = mutableMapOf<String, WebPersonalRecord>()
        val itemKeys = items.mapNotNull { element ->
            val item = element as? JsonObject
            val keyElement = item?.get("key") ?: (element as? JsonPrimitive)
            val key = keyElement.stringValue()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            item?.let { entry -> exportedPersonal(entry)?.let { personal["$sourceId|$key"] = it } }
            key
        }
        if (itemKeys.isEmpty()) return null
        val description = root["description"].stringValue()?.takeIf { it.isNotBlank() }
        return WebBackup(
            lists = listOf(
                WebListRecord(
                    sourceId = sourceId,
                    name = name,
                    viewType = "cards",
                    contentType = null,
                    // The export carries the description at the root; the web keeps it here.
                    details = description?.let { JsonObject(mapOf("summary" to JsonPrimitive(it))) },
                    itemKeys = itemKeys,
                    parentSourceId = null,
                    createdAt = 0L,
                ),
            ),
            folders = emptyList(),
            listPersonal = personal,
            globalPersonal = emptyMap(),
            // The export's per-item `imagePath` is a path on the exporting device, so it is not a
            // portable source; posters are re-fetched from the item keys instead.
            images = emptyMap(),
            titlePersonal = emptyMap(),
            favoritePeople = emptyList(),
            subscriptions = emptyList(),
            // The app stores every rating on the 10-point grid; the export carries no scale of its own.
            ratingScale = 10,
            warnings = emptyList(),
        )
    }

    /**
     * One exported item's own state, in the shape the importer already reads for a web list.
     *
     * `null` when the file records no decision, so an item that carries nothing does not create an
     * empty personal record (the web writes one for every item it has, which is why its reader has
     * the `hasDecision` guard; here the writer simply omits it).
     */
    private fun exportedPersonal(item: JsonObject): WebPersonalRecord? {
        val rating = item["rating"].doubleValue()?.takeIf { it > 0.0 && it.isFinite() }
        val liked = item["liked"].booleanValue() ?: false
        val review = item["review"].stringValue()?.takeIf { it.isNotBlank() }
        val watchedDate = item["watchedDate"].longValue()?.takeIf { it > 0L }
        val reviewed = item["reviewed"].booleanValue() ?: false
        return WebPersonalRecord(
            rating = rating,
            liked = liked,
            review = review,
            reviewed = reviewed,
            watchedDate = watchedDate,
        ).takeIf { it.hasDecision }
    }

    /**
     * The identity of a list read out of the app's own export file.
     *
     * It has to come from the file, not from a constant: a constant made every export the same
     * list, so importing a second, different file merged it into the first (items appended, the
     * first file's name kept). The name is what the user sees and what the export carries; the
     * same file imported twice still merges into one list, which is the idempotency the importer
     * promises. `lowercase(Locale.ROOT)` is locale-invariant, so a Latin name does not depend on the device.
     */
    private fun exportedListSourceId(name: String): String =
        EXPORTED_LIST_SOURCE_ID_PREFIX + name.trim().lowercase(java.util.Locale.ROOT)

    private fun parseTabs(
        raw: String?,
        warnings: MutableList<String>,
        text: WebImportText,
    ): List<TabRecord> {
        val array = raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { json.parseToJsonElement(it).jsonArray }.getOrNull() }
        return if (array == null) {
            if (!raw.isNullOrBlank()) warnings += text.unreadableTabs()
            emptyList()
        } else {
            array.mapNotNull { element ->
                (element as? JsonObject)?.let { obj ->
                    val type = obj["type"].stringValue()
                    TabRecord(
                        id = obj["id"].stringValue()?.takeIf { it.isNotBlank() },
                        name = obj["tabName"].stringValue().orEmpty(),
                        isFolder = type.equals("folder", ignoreCase = true),
                        parentId = obj["parentId"].stringValue()?.takeIf {
                            it.isNotBlank() && it != "null"
                        },
                        viewType = obj["viewType"].stringValue() ?: "cards",
                        contentType = obj["contentType"].stringValue(),
                        details = obj["details"] as? JsonObject,
                        createdAt = obj["createdAt"].longValue() ?: 0L,
                    )
                }
            }
        }
    }

    private fun parseItemKeys(
        raw: String?,
        warnings: MutableList<String>,
        text: WebImportText,
    ): List<String> {
        val array = raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { json.parseToJsonElement(it).jsonArray }.getOrNull() }
        return if (array == null) {
            if (!raw.isNullOrBlank()) warnings += text.unreadableItems()
            emptyList()
        } else {
            array.mapNotNull { it.stringValue()?.takeIf { key -> key.isNotBlank() } }
        }
    }

    /**
     * The app-owned `smartLists` block: `<tabId>` → `{ "v": 1, "definition": {...}, "hidden": [...] }`.
     *
     * The web never writes this key, so an unreadable one is a warning and never a failed restore:
     * every other part of the payload still belongs to the user.
     */
    private fun parseSmartLists(
        raw: String?,
        warnings: MutableList<String>,
        labels: WebImportText,
    ): List<WebSmartListRecord> {
        val rawText = raw?.takeIf { it.isNotBlank() }
        val root = rawText?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        if (root == null) {
            if (rawText != null) warnings += labels.unreadableSmartLists()
            return emptyList()
        }
        return root.mapNotNull { (listId, element) -> parseSmartList(listId, element) }
    }

    /** One `"<tabId>": {…}` entry; null when it carries no readable definition at all. */
    @Suppress("ReturnCount") // one guard for the entry's shape, one for its definition.
    private fun parseSmartList(sourceId: String, element: JsonElement): WebSmartListRecord? {
        val entry = element as? JsonObject ?: return null
        // A definition the app stored as an object; a payload that was never valid JSON is kept as
        // the string it is, so the repair path still sees the original bytes.
        val payload = when (val definition = entry["definition"]) {
            is JsonObject -> definition.toString()
            is JsonPrimitive -> definition.content
            else -> null
        } ?: return null
        val hidden = (entry["hidden"] as? JsonArray).orEmpty()
            .mapNotNull { it.stringValue()?.takeIf { key -> key.isNotBlank() } }
        return WebSmartListRecord(
            sourceId = sourceId,
            schemaVersion = entry["v"].intValue() ?: 1,
            payload = payload,
            hidden = hidden,
        )
    }

    /**
     * The app-owned `episodeProgress` block: `{ "tv:1396": [ {s,e,w,at,r,ra,l,rv,st} ] }`.
     *
     * Reading is deliberately forgiving — one broken entry must not cost the whole history, so an
     * unreadable block is reported and skipped, and an entry without a season/episode pair (the two
     * keys that identify the row) is dropped.
     */
    private fun parseEpisodes(
        raw: String?,
        warnings: MutableList<String>,
        labels: WebImportText,
    ): List<WebEpisodeRecord> {
        val rawText = raw?.takeIf { it.isNotBlank() }
        val root = rawText?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        if (root == null) {
            if (rawText != null) warnings += labels.unreadableEpisodes()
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
            val season = obj["s"].intValue()?.takeIf { it >= 0 }
            val episode = obj["e"].intValue()?.takeIf { it >= 0 }
            if (season == null || episode == null) {
                null
            } else {
                WebEpisodeRecord(
                    showId = showId,
                    mediaType = mediaType,
                    season = season,
                    episode = episode,
                    isWatched = obj["w"].booleanValue() ?: false,
                    watchedAt = obj["at"].longValue()?.takeIf { it > 0 },
                    userRating = obj["r"].doubleValue()
                        ?.takeIf { it > 0.0 && it.isFinite() }
                        ?.let { RatingScale.normalize(it) },
                    ratedAt = obj["ra"].longValue()?.takeIf { it > 0 },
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
        text: WebImportText = DefaultWebImportText,
    ): Pair<Map<String, WebPersonalRecord>, Map<String, WebPersonalRecord>> {
        val scoped = mutableMapOf<String, WebPersonalRecord>()
        val global = mutableMapOf<String, WebPersonalRecord>()
        values.forEach { (key, value) ->
            if (!key.startsWith(KEY_PERSONAL_PREFIX)) return@forEach
            val record = parsePersonal(value)
            if (record == null) {
                warnings += text.unreadableValue(key)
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
        val ratingDates = parseTitleRatingDates(values[KEY_TITLE_RATING_DATES])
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
        return out.filterValues { it.hasSignal }.mapValues { (key, personal) ->
            // The date is meaningful only alongside a score; a stray timestamp without a rating
            // key never invents one (nor turns a metadata-only row into a decision).
            personal.copy(ratedAt = ratingDates[key]?.takeIf { personal.rating != null })
        }
    }

    /** The app-owned `titleRatingDates` block: `<mediaType>:<mediaId>` → epoch millis. */
    private fun parseTitleRatingDates(raw: String?): Map<String, Long> {
        val root = raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
            ?: return emptyMap()
        return root.mapNotNull { (key, element) ->
            val stamp = element.longValue()?.takeIf { it > 0L } ?: return@mapNotNull null
            val ref = parseListItemKey(key)
            if (ref is ListItemRef.Movie || ref is ListItemRef.Series) key to stamp else null
        }.toMap()
    }

    /** The web's `favorite_people` array; an entry without an id or a name is skipped. */
    private fun parseFavoritePeople(raw: String?): List<WebFavoritePerson> =
        raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { json.parseToJsonElement(it).jsonArray }.getOrNull() }
            ?.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj["id"].longValue() ?: return@mapNotNull null
                val name = obj["name"].stringValue()?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                WebFavoritePerson(
                    personId = id,
                    name = name,
                    profilePath = obj["profile_path"].stringValue()?.takeIf { it.isNotBlank() },
                    lastCheckedWorkIds = (obj["last_checked_work_ids"] as? JsonArray)?.toString() ?: "[]",
                )
            }
            ?: emptyList()

    /** The web's `notification_subscriptions` map, keyed by `tv_<id>` / `movie_<id>`. */
    private fun parseSubscriptions(raw: String?): List<WebSubscription> =
        raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
            ?.mapNotNull { (_, element) ->
                val entry = element as? JsonObject ?: return@mapNotNull null
                val id = entry["id"].stringValue()?.toLongOrNull() ?: return@mapNotNull null
                val type = entry["type"].stringValue()?.takeIf { it == "tv" || it == "movie" }
                    ?: return@mapNotNull null
                val name = entry["name"].stringValue()?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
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
            ?: emptyList()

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

    /** Prefix of the identity of a list read out of the app's own export file (see above). */
    private const val EXPORTED_LIST_SOURCE_ID_PREFIX = "app-export:"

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
