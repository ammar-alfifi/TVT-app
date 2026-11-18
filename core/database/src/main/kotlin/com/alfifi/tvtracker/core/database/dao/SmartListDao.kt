package com.alfifi.tvtracker.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.SmartListRules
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
    /** Non-null only for an episode row; identity is the (show, season, episode) triple. */
    val season: Int? = null,
    val episode: Int? = null,
    /** The series an episode belongs to, drawn as the row's work title. */
    val showTitle: String? = null,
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

    /** Every snapshot a work can come from, before de-duplication. */
    private const val CATALOG_SOURCES = """
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate,
               imdbRating, isAdult, NULL AS userRating, fetchedAt AS stamp
        FROM browse_items
        WHERE mediaType IN ('movie', 'tv')
        UNION ALL
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate,
               imdbRating, isAdult, userRating, updatedAt AS stamp
        FROM user_media
        UNION ALL
        -- A work the user only added to one of their own lists still belongs to "all works".
        -- Its key is "movie:<id>" / "tv:<id>"; seasons and episodes are excluded by itemType.
        -- The negative stamp makes this branch a fallback: cached or personal metadata, when
        -- present, always wins and keeps its year, score and adult flag.
        SELECT itemType AS mediaType,
               CAST(substr(itemKey, instr(itemKey, ':') + 1) AS INTEGER) AS mediaId,
               title, imagePath AS posterPath, NULL AS backdropPath,
               NULL AS releaseDate, NULL AS imdbRating, 0 AS isAdult, personalRating, -1 AS stamp
        FROM custom_list_items
        WHERE itemType IN ('movie', 'tv')
    """

    /** The freshest snapshot of every catalog work, de-duplicated by (kind, id). */
    private const val CATALOG = """
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate, imdbRating,
               isAdult, MAX(stamp) AS stamp
        FROM ($CATALOG_SOURCES)
        GROUP BY mediaType, mediaId
    """

    /**
     * The best known public metadata of each work, merged across every source.
     *
     * [CATALOG] must pick one whole row per work to keep a snapshot coherent, so a fresh browse row
     * with no score hides the score the library already holds — and a "IMDb ≥ 8" rule silently
     * drops that work. These per-field maxima fill only the gaps: a score and a year survive even
     * when the winning snapshot does not carry them.
     */
    private const val CATALOG_META = """
        SELECT mediaType, mediaId,
               MAX(imdbRating) AS imdbRating,
               MAX(releaseDate) AS releaseDate,
               MAX(isAdult) AS isAdult,
               MAX(userRating) AS userRating
        FROM ($CATALOG_SOURCES)
        GROUP BY mediaType, mediaId
    """

    /** The effective values used by the columns, the rules and the order — never three copies. */
    private const val RATING = "COALESCE(c.imdbRating, m.imdbRating)"
    private const val YEAR = "COALESCE(c.releaseDate, m.releaseDate)"
    private const val MY_RATING = "COALESCE(um.userRating, m.userRating)"

    private const val WORK_COLUMNS = """
        c.mediaType AS mediaType, c.mediaId AS mediaId, c.title AS title,
        c.posterPath AS posterPath, c.backdropPath AS backdropPath,
        $YEAR AS releaseDate, $RATING AS imdbRating,
        $MY_RATING AS userRating,
        COALESCE(um.isWatched, 0) AS isWatched,
        COALESCE(um.isInWatchlist, 0) AS isInWatchlist,
        COALESCE(um.isLiked, 0) AS isLiked,
        NULL AS season, NULL AS episode, NULL AS showTitle
    """

    private const val WORK_FROM = """
        FROM ($CATALOG) AS c
        LEFT JOIN ($CATALOG_META) AS m
               ON m.mediaType = c.mediaType AND m.mediaId = c.mediaId
        LEFT JOIN user_media AS um
               ON um.mediaType = c.mediaType AND um.mediaId = c.mediaId
    """

    private const val WORK_ORDER = """
        ORDER BY ($RATING IS NULL), $RATING DESC,
                 (CASE WHEN length($YEAR) >= 4
                       THEN CAST(substr($YEAR, 1, 4) AS INTEGER) END) DESC,
                 c.mediaId ASC
    """

    /**
     * Episodes are their own source: the `episodes` table is the only place that knows which ones
     * the user tracks, and its identity is (show, season, number), never TMDB's re-numberable id.
     * Show metadata is joined in for the year, the adult filter and the work title; an episode has
     * no watchlist row and no per-episode IMDb score in the local store.
     */
    private const val EPISODE_FROM = """
        FROM (
            SELECT 'episode' AS mediaType, e.showId AS mediaId,
                   COALESCE(NULLIF(e.title, ''), 'الحلقة ' || e.episode) AS title,
                   e.stillPath AS posterPath, e.stillPath AS backdropPath,
                   COALESCE(s.releaseDate, sm.releaseDate) AS releaseDate, NULL AS imdbRating,
                   e.userRating AS userRating, e.isWatched AS isWatched,
                   0 AS isInWatchlist, e.isLiked AS isLiked,
                   MAX(COALESCE(s.isAdult, 0), COALESCE(sm.isAdult, 0)) AS isAdult,
                   e.season AS season, e.episode AS episode, s.title AS showTitle
            FROM episodes AS e
            LEFT JOIN ($CATALOG) AS s
                   ON s.mediaType = 'tv' AND s.mediaId = e.showId
            LEFT JOIN ($CATALOG_META) AS sm
                   ON sm.mediaType = 'tv' AND sm.mediaId = e.showId
        ) AS c
    """

    private const val EPISODE_COLUMNS = """
        c.mediaType AS mediaType, c.mediaId AS mediaId, c.title AS title,
        c.posterPath AS posterPath, c.backdropPath AS backdropPath,
        c.releaseDate AS releaseDate, c.imdbRating AS imdbRating,
        c.userRating AS userRating, c.isWatched AS isWatched,
        c.isInWatchlist AS isInWatchlist, c.isLiked AS isLiked,
        c.season AS season, c.episode AS episode, c.showTitle AS showTitle
    """

    /** Episodes read as a watch log: grouped by series, then in broadcast order. */
    private const val EPISODE_ORDER = """
        ORDER BY (c.showTitle IS NULL), c.showTitle COLLATE NOCASE,
                 c.season, c.episode, c.mediaId
    """

    /**
     * The hub's invalidation signal. It must read every table the match query reads: a rule can
     * depend on a watched episode or on a work hidden from this list, and neither of those writes
     * changes the number of catalog or library rows. Leaving either table out kept the tile's count
     * and cover showing the pre-write answer.
     */
    const val REVISION_SQL =
        "SELECT (SELECT COUNT(*) FROM browse_items) + (SELECT COUNT(*) FROM user_media) + " +
            "(SELECT COUNT(*) FROM episodes) + (SELECT COUNT(*) FROM custom_list_items) + " +
            "(SELECT COUNT(*) FROM custom_list_exclusions)"

    /** The rule set of a smart list, bound and ready to run. */
    fun matches(params: SmartListQueryParams): SupportSQLiteQuery {
        val piece = pieceFor(params)
        return SimpleSQLiteQuery(
            "SELECT ${piece.columns} ${piece.source} WHERE ${piece.where} ${piece.order}",
            piece.args.toTypedArray(),
        )
    }

    /**
     * The hub tile's facts in one statement: how many works match, and the poster the tile paints.
     *
     * The cover is the poster of the first match under the list's own order, so a smart list wears
     * the artwork of the best work it holds instead of a placeholder.
     */
    fun preview(params: SmartListQueryParams): SupportSQLiteQuery {
        val piece = pieceFor(params)
        val matched = "SELECT ${piece.columns} ${piece.source} WHERE ${piece.where}"
        val sql = """
            SELECT (SELECT COUNT(*) FROM ($matched)) AS itemCount,
                   (SELECT posterPath FROM ($matched ${piece.order}) LIMIT 1) AS coverPath
        """
        // The rule values appear once per copy of the match query above.
        return SimpleSQLiteQuery(sql, (piece.args + piece.args).toTypedArray())
    }

    /** One compiled shape: the works query and the episodes query share only the rule binder. */
    private data class QueryPiece(
        val columns: String,
        val source: String,
        val where: String,
        val order: String,
        val args: List<Any>,
    )

    private fun pieceFor(params: SmartListQueryParams): QueryPiece {
        val episodes = params.mediaType == SmartListRules.MEDIA_TYPE_EPISODE
        val (where, args) = filter(params, episodes)
        return QueryPiece(
            columns = if (episodes) EPISODE_COLUMNS else WORK_COLUMNS,
            source = if (episodes) EPISODE_FROM else WORK_FROM,
            where = where,
            order = if (episodes) EPISODE_ORDER else WORK_ORDER,
            args = args,
        )
    }

    /**
     * The `WHERE` clause plus its bound values, in the same order.
     *
     * Values are bound as `Long`/`Double`/`String` on purpose: `SimpleSQLiteQuery` hands them to
     * `SQLiteProgram`, whose boxing of `Int`/`Boolean` is not uniform across Android releases.
     */
    private fun filter(params: SmartListQueryParams, episodes: Boolean): Pair<String, List<Any>> {
        // The episode source already merged its show's year inside the derived table; it has no
        // `m` join and never carries a public score, so it must use its own column names here.
        val rating = if (episodes) "c.imdbRating" else RATING
        val year = if (episodes) "c.releaseDate" else YEAR
        val conditions = mutableListOf<String>()
        val args = mutableListOf<Any>()

        params.mediaType?.let {
            conditions += "c.mediaType = ?"
            args += it
        }
        if (params.hideAdult) {
            conditions += if (episodes) {
                "c.isAdult = 0"
            } else {
                "c.isAdult = 0 AND COALESCE(m.isAdult, 0) = 0"
            }
        }
        params.yearFrom?.let {
            conditions += "length($year) >= 4 AND " +
                "CAST(substr($year, 1, 4) AS INTEGER) >= ?"
            args += it.toLong()
        }
        params.yearTo?.let {
            conditions += "length($year) >= 4 AND " +
                "CAST(substr($year, 1, 4) AS INTEGER) <= ?"
            args += it.toLong()
        }
        params.minImdb?.let {
            conditions += "$rating IS NOT NULL AND $rating >= ?"
            args += it
        }
        params.minUserRating?.let {
            conditions += if (episodes) {
                "c.userRating IS NOT NULL AND c.userRating >= ?"
            } else {
                "$MY_RATING IS NOT NULL AND $MY_RATING >= ?"
            }
            args += it
        }
        if (episodes) {
            episodeStatusCondition(params.status)?.let(conditions::add)
        } else {
            statusCondition(params.status)?.let(conditions::add)
            // An exclusion is keyed by (work kind, work id). An episode has no such key: hiding one
            // by its show's id would push out every episode of the series, so episode lists have no
            // hide action and no exclusion clause.
            params.excludedListId?.let { listId ->
                conditions += "NOT EXISTS (SELECT 1 FROM custom_list_exclusions AS x " +
                    "WHERE x.listId = ? AND x.mediaType = c.mediaType AND x.mediaId = c.mediaId)"
                args += listId
            }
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

    /** An episode's own state is already a column of the source; there is no show-level flag. */
    private fun episodeStatusCondition(status: Int): String? = when (status) {
        1 -> "c.isWatched = 0"
        2 -> "c.isWatched = 1"
        3 -> "1 = 0" // an episode can never be on the works watchlist
        4 -> "c.isLiked = 1"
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
            CustomListItemEntity::class,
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
