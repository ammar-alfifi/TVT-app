package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A user-built custom list ("مُقتيلة" style folders), mirroring the web's customTabsManager.
 *
 * Mirrors the web fields one-to-one wherever the web has them (`name` = `tabName`, `viewMode` =
 * `viewType`, `contentType` = `contentType`, `fieldsConfig` = `details`, `sourceId` = the web UUID),
 * so a web backup round-trips without translation.
 */
@Entity(
    tableName = "custom_lists",
    indices = [
        Index("sortOrder"),
        Index("folderId"),
        Index(value = ["sourceId"], unique = true),
    ],
)
data class CustomListEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val description: String?,
    val coverUrl: String?,
    val createdAt: Long,
    val sortOrder: Int,
    /** JSON object of the visible row fields, keyed exactly like the web's `details` (20 flags). */
    val fieldsConfig: String? = null,
    /** Parent folder ([ListFolderEntity.id]); null = library root. The web allows any depth. */
    val folderId: Long? = null,
    /** `cards` | `list` — the web's `viewType`. */
    val viewMode: String = VIEW_MODE_CARDS,
    /** The web's `contentType` (`series`/`movies`/`episodes`/`seasons`/`Characters`). */
    val contentType: String? = null,
    /** `auto` | `custom` | `item` — how the hub draws this list's cover. */
    val coverMode: String = COVER_MODE_AUTO,
    /** The item whose poster is the cover when [coverMode] is `item`. */
    val coverItemKey: String? = null,
    /** How the list's items are ordered: `manual` | `name` | `added` | `rating` | `year`. */
    val sortMode: String = SORT_MODE_MANUAL,
    /** Which kind of item the list shows: `all` | `movie` | `tv` | `season` | `episode` | … */
    val typeFilter: String = TYPE_FILTER_ALL,
    /** The web list UUID this row came from (import idempotency). */
    val sourceId: String? = null,
    val updatedAt: Long = 0,
    /**
     * The rule set of a smart list (`SmartListRules` JSON), or null for a list the user fills.
     *
     * A smart list owns no `custom_list_items` rows: its items are the result of this rule set
     * evaluated against the local catalog on every read, so the list is never stale.
     */
    val rulesJson: String? = null,
) {
    companion object {
        const val VIEW_MODE_CARDS = "cards"
        const val VIEW_MODE_LIST = "list"
        const val COVER_MODE_AUTO = "auto"
        const val COVER_MODE_CUSTOM = "custom"
        const val COVER_MODE_ITEM = "item"
        const val SORT_MODE_MANUAL = "manual"
        const val TYPE_FILTER_ALL = "all"
    }
}

/** Projection: a list plus how many items it holds (one cheap query for the lists grid). */
data class CustomListSummary(
    val id: Long,
    val name: String,
    val description: String?,
    val coverUrl: String?,
    val createdAt: Long,
    val sortOrder: Int,
    val itemCount: Int,
    val fieldsConfig: String? = null,
    val folderId: Long? = null,
    val viewMode: String = CustomListEntity.VIEW_MODE_CARDS,
    val contentType: String? = null,
    val coverMode: String = CustomListEntity.COVER_MODE_AUTO,
    val coverItemKey: String? = null,
    val sourceId: String? = null,
    val updatedAt: Long = 0,
    /** How the list's items are ordered (`manual` by default). */
    val sortMode: String = CustomListEntity.SORT_MODE_MANUAL,
    /** Which kind of item the list shows (`all` by default). */
    val typeFilter: String = CustomListEntity.TYPE_FILTER_ALL,
    /**
     * The poster the hub tile draws when the list has no cover of its own: the first item's
     * artwork. Mirrors the web's `updateCardPoster`, which paints a tile with one of the list's own
     * posters when no custom cover is set.
     */
    val coverImagePath: String? = null,
    /** The poster of [coverItemKey], resolved only when [coverMode] is `item`. */
    val coverItemPath: String? = null,
    /** Non-null only for a smart list: its rule set, as stored in `custom_lists.rulesJson`. */
    val rulesJson: String? = null,
)

/**
 * An item within a custom list, with an explicit order for drag & drop parity. The primary key is
 * `listId + itemKey`, where `itemKey` follows the web's key rules for all six kinds
 * (MODIFICATIONS §2.1/§2.2).
 *
 * The personal state mirrors the web's `personalRating_<listId>_<key>` object
 * (`rating`/`liked`/`review`/`reviewed`/`watchedDate`), and the image columns keep **both** the
 * local copy and the web's original value so the data can travel back (transition plan §4).
 */
@Entity(
    tableName = "custom_list_items",
    primaryKeys = ["listId", "itemKey"],
    indices = [Index("listId"), Index(value = ["listId", "position"])],
)
data class CustomListItemEntity(
    val listId: Long,
    val itemKey: String,
    val itemType: String,
    val position: Int,
    val title: String,
    val subtitle: String? = null,
    val workTitle: String? = null,
    val imagePath: String? = null,
    val imageKind: String,
    /** Personal rating normalised to the 10-point scale (web 5-point values are doubled). */
    val personalRating: Double? = null,
    val customImagePath: String? = null,
    val addedAt: Long,
    /** «أعجبني» — the web's `liked`. */
    val isLiked: Boolean = false,
    /** The web's `review` (≤500 chars). */
    val review: String? = null,
    /** `watchedDate` from the web personal object (epoch millis). */
    val watchedDate: Long? = null,
    /** The web's `reviewed` flag. */
    val reviewed: Boolean = false,
    /** The web's secondary (stacked) poster, downloaded locally. */
    val secondaryImagePath: String? = null,
    /** The web's raw primary-poster value (`data:` URI or URL) kept for the web round-trip. */
    val customImageSource: String? = null,
    /** The web's raw secondary-poster value. */
    val secondaryImageSource: String? = null,
    /**
     * JSON of the public chips the card draws (`ListMeta`): rating, year, genres, runtime, network,
     * counts, synopsis, still and the adult flag. Captured during enrichment and app-only — the web
     * fetches the same values live instead of storing them.
     */
    val metaJson: String? = null,
    /**
     * The TMDB title language [title]/[imagePath] were captured in; `NULL`/stale rows are
     * re-resolved by the next enrichment pass, so a list follows the language setting.
     */
    val titleLang: String? = null,
)

/**
 * A folder in the lists hub. The web stores folders as `customTabs` rows with
 * `type = 'folder'` and a free-form `parentId`, which allows arbitrary nesting — so this table
 * keeps a nullable [parentId] from day one even though the v1 hub may render one level.
 */
@Entity(
    tableName = "list_folders",
    indices = [
        Index("sortOrder"),
        Index("parentId"),
        Index(value = ["sourceId"], unique = true),
    ],
)
data class ListFolderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    /** Parent folder id; null = root. */
    val parentId: Long? = null,
    val sortOrder: Int,
    /** The web folder UUID this row came from (import idempotency). */
    val sourceId: String? = null,
    val createdAt: Long,
    val updatedAt: Long = 0,
)
