package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.mapper.toBrowseItem
import com.alfifi.tvtracker.core.data.mapper.toSummary
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException
import timber.log.Timber
import java.io.IOException
import java.security.MessageDigest
import java.time.Clock
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The catalog half of a smart list: fetches candidate works from TMDB and stores them locally.
 *
 * The rules are **not** evaluated here. This only widens the local catalog so the one existing
 * query has more to filter: a work it stores that does not match is simply not returned, and a work
 * that matches is returned by the same plan that has always answered — no rule is implemented twice.
 *
 * The honest limit: "any work" means what `tmdb/discover` can hand over page by page. Episodes are
 * never discovered, and a rule only the device knows (my rating, watchlist, liked, watched) cannot
 * be fetched, so those definitions are [SmartListCatalogResult.Unsupported].
 */
@Singleton
class SmartListCatalogSource @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val browseDao: BrowseDao,
    private val ratingsRepository: RatingsRepository,
    private val transactionRunner: TransactionRunner,
    private val clock: Clock,
) {

    /** One fetch at a time: two screens opening the same list must not request page 3 twice. */
    private val mutex = Mutex()

    /** True when the rules are knowable by TMDB, so a fetch can add something. */
    fun supports(definition: SmartListDefinition): Boolean = SmartListCatalogRules.supports(definition)

    /**
     * One page of candidates, fetched in the order the list itself shows ([sort]): the page TMDB
     * hands over must be the one the list draws, or «تحميل المزيد» adds rows the top of the screen
     * would never have shown.
     */
    suspend fun fetchPage(
        definition: SmartListDefinition,
        sort: SmartListSort = SmartListSort.RELEVANCE,
    ): SmartListCatalogResult {
        if (!supports(definition)) return SmartListCatalogResult.Unsupported
        return mutex.withLock { fetchLocked(definition, sort) }
    }

    @Suppress("ReturnCount", "LongMethod") // failure exits (network, proxy) and one result; each is clear.
    private suspend fun fetchLocked(
        definition: SmartListDefinition,
        sort: SmartListSort,
    ): SmartListCatalogResult {
        val label = labelFor(definition, sort)
        val page = (browseDao.maxOrderIndex(label) ?: 0) + 1
        val now = clock.millis()
        val fetched = mutableListOf<FetchedKind>()
        try {
            SmartListCatalogRules.kindsOf(definition.scope).forEach { kind ->
                val order = SmartListCatalogRules.order(kind, sort)
                // One call normally; anime (the category or the legacy rule) asks both sides of
                // its OR rule separately because TMDB ANDs origin and language, while the SQL
                // rule accepts either.
                SmartListCatalogRules.discoverVariants(
                    definition.conditions,
                    kind,
                    forceAnime = SmartListCatalogRules.animeFetch(definition),
                ).forEach { params ->
                    val response = tmdbApi.discover(
                        kind = kind.raw,
                        language = TmdbLanguage.title,
                        page = page,
                        sortBy = order.sortBy,
                        voteCountGte = order.voteCountGte,
                        // The plan filters by genre in SQL; the fetch narrows to the same genre so
                        // a page of candidates is not wasted on works the rule will reject.
                        withGenres = params.withGenres,
                        withOriginalLanguage = params.withOriginalLanguage,
                        withOriginCountry = params.withOriginCountry,
                        releaseYear = params.releaseYear,
                        airYear = params.airYear,
                        releaseDateGte = params.releaseDateGte,
                        firstAirDateGte = params.firstAirDateGte,
                    )
                    fetched += FetchedKind(
                        summaries = response.results.map { dto -> dto.toSummary(kind.raw) },
                        endReached = response.results.isEmpty() ||
                            page >= (response.totalPages ?: Int.MAX_VALUE),
                    )
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            // A network failure adds nothing and hides nothing: what the device holds stays.
            Timber.w(error, "تعذّر جلب أعمال الكتالوج للقائمة الذكية")
            return SmartListCatalogResult.Failed
        } catch (error: HttpException) {
            Timber.w(error, "رفض الوسيط طلب الكتالوج")
            return SmartListCatalogResult.Failed
        }

        // The two anime queries overlap by design: deduplicate by the app's work identity before
        // resolve/store so the same work is not requested or counted twice.
        val summaries = fetched.flatMap { kind -> kind.summaries }
            .distinctBy { summary -> summary.mediaType to summary.mediaId }
        // A relevance or public-rating page is ordered by the very score the plan sorts on,
        // and rows fetched without it land under every scored local work: «تحميل المزيد» would
        // add rows nobody sees on top.
        val needsScores = SmartListCatalogRules.needsScores(definition, sort)
        val ratings = if (needsScores) resolveRatings(summaries) else emptyMap()
        val items = summaries.map { summary ->
            summary.toBrowseItem(
                label = label,
                orderIndex = page,
                fetchedAt = now,
                rating = ratings[MediaRef(summary.mediaType, summary.mediaId)],
            )
        }
        transactionRunner.run {
            if (items.isNotEmpty()) browseDao.insertAll(items)
            // The cache must not grow forever: a definition's pages share one label, and the rows of
            // a list the user deleted are read by nobody.
            browseDao.deleteStaleSmartRows(now - STALE_AFTER_MILLIS)
        }
        return SmartListCatalogResult.Stored(
            added = items.size,
            endReached = fetched.all { kind -> kind.endReached },
        )
    }

    /**
     * Best-effort through the same rating chain every other surface uses; a slow one is skipped.
     *
     * A skipped chain is logged, never silent: a relevance page stored without its scores sinks
     * below every scored local work, which looks like «the fetch added nothing» rather than a
     * network problem.
     */
    private suspend fun resolveRatings(
        summaries: List<MediaSummary>,
    ): Map<MediaRef, RatingValue?> {
        val scores = withTimeoutOrNull(RATINGS_TIMEOUT_MILLIS) {
            // runCatchingCancellable, not runCatching: swallowing the timeout's
            // CancellationException made the timed-out block return normally, so a parent
            // cancellation was stored as a real unrated page instead of propagating.
            runCatchingCancellable { ratingsRepository.resolveBrowse(summaries) }.getOrNull()
        }
        // A timeout or a failed chain is a fact worth a log line, not a silent empty page.
        if (scores == null) {
            Timber.w("تعذّر جلب تقييمات IMDb لصفحة الكتالوج؛ ستُخزَّن بلا تقييم")
        }
        return scores.orEmpty()
    }

    /**
     * The storage label of one fetch: `smart|<hash>|v=2`, never colliding with `browse|`.
     *
     * It names the **fetch**, not the definition: scope, the filters TMDB is actually asked for and
     * the order the page arrives in. A new schema version or a personal rule changes the results,
     * never the page TMDB hands back, so it must not orphan every stored page.
     */
    fun labelFor(
        definition: SmartListDefinition,
        sort: SmartListSort = SmartListSort.RELEVANCE,
    ): String = SmartListCatalogRules.labelFor(definition, sort)

    /** One page of one kind, and whether TMDB has anything after it. */
    private data class FetchedKind(val summaries: List<MediaSummary>, val endReached: Boolean)

    private companion object {
        const val RATINGS_TIMEOUT_MILLIS = 30_000L
        const val STALE_AFTER_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}

/** The ordering one `tmdb/discover` call asks for, with the vote floor that goes with it. */
internal data class DiscoverOrder(val sortBy: String, val voteCountGte: Int? = null)

/** One `tmdb/discover` call's filters, translated from a definition's years. */
internal data class DiscoverParams(
    /** `with_genres`: the proxy forwards it, and the genre rule needs the narrow fetch. */
    val withGenres: String? = null,
    /** The anime rule's server narrowing (Card 7): Japanese animation on the fetch. */
    val withOriginalLanguage: String? = null,
    /** The origin-country twin of the narrowing above (JP works in any language). */
    val withOriginCountry: String? = null,
    val releaseYear: Int? = null,
    val airYear: Int? = null,
    val releaseDateGte: String? = null,
    val firstAirDateGte: String? = null,
)

/**
 * The decisions that decide *whether* and *what* to fetch, kept apart from the fetch itself.
 *
 * Pure functions on purpose: they are the part a unit test can pin without a network, a database or
 * a clock — and the part whose mistakes are silent (a wrong year translation fetches the wrong page
 * and nothing fails).
 */
internal object SmartListCatalogRules {

    /** Watch states a fetched row (no watch history) can satisfy: not watched, or unconstrained. */
    private val FETCHABLE_WATCH_STATES = setOf(
        SmartListWatchState.ANY,
        SmartListWatchState.UNWATCHED,
    )

    private const val HASH_CHARS = 16

    private const val POPULARITY_SORT = "popularity.desc"
    private const val TOP_RATED_SORT = "vote_average.desc"
    private const val NEWEST_MOVIE_SORT = "primary_release_date.desc"
    private const val NEWEST_SERIES_SORT = "first_air_date.desc"

    /** Below this many votes a perfect average is noise, not a recommendation. */
    const val MIN_RELEVANCE_VOTES = 50

    /**
     * Whether a **fetched** row could join this list at all.
     *
     * A fetched row is a bare `browse_items` work: it has no library row, no list row, no episode,
     * no score of mine, no note and no watch date. A rule that *needs* one of those facts can never
     * accept such a row — so the list is already showing every result that can exist and a fetch
     * would only grow the catalog with rows the rules reject.
     *
     * The **negative** facts are the exceptions: a fetched row has no library row, is not on the
     * watchlist, is not liked and has no review, so «ليست في مكتبتي»، «ليست في قائمة الانتظار»،
     * «لم يعجبني» and «بلا مراجعة» accept it and are fetchable. Their positive counterparts (and
     * «في مكتبتي») need a local record, stay unfetchable, and their local answer is complete.
     */
    fun supports(definition: SmartListDefinition): Boolean {
        val conditions = definition.conditions
        return definition.scope.supportsCatalog &&
            conditions.minMyRating == null &&
            conditions.maxMyRating == null &&
            conditions.reviewed != true &&
            conditions.watchedWithinDays == null &&
            conditions.addedWithinDays == null &&
            conditions.ratedWithinDays == null &&
            conditions.inLibrary != true &&
            conditions.memberOfListId == null &&
            conditions.showId == null &&
            conditions.seasonNumber == null &&
            conditions.inWatchlist != true &&
            conditions.liked != true &&
            conditions.watchState in FETCHABLE_WATCH_STATES
    }

    /** True when a fetched row needs its IMDb score resolved before it is stored. */
    fun needsScores(definition: SmartListDefinition, sort: SmartListSort): Boolean =
        definition.conditions.minImdbRating != null ||
            definition.conditions.maxImdbRating != null ||
            sort == SmartListSort.RELEVANCE ||
            sort == SmartListSort.PUBLIC_RATING

    /** True when the definition narrows its fetch to Japanese animation on both OR sides. */
    fun animeFetch(definition: SmartListDefinition): Boolean =
        definition.conditions.animeOnly || definition.scope == SmartListScope.ANIME

    /** Which TMDB kind(s) a scope may draw from. */
    fun kindsOf(scope: SmartListScope): List<MediaKind> = when (scope) {
        SmartListScope.MOVIES -> listOf(MediaKind.MOVIE)
        SmartListScope.SERIES, SmartListScope.ANIME -> listOf(MediaKind.SERIES)
        SmartListScope.WORKS -> listOf(MediaKind.MOVIE, MediaKind.SERIES)
        SmartListScope.EPISODES,
        SmartListScope.CHARACTERS,
        SmartListScope.PERSONS,
        SmartListScope.SEASONS,
        -> emptyList()
    }

    /**
     * A single year is TMDB's own integer filter; a floor-only rule is a date bound. A **ceiling
     * only** sends nothing: the proxy forwards no `*.lte`, so the query applies it instead — asking
     * TMDB for a filter it ignores would look like a working narrowing that never narrows.
     */
    fun discoverParams(
        conditions: SmartListConditions,
        kind: MediaKind,
    ): DiscoverParams = discoverVariants(conditions, kind).first()

    /**
     * The discover call(s) one kind needs for these conditions.
     *
     * Normally one call. «أنمي فقط» matches `origin JP OR original_language ja` in SQL, while
     * TMDB ANDs filters, so it asks the origin side and the language side as two calls and merges
     * their pages by work identity. A single call with both filters would keep only the
     * intersection and miss works whose origin list is absent but whose language is `ja`.
     */
    fun discoverVariants(
        conditions: SmartListConditions,
        kind: MediaKind,
        forceAnime: Boolean = false,
    ): List<DiscoverParams> {
        val anime = forceAnime || conditions.animeOnly
        val year = conditions.singleYear()
        val floor = conditions.yearFloor()
        val base = DiscoverParams(
            // «أي من الأنواع» is TMDB's own OR: `with_genres=28|35`. A comma here would mean AND
            // and quietly turn «أكشن أو خيال علمي» into «أكشن وخيال علمي».
            // Anime-only fetches send genre 16 alone: OR-ing the user's genres in
            // (`16|28`) would fill the one fetched page with non-anime rows the SQL rule
            // then discards; the SQL narrows by the user's genres locally instead.
            withGenres = if (anime) {
                com.alfifi.tvtracker.core.domain.model.AnimeClassification.ANIMATION_GENRE_ID
                    .toString()
            } else {
                conditions.genreIds.sorted().distinct().joinToString("|").takeIf { it.isNotEmpty() }
            },
            releaseYear = year.takeIf { kind == MediaKind.MOVIE },
            airYear = year.takeIf { kind == MediaKind.SERIES },
            releaseDateGte = floor.takeIf { kind == MediaKind.MOVIE },
            firstAirDateGte = floor.takeIf { kind == MediaKind.SERIES },
        )
        if (!anime) return listOf(base)
        return listOf(
            base.copy(withOriginCountry = "JP"),
            base.copy(withOriginalLanguage = "ja"),
        )
    }

    /**
     * The order one discover call asks for, and the vote floor that keeps it honest.
     *
     * Only the orders TMDB can actually sort by are sent; the rest fall back to popularity, and the
     * plan's own SQL re-orders the rows it receives. `vote_count.gte` is forwarded by the proxy (the
     * explore screen already sends it), and it is what stops `vote_average.desc` from lifting a
     * ten-vote film above a thousand-vote one.
     */
    fun order(kind: MediaKind, sort: SmartListSort): DiscoverOrder = when (sort) {
        SmartListSort.RELEVANCE, SmartListSort.PUBLIC_RATING ->
            DiscoverOrder(TOP_RATED_SORT, MIN_RELEVANCE_VOTES)
        SmartListSort.YEAR -> DiscoverOrder(
            if (kind == MediaKind.MOVIE) NEWEST_MOVIE_SORT else NEWEST_SERIES_SORT,
        )
        // A local order (my score, the added date, the title) cannot be asked of TMDB.
        SmartListSort.NAME, SmartListSort.ADDED, SmartListSort.RATING ->
            DiscoverOrder(POPULARITY_SORT)
    }

    fun labelFor(
        definition: SmartListDefinition,
        sort: SmartListSort = SmartListSort.RELEVANCE,
    ): String {
        val shape = buildString {
            append(definition.scope.raw)
            // The fetched titles/posters are in the chosen languages: a switch starts a fresh
            // page sequence instead of appending English page 2 under Arabic page 1.
            append("|lang=").append(TmdbLanguage.title)
            append("|poster=").append(TmdbLanguage.poster)
            kindsOf(definition.scope).forEach { kind ->
                val order = order(kind, sort)
                append('|').append(kind.raw)
                // Every call's filters, in a fixed order; a null and a missing value read the same.
                discoverVariants(
                    definition.conditions,
                    kind,
                    forceAnime = animeFetch(definition),
                ).forEach { params ->
                    append(';').append(params.withGenres)
                    append(';').append(params.releaseYear)
                    append(';').append(params.airYear)
                    append(';').append(params.releaseDateGte)
                    append(';').append(params.firstAirDateGte)
                    append(';').append(params.withOriginCountry)
                    append(';').append(params.withOriginalLanguage)
                }
                // A definition that resolves IMDb scores stores them on its rows; one that does not
                // stores them empty. Sharing a label would let one overwrite the other's rows.
                if (definition.conditions.minImdbRating != null ||
                    definition.conditions.maxImdbRating != null
                ) {
                    append(";imdb")
                }
                // The order is part of the page, so it is part of the label: a name-ordered list
                // must not serve the best-rated page stored by another list's fetch.
                append(';').append(order.sortBy)
                append(';').append(order.voteCountGte)
            }
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(shape.toByteArray())
            .joinToString(separator = "") { byte -> String.format(Locale.US, "%02x", byte) }
        // Version policy: bump this number whenever the digest shape above changes, so rows
        // fetched under an older shape are never served as this shape's page (owner-decided,
        // same rule as BrowseFilters.label).
        return "smart|${digest.take(HASH_CHARS)}|v=3"
    }

    /** `releaseYear`'s twin for series: TMDB's own integer year filter. */
    private fun SmartListConditions.singleYear(): Int? = yearFrom?.takeIf { it == yearTo }

    /** A lower bound TMDB understands; the upper bound is the query's job. */
    private fun SmartListConditions.yearFloor(): String? =
        yearFrom?.takeIf { it != yearTo }?.let { "$it-01-01" }
}
