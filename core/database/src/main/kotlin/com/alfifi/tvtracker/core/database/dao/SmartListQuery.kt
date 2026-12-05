package com.alfifi.tvtracker.core.database.dao

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort

/**
 * The one query plan behind every smart-list read: rows, count, cover and the editor's preview.
 *
 * [CATALOG] is a canonical projection over every local source of a work. Every non-grouped column
 * is an explicit aggregate, so a partial row from a newer feed cannot erase a known year or score,
 * and no bare column depends on an unspecified `GROUP BY` row. Personal decisions come from the
 * authoritative library row first and a manual-list row only as a fallback.
 *
 * The plan is built here, with every value bound; no caller assembles a condition of its own.
 */
object SmartListQuery {

    /** Every local source of a work, with an explicit rank for deterministic snapshot selection. */
    private const val SOURCES = """
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate, imdbRating,
               NULL AS userRating, isAdult, fetchedAt AS stamp, 1 AS sourceRank
        FROM browse_items WHERE mediaType IN ('movie', 'tv')
        UNION ALL
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate, imdbRating,
               userRating, isAdult, updatedAt AS stamp, 0 AS sourceRank
        FROM user_media
        UNION ALL
        SELECT itemType AS mediaType,
               CAST(substr(itemKey, instr(itemKey, ':') + 1) AS INTEGER) AS mediaId,
               title, imagePath AS posterPath, NULL AS backdropPath,
               NULL AS releaseDate, NULL AS imdbRating, personalRating, 0 AS isAdult,
               -1 AS stamp, 2 AS sourceRank
        FROM custom_list_items WHERE itemType IN ('movie', 'tv')
    """

    /** One deterministic row per work; every aggregate names its column explicitly. */
    private const val CATALOG = """
        SELECT mediaType, mediaId,
               MAX(CASE WHEN sourceRank = 0 THEN title END) AS personalTitle,
               MAX(CASE WHEN sourceRank = 1 THEN title END) AS browseTitle,
               MAX(CASE WHEN sourceRank = 2 THEN title END) AS listTitle,
               MAX(posterPath) AS posterPath,
               MAX(backdropPath) AS backdropPath,
               MAX(releaseDate) AS releaseDate,
               MAX(imdbRating) AS imdbRating,
               MAX(isAdult) AS isAdult
        FROM ($SOURCES) GROUP BY mediaType, mediaId
    """

    private const val WORK_TITLE =
        "COALESCE(NULLIF(m.personalTitle, ''), NULLIF(m.browseTitle, ''), NULLIF(m.listTitle, ''))"

    private const val WORK_POSTER = """
        COALESCE((SELECT um2.posterPath FROM user_media um2
                  WHERE um2.mediaType = m.mediaType AND um2.mediaId = m.mediaId
                    AND um2.posterPath IS NOT NULL),
                 m.posterPath)
    """

    private const val WORK_MY_RATING = """
        COALESCE(um.userRating,
                 (SELECT MAX(i.personalRating) FROM custom_list_items i
                  WHERE i.itemType = m.mediaType
                    AND i.itemKey = m.mediaType || ':' || m.mediaId))
    """

    private const val WORK_LIKED = """
        COALESCE(um.isLiked,
                 (SELECT MAX(i.isLiked) FROM custom_list_items i
                  WHERE i.itemType = m.mediaType
                    AND i.itemKey = m.mediaType || ':' || m.mediaId), 0)
    """

    private const val WORK_KEY = "m.mediaType || ':' || m.mediaId"

    private const val WORK_COLUMNS = """
        m.mediaType AS mediaType, m.mediaId AS mediaId,
        $WORK_TITLE AS title, $WORK_POSTER AS posterPath, m.backdropPath AS backdropPath,
        m.releaseDate AS releaseDate, m.imdbRating AS imdbRating,
        $WORK_MY_RATING AS userRating,
        COALESCE(um.isWatched, 0) AS isWatched,
        COALESCE(um.isInWatchlist, 0) AS isInWatchlist,
        $WORK_LIKED AS isLiked,
        NULL AS season, NULL AS episode, NULL AS showTitle, 'tv' AS showMediaType
    """

    private const val WORK_FROM = """
        FROM ($CATALOG) AS m
        LEFT JOIN user_media AS um
               ON um.mediaType = m.mediaType AND um.mediaId = m.mediaId
    """

    /** The episode's show metadata comes from the same canonical projection as a work. */
    private const val EPISODE_FROM = """
        FROM episodes AS e
        LEFT JOIN ($CATALOG) AS s
               ON s.mediaType = e.mediaType AND s.mediaId = e.showId
    """

    private const val EPISODE_COLUMNS = """
        'episode' AS mediaType, e.mediaType AS showMediaType, e.showId AS mediaId,
        -- No fallback text here: an empty title is a fact, and the word for it belongs to the
        -- screen's own strings. Arabic inside SQL used to leak into every locale.
        NULLIF(e.title, '') AS title,
        e.stillPath AS posterPath, e.stillPath AS backdropPath,
        s.releaseDate AS releaseDate, NULL AS imdbRating,
        e.userRating AS userRating, e.isWatched AS isWatched,
        0 AS isInWatchlist, e.isLiked AS isLiked,
        e.season AS season, e.episode AS episode,
        COALESCE(NULLIF(s.personalTitle, ''), NULLIF(s.browseTitle, ''), NULLIF(s.listTitle, ''))
            AS showTitle
    """

    private const val EPISODE_KEY =
        "e.mediaType || ':' || e.showId || ':s' || e.season || ':e' || e.episode"

    private const val WATCHED_EPISODE = """
        EXISTS (SELECT 1 FROM episodes e2 WHERE e2.showId = m.mediaId
                AND e2.mediaType = m.mediaType AND e2.isWatched = 1)
    """

    /** A bound plan: the definition, the read policy and the page window are already resolved. */
    data class Params(
        val scope: SmartListScope,
        val yearFrom: Int? = null,
        val yearTo: Int? = null,
        val minImdb: Double? = null,
        val minMyRating: Double? = null,
        val personalStatus: SmartListPersonalStatus = SmartListPersonalStatus.ANY,
        val hideAdult: Boolean = true,
        val excludedListId: Long? = null,
        val sort: SmartListSort = SmartListSort.RELEVANCE,
        val offset: Int = 0,
        val limit: Int = 200,
    )

    /** The rows of one page, ordered identically to the cover and the count. */
    fun page(params: Params): SupportSQLiteQuery {
        val piece = pieceFor(params)
        val sql = "SELECT ${piece.columns} ${piece.source} WHERE ${piece.where} " +
            "${piece.order} LIMIT ? OFFSET ?"
        return SimpleSQLiteQuery(
            sql,
            (piece.args + listOf(params.limit.toLong(), params.offset.toLong())).toTypedArray(),
        )
    }

    /** Count and automatic cover from a query with the same conditions and the same order. */
    fun preview(params: Params): SupportSQLiteQuery {
        val piece = pieceFor(params)
        val matched = "SELECT ${piece.columns} ${piece.source} WHERE ${piece.where}"
        val sql = """
            SELECT (SELECT COUNT(*) FROM ($matched)) AS itemCount,
                   (SELECT posterPath FROM ($matched ${piece.order}) LIMIT 1) AS coverPath
        """
        return SimpleSQLiteQuery(sql, (piece.args + piece.args).toTypedArray())
    }

    /**
     * Room's invalidation signal: every table the plan reads, including personal state and the
     * exceptions. A watched episode or a hidden row leaves the other counts untouched, so watching
     * only the large tables here would keep the tile's number stale until an unrelated write.
     */
    const val REVISION_SQL =
        "SELECT (SELECT COUNT(*) FROM browse_items) + (SELECT COUNT(*) FROM user_media) + " +
            "(SELECT COUNT(*) FROM episodes) + (SELECT COUNT(*) FROM custom_list_items) + " +
            "(SELECT COUNT(*) FROM smart_list_exclusions) + " +
            "(SELECT COUNT(*) FROM smart_list_definitions)"

    private data class Piece(
        val columns: String,
        val source: String,
        val where: String,
        val order: String,
        val args: List<Any>,
    )

    private fun pieceFor(params: Params): Piece {
        val episodes = params.scope == SmartListScope.EPISODES
        if (episodes && params.minImdb != null) {
            throw IllegalArgumentException("An episode scope cannot carry an IMDb rule")
        }
        val (where, args) = conditions(params, episodes)
        return Piece(
            columns = if (episodes) EPISODE_COLUMNS else WORK_COLUMNS,
            source = if (episodes) EPISODE_FROM else WORK_FROM,
            where = where,
            order = order(params, episodes),
            args = args,
        )
    }

    @Suppress("CyclomaticComplexMethod")
    private fun conditions(params: Params, episodes: Boolean): Pair<String, List<Any>> {
        val conditions = mutableListOf<String>()
        val args = mutableListOf<Any>()

        when (params.scope) {
            SmartListScope.MOVIES -> {
                conditions += "m.mediaType = ?"
                args += "movie"
            }
            SmartListScope.SERIES -> {
                conditions += "m.mediaType = ?"
                args += "tv"
            }
            SmartListScope.WORKS, SmartListScope.EPISODES -> Unit
        }
        if (params.hideAdult) {
            conditions += if (episodes) {
                "COALESCE(s.isAdult, 0) = 0"
            } else {
                "COALESCE(m.isAdult, 0) = 0"
            }
        }
        val year = if (episodes) "s.releaseDate" else "m.releaseDate"
        params.yearFrom?.let {
            conditions += "length($year) >= 4 AND CAST(substr($year, 1, 4) AS INTEGER) >= ?"
            args += it.toLong()
        }
        params.yearTo?.let {
            conditions += "length($year) >= 4 AND CAST(substr($year, 1, 4) AS INTEGER) <= ?"
            args += it.toLong()
        }
        if (!episodes) {
            params.minImdb?.let {
                conditions += "m.imdbRating IS NOT NULL AND m.imdbRating >= ?"
                args += it
            }
        }
        params.minMyRating?.let {
            val rating = if (episodes) "e.userRating" else WORK_MY_RATING
            conditions += "$rating IS NOT NULL AND $rating >= ?"
            args += it
        }
        if (episodes) {
            episodeStatus(params.personalStatus)?.let(conditions::add)
        } else {
            workStatus(params.personalStatus)?.let(conditions::add)
        }
        params.excludedListId?.let { listId ->
            conditions += "NOT EXISTS (SELECT 1 FROM smart_list_exclusions x " +
                "WHERE x.listId = ? AND x.targetKey = " +
                (if (episodes) EPISODE_KEY else WORK_KEY) + ")"
            args += listId
        }
        // A definition with everything off still needs a clause so the SQL stays valid.
        return (conditions.ifEmpty { listOf("1 = 1") }.joinToString(" AND ")) to args
    }

    private fun workStatus(status: SmartListPersonalStatus): String? = when (status) {
        SmartListPersonalStatus.ANY -> null
        SmartListPersonalStatus.UNWATCHED ->
            "NOT $WATCHED_EPISODE AND COALESCE(um.isWatched, 0) = 0"

        SmartListPersonalStatus.WATCHED ->
            "(um.isWatched = 1 OR $WATCHED_EPISODE)"

        SmartListPersonalStatus.WATCHLIST -> "COALESCE(um.isInWatchlist, 0) = 1"
        SmartListPersonalStatus.LIKED -> "$WORK_LIKED = 1"
    }

    private fun episodeStatus(status: SmartListPersonalStatus): String? = when (status) {
        SmartListPersonalStatus.ANY -> null
        SmartListPersonalStatus.UNWATCHED -> "e.isWatched = 0"
        SmartListPersonalStatus.WATCHED -> "e.isWatched = 1"
        // There is no per-episode watchlist row; the editor never offers the choice.
        SmartListPersonalStatus.WATCHLIST -> "1 = 0"
        SmartListPersonalStatus.LIKED -> "e.isLiked = 1"
    }

    /** A total order with an identity tie-break: no row moves or repeats between pages. */
    private fun order(params: Params, episodes: Boolean): String {
        val id = if (episodes) {
            "e.showId, e.season, e.episode"
        } else {
            "m.mediaId"
        }
        val year = if (episodes) "s.releaseDate" else "m.releaseDate"
        val first = when (params.sort) {
            SmartListSort.RELEVANCE -> if (episodes) {
                "$year DESC"
            } else {
                "(m.imdbRating IS NULL), m.imdbRating DESC, $year DESC"
            }

            SmartListSort.NAME -> "title COLLATE NOCASE ASC"
            SmartListSort.ADDED -> if (episodes) {
                "COALESCE(e.watchedAt, 0) DESC"
            } else {
                "COALESCE(um.createdAt, 0) DESC"
            }
            SmartListSort.RATING -> if (episodes) {
                "(e.userRating IS NULL), e.userRating DESC"
            } else {
                "($WORK_MY_RATING IS NULL), $WORK_MY_RATING DESC"
            }

            SmartListSort.YEAR -> "$year DESC"
        }
        return "ORDER BY $first, $id ASC"
    }
}
