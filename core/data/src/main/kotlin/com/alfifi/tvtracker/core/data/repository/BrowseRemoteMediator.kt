package com.alfifi.tvtracker.core.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import com.alfifi.tvtracker.core.data.mapper.toBrowseItem
import com.alfifi.tvtracker.core.data.mapper.toSummary
import com.alfifi.tvtracker.core.database.dao.BrowseDao
import com.alfifi.tvtracker.core.database.dao.RemoteKeyDao
import com.alfifi.tvtracker.core.database.entity.BrowseItemEntity
import com.alfifi.tvtracker.core.database.entity.RemoteKeyEntity
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SortOption
import com.alfifi.tvtracker.core.domain.model.rankBy
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import retrofit2.HttpException
import java.io.IOException
import java.time.Clock
import java.time.LocalDate

/** Shared paging constants (TMDB serves 20 items per page). */
internal object BrowsePaging {
    const val PAGE_SIZE = 20
    const val FIRST_PAGE = 1
    const val MONETIZATION_FLATRATE = "flatrate"

    /** The "رائج سعودي" feed always fetches by popularity within the Saudi region. */
    const val TRENDING_SORT = "popularity.desc"
    const val TRENDING_REGION = "SA"

    /**
     * "رائج" is genuinely Saudi: only the biggest Saudi platforms qualify, i.e. the top N of
     * `TmdbApi.watchProviders(kind, watchRegion = "SA")` by `display_priorities`, sent as
     * `with_watch_providers` (TMDB ORs the ids). A failed provider lookup degrades to the region +
     * monetization + recent-window filters alone.
     */
    const val TRENDING_PROVIDER_COUNT = 5

    /** "Recent" for the trending feed: the last twelve months of release/first-air dates. */
    const val TRENDING_WINDOW_MONTHS = 12L

    /** Ceiling for the pre-insert rating resolution; a slower page degrades to the provider order. */
    const val RATING_RESOLVE_TIMEOUT_MILLIS = 15_000L
}

/**
 * Offline-first RemoteMediator: fetches one TMDB page per [load] and commits it to Room together
 * with the next-page cursor, so the paging source always reads from the local store.
 *
 * The stored order is final from the first render: the page's IMDb statistics and global rank are
 * resolved *before* the insert, and the whole ordering for the page is then committed in one Room
 * transaction — nothing is ever re-sorted after the items have appeared.
 */
@OptIn(ExperimentalPagingApi::class)
internal class BrowseRemoteMediator(
    private val filters: BrowseFilters,
    private val tmdbApi: TmdbApi,
    private val browseDao: BrowseDao,
    private val remoteKeyDao: RemoteKeyDao,
    private val transactionRunner: TransactionRunner,
    private val ratingsRepository: RatingsRepository,
    private val rankRepository: RankRepository,
    private val clock: Clock,
) : RemoteMediator<Int, BrowseItemEntity>() {

    override suspend fun initialize(): InitializeAction =
        if (browseDao.count(filters.label) == 0) {
            InitializeAction.LAUNCH_INITIAL_REFRESH
        } else {
            InitializeAction.SKIP_INITIAL_REFRESH
        }

    override suspend fun load(
        loadType: LoadType,
        state: PagingState<Int, BrowseItemEntity>,
    ): MediatorResult = when (loadType) {
        // Browse feeds are append-only; there is nothing above the first page.
        LoadType.PREPEND -> MediatorResult.Success(endOfPaginationReached = true)
        LoadType.REFRESH -> loadPage(page = BrowsePaging.FIRST_PAGE, loadType = loadType)
        LoadType.APPEND -> append()
    }

    private suspend fun append(): MediatorResult {
        val key = remoteKeyDao.get(filters.label)
        val next = key?.nextPage
        return when {
            key == null || key.reachedEnd || next == null ->
                MediatorResult.Success(endOfPaginationReached = true)

            else -> loadPage(page = next, loadType = LoadType.APPEND)
        }
    }

    @Suppress("TooGenericExceptionCaught") // retrofit + okio surface IOException/HttpException here
    private suspend fun loadPage(page: Int, loadType: LoadType): MediatorResult = try {
        val response = fetch(page)
        val baseIndex = (page - BrowsePaging.FIRST_PAGE) * BrowsePaging.PAGE_SIZE
        val now = System.currentTimeMillis()
        // Deep-defence filter: never store an adult-flagged title, whatever the server returns.
        val summaries = response.results
            .filterNot { it.adult == true }
            .map { it.toSummary(filters.kind.raw) }
        // Resolve + rank *before* insertion so the stored order is final from the first render and
        // no later Room invalidation re-sorts the grid under the user.
        val ratings = resolveRatings(summaries)
        val items = rank(summaries, ratings)
            .filterNot { (_, rating) -> belowMinVotes(rating) }
            .mapIndexed { index, (summary, rating) ->
                summary.toBrowseItem(
                    label = filters.label,
                    orderIndex = baseIndex + index,
                    fetchedAt = now,
                    rating = rating,
                )
            }
        val endOfPagination = response.totalPages?.let { page >= it } ?: items.isEmpty()

        transactionRunner.run {
            if (loadType == LoadType.REFRESH) {
                browseDao.clear(filters.label)
                remoteKeyDao.clear(filters.label)
            }
            browseDao.insertAll(items)
            remoteKeyDao.put(
                RemoteKeyEntity(
                    label = filters.label,
                    nextPage = if (endOfPagination) null else page + 1,
                    reachedEnd = endOfPagination,
                    createdAt = now,
                ),
            )
        }
        MediatorResult.Success(endOfPaginationReached = endOfPagination)
    } catch (e: IOException) {
        MediatorResult.Error(e)
    } catch (e: HttpException) {
        MediatorResult.Error(e)
    }

    /**
     * IMDb statistics for the whole page through the batched bulk chain. Best-effort: a timeout or a
     * network failure degrades to the provider order with empty values rather than failing the page
     * (a genuine cancellation of the paging coroutine still propagates).
     */
    private suspend fun resolveRatings(items: List<MediaSummary>): Map<MediaRef, RatingValue?> {
        if (items.isEmpty()) return emptyMap()
        val outcome = runCatching {
            withTimeout(BrowsePaging.RATING_RESOLVE_TIMEOUT_MILLIS) {
                ratingsRepository.resolveBrowse(items)
            }
        }
        return outcome.getOrElse { error ->
            if (error is CancellationException && error !is TimeoutCancellationException) throw error
            emptyMap()
        }
    }

    /**
     * Final insert order. `POPULARITY`/`RATING` follow the global `/top` ranking linked through the
     * local TMDB→IMDb bridge: linked titles lead in `rank` order (best rank first), and whatever
     * could not be linked stays behind them in the provider's order. The date sorts keep the
     * provider order outright. When no ranking source answers at all, the provider order stands.
     */
    private suspend fun rank(
        items: List<MediaSummary>,
        ratings: Map<MediaRef, RatingValue?>,
    ): List<Pair<MediaSummary, RatingValue?>> {
        val pairs = items.map { it to ratings[MediaRef(it.mediaType, it.mediaId)] }
        val rankBy = filters.sort.rankBy
        if (rankBy == null) return pairs
        val ranks = rankRepository.ranking(rankBy, filters.minImdbVotes)
            .associate { it.imdbId to it.rank }
        val imdbIds = if (ranks.isEmpty()) {
            emptyMap()
        } else {
            ratingsRepository.cachedImdbIds(items)
        }
        // Stable sort: linked titles ordered by global rank, unlinked titles keep provider order.
        return pairs.sortedBy { (summary, _) ->
            ranks[imdbIds[MediaRef(summary.mediaType, summary.mediaId)]] ?: UNRANKED
        }
    }

    /** Only a *known* vote count below the floor is dropped; an unresolved title stays visible. */
    private fun belowMinVotes(rating: RatingValue?): Boolean =
        rating?.votes?.let { it < filters.minImdbVotes } == true

    private suspend fun fetch(page: Int): TmdbPagedResponse = when (filters.mode) {
        // "رائج سعودي": recent popularity within what streams on the biggest Saudi platforms.
        // Genre/year/provider filters are ignored, exactly like the old trending tab did.
        BrowseMode.TRENDING -> tmdbApi.discover(
            kind = filters.kind.raw,
            language = filters.language,
            page = page,
            sortBy = BrowsePaging.TRENDING_SORT,
            providers = saudiProviders(),
            watchRegion = BrowsePaging.TRENDING_REGION,
            monetization = BrowsePaging.MONETIZATION_FLATRATE,
            releaseDateGte = trendingWindowStart().takeIf { filters.kind == MediaKind.MOVIE },
            firstAirDateGte = trendingWindowStart().takeIf { filters.kind == MediaKind.SERIES },
        )

        BrowseMode.DISCOVER -> tmdbApi.discover(
            kind = filters.kind.raw,
            language = filters.language,
            page = page,
            sortBy = filters.sort.apiValueFor(filters.kind),
            withGenres = filters.includedGenres.joinedOrNull(),
            withoutGenres = filters.excludedGenres.joinedOrNull(),
            providers = filters.providerIds.joinedOrNull(),
            watchRegion = filters.region.takeIf { it.isNotBlank() },
            monetization = BrowsePaging.MONETIZATION_FLATRATE,
            releaseYear = filters.year.takeIf { filters.kind == MediaKind.MOVIE },
            airYear = filters.year.takeIf { filters.kind == MediaKind.SERIES },
        )
    }

    /**
     * The biggest Saudi streaming platforms — the top [BrowsePaging.TRENDING_PROVIDER_COUNT] of
     * `watchProviders(kind, "SA")` by `display_priorities` — joined as `with_watch_providers`.
     * Best-effort: a failed lookup degrades to the region + monetization + window filters alone.
     */
    private suspend fun saudiProviders(): String? = runCatching {
        tmdbApi.watchProviders(
            kind = filters.kind.raw,
            language = filters.language,
            watchRegion = BrowsePaging.TRENDING_REGION,
        )
    }.getOrNull()
        ?.results
        ?.sortedBy { it.displayPriority ?: Int.MAX_VALUE }
        ?.take(BrowsePaging.TRENDING_PROVIDER_COUNT)
        ?.joinToString(",") { it.providerId.toString() }
        ?.takeIf { it.isNotBlank() }

    /** First day of the trending window (ISO date), e.g. `2025-10-16` for a twelve-month window. */
    private fun trendingWindowStart(): String =
        LocalDate.now(clock).minusMonths(BrowsePaging.TRENDING_WINDOW_MONTHS).toString()
}

private fun Set<Int>.joinedOrNull(): String? =
    takeIf { it.isNotEmpty() }?.sorted()?.joinToString(",")

/** Rank used for titles the global ranking could not link: they sort behind every ranked title. */
private const val UNRANKED = Int.MAX_VALUE

/** Series use `first_air_date.*` for the date-based sorts. */
private fun SortOption.apiValueFor(kind: MediaKind): String = when (this) {
    SortOption.NEWEST -> if (kind == MediaKind.SERIES) "first_air_date.desc" else apiValue
    SortOption.OLDEST -> if (kind == MediaKind.SERIES) "first_air_date.asc" else apiValue
    else -> apiValue
}
