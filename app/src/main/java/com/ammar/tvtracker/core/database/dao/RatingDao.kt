package com.ammar.tvtracker.core.database.dao

import androidx.room.*
import com.ammar.tvtracker.core.database.entity.RatingEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RatingDao {
    @Query("SELECT * FROM ratings ORDER BY created_at DESC")
    fun getAllRatings(): Flow<List<RatingEntity>>

    @Query("SELECT * FROM ratings WHERE media_type = :type ORDER BY created_at DESC")
    fun getRatingsByType(type: String): Flow<List<RatingEntity>>

    @Query("SELECT * FROM ratings WHERE id = :id LIMIT 1")
    suspend fun getRatingById(id: Long): RatingEntity?

    @Query("SELECT * FROM ratings WHERE list_id IS :listId AND media_id = :mediaId AND media_type = :mediaType AND season_num IS :seasonNum AND episode_num IS :episodeNum AND is_movie_char IS :isMovieChar LIMIT 1")
    suspend fun getRating(listId: String?, mediaId: Int, mediaType: String, seasonNum: Int?, episodeNum: Int?, isMovieChar: Boolean?): RatingEntity?

    @Query("SELECT * FROM ratings WHERE list_id IS :listId")
    suspend fun getRatingsByListId(listId: String): List<RatingEntity>

    @Query("SELECT * FROM ratings WHERE list_id IS NULL")
    suspend fun getRatingsWithNullListId(): List<RatingEntity>

    @Query("SELECT * FROM ratings WHERE media_id = :mediaId AND media_type = :mediaType")
    suspend fun getRatingsByMedia(mediaId: Int, mediaType: String): List<RatingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rating: RatingEntity): Long

    @Query("DELETE FROM ratings WHERE list_id IS :listId AND media_id = :mediaId AND media_type = :mediaType AND season_num IS :seasonNum AND episode_num IS :episodeNum AND is_movie_char IS :isMovieChar")
    suspend fun delete(listId: String?, mediaId: Int, mediaType: String, seasonNum: Int?, episodeNum: Int?, isMovieChar: Boolean?)

    @Query("SELECT COUNT(*) FROM ratings")
    fun count(): Flow<Int>

    @Query("SELECT COUNT(*) FROM (SELECT DISTINCT media_id, season_num, episode_num, is_movie_char FROM ratings WHERE media_type = :type AND (is_watched = 1 OR watched_date IS NOT NULL))")
    suspend fun countByType(type: String): Int

    @Query("SELECT COUNT(*) FROM (SELECT DISTINCT media_id, media_type, season_num, episode_num, is_movie_char FROM ratings WHERE is_liked = 1)")
    suspend fun countLiked(): Int

    @Query("SELECT COALESCE(SUM(rating), 0) FROM ratings")
    fun totalStars(): Flow<Int>

    @Query("SELECT COUNT(*) FROM (SELECT media_id, media_type, season_num, episode_num, is_movie_char, MAX(rating) AS r FROM ratings GROUP BY media_id, media_type, season_num, episode_num, is_movie_char HAVING r >= 7)")
    suspend fun countHighRatings(): Int

    @Query("SELECT COUNT(*) FROM (SELECT media_id, media_type, season_num, episode_num, is_movie_char, MAX(rating) AS r FROM ratings GROUP BY media_id, media_type, season_num, episode_num, is_movie_char HAVING r == 10)")
    suspend fun countPerfectRatings(): Int

    @Query("SELECT COUNT(*) FROM (SELECT media_id, media_type, season_num, episode_num, is_movie_char, MAX(rating) AS r FROM ratings GROUP BY media_id, media_type, season_num, episode_num, is_movie_char HAVING r <= 1)")
    suspend fun countLowRatings(): Int
}
