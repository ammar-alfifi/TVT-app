package com.ammar.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ammar.tvtracker.core.database.entity.MediaPosterEntity

@Dao
interface MediaPosterDao {
    @Query("SELECT * FROM media_posters WHERE media_type = :mediaType AND media_id = :mediaId AND season_num = -1 AND episode_num = -1 AND poster_type = '' AND actor_id = 0 LIMIT 1")
    suspend fun get(mediaType: String, mediaId: Int): MediaPosterEntity?

    @Query("SELECT * FROM media_posters WHERE media_type = :mediaType AND media_id = :mediaId AND season_num = :seasonNum AND episode_num = :episodeNum AND poster_type = '' AND actor_id = 0 LIMIT 1")
    suspend fun get(mediaType: String, mediaId: Int, seasonNum: Int, episodeNum: Int): MediaPosterEntity?

    @Query("SELECT * FROM media_posters WHERE media_type = :mediaType AND media_id = :mediaId AND season_num = :seasonNum AND episode_num = -1 AND poster_type = '' AND actor_id = 0 LIMIT 1")
    suspend fun getSeasonPoster(mediaType: String, mediaId: Int, seasonNum: Int): MediaPosterEntity?

    @Query("SELECT * FROM media_posters")
    suspend fun getAll(): List<MediaPosterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun set(item: MediaPosterEntity)

    @Query("DELETE FROM media_posters WHERE media_type = :mediaType AND media_id = :mediaId AND season_num = -1 AND episode_num = -1 AND poster_type = '' AND actor_id = 0")
    suspend fun delete(mediaType: String, mediaId: Int)

    @Query("DELETE FROM media_posters WHERE media_type = :mediaType AND media_id = :mediaId AND season_num = :seasonNum AND episode_num = :episodeNum AND poster_type = '' AND actor_id = 0")
    suspend fun delete(mediaType: String, mediaId: Int, seasonNum: Int, episodeNum: Int)
}
