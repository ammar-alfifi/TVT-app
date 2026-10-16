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
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import retrofit2.HttpException
import java.io.IOException

/** Shared paging constants (TMDB serves 20 items per page). */
internal object BrowsePaging {
    const val PAGE_SIZE = 20
    const val FIRST_PAGE = 1
    const val MONETIZATION_FLATRATE = "flatrate"

    /** The "رائج سعودي" feed always fetches by popularity within the Saudi region. */
    const val TRENDING_SORT = "popularity.desc"
    const val TRENDING_REGION = "SA"

    /** Ceiling for the pre-insert rating resolution; a slower page degrades to the provider order. */
    const val RATING_RESOLVE_TIMEOUT_MILLIS = 15_000L
}

/**
 * Offline-first RemoteMediator: fetches one TMDB page per [load] and commits it to Room together
 * with the next-page cursor, so the paging source always reads from the local store.
 */
@OptIn(ExperimentalPagingApi::class)
internal class BrowseRemoteMediator(
    private val filters: BrowseFilters,
    private val tmdbApi: TmdbApi,
    private val browseDao: BrowseDao,
    private val remoteKeyDao: RemoteKeyDao,
    private val transactionRunner: TransactionRunner,
    private val ratingsRepository: RatingsRepository,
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

    /** Final insert order: POPULARITY → votes desc, RATING → score desc, otherwise provider order. */
    private fun rank(
        items: List<MediaSummary>,
        ratings: Map<MediaRef, RatingValue?>,
    ): List<Pair<MediaSummary, RatingValue?>> {
        val pairs = items.map { it to ratings[MediaRef(it.mediaType, it.mediaId)] }
        return when (filters.sort) {
            // Unknown values sort last; the stable sort keeps the provider order for ties.
            SortOption.POPULARITY -> pairs.sortedByDescending { it.second?.votes ?: Int.MIN_VALUE }
            SortOption.RATING -> pairs.sortedByDescending { it.second?.value ?: Double.NEGATIVE_INFINITY }
            SortOption.NEWEST, SortOption.OLDEST -> pairs
        }
    }

    /** Only a *known* vote count below the floor is dropped; an unresolved title stays visible. */
    private fun belowMinVotes(rating: RatingValue?): Boolean =
        rating?.votes?.let { it < filters.minImdbVotes } == true

    private suspend fun fetch(page: Int): TmdbPagedResponse = when (filters.mode) {
        // "رائج سعودي": popularity within what streams on Saudi platforms. Genre/year/provider
        // filters are ignored, exactly like the old trending tab did.
        BrowseMode.TRENDING -> tmdbApi.discover(
            kind = filters.kind.raw,
            language = filters.language,
            page = page,
            sortBy = BrowsePaging.TRENDING_SORT,
            watchRegion = BrowsePaging.TRENDING_REGION,
            monetization = BrowsePaging.MONETIZATION_FLATRATE,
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
}

private fun Set<Int>.joinedOrNull(): String? =
    takeIf { it.isNotEmpty() }?.sorted()?.joinToString(",")

/** Series use `first_air_date.*` for the date-based sorts. */
private fun SortOption.apiValueFor(kind: MediaKind): String = when (this) {
    SortOption.NEWEST -> if (kind == MediaKind.SERIES) "first_air_date.desc" else apiValue
    SortOption.OLDEST -> if (kind == MediaKind.SERIES) "first_air_date.asc" else apiValue
    else -> apiValue
}
