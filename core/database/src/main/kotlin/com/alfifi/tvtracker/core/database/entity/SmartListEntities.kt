package com.alfifi.tvtracker.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The saved definition of one smart list.
 *
 * The definition owns no name, folder, cover or view setting — those stay in [CustomListEntity] —
 * and no item rows. A definition that could not be migrated keeps its original payload and is
 * marked for repair instead of being silently turned into a manual list or «كل الأعمال».
 */
@Entity(
    tableName = "smart_list_definitions",
    foreignKeys = [
        ForeignKey(
            entity = CustomListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SmartListDefinitionEntity(
    @PrimaryKey
    val listId: Long,
    val schemaVersion: Int,
    /** Versioned JSON payload owned by the data layer's codec. */
    val payload: String,
    val needsRepair: Boolean,
    /** The pre-migration JSON of a definition that needs repair, kept for diagnosis. */
    val sourcePayload: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * One item pushed out of one smart list, keyed by its full legal identity.
 *
 * A work key is `movie:<id>` / `tv:<id>`; an episode key is `tv:<show>:s<season>:e<episode>`, the
 * same identity the rest of the app uses. Hiding one episode never hides its show or its siblings.
 */
@Entity(
    tableName = "smart_list_exclusions",
    primaryKeys = ["listId", "targetKey"],
    foreignKeys = [
        ForeignKey(
            entity = CustomListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SmartListExclusionEntity(
    val listId: Long,
    val targetKey: String,
    val createdAt: Long,
    /** Title snapshot shown in «المخفي»; null for older rows and backup-restored keys. */
    val title: String? = null,
    /** Poster/still path snapshot shown in «المخفي»; null when unavailable. */
    val imagePath: String? = null,
)

/**
 * One materialised row of one smart list — derived, never authoritative.
 *
 * The columns are the list-item columns a screen draws, plus [sortRank] (the row's place in the
 * list's saved order) and [searchText] (the folded title, so a search over *all* results is a scan
 * of this table rather than a re-evaluation of the plan). Written only by the refresh, in one
 * transaction; the plan stays the single definition of membership.
 */
@Entity(
    tableName = "smart_list_results",
    primaryKeys = ["listId", "targetKey"],
    indices = [
        // The page read: one indexed range in the stored order.
        Index(value = ["listId", "sortRank"]),
    ],
    foreignKeys = [
        ForeignKey(
            entity = CustomListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SmartListResultEntity(
    val listId: Long,
    /** `movie:<id>` / `tv:<id>` / `tv:<show>:s<season>:e<episode>` — the app's one identity. */
    val targetKey: String,
    val itemType: String,
    val sortRank: Int,
    val title: String,
    val subtitle: String? = null,
    val workTitle: String? = null,
    val imagePath: String? = null,
    val imageKind: String,
    val personalRating: Double? = null,
    val customImagePath: String? = null,
    val addedAt: Long = 0,
    val isLiked: Boolean = false,
    val review: String? = null,
    val watchedDate: Long? = null,
    /** Read from the library/episode record by the plan; kept so the row's date label works. */
    val ratedAt: Long? = null,
    val reviewed: Boolean = false,
    val secondaryImagePath: String? = null,
    val customImageSource: String? = null,
    val secondaryImageSource: String? = null,
    /** `ListMeta` in the same JSON `custom_list_items.metaJson` uses: one codec, one shape. */
    val metaJson: String? = null,
    /** `foldForSearch` of the title, the work title and the subtitle; the search scans this. */
    val searchText: String? = null,
)

/**
 * The counts and the automatic cover of one materialised list.
 *
 * The row exists only after a refresh, so "no stats row" is the honest "this list has never been
 * read" — the first read refreshes it instead of guessing zero. [revision] is the catalog revision
 * the snapshot was built from, [hideAdult] the content policy it was built under: a mismatch in
 * either means stale.
 */
@Entity(
    tableName = "smart_list_stats",
    foreignKeys = [
        ForeignKey(
            entity = CustomListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SmartListStatsEntity(
    @PrimaryKey
    val listId: Long,
    val totalCount: Int,
    val movieCount: Int,
    val seriesCount: Int,
    val episodeCount: Int,
    val coverPath: String?,
    val refreshedAt: Long,
    val revision: Long,
    val hideAdult: Boolean,
)

/**
 * The one row that tells whether the derived tables are out of date.
 *
 * Triggers on every table the plan reads (and on a list's sort order) bump [revision] inside the
 * writing transaction itself — so a raw SQL write, a feed insert or a personal edit is visible to
 * the very next read, with no observer to race and no wait. Dropping the derived tables (a
 * migration, an import) resets it by recreation: a missing row reads as 0 only until the first
 * refresh writes one.
 */
@Entity(tableName = "smart_list_meta")
data class SmartListMetaEntity(
    @PrimaryKey
    val id: Int = SINGLETON_ID,
    val revision: Long = 0,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

/**
 * The enrichment of one target, shared by every smart list that holds it.
 *
 * Smart rows are derived from a query, so there is nowhere on a row to keep "what the catalogue
 * knows". This table is that place: one row per target, written by the resolver the imported lists
 * already use, read as a **filler** — a column the device's own data already knows is never
 * overwritten by it (D-H). Derived and disposable: not part of any backup payload.
 */
@Entity(tableName = "smart_item_snapshots")
data class SmartItemSnapshotEntity(
    /** `movie:<id>` / `tv:<id>` / `tv:<show>:s<season>:e<episode>`. */
    @PrimaryKey
    val targetKey: String,
    val title: String? = null,
    val subtitle: String? = null,
    val workTitle: String? = null,
    val imagePath: String? = null,
    val imageKind: String,
    val metaJson: String? = null,
    val titleLang: String? = null,
    val fetchedAt: Long,
)
