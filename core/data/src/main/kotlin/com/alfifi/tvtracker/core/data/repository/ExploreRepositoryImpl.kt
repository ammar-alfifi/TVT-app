package com.alfifi.tvtracker.core.data.repository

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
import com.alfifi.tvtracker.core.domain.model.ExploreSection
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RankBy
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
 * The limits of the provider are applied on purpose: adult titles never pass, the animation genre
 * is excluded by default (the app's rule, `BrowseFilters.ANIMATION_GENRE_ID`), and the popular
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
) : ExploreRepository {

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
        val published = feedRows(kind)
        emit(published)
        if (titleArt.posterLanguageDiffersFromTitle()) {
            val reposted = titleArt.repostered(published, kind)
            if (reposted != published) emit(reposted)
        }
    }

    /** Local taste and cached item-to-item evidence choose candidates; TMDB fills the gaps. */
    override suspend fun recommendations(kind: MediaKind, limit: Int): RecommendationFeed {
        val nowMillis = clock.millis()
        // One read per load: the dismissed titles are a stable set, not a stream the row races.
        val hidden = feedback.hidden.first()
        val episodeTaste = episodeDao.tasteSummary().associateBy { "${it.mediaType}:${it.showId}" }
        val signals = userMediaDao.recommendationSignals().map { row ->
            row.toRecommendationSignal(episodeTaste["${row.mediaType}:${row.mediaId}"], nowMillis)
        }
        val candidates = if (RecommendationRanker.hasTaste(signals, nowMillis)) {
            personalizedCandidates(kind, signals, nowMillis)
        } else {
            trendingCandidates(kind)
        }
        val visible = candidates.filterNot {
            libraryKey(it.media.mediaType, it.media.mediaId) in hidden
        }
        val ranked = RecommendationRanker.rank(signals, withRatings(visible), limit, nowMillis)
        return ranked.copy(items = withLocalizedPosters(kind, ranked.items))
    }

    override suspend fun hideRecommendation(mediaType: String, mediaId: Long) {
        feedback.hide(mediaType, mediaId)
    }

    override suspend fun restoreRecommendation(mediaType: String, mediaId: Long) {
        feedback.restore(mediaType, mediaId)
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
                withoutGenres = ANIMATION_GENRE_ID.toString(),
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
    private suspend fun feedRows(kind: MediaKind): List<ExploreSection> {
        val key = exploreCacheKey(kind)
        cache[key]?.takeIf { !isStale(it) }?.let { return it.sections }
        return loadMutex.withLock {
            cache[key]?.takeIf { !isStale(it) }?.let { return@withLock it.sections }
            val sections = loadSections(kind)
            cache[key] = CacheEntry(sections = sections, fetchedAtMillis = clock.millis())
            sections
        }
    }

    private fun isStale(entry: CacheEntry): Boolean =
        clock.millis() - entry.fetchedAtMillis > CACHE_TTL_MILLIS

    private suspend fun loadSections(kind: MediaKind): List<ExploreSection> {
        val today = LocalDate.now(clock)
        return listOf(
            ExploreSection(ExploreSectionType.TRENDING, trendingRows(kind)),
            ExploreSection(ExploreSectionType.NEW_RELEASES, newReleaseRows(kind)),
            ExploreSection(ExploreSectionType.ANTICIPATED, anticipatedRows(kind, today)),
            ExploreSection(ExploreSectionType.TOP_VOTED, rankedRows(RankBy.VOTES, kind)),
            ExploreSection(ExploreSectionType.TOP_RATED, rankedRows(RankBy.RATING, kind)),
        )
    }

    /** «رائج الآن» — the weekly activity trend. */
    private suspend fun trendingRows(kind: MediaKind): List<MediaSummary> {
        val language = TmdbLanguage.title
        val response = when (kind) {
            MediaKind.MOVIE -> tmdbApi.trendingMovies(language = language)
            MediaKind.SERIES -> tmdbApi.trendingSeries(language = language)
        }
        return response.results.toSummaries(kind)
    }

    /**
     * «أحدث الإصدارات» — what just came out: the films in cinemas now, the series with an episode
     * airing today.
     */
    private suspend fun newReleaseRows(kind: MediaKind): List<MediaSummary> {
        val language = TmdbLanguage.title
        val response = when (kind) {
            MediaKind.MOVIE -> tmdbApi.nowPlayingMovies(language = language)
            MediaKind.SERIES -> tmdbApi.airingTodaySeries(language = language)
        }
        return response.results.toSummaries(kind)
    }

    /**
     * «الأكثر انتظاراً» — what is still ahead: the films about to open, and the series that have
     * not started yet (TMDB has no "upcoming series" list, so the premiere window is used).
     */
    private suspend fun anticipatedRows(kind: MediaKind, today: LocalDate): List<MediaSummary> {
        val language = TmdbLanguage.title
        return when (kind) {
            MediaKind.MOVIE -> {
                val upcoming = tmdbApi.upcomingMovies(language = language).results.toSummaries(kind)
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
                        withoutGenres = ANIMATION_GENRE_ID.toString(),
                        releaseDateGte = today.toString(),
                    ).results.toSummaries(kind)
                    future.filter { it.releasesOnOrAfter(today) }.ifEmpty { future }
                }
            }

            MediaKind.SERIES -> {
                val rows = tmdbApi.discover(
                    kind = kind.raw,
                    language = language,
                    sortBy = POPULARITY_SORT,
                    withoutGenres = ANIMATION_GENRE_ID.toString(),
                    firstAirDateGte = today.toString(),
                ).results.toSummaries(kind)
                rows.filter { it.releasesOnOrAfter(today) }.ifEmpty { rows }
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
    private suspend fun rankedRows(by: RankBy, kind: MediaKind): List<MediaSummary> =
        rankRepository.works(by = by, kind = kind, limit = MAX_ITEMS_PER_SECTION)
            .mapNotNull { entry -> titleArt.localize(entry, kind) }

    /**
     * Maps the provider rows to the domain, applying the app's content rules: no adult titles and
     * no animation (the app excludes it by default).
     */
    private fun List<TmdbMediaDto>.toSummaries(kind: MediaKind): List<MediaSummary> =
        filterNot { it.adult == true }
            .filterNot { it.genreIds.contains(ANIMATION_GENRE_ID) }
            .map { it.toSummary(fallbackMediaType = kind.raw) }
            .take(MAX_ITEMS_PER_SECTION)

    /** True when the title's own date is today or later. */
    private fun MediaSummary.releasesOnOrAfter(day: LocalDate): Boolean {
        val date = releaseDate?.take(ISO_DATE_LENGTH)?.let { raw ->
            runCatching { LocalDate.parse(raw) }.getOrNull()
        } ?: return true
        return !date.isBefore(day)
    }

    private companion object {

        const val POPULARITY_SORT = "popularity.desc"
        const val WATCH_REGION = "SA"
        const val MONETIZATION_FLATRATE = "flatrate"

        /** The app's animation exclusion (the browse grid excludes it by default as well). */
        const val ANIMATION_GENRE_ID = 16

        /** The quality floor of the popular row — the same spirit as the browse grid's 50 votes. */
        const val MIN_VOTE_COUNT = 50

        /** The app's own IMDb-vote floor for the global ranking (MODIFICATIONS §1). */
        const val MIN_IMDB_VOTES = 50

        /** Titles the ranking does not know sort behind every ranked title. */
        const val UNRANKED = Int.MAX_VALUE

        /** One horizontal row shows a handful of posters; the grid refetches the rest itself. */
        const val MAX_ITEMS_PER_SECTION = 14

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
private fun exploreCacheKey(kind: MediaKind): String = "${kind.raw}|${TmdbLanguage.title}"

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
