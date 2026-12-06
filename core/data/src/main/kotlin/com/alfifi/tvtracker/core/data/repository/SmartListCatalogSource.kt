package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toBrowseItem
import com.alfifi.tvtracker.core.data.mapper.toSummary
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListScope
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

    suspend fun fetchPage(definition: SmartListDefinition): SmartListCatalogResult {
        if (!supports(definition)) return SmartListCatalogResult.Unsupported
        return mutex.withLock { fetchLocked(definition) }
    }

    @Suppress("ReturnCount") // two failure exits (network, proxy) and one result; each is clear.
    private suspend fun fetchLocked(definition: SmartListDefinition): SmartListCatalogResult {
        val label = labelFor(definition)
        val page = (browseDao.maxOrderIndex(label) ?: 0) + 1
        val now = clock.millis()
        val fetched = mutableListOf<FetchedKind>()
        try {
            SmartListCatalogRules.kindsOf(definition.scope).forEach { kind ->
                val params = SmartListCatalogRules.discoverParams(definition.conditions, kind)
                val response = tmdbApi.discover(
                    kind = kind.raw,
                    language = TmdbLanguage.title,
                    page = page,
                    sortBy = POPULARITY_SORT,
                    // The plan filters by genre in SQL; the fetch narrows to the same genre so a
                    // page of candidates is not wasted on works the rule will reject.
                    withGenres = params.withGenres,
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

        val summaries = fetched.flatMap { kind -> kind.summaries }
        val ratings = definition.conditions.minImdbRating?.let { resolveRatings(summaries) }.orEmpty()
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

    /** Best-effort through the same rating chain every other surface uses; a slow one is skipped. */
    private suspend fun resolveRatings(summaries: List<MediaSummary>) = withTimeoutOrNull(
        RATINGS_TIMEOUT_MILLIS,
    ) {
        runCatching { ratingsRepository.resolveBrowse(summaries) }.getOrNull()
    }.orEmpty()

    /** The storage label of one definition: `smart|<hash>|v=1`, never colliding with `browse|`. */
    fun labelFor(definition: SmartListDefinition): String = SmartListCatalogRules.labelFor(definition)

    /** One page of one kind, and whether TMDB has anything after it. */
    private data class FetchedKind(val summaries: List<MediaSummary>, val endReached: Boolean)

    private companion object {
        const val POPULARITY_SORT = "popularity.desc"
        const val RATINGS_TIMEOUT_MILLIS = 30_000L
        const val STALE_AFTER_MILLIS = 30L * 24 * 60 * 60 * 1000
    }
}

/** One `tmdb/discover` call's filters, translated from a definition's years. */
internal data class DiscoverParams(
    /** `with_genres`: the proxy forwards it, and the genre rule needs the narrow fetch. */
    val withGenres: String? = null,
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

    /** A status TMDB cannot filter by: those rules live in the user's own store. */
    private val FETCHABLE_STATUSES =
        setOf(SmartListPersonalStatus.ANY, SmartListPersonalStatus.UNWATCHED)

    private const val HASH_CHARS = 16

    /**
     * A fetched row is a bare `browse_items` work: it carries no library row, no list row and no
     * watch date, so every rule that reads one of those facts can never match what is fetched.
     * Fetching for such a definition would only grow the catalog with rows no rule can accept.
     * «غير مقيّمة» stays fetchable: a work with no score is exactly the row a fetch stores.
     */
    fun supports(definition: SmartListDefinition): Boolean {
        val conditions = definition.conditions
        return definition.scope != SmartListScope.EPISODES &&
            conditions.minMyRating == null &&
            conditions.maxMyRating == null &&
            !conditions.reviewedOnly &&
            conditions.watchedWithinDays == null &&
            conditions.addedWithinDays == null &&
            conditions.personalStatus in FETCHABLE_STATUSES
    }

    /** Which TMDB kind(s) a scope may draw from. */
    fun kindsOf(scope: SmartListScope): List<MediaKind> = when (scope) {
        SmartListScope.MOVIES -> listOf(MediaKind.MOVIE)
        SmartListScope.SERIES -> listOf(MediaKind.SERIES)
        SmartListScope.WORKS -> listOf(MediaKind.MOVIE, MediaKind.SERIES)
        SmartListScope.EPISODES -> emptyList()
    }

    /**
     * A single year is TMDB's own integer filter; a floor-only rule is a date bound. A **ceiling
     * only** sends nothing: the proxy forwards no `*.lte`, so the query applies it instead — asking
     * TMDB for a filter it ignores would look like a working narrowing that never narrows.
     */
    fun discoverParams(conditions: SmartListConditions, kind: MediaKind): DiscoverParams {
        val year = conditions.singleYear()
        val floor = conditions.yearFloor()
        return DiscoverParams(
            withGenres = conditions.genreId?.toString(),
            releaseYear = year.takeIf { kind == MediaKind.MOVIE },
            airYear = year.takeIf { kind == MediaKind.SERIES },
            releaseDateGte = floor.takeIf { kind == MediaKind.MOVIE },
            firstAirDateGte = floor.takeIf { kind == MediaKind.SERIES },
        )
    }

    /**
     * The label names the **fetch**, not the definition: scope and the filters TMDB is actually
     * asked for. A new schema version or a personal rule changes the results, never the page TMDB
     * hands back, so it must not orphan every stored page and start again from page one.
     */
    fun labelFor(definition: SmartListDefinition): String {
        val shape = buildString {
            append(definition.scope.raw)
            kindsOf(definition.scope).forEach { kind ->
                val params = discoverParams(definition.conditions, kind)
                append('|').append(kind.raw)
                // One call's filters, in a fixed order; a null and a missing value read the same.
                append(';').append(params.withGenres)
                append(';').append(params.releaseYear)
                append(';').append(params.airYear)
                append(';').append(params.releaseDateGte)
                append(';').append(params.firstAirDateGte)
            }
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(shape.toByteArray())
            .joinToString(separator = "") { byte -> String.format(Locale.US, "%02x", byte) }
        return "smart|${digest.take(HASH_CHARS)}|v=1"
    }

    /** `releaseYear`'s twin for series: TMDB's own integer year filter. */
    private fun SmartListConditions.singleYear(): Int? = yearFrom?.takeIf { it == yearTo }

    /** A lower bound TMDB understands; the upper bound is the query's job. */
    private fun SmartListConditions.yearFloor(): String? =
        yearFrom?.takeIf { it != yearTo }?.let { "$it-01-01" }
}
