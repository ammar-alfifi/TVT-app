package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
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
)

/** How many works match, and the poster of the first one under the list's chosen order. */
data class SmartListPreviewRow(
    val itemCount: Int,
    val coverPath: String?,
)

/**
 * Reads and writes the smart-list tables.
 *
 * The two raw queries run [SmartListQuery] unchanged: rows, count and cover cannot drift apart
 * because they are built from one plan. Both observe every table that plan reads, so a personal
 * write, an episode progress update or an exception reruns them without a refresh button.
 */
@Dao
abstract class SmartListDao {

    @RawQuery(
        observedEntities = [
            BrowseItemEntity::class,
            UserMediaEntity::class,
            CustomListItemEntity::class,
            EpisodeEntity::class,
            SmartListExclusionEntity::class,
            SmartListDefinitionEntity::class,
        ],
    )
    abstract fun observePage(query: SupportSQLiteQuery): Flow<List<SmartListItemRow>>

    @RawQuery(
        observedEntities = [
            BrowseItemEntity::class,
            UserMediaEntity::class,
            CustomListItemEntity::class,
            EpisodeEntity::class,
            SmartListExclusionEntity::class,
            SmartListDefinitionEntity::class,
        ],
    )
    abstract fun observePreview(query: SupportSQLiteQuery): Flow<SmartListPreviewRow?>

    @Query("SELECT * FROM smart_list_definitions WHERE listId = :listId")
    abstract fun observeDefinition(listId: Long): Flow<SmartListDefinitionEntity?>

    @Query("SELECT * FROM smart_list_definitions ORDER BY listId")
    abstract fun observeAllDefinitions(): Flow<List<SmartListDefinitionEntity>>

    @Query("SELECT targetKey FROM smart_list_exclusions WHERE listId = :listId ORDER BY targetKey")
    abstract fun observeTargets(listId: Long): Flow<List<String>>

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

    @Query(SmartListQuery.REVISION_SQL)
    abstract fun observeCatalogRevision(): Flow<Int>
}
