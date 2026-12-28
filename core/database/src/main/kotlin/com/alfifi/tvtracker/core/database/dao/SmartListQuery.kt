package com.alfifi.tvtracker.core.database.dao

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import java.time.Instant
import java.time.ZoneId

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
@Suppress("TooManyFunctions", "LargeClass")
object SmartListQuery {

    /**
     * Every local source of a work, with an explicit rank for deterministic snapshot selection.
     *
     * A **movies** or **series** plan pushes its own kind into each branch, where the type is part of
     * the row's identity (`mediaType` is in the `GROUP BY` key, and `itemType` has the same role for
     * a list row): a row of the other kind could never join a group of this one, so dropping it
     * inside the branch cannot change any row the plan would return. Every other rule stays outside
     * on the aggregate — pushing one of those would drop rows that are not the aggregate's own
     * winner, and `MAX(...)` means a dropped loser can flip a group from excluded to included (ك5).
     */
    private fun sources(scope: SmartListScope): Pair<String, List<Any>> {
        val kind = when (scope) {
            SmartListScope.MOVIES -> "movie"
            SmartListScope.SERIES, SmartListScope.ANIME -> "tv"
            SmartListScope.WORKS, SmartListScope.EPISODES,
            SmartListScope.CHARACTERS, SmartListScope.PERSONS, SmartListScope.SEASONS -> null
        }
        val args = if (kind == null) emptyList() else listOf(kind, kind, kind)
        val typeFilter = if (kind == null) "IN ('movie', 'tv')" else "= ?"
        val sql = """
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate, imdbRating,
               NULL AS userRating, isAdult, fetchedAt AS stamp, 1 AS sourceRank,
               genreIds, imdbVotes, overview, originCountries, originalLanguage
        FROM browse_items WHERE mediaType $typeFilter
        UNION ALL
        SELECT mediaType, mediaId, title, posterPath, backdropPath, releaseDate, imdbRating,
               userRating, isAdult, updatedAt AS stamp, 0 AS sourceRank,
               genres AS genreIds, NULL AS imdbVotes, NULL AS overview,
               originCountries, originalLanguage
        FROM user_media WHERE mediaType $typeFilter
        UNION ALL
        SELECT itemType AS mediaType,
               CAST(substr(itemKey, instr(itemKey, ':') + 1) AS INTEGER) AS mediaId,
               title, imagePath AS posterPath, NULL AS backdropPath,
               NULL AS releaseDate, NULL AS imdbRating, personalRating, 0 AS isAdult,
               -1 AS stamp, 2 AS sourceRank, NULL AS genreIds, NULL AS imdbVotes, NULL AS overview,
               NULL AS originCountries, NULL AS originalLanguage
        FROM custom_list_items WHERE itemType $typeFilter
        """
        return sql to args
    }

    /** One deterministic row per work; every aggregate names its column explicitly. */
    private fun catalog(sources: String): String = """
        SELECT mediaType, mediaId,
               MAX(CASE WHEN sourceRank = 0 THEN title END) AS personalTitle,
               MAX(CASE WHEN sourceRank = 1 THEN title END) AS browseTitle,
               MAX(CASE WHEN sourceRank = 2 THEN title END) AS listTitle,
               MAX(posterPath) AS posterPath,
               MAX(backdropPath) AS backdropPath,
               MAX(releaseDate) AS releaseDate,
               MAX(imdbRating) AS imdbRating,
               MAX(isAdult) AS isAdult,
               COALESCE(MAX(CASE WHEN sourceRank = 0 THEN genreIds END),
                        MAX(CASE WHEN sourceRank = 1 THEN genreIds END),
                        MAX(CASE WHEN sourceRank = 2 THEN genreIds END)) AS genreIds,
               MAX(imdbVotes) AS imdbVotes,
               MAX(overview) AS overview,
               COALESCE(MAX(CASE WHEN sourceRank = 0 THEN originCountries END),
                        MAX(CASE WHEN sourceRank = 1 THEN originCountries END),
                        MAX(CASE WHEN sourceRank = 2 THEN originCountries END)) AS originCountries,
               COALESCE(MAX(CASE WHEN sourceRank = 0 THEN originalLanguage END),
                        MAX(CASE WHEN sourceRank = 1 THEN originalLanguage END),
                        MAX(CASE WHEN sourceRank = 2 THEN originalLanguage END)) AS originalLanguage
        FROM ($sources) GROUP BY mediaType, mediaId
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
     * The user's own score of a work: this list's own row, then the library's record.
     *
     * A score typed on a smart list's card is stored on that list's row, so the row must come first
     * or the old library value would paint back over it. It is also the *only* row read: a score
     * typed in one list belongs to that list, exactly as it does on a manual list (D-J), so two
     * smart lists holding the same work can show two different scores.
     */
    private fun workMyRating(listId: Long?): String =
        "COALESCE(${ownRow(listId, "personalRating", WORK_KEY)}, um.userRating)"

    /** The like of a work, with the same own-row-then-library precedence as [workMyRating]. */
    private fun workLiked(listId: Long?): String =
        "COALESCE(${ownRow(listId, "isLiked", WORK_KEY)}, um.isLiked, 0)"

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
        COALESCE(${ownRow(listId, "ratedAt", WORK_KEY)}, um.ratedAt) AS ratedAt,
        COALESCE(${ownRow(listId, "addedAt", WORK_KEY)}, um.createdAt, 0) AS addedAt,
        m.genreIds AS genreIds, m.overview AS overview, um.runtimeMinutes AS runtimeMinutes,
        COALESCE(m.isAdult, 0) AS isAdult,
        m.originCountries AS originCountries, m.originalLanguage AS originalLanguage,
        NULL AS itemKey, NULL AS subtitle, 'POSTER' AS imageKind, NULL AS metaJson
    """

    private fun workFrom(catalog: String): String = """
        FROM ($catalog) AS m
        LEFT JOIN user_media AS um
               ON um.mediaType = m.mediaType AND um.mediaId = m.mediaId
    """

    /** The episode's show metadata comes from the same canonical projection as a work. */
    private fun episodeFrom(catalog: String): String = """
        FROM episodes AS e
        LEFT JOIN ($catalog) AS s
               ON s.mediaType = e.mediaType AND s.mediaId = e.showId
        LEFT JOIN external_ids_cache AS x
               ON x.mediaId = e.showId AND x.mediaType = e.mediaType
        LEFT JOIN episode_ratings AS er
               ON er.showImdbId = x.imdbId AND er.season = e.season AND er.episode = e.episode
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
        s.releaseDate AS releaseDate, er.rating AS imdbRating, NULL AS imdbVotes,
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
        COALESCE(${ownRow(listId, "ratedAt", EPISODE_KEY)}, e.ratedAt) AS ratedAt,
        0 AS addedAt,
        -- The show's synopsis is not the episode's: the row stays silent and the shared snapshot
        -- fills the episode's own summary and runtime (ع8).
        s.genreIds AS genreIds, NULL AS overview, NULL AS runtimeMinutes,
        COALESCE(s.isAdult, 0) AS isAdult,
        s.originCountries AS originCountries, s.originalLanguage AS originalLanguage,
        NULL AS itemKey, NULL AS subtitle, 'STILL' AS imageKind, NULL AS metaJson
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
        return if (listId == null) {
            "NULLIF(e.review, '')"
        } else {
            "COALESCE(NULLIF(${ownRow(listId, "review", EPISODE_KEY)}, ''), NULLIF(e.review, ''))"
        }
    }

    /**
     * The note the user wrote about a work: this list's row of it, then the library's record.
     *
     * «لها مراجعة» asks whether a note exists, so the rule and the card read this same expression —
     * and, as with the score, only this list's row and the library: a note written in another list
     * is that list's (D-J).
     */
    private fun workReview(listId: Long?): String =
        "COALESCE(NULLIF(${ownRow(listId, "review", WORK_KEY)}, ''), NULLIF(um.review, ''))"

    /** A manual-item row's own score: this list's own row first, then the aggregated row. */
    private fun manualItemRating(listId: Long?): String =
        "COALESCE(${ownRow(listId, "personalRating", "mi.itemKey")}, mi.personalRating)"

    /** A manual-item row's like: this list's own row first, then the aggregated row. */
    private fun manualItemLiked(listId: Long?): String =
        "COALESCE(${ownRow(listId, "isLiked", "mi.itemKey")}, mi.isLiked, 0)"

    /** A manual-item row's note: this list's own row first, then the aggregated row. */
    private fun manualItemReview(listId: Long?): String =
        "COALESCE(NULLIF(${ownRow(listId, "review", "mi.itemKey")}, ''), NULLIF(mi.review, ''))"

    /** A manual-item row's reviewed flag: this list's own row first, then the aggregated row. */
    private fun manualItemReviewed(listId: Long?): String =
        "COALESCE(${ownRow(listId, "reviewed", "mi.itemKey")}, mi.reviewed, 0)"

    /** Characters and seasons read only the works in the user's library (no external search). */
    private fun manualLibraryFilter(itemType: String): String = when (itemType) {
        "character" ->
            """
                AND EXISTS (
                    SELECT 1 FROM user_media um
                    WHERE um.mediaId = CAST(
                            replace(
                                substr(
                                    itemKey,
                                    instr(substr(itemKey, instr(itemKey, ':') + 1), ':') +
                                        instr(itemKey, ':') + 1
                                ),
                                ':movie',
                                ''
                            ) AS INTEGER)
                      AND um.mediaType = CASE
                              WHEN itemKey LIKE '%:movie' THEN 'movie'
                              ELSE 'tv'
                          END
                )
            """

        "season" ->
            """
                AND EXISTS (
                    SELECT 1 FROM user_media um
                    WHERE um.mediaType = 'tv'
                      AND um.mediaId = CAST(
                              substr(
                                  substr(itemKey, instr(itemKey, ':') + 1),
                                  1,
                                  instr(substr(itemKey, instr(itemKey, ':') + 1), ':') - 1
                              ) AS INTEGER)
                )
            """

        else -> ""
    }

    /**
     * One identity per manual character/person/season row across the user's manual lists.
     *
     * Smart lists' own materialised rows are excluded: the source is the user's manual lists only,
     * and this list's private edits come from [ownRow] like every other personal expression.
     */
    private fun manualItemsSource(itemType: String): Pair<String, List<Any>> {
        val libraryFilter = manualLibraryFilter(itemType)
        val sql = """
        SELECT itemKey,
               MAX(NULLIF(title, '')) AS title,
               MAX(NULLIF(subtitle, '')) AS subtitle,
               MAX(NULLIF(workTitle, '')) AS workTitle,
               MAX(NULLIF(imagePath, '')) AS imagePath,
               MAX(NULLIF(imageKind, '')) AS imageKind,
               MAX(personalRating) AS personalRating,
               MAX(isLiked) AS isLiked,
               MAX(NULLIF(review, '')) AS review,
               MAX(watchedDate) AS watchedDate,
               MAX(ratedAt) AS ratedAt,
               MAX(reviewed) AS reviewed,
               MAX(addedAt) AS addedAt,
               MAX(NULLIF(metaJson, '')) AS metaJson
        FROM custom_list_items
        WHERE itemType = ?
          AND EXISTS (SELECT 1 FROM custom_lists l WHERE l.id = custom_list_items.listId)
          AND NOT EXISTS (
              SELECT 1 FROM smart_list_definitions d WHERE d.listId = custom_list_items.listId
          )
          $libraryFilter
        GROUP BY itemKey
        """
        return sql to listOf(itemType)
    }

    /** The columns of a manual-item row, keeping its real `ListItem` key and profile image kind. */
    private fun manualItemColumns(scope: SmartListScope, listId: Long?): String {
        val type = scope.listItemTypeRaw ?: error("A manual-item column set needs a list scope")
        return """
            '$type' AS mediaType, 0 AS mediaId, mi.itemKey AS itemKey,
            mi.title AS title, mi.subtitle AS subtitle,
            mi.imagePath AS posterPath, NULL AS backdropPath, NULL AS releaseDate,
            NULL AS imdbRating, NULL AS imdbVotes,
            ${manualItemRating(listId)} AS userRating,
            0 AS isWatched, 0 AS isInWatchlist, ${manualItemLiked(listId)} AS isLiked,
            NULL AS season, NULL AS episode, mi.workTitle AS showTitle, 'tv' AS showMediaType,
            ${manualItemReview(listId)} AS review, ${manualItemReviewed(listId)} AS reviewed,
            ${ownRow(listId, "customImagePath", "mi.itemKey")} AS customImagePath,
            ${ownRow(listId, "customImageSource", "mi.itemKey")} AS customImageSource,
            ${ownRow(listId, "secondaryImagePath", "mi.itemKey")} AS secondaryImagePath,
            ${ownRow(listId, "secondaryImageSource", "mi.itemKey")} AS secondaryImageSource,
            COALESCE(${ownRow(listId, "watchedDate", "mi.itemKey")}, mi.watchedDate) AS watchedDate,
            COALESCE(${ownRow(listId, "ratedAt", "mi.itemKey")}, mi.ratedAt) AS ratedAt,
            COALESCE(${ownRow(listId, "addedAt", "mi.itemKey")}, mi.addedAt, 0) AS addedAt,
            NULL AS genreIds, NULL AS overview, NULL AS runtimeMinutes, 0 AS isAdult,
            NULL AS originCountries, NULL AS originalLanguage,
            mi.imageKind AS imageKind, mi.metaJson AS metaJson
        """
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
        val maxImdb: Double? = null,
        val minMyRating: Double? = null,
        /** «المشاهدة»: unconstrained, unwatched, watched or «أتابعها الآن». */
        val watchState: SmartListWatchState = SmartListWatchState.ANY,
        /** «قائمة الانتظار»: true/false/null; works and series only. */
        val inWatchlist: Boolean? = null,
        /** «أعجبني»: true/false/null. */
        val liked: Boolean? = null,
        /** «المراجعة»: true = has a review, false = no review, null = unconstrained. */
        val reviewed: Boolean? = null,
        /** TMDB genre ids, matched as "any of"; empty means "any genre". */
        val genreIds: List<Int> = emptyList(),
        val maxMyRating: Double? = null,
        val unratedOnly: Boolean = false,
        val watchedWithinDays: Int? = null,
        val addedWithinDays: Int? = null,
        val ratedWithinDays: Int? = null,
        /** True: only rows in the library; false: only rows outside it; null: no rule. */
        val inLibrary: Boolean? = null,
        /** Only rows that are also in this manual list. */
        val memberOfListId: Long? = null,
        /** One show's episodes; an episode scope only. */
        val showId: Long? = null,
        /** One season's episodes; an episode scope only. */
        val seasonNumber: Int? = null,
        /** «أنمي فقط»: Japanese anime over the stored raw origin. */
        val animeOnly: Boolean = false,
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
        validateScope(params)
        // The list id is inlined as a number, never bound: it appears inside correlated subqueries
        // (columns, order, conditions), and adding a parameter per appearance would renumber every
        // argument the plan already binds. It is an id of a row this process read, not user text.
        val listId = params.excludedListId?.also { require(it >= 0) { "A list id cannot be negative" } }
        val scope = params.scope
        val (where, whereArgs) = conditions(params, scope, listId)
        if (scope.isListItem) {
            val itemType = scope.listItemTypeRaw
                ?: error("A manual-item scope must name one item type")
            val (source, sourceArgs) = manualItemsSource(itemType)
            return Piece(
                columns = manualItemColumns(scope, listId),
                source = "FROM ($source) AS mi",
                where = where,
                order = order(params, scope, listId),
                args = sourceArgs + whereArgs,
            )
        }
        val (sources, sourceArgs) = sources(scope)
        val catalog = catalog(sources)
        val episodes = scope == SmartListScope.EPISODES
        return Piece(
            columns = if (episodes) episodeColumns(listId) else workColumns(listId),
            source = if (episodes) episodeFrom(catalog) else workFrom(catalog),
            where = where,
            order = order(params, scope, listId),
            // The sources are part of the statement, so their values come first, exactly as the
            // SQL reads them: the subquery is written before the outer WHERE.
            args = sourceArgs + whereArgs,
        )
    }

    @Suppress("CyclomaticComplexMethod")
    private fun validateScope(params: Params) {
        val scope = params.scope
        require(scope.supportsImdb || (params.minImdb == null && params.maxImdb == null)) {
            "This scope cannot carry an IMDb rule"
        }
        require(scope.supportsWatchlist || params.inWatchlist == null) {
            "This scope cannot carry a watchlist rule"
        }
        require(scope.supportsWatchState || params.watchState == SmartListWatchState.ANY) {
            "This scope cannot carry a watch-state rule"
        }
        require(scope.supportsYear || (params.yearFrom == null && params.yearTo == null)) {
            "This scope cannot carry a year rule"
        }
        require(scope.supportsLibrary || params.inLibrary == null) {
            "This scope cannot carry a library rule"
        }
        require(scope.supportsWatchedWithin || params.watchedWithinDays == null) {
            "This scope cannot carry a watched-within rule"
        }
        require(scope.supportsAddedWithin || params.addedWithinDays == null) {
            "This scope cannot carry an added-within rule"
        }
        require(scope.genreSupported || params.genreIds.isEmpty()) {
            "This scope cannot carry a genre rule"
        }
        require(scope.supportsShow || params.showId == null) {
            "A show rule belongs to an episode scope"
        }
        require(scope.seasonSupported || params.seasonNumber == null) {
            "A season rule belongs to an episode scope"
        }
        require(scope.animeSupported || !params.animeOnly) {
            "An anime rule does not belong to this scope"
        }
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private fun conditions(
        params: Params,
        scope: SmartListScope,
        listId: Long?,
    ): Pair<String, List<Any>> {
        val conditions = mutableListOf<String>()
        val args = mutableListOf<Any>()
        val episodes = scope == SmartListScope.EPISODES
        val listItems = scope.isListItem

        when (scope) {
            SmartListScope.MOVIES -> {
                conditions += "m.mediaType = ?"
                args += "movie"
            }
            SmartListScope.SERIES -> {
                conditions += "m.mediaType = ?"
                args += "tv"
                // «أنمي فقط» is a legacy condition saved on series lists before the independent
                // Anime category existed. Such a list still means anime series, so the default
                // non-anime isolation must not cancel it out and leave it empty.
                if (!params.animeOnly) {
                    conditions += "COALESCE(${animePredicate(args)}, 0) = 0"
                }
            }
            SmartListScope.ANIME -> {
                conditions += "m.mediaType = ?"
                args += "tv"
                conditions += animePredicate(args)
            }
            else -> Unit
        }
        if (!listItems && params.hideAdult) {
            conditions += if (episodes) {
                "COALESCE(s.isAdult, 0) = 0"
            } else {
                "COALESCE(m.isAdult, 0) = 0"
            }
        }
        if (!listItems) {
            val year = if (episodes) "s.releaseDate" else "m.releaseDate"
            params.yearFrom?.let {
                conditions += "length($year) >= 4 AND CAST(substr($year, 1, 4) AS INTEGER) >= ?"
                args += it.toLong()
            }
            params.yearTo?.let {
                conditions += "length($year) >= 4 AND CAST(substr($year, 1, 4) AS INTEGER) <= ?"
                args += it.toLong()
            }
            val imdb = if (episodes) "er.rating" else "m.imdbRating"
            params.minImdb?.let {
                conditions += "$imdb IS NOT NULL AND $imdb >= ?"
                args += it
            }
            params.maxImdb?.let {
                conditions += "$imdb IS NOT NULL AND $imdb <= ?"
                args += it
            }
        }
        membershipRules(params, scope, conditions, args)
        personalRules(params, scope, listId, conditions, args)
        if (episodes) {
            episodeWatchState(params.watchState)?.let(conditions::add)
        } else if (!listItems) {
            workWatchState(params.watchState)?.let(conditions::add)
        }
        if (!episodes && !listItems) {
            params.inWatchlist?.let { inWatchlist ->
                conditions += "COALESCE(um.isInWatchlist, 0) = ${if (inWatchlist) 1 else 0}"
            }
        }
        params.liked?.let { liked ->
            val expression = when {
                listItems -> manualItemLiked(listId)
                episodes -> episodeLiked(listId)
                else -> workLiked(listId)
            }
            conditions += "$expression = ${if (liked) 1 else 0}"
        }
        params.excludedListId?.let { excluded ->
            val key = when {
                listItems -> "mi.itemKey"
                episodes -> EPISODE_KEY
                else -> WORK_KEY
            }
            conditions += "NOT EXISTS (SELECT 1 FROM smart_list_exclusions x " +
                "WHERE x.listId = ? AND x.targetKey = $key)"
            args += excluded
        }
        // A definition with everything off still needs a clause so the SQL stays valid.
        return (conditions.ifEmpty { listOf("1 = 1") }.joinToString(" AND ")) to args
    }

    /** The one anime SQL predicate: Japanese animation series (genre 16 ∧ JP/ja). */
    @Suppress("ReturnCount")
    private fun animePredicate(args: MutableList<Any>): String {
        args += "JP"
        args += "ja"
        return "(instr(',' || COALESCE(m.genreIds, '') || ',', ',16,') > 0 " +
            "AND (instr(',' || COALESCE(m.originCountries, '') || ',', ',' || ? || ',') > 0 " +
            "OR m.originalLanguage = ?))"
    }

    /**
     * The rules about where a row already lives: genres, episode show/season, library membership
     * and membership of a manual list.
     */
    private fun membershipRules(
        params: Params,
        scope: SmartListScope,
        conditions: MutableList<String>,
        args: MutableList<Any>,
    ) {
        val episodes = scope == SmartListScope.EPISODES
        val listItems = scope.isListItem
        if (params.animeOnly) {
            require(!episodes && !listItems) { "An anime rule belongs to a works scope" }
            conditions += "m.mediaType = 'tv' AND ${animePredicate(args)}"
        }
        if (params.genreIds.isNotEmpty()) {
            val anyOf = params.genreIds.map {
                args += it.toString()
                "instr(',' || COALESCE(m.genreIds, '') || ',', ',' || ? || ',') > 0"
            }
            conditions += anyOf.joinToString(" OR ", prefix = "(", postfix = ")")
        }
        params.showId?.let {
            require(episodes) { "A show rule belongs to an episode scope" }
            conditions += "e.showId = ?"
            args += it
        }
        params.seasonNumber?.let {
            require(episodes) { "A season rule belongs to an episode scope" }
            conditions += "e.season = ?"
            args += it.toLong()
        }
        libraryMembership(params, scope, conditions)
        params.memberOfListId?.let { memberId ->
            val key = when {
                listItems -> "mi.itemKey"
                episodes -> EPISODE_KEY
                else -> WORK_KEY
            }
            conditions += "EXISTS (SELECT 1 FROM custom_list_items i " +
                "WHERE i.listId = ? AND i.itemKey = $key)"
            args += memberId
        }
    }

    /**
     * «في مكتبتي» / «ليست في مكتبتي».
     *
     * A work asks whether it has a library row. An episode asks the same of its **show**: the
     * library stores shows, and an episode is in the library because the series is. Episodes are
     * always library-only — the device has no catalogue of every show's episodes to scan — so
     * their condition is unconditional and the rule itself is not offered.
     */
    private fun libraryMembership(
        params: Params,
        scope: SmartListScope,
        conditions: MutableList<String>,
    ) {
        val episodes = scope == SmartListScope.EPISODES
        if (scope.isListItem) return
        val present = if (!episodes) {
            "um.mediaId IS NOT NULL"
        } else {
            "EXISTS (SELECT 1 FROM user_media um2 WHERE um2.mediaType = e.mediaType " +
                "AND um2.mediaId = e.showId)"
        }
        when {
            episodes -> conditions += present
            params.inLibrary == true -> conditions += present
            params.inLibrary == false -> conditions += "NOT ($present)"
            else -> Unit
        }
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
        scope: SmartListScope,
        listId: Long?,
        conditions: MutableList<String>,
        args: MutableList<Any>,
    ) {
        val myRating = ratingExpression(scope, listId)
        params.minMyRating?.let {
            conditions += "$myRating IS NOT NULL AND $myRating >= ?"
            args += it
        }
        params.maxMyRating?.let {
            conditions += "$myRating IS NOT NULL AND $myRating <= ?"
            args += it
        }
        if (params.unratedOnly) conditions += "$myRating IS NULL"
        params.reviewed?.let { hasReview ->
            // The same expression the row draws: a note written on this list's card counts.
            val review = reviewExpression(scope, listId)
            conditions += if (hasReview) "$review IS NOT NULL" else "$review IS NULL"
        }
        windowRules(params, scope, listId, conditions, args)
    }

    private fun ratingExpression(scope: SmartListScope, listId: Long?): String = when {
        scope.isListItem -> manualItemRating(listId)
        scope == SmartListScope.EPISODES -> episodeRating(listId)
        else -> workMyRating(listId)
    }

    private fun reviewExpression(scope: SmartListScope, listId: Long?): String = when {
        scope.isListItem -> manualItemReview(listId)
        scope == SmartListScope.EPISODES -> episodeReview(listId)
        else -> workReview(listId)
    }

    /**
     * Start of the calendar day [days] days ago counting today (today is day 1), in the
     * device zone at query time — the lower bound of a «خلال … يوم» window.
     */
    private fun windowStartMillis(nowMillis: Long, days: Int): Long {
        val zone = ZoneId.systemDefault()
        val firstDay = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            .minusDays((days - 1).coerceAtLeast(0).toLong())
        return firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    /**
     * The three «خلال … يوم» windows, measured back from [Params.nowMillis]: watched, rated and
     * added. An episode row has no «added» date and a manual-item row has no watched flag; the
     * domain/scope validation removes those clauses before they get here.
     */
    private fun windowRules(
        params: Params,
        scope: SmartListScope,
        listId: Long?,
        conditions: MutableList<String>,
        args: MutableList<Any>,
    ) {
        val episodes = scope == SmartListScope.EPISODES
        val listItems = scope.isListItem
        params.watchedWithinDays?.let { days ->
            val watchedAt = when {
                episodes -> "COALESCE(${ownRow(listId, "watchedDate", EPISODE_KEY)}, e.watchedAt)"
                listItems -> error("A manual-item scope has no watched-within rule")
                else -> "MAX(COALESCE(${ownRow(listId, "watchedDate", WORK_KEY)}, 0), " +
                    "$LAST_WATCHED_WORK)"
            }
            conditions += if (episodes) {
                "$watchedAt IS NOT NULL AND $watchedAt >= ?"
            } else {
                "$watchedAt >= ?"
            }
            args += windowStartMillis(params.nowMillis, days)
        }
        params.ratedWithinDays?.let { days ->
            val ratedAt = when {
                listItems ->
                    "COALESCE(${ownRow(listId, "ratedAt", "mi.itemKey")}, mi.ratedAt)"
                episodes ->
                    "COALESCE(${ownRow(listId, "ratedAt", EPISODE_KEY)}, e.ratedAt)"
                else ->
                    "COALESCE(${ownRow(listId, "ratedAt", WORK_KEY)}, um.ratedAt)"
            }
            conditions += "$ratedAt IS NOT NULL AND $ratedAt >= ?"
            args += windowStartMillis(params.nowMillis, days)
        }
        params.addedWithinDays?.let { days ->
            val addedAt = when {
                listItems ->
                    "COALESCE(${ownRow(listId, "addedAt", "mi.itemKey")}, mi.addedAt)"
                episodes -> error("An episode row has no added-within rule")
                else -> "COALESCE(${ownRow(listId, "addedAt", WORK_KEY)}, um.createdAt)"
            }
            conditions += "$addedAt IS NOT NULL AND $addedAt >= ?"
            args += windowStartMillis(params.nowMillis, days)
        }
    }

    private fun workWatchState(status: SmartListWatchState): String? = when (status) {
        SmartListWatchState.ANY -> null
        SmartListWatchState.UNWATCHED ->
            "NOT $WATCHED_EPISODE AND COALESCE(um.isWatched, 0) = 0"

        SmartListWatchState.WATCHED ->
            "(um.isWatched = 1 OR $WATCHED_EPISODE)"

        // «أتابعها الآن»: an episode of it was watched and the show itself is not finished. A film
        // has no episodes, so the first half is false and it can never appear in this list.
        SmartListWatchState.IN_PROGRESS ->
            "$WATCHED_EPISODE AND COALESCE(um.isWatched, 0) = 0"
    }

    private fun episodeWatchState(status: SmartListWatchState): String? = when (status) {
        SmartListWatchState.ANY -> null
        SmartListWatchState.UNWATCHED -> "e.isWatched = 0"
        SmartListWatchState.WATCHED -> "e.isWatched = 1"
        // «أتابعها الآن» is a fact of the show, not of its episode rows; the domain refuses it here.
        SmartListWatchState.IN_PROGRESS -> "1 = 0"
    }

    // The like of a work is rendered by [workLiked] (a list row first, the library second); the
    // episode's by [episodeLiked], so both the row and the rule read one expression.

    /** A total order with an identity tie-break: no row moves or repeats between pages. */
    @Suppress("CyclomaticComplexMethod")
    private fun order(params: Params, scope: SmartListScope, listId: Long?): String {
        val episodes = scope == SmartListScope.EPISODES
        val listItems = scope.isListItem
        val id = when {
            listItems -> "mi.itemKey"
            episodes -> "e.mediaType, e.showId, e.season, e.episode"
            else -> "m.mediaType, m.mediaId"
        }
        val year = if (episodes) "s.releaseDate" else "m.releaseDate"
        val rating = ratingExpression(scope, listId)
        val first = when (params.sort) {
            SmartListSort.RELEVANCE -> when {
                listItems -> "($rating IS NULL), $rating DESC, mi.title COLLATE NOCASE ASC"
                episodes -> "(er.rating IS NULL), er.rating DESC, $year DESC"
                else -> "(m.imdbRating IS NULL), m.imdbRating DESC, $year DESC"
            }

            // Only the editor's live preview still reads this order: a saved list's rows are ranked
            // in Kotlin with the app's Arabic comparator (ع4), because SQL cannot fold أ/ا.
            SmartListSort.NAME -> if (listItems) {
                "mi.title COLLATE NOCASE ASC"
            } else {
                "title COLLATE NOCASE ASC"
            }
            SmartListSort.ADDED -> when {
                listItems ->
                    "COALESCE(${ownRow(listId, "addedAt", "mi.itemKey")}, mi.addedAt, 0) DESC"
                episodes -> "COALESCE(e.watchedAt, 0) DESC"
                else ->
                    "COALESCE(${ownRow(listId, "addedAt", WORK_KEY)}, um.createdAt, 0) DESC"
            }
            SmartListSort.RATING -> "($rating IS NULL), $rating DESC"

            SmartListSort.PUBLIC_RATING -> when {
                listItems -> "mi.title COLLATE NOCASE ASC"
                episodes -> "(er.rating IS NULL), er.rating DESC"
                else -> "(m.imdbRating IS NULL), m.imdbRating DESC"
            }

            SmartListSort.YEAR -> if (listItems) {
                "mi.title COLLATE NOCASE ASC"
            } else {
                "$year DESC"
            }
        }
        return "ORDER BY $first, $id ASC"
    }
}
