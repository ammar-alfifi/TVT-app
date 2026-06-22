package com.ammar.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ammar.tvtracker.core.database.entity.CustomListEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomListDao {
    @Query("SELECT * FROM custom_lists ORDER BY sortOrder")
    fun getAll(): Flow<List<CustomListEntity>>

    @Query("SELECT * FROM custom_lists WHERE id = :id")
    fun getById(id: String): Flow<CustomListEntity?>

    @Query("SELECT * FROM custom_lists WHERE id = :id")
    suspend fun getByIdOnce(id: String): CustomListEntity?

    @Query("UPDATE custom_lists SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("UPDATE custom_lists SET detailsJson = :detailsJson WHERE id = :id")
    suspend fun updateDetails(id: String, detailsJson: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(list: CustomListEntity)

    @Query("UPDATE custom_lists SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: String, sortOrder: Int)

    @Query("UPDATE custom_lists SET itemsJson = :itemsJson WHERE id = :id")
    suspend fun updateItems(id: String, itemsJson: String)

    @Query("UPDATE custom_lists SET parentId = :folderId WHERE id = :itemId")
    suspend fun updateParentId(itemId: String, folderId: String?)

    @Query("SELECT itemsJson FROM custom_lists WHERE id = :id")
    suspend fun getItemsJson(id: String): String?

    @Query("SELECT COUNT(*) FROM custom_lists WHERE name = :name")
    suspend fun countByName(name: String): Int

    @Query("SELECT COUNT(*) FROM custom_lists WHERE name = :name AND id != :excludeId")
    suspend fun countByNameExcluding(name: String, excludeId: String): Int

    @Query("DELETE FROM custom_lists WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM custom_lists")
    suspend fun deleteAll()
}
