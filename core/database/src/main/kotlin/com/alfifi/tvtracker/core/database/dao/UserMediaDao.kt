package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import kotlinx.coroutines.flow.Flow

/**
 * The columns every library shelf built on top of `user_media` actually reads.
 *
 * The three shelves that join episodes with their show — continue watching, the watch log and the
 * rated-episode list — used to read the whole table (`SELECT *`) three times per write. None of
 * them draws genres, runtime, IMDb votes or the language stamp, so the projection keeps the four
 * streams on one narrow read instead of three wide ones.
 */
data class LibraryShowRow(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val isWatched: Boolean,
    val watchedAt: Long?,
    /** Classification inputs for the anime filter over episode rows (Card 7 follow-up). */
    val genres: String? = null,
    val originCountries: String? = null,
    val originalLanguage: String? = null,
)

/**
 * The columns the local recommendation ranker reads from `user_media`.
 *
 * `recommendations` used to read the whole table on every load of the home rail; the ranker only
 * ever looks at these ten columns, so the projection is the whole query.
 */
data class RecommendationSignalRow(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val genres: String?,
    val releaseDate: String?,
    val runtimeMinutes: Int?,
    val isLiked: Boolean,
    val userRating: Double?,
    val isWatched: Boolean,
    val isInWatchlist: Boolean,
    val updatedAt: Long,
)

/** The columns the web backup writes for one tracked title. */
data class PersonalTitleRow(
    val mediaId: Long,
    val mediaType: String,
    val userRating: Double?,
    val isLiked: Boolean,
    val review: String?,
    val isWatched: Boolean,
    val watchedAt: Long?,
    val isInWatchlist: Boolean,
)

/** One row of the profile card's counters, so they are always read from the same instant. */
data class ProfileCounts(
    val movies: Int,
    val series: Int,
    val episodes: Int,
    val rated: Int,
    val liked: Int,
)

/** Source of truth for the user's tracking decisions (watched/rating/watchlist/like). */
@Suppress("TooManyFunctions") // one accessor per tracking query is the Room idiom.
@Dao
interface UserMediaDao {

    @Query(
        """
        SELECT * FROM user_media
        WHERE mediaType = :mediaType ORDER BY updatedAt DESC
        """
    )
    fun observeByType(mediaType: String): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE isInWatchlist = 1 AND mediaType = :mediaType ORDER BY updatedAt DESC")
    fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE isInWatchlist = 1 ORDER BY updatedAt DESC")
    fun observeWatchlistAll(): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE isWatched = 1 AND mediaType = :mediaType ORDER BY watchedAt DESC")
    fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE isWatched = 1 ORDER BY watchedAt DESC")
    fun observeWatchedAll(): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE userRating IS NOT NULL ORDER BY updatedAt DESC")
    fun observeRated(): Flow<List<UserMediaEntity>>

    @Query("SELECT * FROM user_media WHERE isLiked = 1 ORDER BY updatedAt DESC")
    fun observeLiked(): Flow<List<UserMediaEntity>>

    /** Every tracking row, used by the profile dashboard aggregation (MODIFICATIONS §6). */
    @Query("SELECT * FROM user_media")
    fun observeAllRows(): Flow<List<UserMediaEntity>>

    /**
     * The narrow shelf the three derived library streams share.
     *
     * One query, one emission per write, and every shelf that needs a show's name and art derives
     * from it — instead of each one re-reading `user_media` in full.
     */
    @Query(
        """
        SELECT mediaId, mediaType, title, posterPath, backdropPath, isWatched, watchedAt,
               genres, originCountries, originalLanguage
        FROM user_media
        """
    )
    fun observeShowShelf(): Flow<List<LibraryShowRow>>

    /** The local ranker's input, read once per recommendations load. */
    @Query(
        """
        SELECT mediaId, mediaType, title, genres, releaseDate, runtimeMinutes, isLiked, userRating,
               isWatched, isInWatchlist, updatedAt
        FROM user_media
        """
    )
    suspend fun recommendationSignals(): List<RecommendationSignalRow>

    /**
     * The titles a web backup carries: only rows the user decided something about.
     *
     * Metadata-only rows (a show whose episodes were logged) have no decision and must not turn an
     * otherwise empty backup into a non-empty one — the filter is the same predicate the writer
     * used in Kotlin, moved to the query so the export stops pulling the whole table.
     */
    @Query(
        """
        SELECT mediaId, mediaType, userRating, isLiked, review, isWatched, watchedAt, isInWatchlist
        FROM user_media
        WHERE isWatched = 1 OR isInWatchlist = 1 OR isLiked = 1
           OR userRating IS NOT NULL OR TRIM(COALESCE(review, '')) <> ''
        """
    )
    suspend fun personalTitles(): List<PersonalTitleRow>

    /**
     * Plan-to-watch or watched movies whose release date is known: the movie-release
     * notification source. A watched movie is followed by derivation like every watched
     * title, so its (already past) release primes silently and only a date that moves into
     * the announcement window can ever speak.
     */
    @Query(
        "SELECT * FROM user_media WHERE mediaType = 'movie' AND (isInWatchlist = 1 OR isWatched = 1) " +
            "AND releaseDate IS NOT NULL AND releaseDate != '' ORDER BY updatedAt DESC LIMIT 200",
    )
    suspend fun watchedOrWatchlistMovieReleases(): List<UserMediaEntity>

    @Query("SELECT * FROM user_media WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1")
    suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity?

    @Query(
        """
        SELECT * FROM user_media WHERE mediaId = :mediaId AND mediaType = :mediaType LIMIT 1
        """
    )
    fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?>

    @Upsert
    suspend fun upsert(entity: UserMediaEntity)

    /** Insert without ever overwriting a row a concurrent writer created meanwhile. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNamed(entity: UserMediaEntity): Long

    /**
     * Naming fields only: enrichment must never write the user's own columns back from a
     * snapshot read before its network fetch.
     */
    @Query(
        """
        UPDATE user_media
        SET title = :title,
            posterPath = COALESCE(:posterPath, posterPath),
            backdropPath = COALESCE(:backdropPath, backdropPath),
            releaseDate = COALESCE(:releaseDate, releaseDate),
            runtimeMinutes = COALESCE(:runtimeMinutes, runtimeMinutes),
            genres = COALESCE(:genreIds, genres),
            originCountries = COALESCE(:originCountries, originCountries),
            originalLanguage = COALESCE(:originalLanguage, originalLanguage),
            lang = :lang,
            updatedAt = :updatedAt
        WHERE mediaId = :mediaId AND mediaType = :mediaType
        """
    )
    suspend fun updateShowNaming(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        releaseDate: String?,
        runtimeMinutes: Int?,
        lang: String?,
        updatedAt: Long,
        genreIds: String? = null,
        originCountries: String? = null,
        originalLanguage: String? = null,
    )

    /**
     * Library rows whose stored title/artwork is not in [language] yet — `NULL` marks a row written
     * before the language was recorded, so first run refreshes those too.
     */
    @Query(
        """
        SELECT * FROM user_media
        WHERE lang IS NULL OR lang != :language OR originCountries IS NULL
        ORDER BY updatedAt DESC LIMIT :limit
        """,
    )
    suspend fun staleForLanguage(language: String, limit: Int): List<UserMediaEntity>

    /** Rewrites one row's localized snapshot; the rest of the tracking state is untouched. */
    @Query(
        """
        UPDATE user_media
        SET title = :title, posterPath = :posterPath, backdropPath = :backdropPath,
            releaseDate = COALESCE(:releaseDate, releaseDate),
            runtimeMinutes = COALESCE(:runtimeMinutes, runtimeMinutes),
            genres = COALESCE(:genreIds, genres),
            originCountries = COALESCE(:originCountries, originCountries),
            originalLanguage = COALESCE(:originalLanguage, originalLanguage),
            lang = :language
        WHERE mediaId = :mediaId AND mediaType = :mediaType
        """,
    )
    suspend fun updateLocalized(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        language: String,
        releaseDate: String? = null,
        runtimeMinutes: Int? = null,
        genreIds: String? = null,
        originCountries: String? = null,
        originalLanguage: String? = null,
    )

    @Query("DELETE FROM user_media WHERE mediaId = :mediaId AND mediaType = :mediaType")
    suspend fun delete(mediaId: Long, mediaType: String)

    /** Library counters, optionally narrowed to one media type to match the active kind filter. */
    @Query(
        """
        SELECT COUNT(*) FROM user_media
        WHERE userRating IS NOT NULL AND (:mediaType IS NULL OR mediaType = :mediaType)
        """
    )
    fun observeRatedCount(mediaType: String? = null): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM user_media
        WHERE isInWatchlist = 1 AND (:mediaType IS NULL OR mediaType = :mediaType)
        """
    )
    fun observeWatchlistCount(mediaType: String? = null): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM user_media
        WHERE isWatched = 1 AND (:mediaType IS NULL OR mediaType = :mediaType)
        """
    )
    fun observeWatchedCount(mediaType: String? = null): Flow<Int>

    @Query(
        """
        SELECT COUNT(*) FROM user_media
        WHERE isLiked = 1 AND (:mediaType IS NULL OR mediaType = :mediaType)
        """
    )
    fun observeLikedCount(mediaType: String? = null): Flow<Int>

    @Query("SELECT COUNT(*) FROM user_media WHERE isWatched = 1 AND mediaType = 'movie'")
    fun observeWatchedMovieCount(): Flow<Int>

    /**
     * Watched series, counted with the same definition the profile chip uses: the show's own
     * watched flag **or** any watched episode. The badges next to that chip must agree with it —
     * counting only the flag evaluated «مسلسلات» badges at a number the screen never showed.
     */
    @Query("SELECT COUNT(*) FROM ($WATCHED_SERIES_IDS)")
    fun observeWatchedSeriesCount(): Flow<Int>

    /**
     * Every number the profile card shows, in a single statement.
     *
     * The card used to gather these from independent flows (`watchedTotal`, a union count, an
     * episode count), so one definition could change without the others: the screenshot read
     * «٣٣ عملاً» beside «٢ مسلسلات» because the summary counted rows while the chip counted
     * finished shows. Reading them together makes «الأعمال = الأفلام + المسلسلات» true by
     * construction, whatever the library holds.
     */
    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM user_media
                WHERE isWatched = 1 AND mediaType = 'movie') AS movies,
            (SELECT COUNT(*) FROM ($WATCHED_SERIES_IDS)) AS series,
            (SELECT COUNT(*) FROM episodes WHERE isWatched = 1) AS episodes,
            (SELECT COUNT(*) FROM user_media WHERE userRating IS NOT NULL) AS rated,
            (SELECT COUNT(*) FROM user_media WHERE isLiked = 1) AS liked
        """
    )
    fun observeProfileCounts(): Flow<ProfileCounts>

    /** Ratings at the top of the personal scale (the web's `perfectRatings`). */
    @Query("SELECT COUNT(*) FROM user_media WHERE userRating IS NOT NULL AND userRating >= :scale")
    fun observePerfectRatedCount(scale: Double): Flow<Int>

    /** Ratings at or below one star (the web's `hasLowRating`). */
    @Query(
        """
        SELECT COUNT(*) FROM user_media
        WHERE userRating IS NOT NULL AND userRating > 0 AND userRating <= 1
        """
    )
    fun observeLowRatingCount(): Flow<Int>

    /** Watched movies released before [before] (`yyyy-MM-dd`), for the classics badge. */
    @Query(
        """
        SELECT COUNT(*) FROM user_media
        WHERE isWatched = 1 AND mediaType = 'movie'
        AND releaseDate IS NOT NULL AND releaseDate < :before
        """
    )
    fun observeClassicMovieCount(before: String): Flow<Int>

    @Transaction
    suspend fun toggleWatchlist(entity: UserMediaEntity) {
        // Upsert path managed by upsert(); kept inline for strictness later.
        upsert(entity.copy(isInWatchlist = !entity.isInWatchlist))
    }

    /** Weekly digest: watched movies logged since a cutoff. */
    @Query(
        """
        SELECT COUNT(*) FROM user_media
        WHERE isWatched = 1 AND mediaType = 'movie' AND watchedAt >= :since
        """
    )
    suspend fun countWatchedMoviesSince(since: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReplace(entity: UserMediaEntity)

    companion object {
        /**
         * The single definition of «a watched series» — its own watched flag or any watched
         * episode. Both counters above read it, so the chip and the badge can never disagree.
         */
        const val WATCHED_SERIES_IDS: String =
            "SELECT mediaId AS id FROM user_media WHERE isWatched = 1 AND mediaType = 'tv' " +
                "UNION SELECT showId AS id FROM episodes WHERE isWatched = 1"
    }
}
