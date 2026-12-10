package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.data.mapper.CachedDetailsPayload
import com.alfifi.tvtracker.core.data.mapper.detailsCacheKey
import com.alfifi.tvtracker.core.data.mapper.toSummary
import com.alfifi.tvtracker.core.data.recommendation.RecommendationFeedback
import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeTasteProjection
import com.alfifi.tvtracker.core.database.dao.RecommendationSignalRow
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.domain.model.AnimeClassification
import com.alfifi.tvtracker.core.domain.model.ExploreSection
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.model.isAnime
import com.alfifi.tvtracker.core.domain.model.libraryKey
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationCandidate
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationFeed
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationRanker
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationSignal
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationSource
import com.alfifi.tvtracker.core.domain.repository.ExploreRepository
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Explore feed over the TMDB proxy.
 *
 * Every section uses the *honest* signal the provider exposes — the endpoints were verified
 * against the proxy before they were used:
 *
 * | القسم | movies | series |
 * |---|---|---|
 * | رائج الآن | `trending/movie/week` | `trending/tv/week` |
 * | أحدث الإصدارات | `movie/now_playing` (في المسارح الآن) | `tv/airing_today` (حلقات اليوم) |
 * | الأكثر انتظاراً | `movie/upcoming` (قريباً) | `discover/tv` + `first_air_date.gte` (لم تبدأ بعد) |
 * | الأكثر رواجاً | `discover` بـ `sort_by=popularity.desc` | نفس الاستعلام |
 *
 * The limits of the provider are applied on purpose: adult titles never pass, anime alone is
 * isolated from the default feeds by the one classification predicate (ANIME_SUPPORT D2 — the
 * old blanket genre-16 exclusion is gone, non-Japanese animation passes), and the popular
 * section asks the server for a minimum vote count so the row cannot fill up with titles nobody
 * voted for. The date-windowed queries are additionally enforced locally, because the provider
 * happily reports placeholder dates far in the future.
 *
 * The feed is cached in memory per kind for [CACHE_TTL_MILLIS]: re-entering the tab — or coming
 * back from the search — shows the rows instantly instead of re-running four requests.
 */
@Singleton
@Suppress("TooManyFunctions") // feed sections plus the personalized candidate pipeline.
class ExploreRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val rankRepository: RankRepository,
    private val ratingsRepository: RatingsRepository,
    private val titleArt: TitleArtLocalizer,
    private val clock: Clock,
    private val userMediaDao: UserMediaDao,
    private val detailCacheDao: DetailCacheDao,
    private val episodeDao: EpisodeDao,
    private val json: Json,
    private val feedback: RecommendationFeedback,
    private val appPreferences: AppPreferencesSource,
) : ExploreRepository {

    /** The local «include donghua» setting (D1/D6); a broken read falls back to Japanese only. */
    private suspend fun includeDonghua(): Boolean = runCatchingCancellable {
        appPreferences.preferences.first().includeDonghuaInAnime
    }.getOrDefault(false)

    /** The cached rows of one kind, with the moment they were fetched. */
    private class CacheEntry(
        val sections: List<ExploreSection>,
        val fetchedAtMillis: Long,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    /** Serialises the feed loads: the four sections ask for the same feed at the same time. */
    private val loadMutex = Mutex()

    /**
     * The feed is emitted in the state it can be shown in: the rows as published (cache first),
     * then — only when the poster language differs from the title language — the same rows with
     * their posters fetched in the poster language.
     */
    override fun feed(kind: MediaKind): Flow<List<ExploreSection>> = flow {
        val published = feedRows(kind, animeOnly = false, donghua = includeDonghua())
        emit(published)
        if (titleArt.posterLanguageDiffersFromTitle()) {
            val reposted = titleArt.repostered(published, kind)
            if (reposted != published) emit(reposted)
        }
    }

    /** The Anime tab's feed: the same sections scoped to effective anime, plus films/seasonal. */
    override fun animeFeed(): Flow<List<ExploreSection>> = flow {
        val donghua = includeDonghua()
        val published = feedRows(MediaKind.SERIES, animeOnly = true, donghua = donghua)
        emit(published)
        if (titleArt.posterLanguageDiffersFromTitle()) {
            val reposted = titleArt.repostered(published, MediaKind.SERIES)
            if (reposted != published) emit(reposted)
        }
    }

    /** Local taste and cached item-to-item evidence choose candidates; TMDB fills the gaps. */
    override suspend fun recommendations(kind: MediaKind, limit: Int): RecommendationFeed {
        val nowMillis = clock.millis()
        // One read per load: the dismissed titles are a stable set, not a stream the row races.
        val hidden = feedback.hidden.first()
        val signals = tasteSignals(nowMillis)
        val candidates = if (RecommendationRanker.hasTaste(signals, nowMillis)) {
            personalizedCandidates(kind, signals, nowMillis)
        } else {
            trendingCandidates(kind)
        }
        val visible = candidates.filterNot {
            libraryKey(it.media.mediaType, it.media.mediaId) in hidden
        }
        val ranked = RecommendationRanker.rank(
            signals,
            withRatings(visible),
            limit,
            nowMillis,
            includeDonghua = includeDonghua(),
        )
        return ranked.copy(items = withLocalizedPosters(kind, ranked.items))
    }

    override suspend fun hideRecommendation(mediaType: String, mediaId: Long) {
        feedback.hide(mediaType, mediaId)
    }

    override suspend fun restoreRecommendation(mediaType: String, mediaId: Long) {
        feedback.restore(mediaType, mediaId)
    }

    private suspend fun tasteSignals(nowMillis: Long): List<RecommendationSignal> {
        val episodeTaste = episodeDao.tasteSummary().associateBy { "${it.mediaType}:${it.showId}" }
        return userMediaDao.recommendationSignals().map { row ->
            row.toRecommendationSignal(episodeTaste["${row.mediaType}:${row.mediaId}"], nowMillis)
        }
    }

    /**
     * The Anime tab's «مختار لك»: the same local taste signals, candidates scoped to effective
     * anime on both kinds, and the ranker's isolation lifted for this surface only (D2/D3).
     */
    override suspend fun animeRecommendations(limit: Int): RecommendationFeed {
        val nowMillis = clock.millis()
        val donghua = includeDonghua()
        val hidden = feedback.hidden.first()
        val signals = tasteSignals(nowMillis)
        val candidates = animeCandidates(donghua)
            .filterNot { libraryKey(it.media.mediaType, it.media.mediaId) in hidden }
        val ranked = RecommendationRanker.rank(
            signals,
            withRatings(candidates),
            limit,
            nowMillis,
            includeAnime = true,
            includeDonghua = donghua,
        )
        return ranked.copy(items = withLocalizedPostersAnyKind(ranked.items))
    }

    private suspend fun animeCandidates(donghua: Boolean): List<RecommendationCandidate> {
        val series = animeDiscoverRows(MediaKind.SERIES, donghua, floor = null, limit = MAX_CANDIDATES_PER_SOURCE)
        val films = animeDiscoverRows(MediaKind.MOVIE, donghua, floor = null, limit = MAX_CANDIDATES_PER_SOURCE)
        val trending = animeTrendingRows(donghua)
        // Ranks restart per kind: the ranker's source-rank term is global within a source, so
        // numbering films after the series would penalize every film before ranking began.
        val byDiscover = series.mapIndexed { rank, media ->
            RecommendationCandidate(media, RecommendationSource.GENRE, sourceRank = rank)
        } + films.mapIndexed { rank, media ->
            RecommendationCandidate(media, RecommendationSource.GENRE, sourceRank = rank)
        }
        val all = byDiscover + trending.mapIndexed { rank, media ->
            RecommendationCandidate(media, RecommendationSource.TRENDING, sourceRank = rank)
        }
        return all.filter { it.media.isAnime(donghua) }
    }

    private suspend fun personalizedCandidates(
        kind: MediaKind,
        signals: List<RecommendationSignal>,
        nowMillis: Long,
    ): List<RecommendationCandidate> = coroutineScope {
        val anchors = RecommendationRanker.anchors(signals, kind, MAX_ANCHORS, nowMillis)
        val genres = RecommendationRanker.favoriteGenres(signals, MAX_GENRES, nowMillis)
        val fromAnchors = async { anchorCandidates(kind, anchors) }
        val fromCache = async { cachedCandidates(kind, anchors) }
        val fromGenres = async { genreCandidates(kind, genres) }
        val fromTrending = async { trendingCandidates(kind) }
        listOf(fromAnchors, fromCache, fromGenres, fromTrending).awaitAll().flatten()
    }

    private suspend fun anchorCandidates(
        kind: MediaKind,
        anchors: List<RecommendationSignal>,
    ): List<RecommendationCandidate> = anchors.mapParallel(MAX_PARALLELISM) { anchor ->
        val response = bestEffort {
            tmdbApi.recommendations(
                kind = kind.raw,
                id = anchor.mediaId,
                language = TmdbLanguage.title,
            )
        } ?: return@mapParallel emptyList()
        response.results.toCandidates(
            kind = kind,
            source = RecommendationSource.ANCHOR,
            anchorTitle = anchor.title,
            anchorLiked = anchor.isLiked,
        )
    }.flatten()

    private suspend fun cachedCandidates(
        kind: MediaKind,
        anchors: List<RecommendationSignal>,
    ): List<RecommendationCandidate> {
        if (anchors.isEmpty()) return emptyList()
        val candidates = anchors.mapParallel(MAX_PARALLELISM) { anchor ->
            val entity = detailCacheDao.get(detailsCacheKey(anchor.mediaType, anchor.mediaId))
                ?: return@mapParallel emptyList()
            val payload = runCatching {
                json.decodeFromString(CachedDetailsPayload.serializer(), entity.payload)
            }.getOrNull() ?: return@mapParallel emptyList()
            val items = payload.details.recommendations?.results.orEmpty() +
                payload.details.similar?.results.orEmpty()
            items.toCandidates(
                kind = kind,
                source = RecommendationSource.CACHED,
                anchorTitle = anchor.title,
                anchorLiked = anchor.isLiked,
            )
        }.flatten()
        return candidates.take(MAX_CACHED_CANDIDATES).mapIndexed { rank, candidate ->
            candidate.copy(sourceRank = rank)
        }
    }

    private suspend fun genreCandidates(
        kind: MediaKind,
        genres: List<Int>,
    ): List<RecommendationCandidate> {
        if (genres.isEmpty()) return emptyList()
        val response = bestEffort {
            tmdbApi.discover(
                kind = kind.raw,
                language = TmdbLanguage.title,
                sortBy = POPULARITY_SORT,
                withGenres = genres.joinToString(","),
                voteCountGte = MIN_RECOMMENDATION_VOTES,
            )
        }
        return response?.results.orEmpty().toCandidates(kind, RecommendationSource.GENRE)
    }

    private suspend fun trendingCandidates(kind: MediaKind): List<RecommendationCandidate> {
        val response = bestEffort {
            when (kind) {
                MediaKind.MOVIE -> tmdbApi.trendingMovies(language = TmdbLanguage.title)
                MediaKind.SERIES -> tmdbApi.trendingSeries(language = TmdbLanguage.title)
            }
        } ?: return emptyList()
        return response.results.toCandidates(kind, RecommendationSource.TRENDING)
    }

    private fun List<TmdbMediaDto>.toCandidates(
        kind: MediaKind,
        source: RecommendationSource,
        anchorTitle: String? = null,
        anchorLiked: Boolean = false,
    ): List<RecommendationCandidate> = take(MAX_CANDIDATES_PER_SOURCE)
        .mapIndexed { rank, item ->
            RecommendationCandidate(
                media = item.toSummary(fallbackMediaType = kind.raw).copy(mediaType = kind.raw),
                source = source,
                sourceRank = rank,
                anchorTitle = anchorTitle,
                anchorLiked = anchorLiked,
            )
        }

    private suspend fun withRatings(candidates: List<RecommendationCandidate>): List<RecommendationCandidate> {
        if (candidates.isEmpty()) return candidates
        val values = ratingsRepository.resolveBrowse(candidates.map { it.media })
        return candidates.map { candidate ->
            val ref = MediaRef(candidate.media.mediaType, candidate.media.mediaId)
            val rating = values[ref] ?: return@map candidate
            candidate.copy(
                media = candidate.media.copy(
                    imdbRating = rating.value,
                    imdbVotes = rating.votes,
                    ratingSource = rating.source,
                ),
            )
        }
    }

    /** Poster pass for a mixed-kind row (the Anime tab spans series and films). */
    private suspend fun withLocalizedPostersAnyKind(
        items: List<Recommendation>,
    ): List<Recommendation> {
        if (!titleArt.posterLanguageDiffersFromTitle()) return items
        return items.mapParallel(MAX_PARALLELISM) { recommendation ->
            val kind = MediaKind.fromRaw(recommendation.media.mediaType)
            val poster = bestEffort { titleArt.posterFor(kind, recommendation.media.mediaId) }
            if (poster.isNullOrBlank()) {
                recommendation
            } else {
                recommendation.copy(media = recommendation.media.copy(posterPath = poster))
            }
        }
    }

    private suspend fun withLocalizedPosters(
        kind: MediaKind,
        items: List<Recommendation>,
    ): List<Recommendation> {
        if (!titleArt.posterLanguageDiffersFromTitle()) return items
        return items.mapParallel(MAX_PARALLELISM) { recommendation ->
            val poster = bestEffort { titleArt.posterFor(kind, recommendation.media.mediaId) }
            if (poster.isNullOrBlank()) {
                recommendation
            } else {
                recommendation.copy(media = recommendation.media.copy(posterPath = poster))
            }
        }
    }

    private suspend fun <T> bestEffort(block: suspend () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    /**
     * The whole feed of one kind, served from the cache when it is still fresh.
     *
     * The sections are requested concurrently, so the load runs once behind [loadMutex] and a
     * second collector finds the result in the cache.
     */
    private suspend fun feedRows(
        kind: MediaKind,
        animeOnly: Boolean,
        donghua: Boolean,
    ): List<ExploreSection> {
        val key = exploreCacheKey(kind, animeOnly, donghua)
        cache[key]?.takeIf { !isStale(it) }?.let { return it.sections }
        return loadMutex.withLock {
            cache[key]?.takeIf { !isStale(it) }?.let { return@withLock it.sections }
            val (sections, complete) = if (animeOnly) {
                loadAnimeSections(donghua)
            } else {
                loadSections(kind, donghua)
            }
            // A feed some section failed to answer is shown as-is but never cached: caching
            // it would freeze the missing section empty for the rest of the TTL.
            if (complete) {
                cache[key] = CacheEntry(sections = sections, fetchedAtMillis = clock.millis())
            }
            sections
        }
    }

    private fun isStale(entry: CacheEntry): Boolean =
        clock.millis() - entry.fetchedAtMillis > CACHE_TTL_MILLIS

    /**
     * Builds every section best-effort: one section's failure (offline cold cache) empties
     * only that section instead of dropping the local Top rows that needed no network.
     * Returns the sections plus whether every builder answered (the cacheability verdict).
     */
    private suspend fun sectionsOf(
        vararg builders: Pair<ExploreSectionType, suspend () -> List<MediaSummary>>,
    ): Pair<List<ExploreSection>, Boolean> {
        var complete = true
        val sections = builders.map { (type, build) ->
            val rows = bestEffort(build)
            if (rows == null) complete = false
            ExploreSection(type, rows.orEmpty())
        }
        return sections to complete
    }

    private suspend fun loadSections(
        kind: MediaKind,
        donghua: Boolean,
    ): Pair<List<ExploreSection>, Boolean> {
        val today = LocalDate.now(clock)
        return sectionsOf(
            ExploreSectionType.TRENDING to { trendingRows(kind, donghua) },
            ExploreSectionType.NEW_RELEASES to { newReleaseRows(kind, donghua) },
            ExploreSectionType.ANTICIPATED to { anticipatedRows(kind, today, donghua) },
            ExploreSectionType.TOP_VOTED to { rankedRows(RankBy.VOTES, kind, donghua) },
            ExploreSectionType.TOP_RATED to { rankedRows(RankBy.RATING, kind, donghua) },
        )
    }

    /**
     * The Anime tab's sections: the ordinary five scoped by the one predicate, the seasonal
     * approximation (current-quarter window, honestly named), and the anime-films section (D7).
     */
    private suspend fun loadAnimeSections(donghua: Boolean): Pair<List<ExploreSection>, Boolean> {
        val today = LocalDate.now(clock)
        return sectionsOf(
            ExploreSectionType.TRENDING to { animeTrendingRows(donghua) },
            // Recent-window discover, not airing-today: the global airing chart holds no
            // Japanese anime in its first pages (verified live), while the section's own
            // drill-down (RECENT mode) uses this same 45-day window.
            ExploreSectionType.NEW_RELEASES to {
                animeDiscoverRows(
                    MediaKind.SERIES,
                    donghua,
                    floor = today.minusDays(BrowsePaging.RECENT_WINDOW_DAYS),
                    // The window is two-sided: a title announced for next month is
                    // ANTICIPATED material, not «just released» — it must not top this row.
                    windowEnd = today.plusDays(1),
                )
            },
            ExploreSectionType.SEASONAL_ANIME to {
                animeDiscoverRows(
                    MediaKind.SERIES,
                    donghua,
                    floor = quarterStart(today),
                    windowEnd = quarterStart(today).plusMonths(3),
                )
            },
            ExploreSectionType.ANTICIPATED to {
                animeDiscoverRows(MediaKind.SERIES, donghua, floor = today)
            },
            ExploreSectionType.TOP_RATED to { rankedAnimeRows(RankBy.RATING, donghua) },
            ExploreSectionType.TOP_VOTED to { rankedAnimeRows(RankBy.VOTES, donghua) },
            ExploreSectionType.ANIME_FILMS to {
                animeDiscoverRows(MediaKind.MOVIE, donghua, floor = null)
            },
        )
    }

    /** Trending series filtered to effective anime, backfilled over a few pages to fill the row. */
    private suspend fun animeTrendingRows(donghua: Boolean): List<MediaSummary> {
        val found = mutableListOf<MediaSummary>()
        var page = 1
        while (found.size < MAX_ITEMS_PER_SECTION && page <= MAX_ANIME_TRENDING_PAGES) {
            val response = tmdbApi.trendingSeries(language = TmdbLanguage.title, page = page)
            if (response.results.isEmpty()) break
            found += response.results.toSummaries(MediaKind.SERIES, donghua, keepAnime = true)
            page += 1
        }
        return found.distinctBy { it.mediaId }.take(MAX_ITEMS_PER_SECTION)
    }

    /**
     * One scoped discover for the Anime tab: genre 16 server-side, one query per included
     * language (ja, plus zh/ko when donghua is on), merged by the payload's popularity and
     * verified locally with the same predicate before it is shown.
     */
    private suspend fun animeDiscoverRows(
        kind: MediaKind,
        donghua: Boolean,
        floor: LocalDate?,
        limit: Int = MAX_ITEMS_PER_SECTION,
        windowEnd: LocalDate? = null,
    ): List<MediaSummary> {
        // Both sides of the classification OR, like the browse mediator: language queries
        // alone never fetch JP-origin non-ja works. One failing query must not sink the
        // section (bestEffort per query), and pages advance until the row fills or the
        // window's local filter stops mattering — the seasonal window used to empty out
        // because page 1 was all next-quarter titles discarded after the fetch.
        val languages = if (donghua) listOf("ja", "zh", "ko") else listOf("ja")
        val countries = if (donghua) listOf("JP", "CN", "KR") else listOf("JP")
        val queries: List<Pair<String?, String?>> =
            languages.map { it to null } + countries.map { null to it }
        val merged = mutableListOf<TmdbMediaDto>()
        var page = 1
        var accepted = 0
        while (page <= MAX_DISCOVER_PAGES && accepted < limit) {
            val pageResults = queries.flatMap { (language, country) ->
                bestEffort {
                    tmdbApi.discover(
                        kind = kind.raw,
                        language = TmdbLanguage.title,
                        page = page,
                        sortBy = POPULARITY_SORT,
                        withGenres = AnimeClassification.ANIMATION_GENRE_ID.toString(),
                        withOriginalLanguage = language,
                        withOriginCountry = country,
                        releaseDateGte = floor?.toString().takeIf { kind == MediaKind.MOVIE },
                        firstAirDateGte = floor?.toString().takeIf { kind == MediaKind.SERIES },
                    ).results
                }.orEmpty()
            }
            if (pageResults.isEmpty()) break
            merged += pageResults.filter { it.adult != true }
            accepted = merged
                .distinctBy { it.id }
                .map { it.toSummary(fallbackMediaType = kind.raw).copy(mediaType = kind.raw) }
                .count { it.isAnime(donghua) && (windowEnd == null || it.releasesBefore(windowEnd)) }
            page++
        }
        return merged
            .distinctBy { it.id }
            .sortedByDescending { it.popularity ?: 0.0 }
            .map { it.toSummary(fallbackMediaType = kind.raw).copy(mediaType = kind.raw) }
            .filter { it.isAnime(donghua) }
            .filter { windowEnd == null || it.releasesBefore(windowEnd) }
            .take(limit)
    }

    /**
     * The IMDb charts scoped to anime: the local universe carries no origin until enrichment,
     * so the classification runs on the localized card (which now carries the raw origin).
     */
    private suspend fun rankedAnimeRows(by: RankBy, donghua: Boolean): List<MediaSummary> {
        // By votes the local seed cannot serve this row at all: its 395 entries hold no anime
        // (verified against the asset), so the chart is built from TMDB's own vote order.
        if (by == RankBy.VOTES) return animeByVotesRows(donghua)
        // Scanned in chunks until the row fills: by votes, the first sixty chart entries can
        // hold no anime at all (every high-vote slot is a live-action giant), which used to
        // leave this section permanently empty («لا شيء في هذا القسم»).
        val found = mutableListOf<Pair<GlobalRankEntry, MediaSummary>>()
        for (kind in listOf(MediaKind.SERIES, MediaKind.MOVIE)) {
            val entries = rankRepository.works(by = by, kind = kind, limit = MAX_ANIME_RANK_SCAN)
            var scanned = 0
            // The quota is per kind: series fill their own 14 first — otherwise a full series
            // row starves the movie scan entirely and no film, however rated, can enter.
            val foundBeforeKind = found.size
            while (found.size - foundBeforeKind < MAX_ITEMS_PER_SECTION && scanned < entries.size) {
                val chunk = entries.subList(
                    scanned,
                    minOf(scanned + RANK_SCAN_CHUNK, entries.size),
                )
                scanned += chunk.size
                val cards = chunk.mapParallel(MAX_PARALLELISM) { entry ->
                    titleArt.localize(entry, kind)
                }
                chunk.forEachIndexed { index, entry ->
                    cards[index]?.let { card ->
                        if (card.isAnime(donghua)) found += entry to card
                    }
                }
            }
        }
        return found
            .sortedWith(
                if (by == RankBy.RATING) {
                    compareByDescending<Pair<com.alfifi.tvtracker.core.domain.model.GlobalRankEntry, MediaSummary>> {
                        it.first.rating ?: 0.0
                    }
                } else {
                    compareByDescending<Pair<com.alfifi.tvtracker.core.domain.model.GlobalRankEntry, MediaSummary>> {
                        it.first.votes ?: 0
                    }
                },
            )
            .map { it.second }
            .take(MAX_ITEMS_PER_SECTION)
    }

    /**
     * The Anime tab's most-voted chart, merged across kinds and included languages by the
     * payload's TMDB vote count (an ordering key only — never displayed).
     */
    private suspend fun animeByVotesRows(donghua: Boolean): List<MediaSummary> {
        val languages = if (donghua) listOf("ja", "zh", "ko") else listOf("ja")
        val countries = if (donghua) listOf("JP", "CN", "KR") else listOf("JP")
        val queries: List<Pair<String?, String?>> =
            languages.map { it to null } + countries.map { null to it }
        val merged = mutableListOf<Pair<MediaKind, TmdbMediaDto>>()
        for (kind in listOf(MediaKind.SERIES, MediaKind.MOVIE)) {
            for ((language, country) in queries) {
                val results = bestEffort {
                    tmdbApi.discover(
                        kind = kind.raw,
                        language = TmdbLanguage.title,
                        sortBy = VOTE_COUNT_SORT,
                        withGenres = AnimeClassification.ANIMATION_GENRE_ID.toString(),
                        withOriginalLanguage = language,
                        withOriginCountry = country,
                        voteCountGte = MIN_ANIME_CHART_VOTES,
                    ).results
                }.orEmpty()
                merged += results.filter { it.adult != true }.map { dto -> kind to dto }
            }
        }
        return merged
            .distinctBy { (kind, dto) -> kind.raw to dto.id }
            .sortedByDescending { (_, dto) -> dto.voteCount ?: 0 }
            .map { (kind, dto) -> dto.toSummary(fallbackMediaType = kind.raw).copy(mediaType = kind.raw) }
            .filter { it.isAnime(donghua) }
            .take(MAX_ITEMS_PER_SECTION)
    }

    /** «رائج الآن» — the weekly activity trend. */
    private suspend fun trendingRows(kind: MediaKind, donghua: Boolean): List<MediaSummary> {
        val language = TmdbLanguage.title
        val response = when (kind) {
            MediaKind.MOVIE -> tmdbApi.trendingMovies(language = language)
            MediaKind.SERIES -> tmdbApi.trendingSeries(language = language)
        }
        return response.results.toSummaries(kind, donghua)
    }

    /**
     * «أحدث الإصدارات» — what just came out: the films in cinemas now, the series with an episode
     * airing today.
     */
    private suspend fun newReleaseRows(kind: MediaKind, donghua: Boolean): List<MediaSummary> {
        val language = TmdbLanguage.title
        val response = when (kind) {
            MediaKind.MOVIE -> tmdbApi.nowPlayingMovies(language = language)
            MediaKind.SERIES -> tmdbApi.airingTodaySeries(language = language)
        }
        return response.results.toSummaries(kind, donghua)
    }

    /**
     * «الأكثر انتظاراً» — what is still ahead: the films about to open, and the series that have
     * not started yet (TMDB has no "upcoming series" list, so the premiere window is used).
     */
    private suspend fun anticipatedRows(kind: MediaKind, today: LocalDate, donghua: Boolean): List<MediaSummary> {
        val language = TmdbLanguage.title
        return when (kind) {
            MediaKind.MOVIE -> {
                val upcoming = tmdbApi.upcomingMovies(language = language).results.toSummaries(kind, donghua)
                // TMDB's "upcoming" list still carries films that already opened; keep the future.
                val imminent = upcoming.filter { it.releasesOnOrAfter(today) }
                if (imminent.size >= MIN_ROWS_PER_SECTION) {
                    imminent
                } else {
                    // The "upcoming" list is short and goes stale quickly, so the row falls back
                    // to popularity-ordered future titles — the signal the section promises.
                    val future = tmdbApi.discover(
                        kind = kind.raw,
                        language = language,
                        sortBy = POPULARITY_SORT,
                        releaseDateGte = today.toString(),
                    ).results.toSummaries(kind, donghua)
                    future.filter { it.releasesOnOrAfter(today) }
                }
            }

            MediaKind.SERIES -> {
                val rows = tmdbApi.discover(
                    kind = kind.raw,
                    language = language,
                    sortBy = POPULARITY_SORT,
                    firstAirDateGte = today.toString(),
                ).results.toSummaries(kind, donghua)
                rows.filter { it.releasesOnOrAfter(today) }
            }
        }
    }

    /**
     * The IMDb universe of the app, ordered by [by] — the source of «أشهر الأعمال» and
     * «الأعلى تقييماً».
     *
     * The bundled seed carries every known title with its IMDb score *and* its artwork, so the
     * rows are rendered from it without a network call, and the order is the IMDb one by
     * construction. The live `/top` answer refines the votes order when the cache holds one.
     */
    private suspend fun rankedRows(
        by: RankBy,
        kind: MediaKind,
        donghua: Boolean,
    ): List<MediaSummary> =
        rankRepository.works(by = by, kind = kind, limit = MAX_RANK_SCAN)
            .mapNotNull { entry -> titleArt.localize(entry, kind) }
            .filterNot { it.isAnime(donghua) }
            .take(MAX_ITEMS_PER_SECTION)

    /**
     * Maps the provider rows to the domain, applying the app's content rules: no adult titles,
     * and anime alone isolated from the default feeds (D2) — or kept, in the Anime tab.
     * Non-Japanese animation passes either way.
     */
    private fun List<TmdbMediaDto>.toSummaries(
        kind: MediaKind,
        donghua: Boolean,
        keepAnime: Boolean = false,
    ): List<MediaSummary> =
        filterNot { it.adult == true }
            .map { it.toSummary(fallbackMediaType = kind.raw).copy(mediaType = kind.raw) }
            .filter { summary -> summary.isAnime(donghua) == keepAnime }
            .take(MAX_ITEMS_PER_SECTION)

    /** True when the title's own date is today or later. */
    private fun MediaSummary.releasesOnOrAfter(day: LocalDate): Boolean {
        val date = releaseDate?.take(ISO_DATE_LENGTH)?.let { raw ->
            runCatching { LocalDate.parse(raw) }.getOrNull()
        } ?: return false
        return !date.isBefore(day)
    }

    /** True when the title's own date is known and strictly before [day] (the seasonal window's end). */
    private fun MediaSummary.releasesBefore(day: LocalDate): Boolean {
        val date = releaseDate?.take(ISO_DATE_LENGTH)?.let { raw ->
            runCatching { LocalDate.parse(raw) }.getOrNull()
        } ?: return false
        return date.isBefore(day)
    }

    private companion object {

        const val POPULARITY_SORT = "popularity.desc"

        /** TMDB's own vote order — the Anime tab's most-voted chart (ordering key only). */
        const val VOTE_COUNT_SORT = "vote_count.desc"

        /** Vote floor keeping the Anime tab's most-voted chart to genuinely voted-for titles. */
        const val MIN_ANIME_CHART_VOTES = 500
        const val WATCH_REGION = "SA"
        const val MONETIZATION_FLATRATE = "flatrate"

        /** Trending/airing pages scanned to fill one Anime-tab row (bounded backfill). */
        const val MAX_ANIME_TRENDING_PAGES = 3

        /** IMDb-chart rows scanned per kind before the anime predicate is applied. */
        const val MAX_RANK_SCAN = 60

        /** How deep the Anime tab's chart rows may scan (by votes, anime sits far down). */
        const val MAX_ANIME_RANK_SCAN = 250

        /** Chart entries localized per scan step while an anime chart row fills. */
        const val RANK_SCAN_CHUNK = 40

        /** The quality floor of the popular row — the same spirit as the browse grid's 50 votes. */
        const val MIN_VOTE_COUNT = 50

        /** The app's own IMDb-vote floor for the global ranking (MODIFICATIONS §1). */
        const val MIN_IMDB_VOTES = 50

        /** Titles the ranking does not know sort behind every ranked title. */
        const val UNRANKED = Int.MAX_VALUE

        /** One horizontal row shows a handful of posters; the grid refetches the rest itself. */
        const val MAX_ITEMS_PER_SECTION = 14
        const val MAX_DISCOVER_PAGES = 3

        /** Candidate-pool bounds: three anchors, three favorite genres, twenty rows per source. */
        const val MAX_ANCHORS = 3
        const val MAX_GENRES = 3
        const val MAX_CANDIDATES_PER_SOURCE = 20
        const val MAX_CACHED_CANDIDATES = 30
        const val MAX_PARALLELISM = 4
        const val MIN_RECOMMENDATION_VOTES = 100

        /** A row shorter than this is not worth showing — the signal falls back to another one. */
        const val MIN_ROWS_PER_SECTION = 8

        const val ISO_DATE_LENGTH = 10
        const val CACHE_TTL_MILLIS = 10L * 60 * 1000
    }
}

/**
 * One feed per kind *and* language: switching the title language must not serve the previous
 * language's rows from the in-memory cache for the rest of the TTL.
 */
private fun exploreCacheKey(kind: MediaKind, animeOnly: Boolean, donghua: Boolean): String =
    "${kind.raw}|anime=${if (animeOnly) 1 else 0}|donghua=$donghua|${TmdbLanguage.title}"

/** First day of the calendar quarter containing [today] — the seasonal-anime window (honest). */
private fun quarterStart(today: LocalDate): LocalDate {
    val firstMonthOfQuarter = (today.monthValue - 1) / 3 * 3 + 1
    return today.withMonth(firstMonthOfQuarter).withDayOfMonth(1)
}

private fun RecommendationSignalRow.toRecommendationSignal(
    episode: EpisodeTasteProjection?,
    nowMillis: Long,
): RecommendationSignal {
    val completion = if (episode != null && episode.totalEpisodes > 0) {
        episode.watchedEpisodes.toDouble() / episode.totalEpisodes
    } else {
        0.0
    }
    val abandoned = episode != null &&
        episode.watchedEpisodes > 0 &&
        completion < ABANDONED_COMPLETION &&
        episode.lastActivityAt > 0L &&
        nowMillis - episode.lastActivityAt > ABANDONED_AFTER_MILLIS
    return RecommendationSignal(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        genreIds = genres?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.distinct().orEmpty(),
        releaseDate = releaseDate,
        runtimeMinutes = runtimeMinutes,
        isLiked = isLiked,
        rating = userRating,
        isWatched = isWatched,
        inWatchlist = isInWatchlist,
        updatedAt = maxOf(updatedAt, episode?.lastActivityAt ?: 0L),
        episodeCompletion = completion,
        episodeRating = episode?.topRating,
        abandoned = abandoned,
    )
}

private const val ABANDONED_COMPLETION = 0.3
private const val ABANDONED_AFTER_MILLIS = 90L * 24 * 60 * 60 * 1000
