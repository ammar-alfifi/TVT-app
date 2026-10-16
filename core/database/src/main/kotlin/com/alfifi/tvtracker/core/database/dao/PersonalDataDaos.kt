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
import com.alfifi.tvtracker.core.database.entity.SearchHistoryEntity
import com.alfifi.tvtracker.core.database.entity.SubscriptionEntity
import kotlinx.coroutines.flow.Flow

/** Episodes watched/rated by the user (mirrors watched_tv_* of the web). */
@Dao
interface EpisodeDao {

    @Query(
        """
        SELECT * FROM episodes
        WHERE showId = :showId ORDER BY season, episode
        """
    )
    fun observeForShow(showId: Long): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE isWatched = 1 ORDER BY watchedAt DESC")
    fun observeWatched(): Flow<List<EpisodeEntity>>

    @Query(
        """
        SELECT * FROM episodes
        WHERE showId = :showId AND season = :season AND episode = :episode LIMIT 1
        """
    )
    suspend fun get(showId: Long, season: Int, episode: Int): EpisodeEntity?

    @Upsert
    suspend fun upsertAll(shown: List<EpisodeEntity>)

    @Query("SELECT COUNT(*) FROM episodes WHERE showId = :showId AND isWatched = 1")
    suspend fun countWatched(showId: Long): Int

    /** Watched episodes, optionally narrowed to one media type to match the active kind filter. */
    @Query(
        """
        SELECT COUNT(*) FROM episodes
        WHERE isWatched = 1 AND (:mediaType IS NULL OR mediaType = :mediaType)
        """
    )
    fun observeWatchedCount(mediaType: String? = null): Flow<Int>

    /** Seasons whose every known episode is watched (needs `seasonTotal` from the details screen). */
    @Query(
        """
        SELECT COUNT(*) FROM (
            SELECT showId, season FROM episodes
            WHERE isWatched = 1 AND seasonTotal IS NOT NULL
            AND (:mediaType IS NULL OR mediaType = :mediaType)
            GROUP BY showId, season
            HAVING COUNT(*) >= MAX(seasonTotal)
        )
        """
    )
    fun observeCompletedSeasonsCount(mediaType: String? = null): Flow<Int>

    @Query("DELETE FROM episodes WHERE showId = :showId AND mediaType = :mediaType")
    suspend fun deleteForShow(showId: Long, mediaType: String)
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
               (SELECT COUNT(*) FROM custom_list_items i WHERE i.listId = l.id) AS itemCount
        FROM custom_lists l ORDER BY l.sortOrder ASC
        """
    )
    fun observeSummaries(): Flow<List<CustomListSummary>>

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

    @Upsert
    suspend fun upsertList(entity: CustomListEntity): Long

    @Query("UPDATE custom_lists SET name = :name, description = :description, coverUrl = :coverUrl WHERE id = :id")
    suspend fun updateListFields(id: Long, name: String, description: String?, coverUrl: String?)

    @Query("UPDATE custom_lists SET fieldsConfig = :config WHERE id = :id")
    suspend fun updateFieldsConfig(id: Long, config: String?)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<CustomListItemEntity>)

    @Upsert
    suspend fun upsertItem(entity: CustomListItemEntity)

    @Query("UPDATE custom_list_items SET position = :position WHERE listId = :listId AND itemKey = :itemKey")
    suspend fun updatePosition(listId: Long, itemKey: String, position: Int)

    @Query("UPDATE custom_list_items SET personalRating = :rating WHERE listId = :listId AND itemKey = :itemKey")
    suspend fun updateItemRating(listId: Long, itemKey: String, rating: Double?)

    @Query("UPDATE custom_list_items SET customImagePath = :path WHERE listId = :listId AND itemKey = :itemKey")
    suspend fun updateItemImage(listId: Long, itemKey: String, path: String?)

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

/** Notification subscriptions manager data (subscribes the checker). */
@Dao
interface SubscriptionDao {

    @Query("SELECT * FROM subscriptions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions")
    suspend fun all(): List<SubscriptionEntity>

    @Query("SELECT COUNT(*) FROM subscriptions")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM subscriptions WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1")
    suspend fun get(mediaId: Long, mediaType: String): SubscriptionEntity?

    /** Subscription state of one title, for the details-screen bell. */
    @Query("SELECT * FROM subscriptions WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1")
    fun observeForMedia(mediaId: Long, mediaType: String): Flow<SubscriptionEntity?>

    @Upsert
    suspend fun upsert(entity: SubscriptionEntity)

    @Query("DELETE FROM subscriptions WHERE mediaId = :mediaId AND mediaType = :mediaType")
    suspend fun remove(mediaId: Long, mediaType: String)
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
