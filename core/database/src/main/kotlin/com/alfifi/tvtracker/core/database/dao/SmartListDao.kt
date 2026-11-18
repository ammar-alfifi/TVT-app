package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import kotlinx.coroutines.flow.Flow

/**
 * A work the smart list shows: one row of the catalog, merged with the user's own state.
 *
 * Every column is projected with a fixed name so the SQL stays a single statement and the caller
 * maps it into a `ListItem` without a second query.
 */
data class SmartListItemRow(
    val mediaType: String,
    val mediaId: Long,
    val title: String,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String?,
    val imdbRating: Double?,
    val userRating: Double?,
    val isWatched: Boolean,
    val isInWatchlist: Boolean,
    val isLiked: Boolean,
)

/** How many works a rule set matches, and the poster of its first one — the hub tile's facts. */
data class SmartListPreviewRow(
    val itemCount: Int,
    val coverPath: String?,
)

/**
 * The rule set of one read, with every value already bound: a null field means "this rule is off".
 *
 * [hideAdult] is a setting, not a rule the user picks per list, so it travels with the query rather
 * than with the list's stored JSON. [excludedListId] is the list being read: the works the user
 * pushed out of it are not part of its rows, its count or its cover.
 */
data class SmartListQueryParams(
    val mediaType: String? = null,
    val hideAdult: Boolean = true,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val minImdb: Double? = null,
    val minUserRating: Double? = null,
    val status: Int = 0,
    val excludedListId: Long? = null,
)

/**
 * The rule engine of the smart lists: one query per read, evaluated over the catalog the app
 * already holds (`browse_items`, every feed label) merged with the user's own `user_media` rows.
 *
 * The SQL lives here, not in an annotation, for one reason: the match query, its preview (count +
 * first poster) and any future read must mean exactly the same thing, so they are built from one
 * body instead of three copies of it.
 *
 * Semantics, deliberately kept in SQL so a list of thousands costs no Kotlin objects:
 * - the union is de-duplicated by `(mediaType, mediaId)`; SQLite's single-`MAX()` rule makes every
 *   bare column come from the row with the newest stamp (`fetchedAt` for the cache, `updatedAt`
 *   for the library), so the freshest snapshot wins and the user's row wins over a stale cache row;
 * - a null parameter means "this condition is off";
 * - `status`: 0 = every work (default), 1 = not watched (a `LEFT JOIN` that also covers works
 *   with no library row at all), 2 = watched, 3 = watchlist, 4 = liked;
 * - a missing release date fails a year rule, a missing IMDb score fails an IMDb floor — the rule
 *   is never satisfied by an unknown value;
 * - a work the user hid from this list fails the match, so the count and the cover tell the same
 *   story as the rows;
 * - the order is total and deterministic: score, then year, then id.
 */
object SmartListSql {

    private const val COLUMNS = """
        c.mediaType AS mediaType, c.mediaId AS mediaId, c.title AS title,
        c.posterPath AS posterPath, c.backdropPath AS backdropPath,
        c.releaseDate AS releaseDate, c.imdbRating AS imdbRating,
        um.userRating AS userRating,
        COALESCE(um.isWatched, 0) AS isWatched,
        COALESCE(um.isInWatchlist, 0) AS isInWatchlist,
        COALESCE(um.isLiked, 0) AS isLiked
    """

    private const val FROM = """
        FROM (
            SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate, imdbRating,
                   isAdult, MAX(stamp) AS stamp
            FROM (
                SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate,
                       imdbRating, isAdult, fetchedAt AS stamp
                FROM browse_items
                WHERE mediaType IN ('movie', 'tv')
                UNION ALL
                SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate,
                       imdbRating, isAdult, updatedAt AS stamp
                FROM user_media
            )
            GROUP BY mediaType, mediaId
        ) AS c
        LEFT JOIN user_media AS um
               ON um.mediaType = c.mediaType AND um.mediaId = c.mediaId
    """

    private const val ORDER = """
        ORDER BY (c.imdbRating IS NULL), c.imdbRating DESC,
                 (CASE WHEN length(c.releaseDate) >= 4
                       THEN CAST(substr(c.releaseDate, 1, 4) AS INTEGER) END) DESC,
                 c.mediaId ASC
    """

    /**
     * The hub's invalidation signal. It must read every table the match query reads: a rule can
     * depend on a watched episode or on a work hidden from this list, and neither of those writes
     * changes the number of catalog or library rows. Leaving either table out kept the tile's count
     * and cover showing the pre-write answer.
     */
    const val REVISION_SQL =
        "SELECT (SELECT COUNT(*) FROM browse_items) + (SELECT COUNT(*) FROM user_media) + " +
            "(SELECT COUNT(*) FROM episodes) + (SELECT COUNT(*) FROM custom_list_exclusions)"

    /** The rule set of a smart list, bound and ready to run. */
    fun matches(params: SmartListQueryParams): SupportSQLiteQuery {
        val (where, args) = filter(params)
        return SimpleSQLiteQuery("SELECT $COLUMNS $FROM WHERE $where $ORDER", args.toTypedArray())
    }

    /**
     * The hub tile's facts in one statement: how many works match, and the poster the tile paints.
     *
     * The cover is the poster of the first match under the list's own order, so a smart list wears
     * the artwork of the best work it holds instead of a placeholder.
     */
    fun preview(params: SmartListQueryParams): SupportSQLiteQuery {
        val (where, args) = filter(params)
        val matched = "SELECT $COLUMNS $FROM WHERE $where"
        val sql = """
            SELECT (SELECT COUNT(*) FROM ($matched)) AS itemCount,
                   (SELECT posterPath FROM ($matched $ORDER) LIMIT 1) AS coverPath
        """
        // The rule values appear once per copy of the match query above.
        return SimpleSQLiteQuery(sql, (args + args).toTypedArray())
    }

    /**
     * The `WHERE` clause plus its bound values, in the same order.
     *
     * Values are bound as `Long`/`Double`/`String` on purpose: `SimpleSQLiteQuery` hands them to
     * `SQLiteProgram`, whose boxing of `Int`/`Boolean` is not uniform across Android releases.
     */
    private fun filter(params: SmartListQueryParams): Pair<String, List<Any>> {
        val conditions = mutableListOf<String>()
        val args = mutableListOf<Any>()

        params.mediaType?.let {
            conditions += "c.mediaType = ?"
            args += it
        }
        if (params.hideAdult) conditions += "c.isAdult = 0"
        params.yearFrom?.let {
            conditions += "length(c.releaseDate) >= 4 AND " +
                "CAST(substr(c.releaseDate, 1, 4) AS INTEGER) >= ?"
            args += it.toLong()
        }
        params.yearTo?.let {
            conditions += "length(c.releaseDate) >= 4 AND " +
                "CAST(substr(c.releaseDate, 1, 4) AS INTEGER) <= ?"
            args += it.toLong()
        }
        params.minImdb?.let {
            conditions += "c.imdbRating IS NOT NULL AND c.imdbRating >= ?"
            args += it
        }
        params.minUserRating?.let {
            conditions += "um.userRating IS NOT NULL AND um.userRating >= ?"
            args += it
        }
        statusCondition(params.status)?.let(conditions::add)
        params.excludedListId?.let { listId ->
            conditions += "NOT EXISTS (SELECT 1 FROM custom_list_exclusions AS x " +
                "WHERE x.listId = ? AND x.mediaType = c.mediaType AND x.mediaId = c.mediaId)"
            args += listId
        }

        // A rule set with everything off still needs a clause: `WHERE 1 = 1` keeps the SQL valid.
        return (conditions.ifEmpty { listOf("1 = 1") }.joinToString(" AND ")) to args
    }

    private const val WATCHED_EPISODE_SQL =
        "EXISTS (SELECT 1 FROM episodes AS e WHERE e.showId = c.mediaId " +
            "AND e.mediaType = c.mediaType AND e.isWatched = 1)"

    private const val NOT_WATCHED_EPISODE_SQL =
        "NOT EXISTS (SELECT 1 FROM episodes AS e WHERE e.showId = c.mediaId " +
            "AND e.mediaType = c.mediaType AND e.isWatched = 1)"

    /**
     * Personal status. A series counts as watched when its episodes say so, not only its own row:
     * a show ticked episode by episode has no series-level flag, so it appeared under «لم أشاهدها»
     * while every counter in the app called it watched.
     */
    private fun statusCondition(status: Int): String? = when (status) {
        1 -> "$NOT_WATCHED_EPISODE_SQL AND COALESCE(um.isWatched, 0) = 0"
        2 -> "(um.isWatched = 1 OR $WATCHED_EPISODE_SQL)"
        3 -> "um.isInWatchlist = 1"
        4 -> "um.isLiked = 1"
        else -> null
    }
}

/**
 * The smart lists' reads.
 *
 * Both queries are raw: [SmartListSql] owns the only copy of the matching SQL, and these two
 * methods only run it. Both are invalidated by any write to the catalog, the library, the episodes
 * or a list's exclusions, which is what keeps a list current without a refresh button.
 */
@Dao
abstract class SmartListDao {

    @RawQuery(
        observedEntities = [
            BrowseItemEntity::class,
            UserMediaEntity::class,
            EpisodeEntity::class,
            CustomListExclusionEntity::class,
        ],
    )
    abstract fun observeMatches(query: SupportSQLiteQuery): Flow<List<SmartListItemRow>>

    @RawQuery
    abstract suspend fun preview(query: SupportSQLiteQuery): SmartListPreviewRow?

    /** The smart list's works, with the rule set bound by [SmartListSql]. */
    open fun observeMatches(params: SmartListQueryParams): Flow<List<SmartListItemRow>> =
        observeMatches(SmartListSql.matches(params))

    /** The hub tile's count and cover for [params]. */
    open suspend fun preview(params: SmartListQueryParams): SmartListPreviewRow? =
        preview(SmartListSql.preview(params))

    /**
     * A value that changes whenever any table the match query reads is written, used to re-run the
     * previews of every smart list on the hub.
     *
     * The four counts exist only to make Room watch `browse_items`, `user_media`, `episodes` and
     * `custom_list_exclusions`; the number itself is never shown. A watched episode or a hidden
     * work leaves the first two counts untouched, so watching only those two tables here made the
     * hub's count and cover stale until some unrelated write happened.
     */
    @Query(SmartListSql.REVISION_SQL)
    abstract fun observeCatalogRevision(): Flow<Int>
}
