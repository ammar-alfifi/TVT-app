package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.database.entity.SmartItemSnapshotEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListResultEntity
import com.alfifi.tvtracker.core.database.entity.SmartListStatsEntity
import kotlinx.coroutines.flow.Flow

/** One result row, projected with fixed aliases so every reader maps the same shape. */
data class SmartListItemRow(
    val mediaType: String,
    val mediaId: Long,
    /** Null when the source row has no title; an episode's 「Episode N」 belongs to the screen. */
    val title: String?,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String?,
    val imdbRating: Double?,
    val userRating: Double?,
    val isWatched: Boolean,
    val isInWatchlist: Boolean,
    val isLiked: Boolean,
    val season: Int? = null,
    val episode: Int? = null,
    val showTitle: String? = null,
    /** The show's media type on an episode row, kept for the full episode identity. */
    val showMediaType: String = "tv",
    /** The note of this list's row, else the library's, else the episode's own. */
    val review: String? = null,
    val reviewed: Boolean = false,
    /** Raw origin countries, comma-separated — carried for the card's anime classification. */
    val originCountries: String? = null,
    /** Raw original language; null when unknown. */
    val originalLanguage: String? = null,
    /** A user-picked image: it belongs to *this* list's row, never to another list's. */
    val customImagePath: String? = null,
    val customImageSource: String? = null,
    val secondaryImagePath: String? = null,
    val secondaryImageSource: String? = null,
    val watchedDate: Long? = null,
    val ratedAt: Long? = null,
    /** When the row joined the list, else the library's `createdAt`, else 0. */
    val addedAt: Long = 0,
    /** Comma-separated TMDB genre ids of the work (or of the episode's show). */
    val genreIds: String? = null,
    val imdbVotes: Int? = null,
    val overview: String? = null,
    val runtimeMinutes: Int? = null,
    val isAdult: Boolean = false,
    /** Explicit `ListItemRef` key for character/person/season rows; null for works/episodes. */
    val itemKey: String? = null,
    /** The character's actor or a person's subtitle; null for works/episodes. */
    val subtitle: String? = null,
    /** The manual row's own image kind (`PROFILE`/`POSTER`); null for works/episodes. */
    val imageKind: String? = null,
    /** The manual row's captured `ListMeta`; null for works/episodes. */
    val metaJson: String? = null,
)

/** How many works match, and the poster of the first one under the list's chosen order. */
data class SmartListPreviewRow(
    val itemCount: Int,
    val coverPath: String?,
)

/**
 * Reads and writes the smart-list tables.
 *
 * The plan is bound here by [SmartListQuery] and run by exactly two readers: the refresh that fills
 * the derived tables, and the editor's preview of a definition that is not saved yet. Every screen
 * read is a plain indexed range over `smart_list_results`.
 */
@Dao
@Suppress("TooManyFunctions") // one method per query, exactly like the database's own accessors.
abstract class SmartListDao {

    /**
     * The plan's rows, read once by the refresh (or by the editor's preview): the only two callers
     * that are allowed to evaluate the plan at all.
     */
    @RawQuery
    abstract suspend fun readPage(query: SupportSQLiteQuery): List<SmartListItemRow>

    /** The count and the cover of a definition that is not saved yet — the editor's live preview. */
    @RawQuery
    abstract suspend fun readPreview(query: SupportSQLiteQuery): SmartListPreviewRow?

    @Query("SELECT * FROM smart_list_definitions WHERE listId = :listId")
    abstract fun observeDefinition(listId: Long): Flow<SmartListDefinitionEntity?>

    @Query("SELECT * FROM smart_list_definitions ORDER BY listId")
    abstract fun observeAllDefinitions(): Flow<List<SmartListDefinitionEntity>>

    @Query("SELECT targetKey FROM smart_list_exclusions WHERE listId = :listId ORDER BY targetKey")
    abstract fun observeTargets(listId: Long): Flow<List<String>>

    /** The full exception rows, including the display snapshot captured when hiding. */
    @Query("SELECT * FROM smart_list_exclusions WHERE listId = :listId ORDER BY targetKey")
    abstract fun observeExclusionRows(listId: Long): Flow<List<SmartListExclusionEntity>>

    @Upsert
    abstract suspend fun upsertDefinition(definition: SmartListDefinitionEntity)

    @Query("DELETE FROM smart_list_definitions WHERE listId = :listId")
    abstract suspend fun deleteDefinition(listId: Long)

    @Upsert
    abstract suspend fun insertException(exclusion: SmartListExclusionEntity)

    @Query("DELETE FROM smart_list_exclusions WHERE listId = :listId")
    abstract suspend fun clearExceptions(listId: Long)

    @Query("DELETE FROM smart_list_exclusions WHERE listId = :listId AND targetKey = :targetKey")
    abstract suspend fun deleteException(listId: Long, targetKey: String)

    /** The row of the list's definition, without collecting a flow: the refresh's own read. */
    @Query("SELECT * FROM smart_list_definitions WHERE listId = :listId")
    abstract suspend fun definition(listId: Long): SmartListDefinitionEntity?

    /** Every list that has a definition; the freshness pass walks these. */
    @Query("SELECT listId FROM smart_list_definitions ORDER BY listId")
    abstract suspend fun definitionIds(): List<Long>

    /**
     * The one-row invalidation signal. It changes inside the writing transaction (see
     * `SmartListDerivedSchema`), so comparing it to a snapshot's stored value is the whole test.
     */
    @Query("SELECT COALESCE((SELECT revision FROM smart_list_meta WHERE id = 1), 0)")
    abstract suspend fun revision(): Long

    /** The same value as a flow: a write re-emits it, so a screen can re-ask for its snapshot. */
    @Query("SELECT COALESCE((SELECT revision FROM smart_list_meta WHERE id = 1), 0)")
    abstract fun observeRevision(): Flow<Long>

    /** The whole answer of one list, in the order its ranks were built from. */
    @Query(
        "SELECT * FROM smart_list_results WHERE listId = :listId " +
            "ORDER BY sortRank ASC LIMIT :limit OFFSET :offset",
    )
    abstract fun observeResults(
        listId: Long,
        limit: Int,
        offset: Int,
    ): Flow<List<SmartListResultEntity>>

    /**
     * The same page, narrowed by the folded query.
     *
     * `searchText` holds the folded title, work title and subtitle, so this is a plain scan of the
     * list's own rows — never a re-evaluation of the plan, and never a window-limited search.
     */
    @Query(
        "SELECT * FROM smart_list_results WHERE listId = :listId " +
            "AND searchText LIKE '%' || :needle || '%' ESCAPE '\\' " +
            "ORDER BY sortRank ASC LIMIT :limit OFFSET :offset",
    )
    abstract fun observeResultsMatching(
        listId: Long,
        needle: String,
        limit: Int,
        offset: Int,
    ): Flow<List<SmartListResultEntity>>

    /** How many rows of the list match the same folded query; the search's honest total. */
    @Query(
        "SELECT COUNT(*) FROM smart_list_results WHERE listId = :listId " +
            "AND searchText LIKE '%' || :needle || '%' ESCAPE '\\'",
    )
    abstract fun observeMatchCount(listId: Long, needle: String): Flow<Int>

    @Query("SELECT * FROM smart_list_stats WHERE listId = :listId")
    abstract fun observeStats(listId: Long): Flow<SmartListStatsEntity?>

    @Query("SELECT * FROM smart_list_stats")
    abstract fun observeAllStats(): Flow<List<SmartListStatsEntity>>

    @Query("SELECT * FROM smart_list_stats WHERE listId = :listId")
    abstract suspend fun stats(listId: Long): SmartListStatsEntity?

    /**
     * The first [limit] rows of the list, inside [window], whose target has no shared snapshot.
     *
     * Only rows the screen is drawing are asked for: an unanswered network must never queue ten
     * thousand titles, and a row outside the window is not on screen to be improved (D-H).
     */
    @Query(
        "SELECT r.* FROM smart_list_results r " +
            "WHERE r.listId = :listId AND r.sortRank < :window " +
            "AND NOT EXISTS (SELECT 1 FROM smart_item_snapshots s WHERE s.targetKey = r.targetKey) " +
            "ORDER BY r.sortRank ASC LIMIT :limit",
    )
    abstract suspend fun rowsWithoutSnapshot(
        listId: Long,
        window: Int,
        limit: Int,
    ): List<SmartListResultEntity>

    /** How many rows inside [window] still wait for their shared snapshot. */
    @Query(
        "SELECT COUNT(*) FROM smart_list_results r WHERE r.listId = :listId " +
            "AND r.sortRank < :window AND NOT EXISTS " +
            "(SELECT 1 FROM smart_item_snapshots s WHERE s.targetKey = r.targetKey)",
    )
    abstract fun observeUnsnapshotted(listId: Long, window: Int): Flow<Int>

    /** Every snapshot, read beside the page: one small table, never a join per row. */
    @Query("SELECT * FROM smart_item_snapshots")
    abstract fun observeSnapshots(): Flow<List<SmartItemSnapshotEntity>>

    @Upsert
    abstract suspend fun upsertSnapshot(snapshot: SmartItemSnapshotEntity)

    @Query("DELETE FROM smart_list_results WHERE listId = :listId")
    abstract suspend fun clearResults(listId: Long)

    @Insert
    abstract suspend fun insertResults(rows: List<SmartListResultEntity>)

    @Upsert
    abstract suspend fun upsertStats(stats: SmartListStatsEntity)

    @Query("DELETE FROM smart_list_stats WHERE listId = :listId")
    abstract suspend fun clearStats(listId: Long)
}
