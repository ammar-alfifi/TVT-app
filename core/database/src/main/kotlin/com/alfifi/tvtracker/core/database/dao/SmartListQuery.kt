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
 *
 * One function per SQL fragment, deliberately split so each piece stays readable: the columns, the
 * personal expressions, the conditions and the order are the four things this plan is made of.
 */
@Suppress("TooManyFunctions")
object SmartListQuery {

    /** Every local source of a work, with an explicit rank for deterministic snapshot selection. */
    private const val SOURCES = """
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate, imdbRating,
               NULL AS userRating, isAdult, fetchedAt AS stamp, 1 AS sourceRank,
               genreIds, imdbVotes, overview
        FROM browse_items WHERE mediaType IN ('movie', 'tv')
        UNION ALL
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate, imdbRating,
               userRating, isAdult, updatedAt AS stamp, 0 AS sourceRank,
               genres AS genreIds, NULL AS imdbVotes, NULL AS overview
        FROM user_media
        UNION ALL
        SELECT itemType AS mediaType,
               CAST(substr(itemKey, instr(itemKey, ':') + 1) AS INTEGER) AS mediaId,
               title, imagePath AS posterPath, NULL AS backdropPath,
               NULL AS releaseDate, NULL AS imdbRating, personalRating, 0 AS isAdult,
               -1 AS stamp, 2 AS sourceRank, NULL AS genreIds, NULL AS imdbVotes, NULL AS overview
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
               MAX(isAdult) AS isAdult,
               MAX(genreIds) AS genreIds,
               MAX(imdbVotes) AS imdbVotes,
               MAX(overview) AS overview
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

    private const val WORK_KEY = "m.mediaType || ':' || m.mediaId"

    /**
     * The user's own score of a work, preferring the row this very list holds.
     *
     * A score typed on a smart list's card is stored on that list's row: returning `user_media`
     * first would paint the old value back and made every rating look unsaved. The row of *this*
     * list comes first, then the library's own record, then any other list's row.
     */
    private fun workMyRating(listId: Long?): String {
        val own = listId?.let { id ->
            "(SELECT i.personalRating FROM custom_list_items i " +
                "WHERE i.listId = $id AND i.itemKey = $WORK_KEY)"
        }
        return """
        COALESCE(${own?.let { "$it," } ?: ""}um.userRating,
                 (SELECT MAX(i2.personalRating) FROM custom_list_items i2
                  WHERE i2.itemType = m.mediaType AND i2.itemKey = $WORK_KEY))
        """
    }

    /** The like of a work, with the same identity-first precedence as [workMyRating]. */
    private fun workLiked(listId: Long?): String {
        val own = listId?.let { id ->
            "(SELECT i.isLiked FROM custom_list_items i " +
                "WHERE i.listId = $id AND i.itemKey = $WORK_KEY)"
        }
        return """
        COALESCE(${own?.let { "$it," } ?: ""}um.isLiked,
                 (SELECT MAX(i2.isLiked) FROM custom_list_items i2
                  WHERE i2.itemType = m.mediaType AND i2.itemKey = $WORK_KEY), 0)
        """
    }

    private fun workColumns(listId: Long?): String = """
        m.mediaType AS mediaType, m.mediaId AS mediaId,
        $WORK_TITLE AS title, $WORK_POSTER AS posterPath, m.backdropPath AS backdropPath,
        m.releaseDate AS releaseDate, m.imdbRating AS imdbRating, m.imdbVotes AS imdbVotes,
        ${workMyRating(listId)} AS userRating,
        COALESCE(um.isWatched, 0) AS isWatched,
        COALESCE(um.isInWatchlist, 0) AS isInWatchlist,
        ${workLiked(listId)} AS isLiked,
        NULL AS season, NULL AS episode, NULL AS showTitle, 'tv' AS showMediaType,
        ${workReview(listId)} AS review,
        COALESCE(${ownRow(listId, "reviewed", WORK_KEY)}, 0) AS reviewed,
        ${ownRow(listId, "customImagePath", WORK_KEY)} AS customImagePath,
        ${ownRow(listId, "customImageSource", WORK_KEY)} AS customImageSource,
        ${ownRow(listId, "secondaryImagePath", WORK_KEY)} AS secondaryImagePath,
        ${ownRow(listId, "secondaryImageSource", WORK_KEY)} AS secondaryImageSource,
        COALESCE(${ownRow(listId, "watchedDate", WORK_KEY)}, um.watchedAt) AS watchedDate,
        um.ratedAt AS ratedAt,
        COALESCE(${ownRow(listId, "addedAt", WORK_KEY)}, um.createdAt, 0) AS addedAt,
        m.genreIds AS genreIds, m.overview AS overview, um.runtimeMinutes AS runtimeMinutes,
        COALESCE(m.isAdult, 0) AS isAdult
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

    /**
     * The episode columns. A rating or like the user typed on this list's episode row wins over the
     * episode's own record, exactly as it does for a work: the row is where the write landed.
     */
    private fun episodeColumns(listId: Long?): String = """
        'episode' AS mediaType, e.mediaType AS showMediaType, e.showId AS mediaId,
        -- No fallback text here: an empty title is a fact, and the word for it belongs to the
        -- screen's own strings. Arabic inside SQL used to leak into every locale.
        NULLIF(e.title, '') AS title,
        e.stillPath AS posterPath,
        -- The row's backdrop is its own still first, then the show's landscape art (D-I).
        COALESCE(e.stillPath, s.backdropPath) AS backdropPath,
        s.releaseDate AS releaseDate, NULL AS imdbRating, NULL AS imdbVotes,
        ${episodeRating(listId)} AS userRating,
        e.isWatched AS isWatched,
        0 AS isInWatchlist, ${episodeLiked(listId)} AS isLiked,
        e.season AS season, e.episode AS episode,
        COALESCE(NULLIF(s.personalTitle, ''), NULLIF(s.browseTitle, ''), NULLIF(s.listTitle, ''))
            AS showTitle,
        ${episodeReview(listId)} AS review,
        COALESCE(${ownRow(listId, "reviewed", EPISODE_KEY)}, 0) AS reviewed,
        ${ownRow(listId, "customImagePath", EPISODE_KEY)} AS customImagePath,
        ${ownRow(listId, "customImageSource", EPISODE_KEY)} AS customImageSource,
        ${ownRow(listId, "secondaryImagePath", EPISODE_KEY)} AS secondaryImagePath,
        ${ownRow(listId, "secondaryImageSource", EPISODE_KEY)} AS secondaryImageSource,
        COALESCE(${ownRow(listId, "watchedDate", EPISODE_KEY)}, e.watchedAt) AS watchedDate,
        e.ratedAt AS ratedAt,
        0 AS addedAt,
        s.genreIds AS genreIds, s.overview AS overview, NULL AS runtimeMinutes,
        COALESCE(s.isAdult, 0) AS isAdult
    """

    /**
     * The episode's own score, with this list's row of it first when one was written.
     *
     * Without a list there is nothing to prefer, and `COALESCE(x)` with one argument is not SQL:
     * the fallback then *is* the column, not a wrapper around it.
     */
    private fun episodeRating(listId: Long?): String =
        listId?.let { "COALESCE(${ownRow(it, "personalRating", EPISODE_KEY)}, e.userRating)" }
            ?: "e.userRating"

    /** The episode's own like, with this list's row of it first. */
    private fun episodeLiked(listId: Long?): String =
        listId?.let { "COALESCE(${ownRow(it, "isLiked", EPISODE_KEY)}, e.isLiked)" } ?: "e.isLiked"

    /**
     * The note on an episode: this list's row of it first, then the episode's own record.
     *
     * The «لها مراجعة» rule and the row's note read this same expression, so a review written on a
     * smart list's episode card both counts for its rule and appears on the card.
     */
    private fun episodeReview(listId: Long?): String {
        // Without a list there is nothing to prefer, and `COALESCE(x)` with one argument is not
        // SQL: the episode's own note *is* the expression then.
        val own = listId?.let { id -> "COALESCE(NULLIF(${ownRow(id, "review", EPISODE_KEY)}, ''), " }
            ?: return "NULLIF(e.review, '')"
        return "$own" + "NULLIF(e.review, ''))"
    }

    /**
     * The note the user wrote about a work: the library row's, or this list's own row of it.
     *
     * «له مراجعة» asks whether a note exists, so the same own-row-first order as the score applies —
     * otherwise a review typed on a smart list's card would not count for that same list.
     */
    private fun workReview(listId: Long?): String {
        val own = listId?.let { id -> "NULLIF(${ownRow(id, "review", WORK_KEY)}, ''), " }
        return "COALESCE(${own ?: ""}NULLIF(um.review, ''), " +
            "NULLIF((SELECT MAX(i2.review) FROM custom_list_items i2 " +
            "WHERE i2.itemType = m.mediaType AND i2.itemKey = $WORK_KEY), ''))"
    }

    /**
     * This list's own row of one target, or `NULL` when the plan names no list.
     *
     * The personal fields a row draws (a score, a note, both custom images, the watched date) live
     * on `custom_list_items` — and only for *this* list: a score typed on one smart list must not
     * repaint another, exactly as a manual list's row is its own.
     */
    private fun ownRow(listId: Long?, column: String, key: String): String =
        listId?.let { id ->
            "(SELECT i.$column FROM custom_list_items i " +
                "WHERE i.listId = $id AND i.itemKey = $key)"
        } ?: "NULL"

    private const val EPISODE_KEY =
        "e.mediaType || ':' || e.showId || ':s' || e.season || ':e' || e.episode"

    private const val WATCHED_EPISODE = """
        EXISTS (SELECT 1 FROM episodes e2 WHERE e2.showId = m.mediaId
                AND e2.mediaType = m.mediaType AND e2.isWatched = 1)
    """

    /**
     * When a work was last watched: the completion date or its last watched episode, whichever is
     * newer (D-C).
     *
     * A series the user is following today carries no completion date — its `user_media.watchedAt`
     * is only written when the series is marked complete — so reading that column alone made «شوهدت
     * خلال 7 أيام» miss the very series being watched. A film has no episode rows, so the second
     * half is zero and the expression is just its own date.
     */
    private const val LAST_WATCHED_WORK = """
        MAX(COALESCE(um.watchedAt, 0),
            COALESCE((SELECT MAX(e3.watchedAt) FROM episodes e3
                      WHERE e3.showId = m.mediaId AND e3.mediaType = m.mediaType), 0))
    """

    /** A bound plan: the definition, the read policy and the page window are already resolved. */
    data class Params(
        val scope: SmartListScope,
        val yearFrom: Int? = null,
        val yearTo: Int? = null,
        val minImdb: Double? = null,
        val minMyRating: Double? = null,
        val personalStatus: SmartListPersonalStatus = SmartListPersonalStatus.ANY,
        /** A TMDB genre id; null means "any genre". */
        val genreId: Int? = null,
        val maxMyRating: Double? = null,
        val unratedOnly: Boolean = false,
        val reviewedOnly: Boolean = false,
        val watchedWithinDays: Int? = null,
        val addedWithinDays: Int? = null,
        /** The instant the «خلال … يوم» windows are measured back from; the caller owns the clock. */
        val nowMillis: Long = 0L,
        val hideAdult: Boolean = true,
        val excludedListId: Long? = null,
        val sort: SmartListSort = SmartListSort.RELEVANCE,
        val offset: Int = 0,
        val limit: Int = 200,
    )

    /**
     * A finished plan: the SQL and the values it binds.
     *
     * Kept beside [page]/[preview] so a performance probe can run `EXPLAIN QUERY PLAN` over the
     * *same* statement the app runs, bound values included, instead of a hand-copied approximation.
     */
    class Plan(val sql: String, val args: List<Any?>) {
        fun toQuery(): SupportSQLiteQuery = SimpleSQLiteQuery(sql, args.toTypedArray())
    }

    /** The rows of one page, ordered identically to the cover and the count. */
    fun page(params: Params): SupportSQLiteQuery = pagePlan(params).toQuery()

    /** The rows of one page as data, so a probe can explain it. */
    fun pagePlan(params: Params): Plan {
        val piece = pieceFor(params)
        val sql = "SELECT ${piece.columns} ${piece.source} WHERE ${piece.where} " +
            "${piece.order} LIMIT ? OFFSET ?"
        return Plan(sql, piece.args + listOf(params.limit.toLong(), params.offset.toLong()))
    }

    /** Count and automatic cover from a query with the same conditions and the same order. */
    fun preview(params: Params): SupportSQLiteQuery = previewPlan(params).toQuery()

    /** Count and cover as data, so a probe can explain them. */
    fun previewPlan(params: Params): Plan {
        val piece = pieceFor(params)
        val matched = "SELECT ${piece.columns} ${piece.source} WHERE ${piece.where}"
        val sql = """
            SELECT (SELECT COUNT(*) FROM ($matched)) AS itemCount,
                   (SELECT posterPath FROM ($matched ${piece.order}) LIMIT 1) AS coverPath
        """
        return Plan(sql, piece.args + piece.args)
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
        // The list id is inlined as a number, never bound: it appears inside correlated subqueries
        // (columns, order, conditions), and adding a parameter per appearance would renumber every
        // argument the plan already binds. It is an id of a row this process read, not user text.
        val listId = params.excludedListId?.also { require(it >= 0) { "A list id cannot be negative" } }
        val (where, args) = conditions(params, episodes, listId)
        return Piece(
            columns = if (episodes) episodeColumns(listId) else workColumns(listId),
            source = if (episodes) EPISODE_FROM else WORK_FROM,
            where = where,
            order = order(params, episodes, listId),
            args = args,
        )
    }

    @Suppress("CyclomaticComplexMethod")
    private fun conditions(
        params: Params,
        episodes: Boolean,
        listId: Long?,
    ): Pair<String, List<Any>> {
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
        // `'%1,18,35,%'.contains(',18,')` style matching on the comma-separated id list: an
        // unknown genre (NULL) cannot match, which is the honest answer.
        params.genreId?.let {
            conditions += "instr(',' || COALESCE(m.genreIds, '') || ',', ',' || ? || ',') > 0"
            args += it.toString()
        }
        personalRules(params, episodes, listId, conditions, args)
        if (episodes) {
            episodeStatus(params.personalStatus, listId)?.let(conditions::add)
        } else {
            workStatus(params.personalStatus, listId)?.let(conditions::add)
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

    /**
     * The rules that read a personal fact: my score (floor, ceiling, «غير مقيّم»), a note I wrote,
     * and the two «خلال … يوم» windows — all measured from [Params.nowMillis].
     *
     * Every one of them reads the same expression the row draws, this list's own row included: a
     * score typed inside this very list must count for its rules, not only for the card.
     */
    private fun personalRules(
        params: Params,
        episodes: Boolean,
        listId: Long?,
        conditions: MutableList<String>,
        args: MutableList<Any>,
    ) {
        val myRating = if (episodes) episodeRating(listId) else workMyRating(listId)
        params.minMyRating?.let {
            conditions += "$myRating IS NOT NULL AND $myRating >= ?"
            args += it
        }
        params.maxMyRating?.let {
            conditions += "$myRating IS NOT NULL AND $myRating <= ?"
            args += it
        }
        if (params.unratedOnly) conditions += "$myRating IS NULL"
        if (params.reviewedOnly) {
            // The same expression the row draws: a note written on this list's card counts.
            val review = if (episodes) episodeReview(listId) else workReview(listId)
            conditions += "$review IS NOT NULL"
        }
        params.watchedWithinDays?.let { days ->
            val watchedAt = if (episodes) "e.watchedAt" else LAST_WATCHED_WORK
            conditions += when {
                // The work's expression is the scalar max of two timestamps; zero is "never" and
                // is below every real instant, so it needs no null test of its own.
                episodes -> "$watchedAt IS NOT NULL AND $watchedAt >= ?"
                else -> "$watchedAt >= ?"
            }
            args += params.nowMillis - days.toLong() * MILLIS_PER_DAY
        }
        // An episode row has no «added» date, so the plan never grows a clause for one.
        if (!episodes) {
            params.addedWithinDays?.let { days ->
                conditions += "um.createdAt IS NOT NULL AND um.createdAt >= ?"
                args += params.nowMillis - days.toLong() * MILLIS_PER_DAY
            }
        }
    }

    private fun workStatus(status: SmartListPersonalStatus, listId: Long?): String? = when (status) {
        SmartListPersonalStatus.ANY -> null
        SmartListPersonalStatus.UNWATCHED ->
            "NOT $WATCHED_EPISODE AND COALESCE(um.isWatched, 0) = 0"

        SmartListPersonalStatus.WATCHED ->
            "(um.isWatched = 1 OR $WATCHED_EPISODE)"

        SmartListPersonalStatus.WATCHLIST -> "COALESCE(um.isInWatchlist, 0) = 1"
        // The like of this list's own row is the one the card shows, so it is the one the rule reads.
        SmartListPersonalStatus.LIKED -> "${workLiked(listId)} = 1"
    }

    private fun episodeStatus(status: SmartListPersonalStatus, listId: Long?): String? = when (status) {
        SmartListPersonalStatus.ANY -> null
        SmartListPersonalStatus.UNWATCHED -> "e.isWatched = 0"
        SmartListPersonalStatus.WATCHED -> "e.isWatched = 1"
        // There is no per-episode watchlist row; the editor never offers the choice.
        SmartListPersonalStatus.WATCHLIST -> "1 = 0"
        SmartListPersonalStatus.LIKED -> "${episodeLiked(listId)} = 1"
    }

    /** A total order with an identity tie-break: no row moves or repeats between pages. */
    private fun order(params: Params, episodes: Boolean, listId: Long?): String {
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
                val rating = episodeRating(listId)
                "($rating IS NULL), $rating DESC"
            } else {
                val rating = workMyRating(listId)
                "($rating IS NULL), $rating DESC"
            }

            SmartListSort.YEAR -> "$year DESC"
        }
        return "ORDER BY $first, $id ASC"
    }

    /** One day in milliseconds, so a «خلال N يوم» rule reads as days and not as magic numbers. */
    private const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
}
