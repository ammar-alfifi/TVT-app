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
import com.alfifi.tvtracker.core.domain.model.AnimeClassification
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SortOption
import com.alfifi.tvtracker.core.domain.model.rankBy
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import com.alfifi.tvtracker.core.network.model.TmdbPagedResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

    /** Ceiling for the pre-insert rating resolution; a slower page degrades to the provider order. */
    const val RATING_RESOLVE_TIMEOUT_MILLIS = 15_000L

    /**
     * How many extra provider pages one load may pull to backfill the rows the local anime
     * isolation dropped (ANIME_SUPPORT Card 2): `discover` cannot express "not (16 ∧ ja)", so
     * the visible page is refilled locally — bounded so a page dense with anime cannot turn
     * one refresh into an unbounded crawl of the proxy.
     */
    const val MAX_OVERFETCH_PAGES = 3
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
@Suppress("TooManyFunctions") // one step per paging concern; the mediator is the seam
internal class BrowseRemoteMediator(
    private val filters: BrowseFilters,
    private val tmdbApi: TmdbApi,
    private val browseDao: BrowseDao,
    private val remoteKeyDao: RemoteKeyDao,
    private val transactionRunner: TransactionRunner,
    private val ratingsRepository: RatingsRepository,
    private val rankRepository: RankRepository,
    private val titleArt: TitleArtLocalizer,
    private val clock: Clock,
) : RemoteMediator<Int, BrowseItemEntity>() {

    /**
     * Ranking scan progress for this mediator's Pager lifecycle: the entries kept so far, how
     * far the universe has been scanned, and the universe those two belong to. One mediator
     * serves one Pager (see BrowseRepositoryImpl.browsePaging), so APPEND loads arrive on
     * this same instance and continue from [rankingScanned] instead of rescanning from 0.
     * A REFRESH, or a universe that no longer equals [rankingUniverse], resets the scan.
     */
    private var rankingKept = mutableListOf<Pair<GlobalRankEntry, MediaSummary?>>()
    private var rankingScanned = 0
    private var rankingUniverse: List<GlobalRankEntry>? = null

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

    /**
     * Writes one page of the local IMDb universe into Room.
     *
     * The rows carry the IMDb score and the vote count, so the grid shows the very same numbers
     * the ranking is built on — and the order is the IMDb one by construction.
     */
    private suspend fun loadRankingPage(page: Int, loadType: LoadType): MediatorResult {
        val universe = rankRepository.works(
            by = filters.mode.rankByForImdb(),
            kind = filters.kind,
            limit = RANKING_LIMIT,
        )
        if (loadType == LoadType.REFRESH) resetRankingScan()
        val baseIndex = (page - BrowsePaging.FIRST_PAGE) * BrowsePaging.PAGE_SIZE
        val target = baseIndex + BrowsePaging.PAGE_SIZE
        val (kept, scanned) = scanRankingKept(universe, target)
        val pageEntries = kept.drop(baseIndex).take(BrowsePaging.PAGE_SIZE)
        // An entry with no resolved TMDB id is skipped, never stored under mediaId 0: such
        // rows would collapse onto the single (label, type, 0) key and open a dead details
        // screen. The index stays the kept-list index, so surviving rows keep their order.
        val items = pageEntries.mapIndexedNotNull { index, (entry, card) ->
            val mediaId = card?.mediaId ?: entry.tmdbId?.takeIf { it > 0 } ?: return@mapIndexedNotNull null
            BrowseItemEntity(
                label = filters.label,
                orderIndex = baseIndex + index,
                mediaId = mediaId,
                mediaType = filters.kind.raw,
                title = card?.title ?: entry.title.orEmpty(),
                posterPath = card?.posterPath ?: entry.posterPath,
                backdropPath = null,
                overview = null,
                releaseDate = entry.year?.toString(),
                imdbRating = entry.rating,
                imdbVotes = entry.votes,
                ratingSource = RatingSource.IMDB.raw,
                isAdult = false,
                fetchedAt = clock.millis(),
                genreIds = card?.genreIds?.joinToString(","),
                originCountries = card?.originCountries?.joinToString(","),
                originalLanguage = card?.originalLanguage,
            )
        }
        val exhausted = scanned >= universe.size
        val endOfPagination = exhausted && baseIndex + items.size >= kept.size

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
                    createdAt = clock.millis(),
                ),
            )
        }
        return MediatorResult.Success(endOfPaginationReached = endOfPagination)
    }

    /**
     * Localizes chart entries in chunks until [target] rows pass every local filter — the
     * anime scope (both directions: the Anime tab keeps anime only, every default surface
     * drops it) and the ranking grid's own filters ([passesRankingFilters]). A card that
     * fails to localize has no origin and reads as non-anime — kept by default, dropped
     * from the Anime scope.
     */
    private suspend fun scanRankingKept(
        universe: List<GlobalRankEntry>,
        target: Int,
    ): Pair<List<Pair<GlobalRankEntry, MediaSummary?>>, Int> {
        // A different universe (the seed refreshed between pages) invalidates the progress:
        // the kept entries were localized and filtered against the old list.
        if (rankingUniverse != universe) resetRankingScan()
        rankingUniverse = universe
        while (rankingKept.size < target && rankingScanned < universe.size) {
            val chunkEnd = minOf(rankingScanned + RANKING_SCAN_CHUNK, universe.size)
            val chunk = universe.subList(rankingScanned, chunkEnd)
            // The very resolver the explore row uses. Without it the grid served the raw seed:
            // the IMDb chart carries an English title and no artwork at all, so the drill-down
            // showed blank posters under English names while the row above it showed Arabic covers.
            val cards = coroutineScope {
                chunk.map { entry -> async { titleArt.localize(entry, filters.kind) } }.awaitAll()
            }
            chunk.forEachIndexed { index, entry ->
                val card = cards[index]
                if (passesAnimeScope(card) && passesRankingFilters(entry, card)) {
                    rankingKept += entry to card
                }
            }
            // Advance only once the chunk is fully processed, so a cancelled load retries
            // the same chunk instead of skipping entries it never localized.
            rankingScanned = chunkEnd
        }
        return rankingKept.toList() to rankingScanned
    }

    private fun resetRankingScan() {
        rankingKept = mutableListOf()
        rankingScanned = 0
        rankingUniverse = null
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

    // Retrofit + okio surface IOException/HttpException here.
    private suspend fun loadPage(page: Int, loadType: LoadType): MediatorResult = try {
        // The two IMDb rows of the explore feed are the local ranking itself: they are served
        // from the bundled seed (and the refreshed `/top` answer), never from TMDB — so the
        // expanded grid lists exactly the titles the row shows, in the IMDb order.
        if (filters.mode.isImdbRanking()) {
            return loadRankingPage(page = page, loadType = loadType)
        }
        // ANIME_SUPPORT D2 (Card 2): anime alone is isolated from every default surface, and
        // `discover` cannot say "not (16 ∧ ja)" in one query — so the predicate is applied
        // locally and the visible page is backfilled from the following provider pages, within
        // a declared cap. In the pure-anime scope the same predicate keeps only anime (the
        // server query already narrowed it; this is the belt on those braces). A load that
        // drops nothing fetches exactly one page, exactly as before.
        val fetched = fetchVisiblePage(page)
        val baseIndex = if (loadType == LoadType.REFRESH) {
            0
        } else {
            browseDao.count(filters.label)
        }
        val now = clock.millis()
        val summaries = fetched.summaries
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
        val endOfPagination = fetched.endOfPagination

        transactionRunner.run {
            if (loadType == LoadType.REFRESH) {
                browseDao.clear(filters.label)
                remoteKeyDao.clear(filters.label)
            }
            browseDao.insertAll(items)
            remoteKeyDao.put(
                RemoteKeyEntity(
                    label = filters.label,
                    nextPage = if (endOfPagination) null else fetched.nextPage,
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

    /** One visible page plus where paging continues: the provider page after the last one read. */
    private data class VisiblePage(
        val summaries: List<MediaSummary>,
        val nextPage: Int,
        val endOfPagination: Boolean,
    )

    /**
     * Fetches starting at [page] and keeps only the rows this query may show: never adult, and
     * anime exactly when the scope asks for it (ANIME_SUPPORT §2). When the anime predicate
     * dropped rows, following pages backfill the visible page up to [BrowsePaging.PAGE_SIZE],
     * at most [BrowsePaging.MAX_OVERFETCH_PAGES] extra fetches; everything collected is
     * inserted as one page, so nothing is skipped or duplicated across the boundary.
     */
    private suspend fun fetchVisiblePage(page: Int): VisiblePage {
        val summaries = mutableListOf<MediaSummary>()
        var current = page
        while (true) {
            val response = fetch(current)
            // Deep-defence filter: never store an adult-flagged title, whatever the server returns.
            val mapped = response.results
                .filterNot { it.adult == true }
                .map { it.toSummary(filters.kind.raw) }
            val kept = mapped.filter { passesAnimeScope(it) }
            val droppedHere = mapped.size - kept.size
            summaries += kept
            val end = response.totalPages?.let { current >= it } ?: response.results.isEmpty()
            val filled = summaries.size >= BrowsePaging.PAGE_SIZE
            val capped = current - page >= BrowsePaging.MAX_OVERFETCH_PAGES
            val stopHere = end || capped
            if (stopHere || filled || droppedHere == 0) {
                return VisiblePage(summaries, nextPage = current + 1, endOfPagination = end)
            }
            current += 1
        }
    }

    /**
     * The one isolation predicate, in both directions: default surfaces keep non-anime only.
     * Inside the anime scope an optional origin country narrows further — the same rule the
     * server query applies, kept locally so the trending/windowed modes honour it too.
     */
    private fun passesAnimeScope(summary: MediaSummary?): Boolean {
        // A missing card (localization failed) has no origin to classify: it reads as non-anime.
        val anime = summary?.let { card ->
            AnimeClassification.isAnime(
                genreIds = card.genreIds,
                originCountries = card.originCountries,
                originalLanguage = card.originalLanguage,
                includeDonghua = filters.includeDonghuaInAnime,
            )
        } ?: false
        val countryOk = filters.animeCountry?.let { country ->
            // The belt is the country *or its companion language*: a card whose payload
            // carries no origin list but `originalLanguage = ja` is still Japanese anime.
            val companionLanguage = mapOf(
                "JP" to "ja",
                "CN" to "zh",
                "KR" to "ko",
            )[country.uppercase()]
            summary?.let { card ->
                val originMatches =
                    card.originCountries.any { it.equals(country, ignoreCase = true) }
                val languageMatches = companionLanguage != null &&
                    card.originalLanguage.equals(companionLanguage, ignoreCase = true)
                originMatches || languageMatches
            } ?: false
        } ?: true
        return if (filters.animeOnly) anime && countryOk else !anime
    }

    /**
     * The filter sheet's local filters for an IMDb ranking grid, applied over the chart entry
     * and its localized card: included genres must all be present (the `with_genres` AND
     * semantics the discover modes send), excluded genres must be absent — animation stays
     * exempt inside the anime scope, exactly as [excludedGenresParam] sends it — the year
     * must match, and a known vote count below the floor drops the row. A card whose genres
     * could not be resolved cannot satisfy an included-genre filter, so it drops rather than
     * posing as a match; an unknown vote count stays visible, as in [belowMinVotes].
     * Providers and sort have no local data here (the seed carries neither, and the mode
     * fixes the order), so the sheet does not offer them for these modes.
     */
    private fun passesRankingFilters(entry: GlobalRankEntry, card: MediaSummary?): Boolean {
        val genreIds = card?.genreIds.orEmpty()
        val includedOk = filters.includedGenres.isEmpty() ||
            genreIds.containsAll(filters.includedGenres)
        val excluded = if (filters.animeOnly) {
            filters.excludedGenres - AnimeClassification.ANIMATION_GENRE_ID
        } else {
            filters.excludedGenres
        }
        val excludedOk = genreIds.none { it in excluded }
        val year = entry.year ?: card?.releaseDate?.take(YEAR_LENGTH)?.toIntOrNull()
        val yearOk = filters.year == null || year == filters.year
        val votes = entry.votes ?: card?.imdbVotes
        val votesOk = votes == null || votes >= filters.minImdbVotes
        return includedOk && excludedOk && yearOk && votesOk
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
        // "رائج": what people are watching *now* — TMDB's weekly activity trend. Deliberately a
        // different signal from the discover tabs (which rank by all-time IMDb statistics).
        BrowseMode.TRENDING -> when (filters.kind) {
            MediaKind.MOVIE -> tmdbApi.trendingMovies(language = filters.language, page = page)
            MediaKind.SERIES -> tmdbApi.trendingSeries(language = filters.language, page = page)
        }

        // The upcoming windowed feed of the explore screen: it keeps the user's
        // genre/provider filters but drops the flatrate/region restriction — a title that
        // is still ahead of us is rarely streamable *today*.
        BrowseMode.UPCOMING -> windowed(
            page = page,
            sortBy = filters.sort.apiValueFor(filters.kind),
            floor = today(),
        )

        // The IMDb modes never reach TMDB — they are served from the local universe.
        BrowseMode.IMDB_VOTED, BrowseMode.IMDB_RATED -> TmdbPagedResponse()

        BrowseMode.DISCOVER -> if (filters.animeOnly) {
            animeDiscover(page)
        } else {
            tmdbApi.discover(
                kind = filters.kind.raw,
                language = filters.language,
                page = page,
                sortBy = filters.sort.apiValueFor(filters.kind),
                withGenres = filters.includedGenres.joinedOrNull(),
                withoutGenres = excludedGenresParam(),
                providers = filters.providerIds.joinedOrNull(),
                watchRegion = filters.region.takeIf { it.isNotBlank() },
                monetization = BrowsePaging.MONETIZATION_FLATRATE,
                releaseYear = filters.year.takeIf { filters.kind == MediaKind.MOVIE },
                airYear = filters.year.takeIf { filters.kind == MediaKind.SERIES },
            )
        }
    }

    /** One discover query floored to the upcoming window. */
    private suspend fun windowed(page: Int, sortBy: String, floor: LocalDate): TmdbPagedResponse {
        // Donghua-off anime narrowing must cover both sides of the OR predicate: a
        // language-only query misses JP-origin non-ja works. Two queries, merged locally
        // (the local predicate remains the judge); a chosen country stays a single query.
        val narrowQueries: List<Pair<String?, String?>> =
            if (filters.animeOnly && !filters.includeDonghuaInAnime && filters.animeCountry == null) {
                listOf("ja" to null, null to "JP")
            } else {
                listOf(
                    (if (filters.animeOnly && !filters.includeDonghuaInAnime) "ja" else null) to
                        filters.animeCountry.takeIf { filters.animeOnly },
                )
            }
        val responses = narrowQueries.map { (language, originCountry) ->
            tmdbApi.discover(
                kind = filters.kind.raw,
                language = filters.language,
                page = page,
                sortBy = sortBy,
                withGenres = animeScopedGenres(),
                withoutGenres = excludedGenresParam(),
                providers = filters.providerIds.joinedOrNull(),
                releaseDateGte = floor.toString().takeIf { filters.kind == MediaKind.MOVIE },
                firstAirDateGte = floor.toString().takeIf { filters.kind == MediaKind.SERIES },
                withOriginalLanguage = language,
                withOriginCountry = originCountry,
            )
        }
        if (responses.size == 1) return responses.single()
        return TmdbPagedResponse(
            page = page,
            results = mergedSorted(responses.flatMap { it.results }.distinctBy { it.id }),
            totalPages = responses.mapNotNull { it.totalPages }.maxOrNull(),
            totalResults = responses.sumOf { it.totalResults ?: 0 },
        )
    }

    /**
     * The exclusion to send: inside the anime scope a stored legacy `{16}` exclusion (the
     * old default) would contradict the scope's own `with_genres=16` and empty every grid,
     * so animation is exempted there; everywhere else the user's exclusions stand.
     */
    private fun excludedGenresParam(): String? {
        val excluded = if (filters.animeOnly) {
            filters.excludedGenres - AnimeClassification.ANIMATION_GENRE_ID
        } else {
            filters.excludedGenres
        }
        return excluded.joinedOrNull()
    }

    /** Merged multi-query pages keep the sort the user picked, not popularity by default. */
    private fun mergedSorted(results: List<TmdbMediaDto>): List<TmdbMediaDto> =
        when (filters.sort) {
            SortOption.NEWEST -> results.sortedByDescending { it.firstAirDate ?: it.releaseDate ?: "" }
            SortOption.OLDEST -> results.sortedBy { it.firstAirDate ?: it.releaseDate ?: "" }
            else -> results.sortedByDescending { it.popularity ?: 0.0 }
        }

    /** The genre gate of the query: pure-anime scopes always require animation (16). */
    private fun animeScopedGenres(): String? {
        val genres = if (filters.animeOnly) {
            filters.includedGenres + AnimeClassification.ANIMATION_GENRE_ID
        } else {
            filters.includedGenres
        }
        return genres.joinedOrNull()
    }

    /**
     * The pure-anime discover (Card 2 item 4). A chosen country is a single
     * `with_origin_country` query. Otherwise: donghua off — one live-proven server query
     * (`with_genres=16&with_original_language=ja`); donghua on — the three language queries for
     * the same page, merged by the payload's own `popularity` into one global order and
     * de-duplicated by TMDB id — the per-language pages advance together, so the merged page
     * never repeats a title across loads.
     */
    private suspend fun animeDiscover(page: Int): TmdbPagedResponse {
        // A chosen country (the grid filter sheet) is one server query on its own:
        // `with_origin_country` decides, so no language merge is needed or wanted.
        val country = filters.animeCountry
        val queries: List<Pair<String?, String?>> = if (country != null) {
            listOf(null to country)
        } else {
            // Both sides of the classification OR: a language-only server narrowing never
            // fetches JP-origin non-ja works (and vice versa), so the two query families
            // union here and the local predicate stays the judge. De-duplication below
            // absorbs the overlap.
            val languages = if (filters.includeDonghuaInAnime) {
                listOf("ja", "zh", "ko")
            } else {
                listOf("ja")
            }
            val countries = if (filters.includeDonghuaInAnime) {
                listOf("JP", "CN", "KR")
            } else {
                listOf("JP")
            }
            languages.map { language -> language to null } +
                countries.map { country -> null to country }
        }
        val responses = queries.map { (language, originCountry) ->
            tmdbApi.discover(
                kind = filters.kind.raw,
                language = filters.language,
                page = page,
                sortBy = filters.sort.apiValueFor(filters.kind),
                withGenres = animeScopedGenres(),
                withoutGenres = excludedGenresParam(),
                providers = filters.providerIds.joinedOrNull(),
                watchRegion = filters.region.takeIf { it.isNotBlank() },
                monetization = BrowsePaging.MONETIZATION_FLATRATE,
                releaseYear = filters.year.takeIf { filters.kind == MediaKind.MOVIE },
                airYear = filters.year.takeIf { filters.kind == MediaKind.SERIES },
                withOriginalLanguage = language,
                withOriginCountry = originCountry,
            )
        }
        if (responses.size == 1) return responses.single()
        val merged = mergedSorted(
            responses.flatMap { it.results }.distinctBy { it.id },
        )
        // The longest language bounds pagination: the shortest (say zh with two pages) must not
        // truncate the Japanese tail — its later pages simply answer empty.
        val totalPages = responses.mapNotNull { it.totalPages }.maxOrNull()
        return TmdbPagedResponse(
            page = page,
            results = merged,
            totalPages = totalPages,
            totalResults = responses.sumOf { it.totalResults ?: 0 },
        )
    }

    /** The current date in the injected clock's zone. */
    private fun today(): LocalDate = LocalDate.now(clock)
}

/** The two modes that read the local IMDb universe instead of querying TMDB. */
private fun BrowseMode.isImdbRanking(): Boolean =
    this == BrowseMode.IMDB_VOTED || this == BrowseMode.IMDB_RATED

/** The ranking that backs an IMDb mode. */
private fun BrowseMode.rankByForImdb(): RankBy = when (this) {
    BrowseMode.IMDB_RATED -> RankBy.RATING
    else -> RankBy.VOTES
}

/**
 * How many ranked rows the grid can page through: the IMDb chart is 250 deep, and the vote seed is
 * ~200 per kind — a smaller cap made the last 50 chart positions unreachable behind «عرض الكل».
 */
private const val RANKING_LIMIT = 250

/** Entries localized per scan step while a ranking page looks past the anime-isolated rows. */
private const val RANKING_SCAN_CHUNK = 40

/** Leading `yyyy` of a card's release date, read as the entry's year when the seed has none. */
private const val YEAR_LENGTH = 4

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
