package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.SearchHistoryEntity
import kotlinx.coroutines.flow.Flow

/** Aggregated episode evidence used by the local recommendation profile. */
data class EpisodeTasteProjection(
    val showId: Long,
    val mediaType: String,
    val totalEpisodes: Int,
    val watchedEpisodes: Int,
    val topRating: Double?,
    val lastActivityAt: Long,
)

/** One episode of a sealed spine, with its air date and whether the user watched it. */
data class SpineCompletionRow(
    val showId: Long,
    val mediaType: String,
    val season: Int,
    val episode: Int,
    val airDate: String?,
    val isWatched: Boolean,
)

/** Episodes watched/rated by the user (mirrors watched_tv_* of the web). */
@Suppress("TooManyFunctions") // one accessor per counter keeps the shared DAO idiom.
@Dao
interface EpisodeDao {

    @Query(
        """
        SELECT * FROM episodes
        WHERE showId = :showId AND mediaType = :mediaType ORDER BY season, episode
        """
    )
    fun observeForShow(showId: Long, mediaType: String): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE showId = :showId AND mediaType = :mediaType")
    suspend fun allForShow(showId: Long, mediaType: String): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE showId = :showId AND mediaType = :mediaType AND isWatched = 1")
    suspend fun watchedFor(showId: Long, mediaType: String = "tv"): List<EpisodeEntity>

    /**
     * Every episode carrying anything of the user's — a viewing, a score, the heart, a review.
     *
     * The cloud backup reads this: watched episodes are the one thing a payload cannot reconstruct
     * from the series-level keys, so they travel as their own block.
     */
    @Query(
        """
        SELECT * FROM episodes
        WHERE isWatched = 1 OR userRating IS NOT NULL OR isLiked = 1 OR TRIM(COALESCE(review, '')) <> ''
        ORDER BY showId ASC, season ASC, episode ASC
        """,
    )
    suspend fun allWithUserData(): List<EpisodeEntity>

    /** One row per series: completion, strongest episode score and latest activity. */
    @Query(
        """
        SELECT e.showId,
               e.mediaType,
               COUNT(*) AS totalEpisodes,
               SUM(CASE WHEN e.isWatched = 1 THEN 1 ELSE 0 END) AS watchedEpisodes,
               MAX(CASE WHEN e.userRating IS NOT NULL THEN e.userRating END) AS topRating,
               MAX(COALESCE(e.ratedAt, e.watchedAt, 0)) AS lastActivityAt
        FROM episodes AS e
        INNER JOIN user_media AS u ON u.mediaId = e.showId AND u.mediaType = e.mediaType
        GROUP BY e.showId, e.mediaType
        """,
    )
    suspend fun tasteSummary(): List<EpisodeTasteProjection>

    @Query("SELECT * FROM episodes WHERE isWatched = 1 ORDER BY watchedAt DESC")
    fun observeWatched(): Flow<List<EpisodeEntity>>

    /**
     * Episodes the user has a mark on that still lack the name or the still a restore should have
     * given them. A payload carries neither, so a shortened import leaves the rows bare and every
     * screen that draws an episode shows a placeholder; this is what the repair pass reads.
     */
    @Query(
        """
        SELECT * FROM episodes
        WHERE (title IS NULL OR TRIM(title) = '' OR stillPath IS NULL)
          AND (noMetadataAt IS NULL OR noMetadataAt < :retryBefore)
          AND (isWatched = 1 OR userRating IS NOT NULL OR isLiked = 1
               OR TRIM(COALESCE(review, '')) <> '')
        ORDER BY COALESCE(ratedAt, watchedAt, 0) DESC
        LIMIT :limit
        """,
    )
    suspend fun missingArtwork(limit: Int, retryBefore: Long): List<EpisodeEntity>

    /**
     * Every episode carrying any of the user's own marks — a score, the heart, or a written
     * review — watched or not: all three are written from the episode's sheet, and a review
     * without a score is the common case (people write before they rate). Newest mark first; a
     * row imported before [EpisodeEntity.ratedAt] existed falls back to its watched date so it
     * keeps a stable place.
     */
    @Query(
        """
        SELECT * FROM episodes
        WHERE userRating IS NOT NULL OR isLiked = 1 OR TRIM(COALESCE(review, '')) <> ''
        ORDER BY COALESCE(ratedAt, watchedAt, 0) DESC, showId ASC, season ASC, episode ASC
        """
    )
    fun observeRated(): Flow<List<EpisodeEntity>>

    /**
     * How many episodes carry a mark; the library header and the profile stats read it, so it
     * counts exactly the rows [observeRated] lists.
     */
    @Query(
        """
        SELECT COUNT(*) FROM episodes
        WHERE (userRating IS NOT NULL OR isLiked = 1 OR TRIM(COALESCE(review, '')) <> '')
          AND (:mediaType IS NULL OR mediaType = :mediaType)
        """
    )
    fun observeRatedCount(mediaType: String? = null): Flow<Int>

    /**
     * Identity is the same four columns as [EpisodeEntity]'s primary key: a show and an episode
     * number are not unique across media types, so leaving the type out can hand back another
     * kind's row and write the user's mark onto it.
     */
    @Query(
        """
        SELECT * FROM episodes
        WHERE showId = :showId AND mediaType = :mediaType AND season = :season AND episode = :episode LIMIT 1
        """
    )
    suspend fun get(showId: Long, mediaType: String, season: Int, episode: Int): EpisodeEntity?

    @Upsert
    suspend fun upsertAll(shown: List<EpisodeEntity>)

    /**
     * Watched episodes the completion rule counts: regular seasons only (specials never
     * complete a series — the sealed total excludes season 0), and, for a sealed season,
     * only numbers inside its spine (an orphan row outside the spine proves nothing about
     * the episodes the seal counts). A season without a seal counts its rows as before.
     */
    @Query(
        "SELECT COUNT(*) FROM episodes e WHERE e.showId = :showId AND e.isWatched = 1 " +
            "AND e.season > 0 " +
            "AND (" +
            "NOT EXISTS (SELECT 1 FROM season_numbering sn WHERE sn.showId = e.showId " +
            "AND sn.mediaType = e.mediaType AND sn.season = e.season AND sn.sealedAt IS NOT NULL) " +
            "OR EXISTS (SELECT 1 FROM episode_numbers n WHERE n.showId = e.showId " +
            "AND n.mediaType = e.mediaType AND n.season = e.season AND n.episode = e.episode))",
    )
    suspend fun countWatched(showId: Long): Int

    /** Watched episodes, optionally narrowed to one media type to match the active kind filter. */
    @Query(
        """
        SELECT COUNT(*) FROM episodes
        WHERE isWatched = 1 AND (:mediaType IS NULL OR mediaType = :mediaType)
        """
    )
    fun observeWatchedCount(mediaType: String? = null): Flow<Int>

    /** Distinct series with at least one watched episode (drives the profile's series chip). */
    @Query("SELECT COUNT(DISTINCT showId) FROM episodes WHERE isWatched = 1")
    fun observeWatchedShowsCount(): Flow<Int>

    /**
     * Episodes the user liked — the episode half of «أعجبني».
     *
     * The library header counted only `user_media` before, so a heart on an episode never moved
     * the number the user was looking at.
     */
    @Query(
        "SELECT COUNT(*) FROM episodes WHERE isLiked = 1 AND (:mediaType IS NULL OR mediaType = :mediaType)",
    )
    fun observeLikedCount(mediaType: String? = null): Flow<Int>

    /**
     * The sealed spine, one row per episode, with the user's mark and the episode's air date.
     *
     * Completion is judged from this in Kotlin ([com.alfifi.tvtracker.core.data.repository]'
     * `completedSeasonsCount`), not by a `HAVING watched = COUNT(*)`: an episode that has not
     * aired yet must not make a season look unfinished, and a row outside the spine must never be
     * hidden from the watched counters (which do not read this query at all). A season is only
     * listed once it is sealed, so an unresolved season contributes nothing.
     */
    @Query(
        """
        SELECT n.showId AS showId, n.mediaType AS mediaType, n.season AS season,
               n.episode AS episode, n.airDate AS airDate,
               CASE WHEN e.isWatched = 1 THEN 1 ELSE 0 END AS isWatched
        FROM episode_numbers AS n
        INNER JOIN season_numbering AS s
            ON s.showId = n.showId AND s.mediaType = n.mediaType AND s.season = n.season
           AND s.sealedAt IS NOT NULL
        LEFT JOIN episodes AS e
            ON e.showId = n.showId AND e.mediaType = n.mediaType
           AND e.season = n.season AND e.episode = n.episode
        WHERE n.season >= 1 AND n.episode >= 1
          AND (:mediaType IS NULL OR n.mediaType = :mediaType)
        """,
    )
    fun observeSealedSpine(mediaType: String? = null): Flow<List<SpineCompletionRow>>

    /** Weekly digest: episodes logged watched since a cutoff. */
    @Query("SELECT COUNT(*) FROM episodes WHERE isWatched = 1 AND watchedAt >= :since")
    suspend fun countWatchedSince(since: Long): Int
}

/** Custom lists + items (mirrors the web's customTabsManager). */
@Suppress("TooManyFunctions") // one accessor per list operation is the Room idiom.
@Dao
interface CustomListDao {

    @Transaction
    @Query("SELECT * FROM custom_lists ORDER BY sortOrder ASC")
    fun observeLists(): Flow<List<CustomListEntity>>

    @Query(
        """
        SELECT l.id AS id, l.name AS name, l.description AS description, l.coverUrl AS coverUrl,
               l.createdAt AS createdAt, l.sortOrder AS sortOrder, l.fieldsConfig AS fieldsConfig,
               (SELECT COUNT(*) FROM custom_list_items i WHERE i.listId = l.id) AS itemCount,
               (SELECT COALESCE(i.customImagePath, i.imagePath) FROM custom_list_items i
                 WHERE i.listId = l.id ORDER BY i.position ASC LIMIT 1) AS coverImagePath,
               (SELECT COALESCE(i.customImagePath, i.imagePath) FROM custom_list_items i
                 WHERE i.listId = l.id AND i.itemKey = l.coverItemKey) AS coverItemPath,
               l.folderId AS folderId, l.viewMode AS viewMode, l.contentType AS contentType,
               l.coverMode AS coverMode, l.coverItemKey AS coverItemKey, l.sourceId AS sourceId,
               l.updatedAt AS updatedAt, l.sortMode AS sortMode, l.typeFilter AS typeFilter
        FROM custom_lists l ORDER BY l.sortOrder ASC
        """
    )
    fun observeSummaries(): Flow<List<CustomListSummary>>

    /**
     * One list, read once, with the very projection [observeSummaries] uses.
     *
     * The hub flow is shared with a one-value replay (د1-3), so a screen that has just written a
     * list's name must be able to ask the table directly instead of reading a replayed value.
     */
    @Query(
        """
        SELECT l.id AS id, l.name AS name, l.description AS description, l.coverUrl AS coverUrl,
               l.createdAt AS createdAt, l.sortOrder AS sortOrder, l.fieldsConfig AS fieldsConfig,
               (SELECT COUNT(*) FROM custom_list_items i WHERE i.listId = l.id) AS itemCount,
               (SELECT COALESCE(i.customImagePath, i.imagePath) FROM custom_list_items i
                 WHERE i.listId = l.id ORDER BY i.position ASC LIMIT 1) AS coverImagePath,
               (SELECT COALESCE(i.customImagePath, i.imagePath) FROM custom_list_items i
                 WHERE i.listId = l.id AND i.itemKey = l.coverItemKey) AS coverItemPath,
               l.folderId AS folderId, l.viewMode AS viewMode, l.contentType AS contentType,
               l.coverMode AS coverMode, l.coverItemKey AS coverItemKey, l.sourceId AS sourceId,
               l.updatedAt AS updatedAt, l.sortMode AS sortMode, l.typeFilter AS typeFilter
        FROM custom_lists l WHERE l.id = :id LIMIT 1
        """
    )
    suspend fun summary(id: Long): CustomListSummary?

    @Query("SELECT * FROM custom_list_items WHERE listId = :listId ORDER BY position ASC")
    fun observeItems(listId: Long): Flow<List<CustomListItemEntity>>

    @Query("SELECT * FROM custom_list_items WHERE listId = :listId ORDER BY position ASC")
    suspend fun itemsOf(listId: Long): List<CustomListItemEntity>

    @Query("SELECT * FROM custom_lists WHERE id = :id LIMIT 1")
    suspend fun get(id: Long): CustomListEntity?

    @Query("SELECT listId FROM custom_list_items WHERE itemKey = :itemKey")
    fun observeListIdsFor(itemKey: String): Flow<List<Long>>

    @Query("SELECT itemKey FROM custom_list_items WHERE listId = :listId")
    suspend fun itemKeysOf(listId: Long): List<String>

    @Query("SELECT COALESCE(MAX(position), -1) FROM custom_list_items WHERE listId = :listId")
    suspend fun maxPosition(listId: Long): Int

    @Query("SELECT * FROM custom_list_items WHERE listId = :listId AND itemKey = :itemKey LIMIT 1")
    suspend fun item(listId: Long, itemKey: String): CustomListItemEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM custom_lists")
    suspend fun maxSortOrder(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM custom_lists WHERE folderId = :folderId")
    suspend fun maxSortOrderInFolder(folderId: Long): Int

    @Query("SELECT * FROM custom_lists WHERE sourceId = :sourceId LIMIT 1")
    suspend fun bySourceId(sourceId: String): CustomListEntity?

    @Upsert
    suspend fun upsertList(entity: CustomListEntity): Long

    @Query(
        "UPDATE custom_lists SET name = :name, description = :description, coverUrl = :coverUrl, " +
            "updatedAt = :updatedAt WHERE id = :id",
    )
    suspend fun updateListFields(id: Long, name: String, description: String?, coverUrl: String?, updatedAt: Long)

    @Query("UPDATE custom_lists SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE custom_lists SET fieldsConfig = :config, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateFieldsConfig(id: Long, config: String?, updatedAt: Long)

    /**
     * Fills a list's description when the row has none.
     *
     * An import adds and never overwrites, so the caller checks the current value first: a
     * description the user edited on this device outranks the one in the file.
     */
    @Query("UPDATE custom_lists SET description = :description, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateDescription(id: Long, description: String?, updatedAt: Long)

    /** View mode, content kind and cover choice — the web's `viewType`/`contentType`/cover knobs. */
    @Query(
        """
        UPDATE custom_lists
        SET viewMode = :viewMode, contentType = :contentType, coverMode = :coverMode,
            coverItemKey = :coverItemKey, updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updatePresentation(
        id: Long,
        viewMode: String,
        contentType: String?,
        coverMode: String,
        coverItemKey: String?,
        updatedAt: Long,
    )

    @Query("UPDATE custom_lists SET folderId = :folderId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?, updatedAt: Long)

    /**
     * The saved view of a list: how its items are ordered and which kind it shows.
     *
     * `updatedAt` is deliberately untouched: sorting or filtering a list is a way of looking at it,
     * not a change to it, and the header's «آخر تحديث» would otherwise move every time the user
     * tries an order.
     */
    @Query(
        """
        UPDATE custom_lists
        SET sortMode = :sortMode, typeFilter = :typeFilter
        WHERE id = :id
        """
    )
    suspend fun updateViewConfig(
        id: Long,
        sortMode: String,
        typeFilter: String,
    )

    @Query("SELECT id FROM custom_lists WHERE folderId = :folderId")
    suspend fun allIdsInFolder(folderId: Long): List<Long>

    @Query("UPDATE custom_lists SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<CustomListItemEntity>)

    /** Import path: keeps rows that already exist (idempotent re-import, no duplicates). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemsIgnoring(items: List<CustomListItemEntity>): List<Long>

    @Upsert
    suspend fun upsertItem(entity: CustomListItemEntity)

    @Query("UPDATE custom_list_items SET position = :position WHERE listId = :listId AND itemKey = :itemKey")
    suspend fun updatePosition(listId: Long, itemKey: String, position: Int)

    @Query("UPDATE custom_list_items SET personalRating = :rating WHERE listId = :listId AND itemKey = :itemKey")
    suspend fun updateItemRating(listId: Long, itemKey: String, rating: Double?)

    /** The whole web personal object in one write (`rating`/`liked`/`review`/`watchedDate`). */
    @Query(
        """
        UPDATE custom_list_items
        SET personalRating = :rating, isLiked = :isLiked, review = :review,
            watchedDate = :watchedDate, reviewed = :reviewed
        WHERE listId = :listId AND itemKey = :itemKey
        """
    )
    suspend fun updateItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    )

    @Query("UPDATE custom_list_items SET customImagePath = :path WHERE listId = :listId AND itemKey = :itemKey")
    suspend fun updateItemImage(listId: Long, itemKey: String, path: String?)

    /** Primary + secondary image, each as a local file path plus the web's raw source value. */
    @Query(
        """
        UPDATE custom_list_items
        SET customImagePath = :primaryPath, customImageSource = :primarySource,
            secondaryImagePath = :secondaryPath, secondaryImageSource = :secondarySource
        WHERE listId = :listId AND itemKey = :itemKey
        """
    )
    suspend fun updateItemImages(
        listId: Long,
        itemKey: String,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    )

    /** One slot only: a failed download of the other slot must never null this one. */
    @Query(
        """
        UPDATE custom_list_items
        SET customImagePath = :path, customImageSource = :source
        WHERE listId = :listId AND itemKey = :itemKey
        """
    )
    suspend fun updateItemPrimaryImage(listId: Long, itemKey: String, path: String?, source: String?)

    @Query(
        """
        UPDATE custom_list_items
        SET secondaryImagePath = :path, secondaryImageSource = :source
        WHERE listId = :listId AND itemKey = :itemKey
        """
    )
    suspend fun updateItemSecondaryImage(listId: Long, itemKey: String, path: String?, source: String?)

    /** Enrichment: fills the captured snapshot of a key that was imported without details. */
    @Query(
        """
        UPDATE custom_list_items
        SET title = :title, subtitle = :subtitle, workTitle = :workTitle,
            imagePath = :imagePath, imageKind = :imageKind, metaJson = :metaJson,
            titleLang = :titleLang
        WHERE listId = :listId AND itemKey = :itemKey
        """
    )
    suspend fun updateItemSnapshot(
        listId: Long,
        itemKey: String,
        title: String,
        subtitle: String?,
        workTitle: String?,
        imagePath: String?,
        imageKind: String,
        metaJson: String?,
        titleLang: String?,
    )

    /**
     * Rows still waiting for a resolution pass: either the title is still the raw key, or the row
     * was resolved before `metaJson` existed and therefore has none of the card's values.
     *
     * The second clause is what lets a list built by an older build gain the web's card content —
     * those rows already had a real title, so the title test alone left them pending forever.
     * A row that was resolved with nothing to keep holds `''`, not NULL, and so is not selected.
     */
    @Query(
        """
        SELECT * FROM custom_list_items
        WHERE listId = :listId AND (
            title = itemKey OR metaJson IS NULL OR titleLang IS NULL OR titleLang != :language
        )
        ORDER BY (title = itemKey) DESC, position ASC LIMIT :limit
        """,
    )
    suspend fun unenrichedItems(
        listId: Long,
        limit: Int,
        language: String,
    ): List<CustomListItemEntity>

    /**
     * Rows that cannot be drawn at all: the title is still the raw key (or empty), so the poster
     * and the name have nothing to show. These are the only rows a user can call «loading»; a row
     * that already has a title is complete on screen and only waits for its extra chips.
     */
    @Query(
        """
        SELECT * FROM custom_list_items
        WHERE listId = :listId AND (title = itemKey OR title = '')
        ORDER BY position ASC LIMIT :limit
        """,
    )
    suspend fun undrawnItems(listId: Long, limit: Int): List<CustomListItemEntity>

    /** How many rows of the list still have nothing to draw (see [undrawnItems]). */
    @Query(
        """
        SELECT COUNT(*) FROM custom_list_items
        WHERE listId = :listId AND (title = itemKey OR title = '')
        """,
    )
    fun observeUndrawnCount(listId: Long): Flow<Int>

    @Query("DELETE FROM custom_lists WHERE id = :id")
    suspend fun deleteList(id: Long)

    @Query("DELETE FROM custom_list_items WHERE listId = :listId")
    suspend fun deleteItemsOfList(listId: Long)

    @Query("DELETE FROM custom_list_items WHERE listId = :listId AND itemKey = :itemKey")
    suspend fun deleteItem(listId: Long, itemKey: String)

    @Query("SELECT COUNT(*) FROM custom_lists")
    fun observeListCount(): Flow<Int>

    /** Largest number of items across all lists (the web's `maxItemsInList`). */
    @Query(
        """
        SELECT COALESCE(MAX(items), 0) FROM (
            SELECT COUNT(*) AS items FROM custom_list_items GROUP BY listId
        )
        """
    )
    fun observeMaxItemsInList(): Flow<Int>
}

/** Favorite people list (الممثلون المفضلون في الويب). */
@Dao
interface FavoritePersonDao {

    @Query("SELECT * FROM favorite_people ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoritePersonEntity>>

    @Query("SELECT * FROM favorite_people WHERE personId = :personId LIMIT 1")
    fun observe(personId: Long): Flow<FavoritePersonEntity?>

    @Upsert
    suspend fun upsert(entity: FavoritePersonEntity)

    @Query("SELECT * FROM favorite_people ORDER BY addedAt DESC")
    suspend fun all(): List<FavoritePersonEntity>

    /** Stores the web's `last_checked_work_ids` array (JSON) after a people check. */
    @Query("UPDATE favorite_people SET lastCheckedWorkIds = :workIds WHERE personId = :personId")
    suspend fun setCheckedWorks(personId: Long, workIds: String)

    @Query("SELECT COUNT(*) FROM favorite_people")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM favorite_people WHERE personId = :personId")
    suspend fun remove(personId: Long)
}

/** Badge unlock ledger. */
@Dao
interface BadgeDao {

    @Query("SELECT * FROM badges ORDER BY unlockedAt DESC")
    fun observeAll(): Flow<List<BadgeEntity>>

    @Query("SELECT COUNT(*) FROM badges")
    fun observeCount(): Flow<Int>

    @Query("SELECT badgeId FROM badges")
    fun observeIds(): Flow<List<String>>

    @Upsert
    suspend fun upsert(entity: BadgeEntity)

    @Query("SELECT * FROM badges WHERE badgeId = :badgeId LIMIT 1")
    suspend fun get(badgeId: String): BadgeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(badges: List<BadgeEntity>)
}

/** Search history, a persistent upgrade of the ephemeral web store. */
@Dao
interface SearchHistoryDao {

    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<SearchHistoryEntity>>

    @Upsert
    suspend fun upsert(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun remove(query: String)
}

/**
 * Folders of the lists hub (the web's `customTabs` rows with `type = 'folder'`). [parentId] makes
 * the tree arbitrarily deep, exactly as the web allows.
 */
@Dao
interface ListFolderDao {

    @Query("SELECT * FROM list_folders ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<ListFolderEntity>>

    @Query("SELECT * FROM list_folders ORDER BY sortOrder ASC")
    suspend fun all(): List<ListFolderEntity>

    @Query("SELECT * FROM list_folders WHERE id = :id LIMIT 1")
    suspend fun get(id: Long): ListFolderEntity?

    @Query("SELECT * FROM list_folders WHERE sourceId = :sourceId LIMIT 1")
    suspend fun bySourceId(sourceId: String): ListFolderEntity?

    @Query("SELECT COUNT(*) FROM list_folders")
    fun observeCount(): Flow<Int>

    @Upsert
    suspend fun upsert(entity: ListFolderEntity): Long

    @Query("UPDATE list_folders SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE list_folders SET parentId = :parentId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun moveTo(id: Long, parentId: Long?, updatedAt: Long)

    @Query("UPDATE list_folders SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int)

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM list_folders WHERE parentId IS NULL")
    suspend fun maxRootSortOrder(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM list_folders WHERE parentId = :parentId")
    suspend fun maxSortOrderIn(parentId: Long): Int

    @Query("DELETE FROM list_folders WHERE id = :id")
    suspend fun delete(id: Long)
}
