package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.EpisodeNumberEntity
import com.alfifi.tvtracker.core.database.entity.SeasonNumberingEntity
import kotlinx.coroutines.flow.Flow

/**
 * The season numbering spine: the episode numbers of a season and the seal that says where they
 * came from.
 *
 * A DAO of its own rather than more queries on [EpisodeDao]: the spine is a different fact from the
 * user's marks, and every fake of the episode DAO in the test suite would otherwise have to grow
 * methods it never answers.
 *
 * Nothing here counts anything the user did — a counter belongs to the DAO that owns the marks.
 */
@Dao
interface SeasonNumberingDao {

    /** The season's seal, or null while the season has never been resolved. */
    @Query(
        """
        SELECT * FROM season_numbering
        WHERE showId = :showId AND mediaType = :mediaType AND season = :season LIMIT 1
        """
    )
    suspend fun seal(showId: Long, mediaType: String, season: Int): SeasonNumberingEntity?

    /** The series' regular-season seals, observed so details counts update when one lands. */
    @Query(
        """
        SELECT * FROM season_numbering
        WHERE showId = :showId AND mediaType = :mediaType AND season >= 1
        ORDER BY season ASC
        """
    )
    fun observeSeals(showId: Long, mediaType: String): Flow<List<SeasonNumberingEntity>>

    /** Writes the season's seal; a season has exactly one, so a re-resolve replaces it. */
    @Upsert
    suspend fun upsertSeal(entity: SeasonNumberingEntity)

    /** The season's spine, ascending — the numbers themselves, nothing else. */
    @Query(
        """
        SELECT * FROM episode_numbers
        WHERE showId = :showId AND mediaType = :mediaType AND season = :season
        ORDER BY episode ASC
        """
    )
    suspend fun numbers(showId: Long, mediaType: String, season: Int): List<EpisodeNumberEntity>

    /**
     * Replaces a season's spine wholesale: a re-resolve must never leave a stale number behind,
     * because every counter reads membership here rather than a range.
     */
    @Query(
        """
        DELETE FROM episode_numbers
        WHERE showId = :showId AND mediaType = :mediaType AND season = :season
        """
    )
    suspend fun deleteNumbers(showId: Long, mediaType: String, season: Int)

    /** Writes the season's spine in one batch; the composite key makes a repeat a no-op. */
    @Upsert
    suspend fun upsertNumbers(rows: List<EpisodeNumberEntity>)
}
