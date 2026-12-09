package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeRatingEntity
import com.alfifi.tvtracker.core.database.entity.ExternalIdEntity
import com.alfifi.tvtracker.core.database.entity.ImdbRatingEntity

/** IMDb rating cache + the TMDB→IMDb bridge + per-episode ratings (MODIFICATIONS §1). */
@Suppress("TooManyFunctions") // one accessor per cache operation is the Room idiom.
@Dao
interface RatingsDao {

    @Query("SELECT * FROM imdb_ratings WHERE imdbId = :imdbId LIMIT 1")
    suspend fun ratingOf(imdbId: String): ImdbRatingEntity?

    @Query("SELECT * FROM imdb_ratings WHERE imdbId IN (:imdbIds)")
    suspend fun ratingsOf(imdbIds: List<String>): List<ImdbRatingEntity>

    @Upsert
    suspend fun putRatings(entities: List<ImdbRatingEntity>)

    @Query("SELECT * FROM external_ids_cache WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1")
    suspend fun externalIdOf(mediaId: Long, mediaType: String): ExternalIdEntity?

    /**
     * The TMDB→IMDb bridge for a page of titles, in one statement.
     *
     * The person page ranks its credits by IMDb votes; asking per credit was 2×N statements for one
     * page. `mediaId` alone can be shared by a movie and a show, so the caller narrows by type.
     */
    @Query("SELECT * FROM external_ids_cache WHERE mediaId IN (:mediaIds)")
    suspend fun externalIdsOf(mediaIds: List<Long>): List<ExternalIdEntity>

    @Upsert
    suspend fun putExternalId(entity: ExternalIdEntity)

    @Query("SELECT * FROM episode_ratings WHERE showImdbId = :showImdbId AND season = :season")
    suspend fun episodeRatings(showImdbId: String, season: Int): List<EpisodeRatingEntity>

    /**
     * Drops a season's score rows after its numbering changed: they are keyed by number, so the
     * old rows would describe other episodes. Called inside the seal's write transaction.
     */
    @Query("DELETE FROM episode_ratings WHERE showImdbId = :showImdbId AND season = :season")
    suspend fun deleteEpisodeRatings(showImdbId: String, season: Int)

    @Upsert
    suspend fun putEpisodeRatings(entities: List<EpisodeRatingEntity>)

    @Query(
        """
        UPDATE browse_items SET imdbRating = :rating, imdbVotes = :votes, ratingSource = :source
        WHERE label = :label AND mediaId = :mediaId AND mediaType = :mediaType
        """
    )
    suspend fun updateBrowseRating(
        label: String,
        mediaId: Long,
        mediaType: String,
        rating: Double?,
        votes: Int?,
        source: String?,
    )

    @Query("SELECT * FROM browse_items WHERE label = :label ORDER BY orderIndex ASC")
    suspend fun browseItems(label: String): List<BrowseItemEntity>

    @Query(
        """
        UPDATE browse_items SET orderIndex = :orderIndex
        WHERE label = :label AND mediaId = :mediaId AND mediaType = :mediaType
        """
    )
    suspend fun updateBrowseOrder(label: String, mediaId: Long, mediaType: String, orderIndex: Int)

    @Query(
        """
        UPDATE user_media SET imdbRating = :rating, ratingSource = :source
        WHERE mediaId = :mediaId AND mediaType = :mediaType
        """
    )
    suspend fun updateUserMediaRating(mediaId: Long, mediaType: String, rating: Double?, source: String?)
}
