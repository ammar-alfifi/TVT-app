package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.alfifi.tvtracker.core.database.entity.CustomListExclusionEntity
import kotlinx.coroutines.flow.Flow

/**
 * The works a smart list must not show.
 *
 * The rows are read by [com.alfifi.tvtracker.core.database.dao.SmartListSql] itself (a `NOT EXISTS`
 * clause), never joined in Kotlin: hiding a work has to change the list's count and its cover in
 * the same statement that builds the rows, or the header would contradict the grid.
 */
@Dao
interface CustomListExclusionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: CustomListExclusionEntity)

    @Query(
        "DELETE FROM custom_list_exclusions " +
            "WHERE listId = :listId AND mediaType = :mediaType AND mediaId = :mediaId",
    )
    suspend fun delete(listId: Long, mediaType: String, mediaId: Long)

    @Query("DELETE FROM custom_list_exclusions WHERE listId = :listId")
    suspend fun clear(listId: Long)

    /** How many works the list holds back — the number behind «استعادة المخفي». */
    @Query("SELECT COUNT(*) FROM custom_list_exclusions WHERE listId = :listId")
    fun observeCount(listId: Long): Flow<Int>
}
