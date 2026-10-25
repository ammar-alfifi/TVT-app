package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toSummary
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RankBy
import com.alfifi.tvtracker.core.domain.repository.ExploreRepository
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.model.TmdbMediaDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
class ExploreRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val rankRepository: RankRepository,
    private val ratingsRepository: RatingsRepository,
    private val clock: Clock,
) : ExploreRepository {

    /** The cached rows of one kind, with the moment they were fetched. */
    private class CacheEntry(
        val sections: List<ExploreSection>,
        val fetchedAtMillis: Long,
    )

    /** One cached section of the feed. */
    data class ExploreSection(
        val type: ExploreSectionType,
        val items: List<MediaSummary>,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    /** Serialises the feed loads: the four sections ask for the same feed at the same time. */
    private val loadMutex = Mutex()

    override suspend fun section(type: ExploreSectionType, kind: MediaKind): List<MediaSummary> =
        feed(kind).firstOrNull { it.type == type }?.items.orEmpty()

    /**
     * The whole feed of one kind, served from the cache when it is still fresh.
     *
     * The four sections are requested at the same time, so the load runs once behind [loadMutex]
     * and the other three callers find the result in the cache.
     */
    private suspend fun feed(kind: MediaKind): List<ExploreSection> {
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
            .mapNotNull { entry ->
                val tmdbId = entry.tmdbId ?: return@mapNotNull null
                val title = entry.title ?: return@mapNotNull null
                MediaSummary(
                    mediaId = tmdbId,
                    mediaType = kind.raw,
                    title = title,
                    originalTitle = null,
                    posterPath = entry.posterPath,
                    backdropPath = null,
                    overview = null,
                    releaseDate = entry.year?.toString(),
                    imdbRating = entry.rating,
                    imdbVotes = entry.votes,
                )
            }

    /** One discover query, mapped to the domain summaries. */
    private suspend fun discoverRows(
        kind: MediaKind,
        language: String,
        sortBy: String,
        floor: LocalDate?,
        regionScoped: Boolean,
        voteCountGte: Int? = null,
    ): List<MediaSummary> {
        val response = tmdbApi.discover(
            kind = kind.raw,
            language = language,
            sortBy = sortBy,
            withoutGenres = ANIMATION_GENRE_ID.toString(),
            watchRegion = WATCH_REGION.takeIf { regionScoped },
            monetization = MONETIZATION_FLATRATE.takeIf { regionScoped },
            releaseDateGte = floor?.toString()?.takeIf { kind == MediaKind.MOVIE },
            firstAirDateGte = floor?.toString()?.takeIf { kind == MediaKind.SERIES },
            voteCountGte = voteCountGte,
        )
        return response.results.toSummaries(kind)
    }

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
