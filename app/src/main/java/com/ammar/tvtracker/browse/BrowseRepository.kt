package com.ammar.tvtracker.browse

import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.model.MediaType
import com.ammar.tvtracker.core.database.dao.BrowseCacheDao
import com.ammar.tvtracker.core.database.dao.MediaPosterDao
import com.ammar.tvtracker.core.database.entity.BrowseCacheEntity
import com.ammar.tvtracker.core.network.IMDbRatingsApi
import com.ammar.tvtracker.core.network.OMDBApi
import com.ammar.tvtracker.core.network.TMDBApi
import com.ammar.tvtracker.core.datastore.UserPreferences
import com.ammar.tvtracker.core.network.TMDBMovie
import com.ammar.tvtracker.core.network.TMDBTVShow
import com.ammar.tvtracker.core.network.TraktApi
import com.ammar.tvtracker.core.util.TVTrackerLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

data class SearchPageResult(
    val items: List<MediaItem>,
    val totalPages: Int,
)

@Serializable
data class BrowseContent(
    val pinnedMovies: List<MediaItem>,
    val pinnedTV: List<MediaItem>,
    val trendingMovies: List<MediaItem>,
    val trendingTV: List<MediaItem>,
)

@Singleton
class BrowseRepository @Inject constructor(
    private val tmdbApi: TMDBApi,
    private val imdbRatingsApi: IMDbRatingsApi,
    private val omdbApi: OMDBApi,
    private val traktApi: TraktApi,
    private val userPreferences: UserPreferences,
    private val browseCacheDao: BrowseCacheDao,
    private val mediaPosterDao: MediaPosterDao,
) {
    private val ratingsCache = mutableMapOf<String, Map<String, Pair<Double, Int>>>()
    private val imdbIdCache = mutableMapOf<String, String?>()
    private val localizedPosterChecked = mutableSetOf<Int>()
    private val localizedPosterMap = mutableMapOf<Int, String>()
    private var cachedPosterLang: String? = null

    private suspend fun lang(): String =
        userPreferences.settings.first().titleLanguage

    private suspend fun posterLang(): String =
        userPreferences.settings.first().posterLanguage

    suspend fun updatePosters(content: BrowseContent): BrowseContent {
        return BrowseContent(
            pinnedMovies = localizePosters(content.pinnedMovies),
            pinnedTV = localizePosters(content.pinnedTV),
            trendingMovies = localizePosters(content.trendingMovies),
            trendingTV = localizePosters(content.trendingTV),
        )
    }

    private suspend fun localizePosters(items: List<MediaItem>): List<MediaItem> {
        val pl = posterLang()
        if (pl != cachedPosterLang) {
            localizedPosterChecked.clear()
            localizedPosterMap.clear()
            cachedPosterLang = pl
        }
        if (items.isEmpty()) return items
        if (pl.isEmpty() || pl == lang()) return items.map { applyCustomPoster(it) }
        val uncached = items.filter { it.id !in localizedPosterChecked }
        if (uncached.isEmpty()) {
            return items.map { item ->
                val path = localizedPosterMap[item.id]
                val localized = if (path != null) item.copy(posterPath = "https://image.tmdb.org/t/p/w500$path") else item
                applyCustomPoster(localized)
            }
        }
        coroutineScope {
            uncached.map { item ->
                async {
                    try {
                        val images = when (item.mediaType) {
                            MediaType.MOVIE -> tmdbApi.movieImages(item.id)
                            MediaType.TV -> tmdbApi.tvImages(item.id)
                        }
                        val match = images.posters.firstOrNull { it.iso6391 == pl }
                        val path = match?.filePath
                        if (path != null) localizedPosterMap[item.id] = path
                    } catch (_: Exception) { }
                    localizedPosterChecked.add(item.id)
                }
            }.awaitAll()
        }
        return items.map { item ->
            val path = localizedPosterMap[item.id]
            val localized = if (path != null) item.copy(posterPath = "https://image.tmdb.org/t/p/w500$path") else item
            applyCustomPoster(localized)
        }
    }

    private suspend fun applyCustomPoster(item: MediaItem): MediaItem {
        val custom = mediaPosterDao.get(item.mediaType.name, item.id) ?: return item
        return item.copy(posterPath = "https://image.tmdb.org/t/p/w500${custom.posterPath}")
    }

    companion object {
        val PINNED_MOVIE_IMDB_IDS = listOf(
            "tt0111161", "tt0468569", "tt1375666", "tt0137523", "tt0816692",
            "tt0109830", "tt0110912", "tt0133093", "tt0068646", "tt0120737",
            "tt0167260", "tt0114369", "tt1345836", "tt0167261", "tt1853728",
            "tt0172495", "tt0993846", "tt0361748", "tt0102926", "tt0372784",
            "tt7286456", "tt1130884", "tt0120815", "tt0108052", "tt0482571",
            "tt0076759", "tt0120689", "tt0407887", "tt0080684", "tt0071562",
            "tt0088763", "tt4154796", "tt0209144", "tt0099685", "tt0120382",
            "tt4154756", "tt0110413", "tt0325980", "tt0910970", "tt0266697",
            "tt0103064", "tt0169547", "tt0120586", "tt0110357", "tt0434409",
            "tt0114814",
        )

        val PINNED_SERIES_IMDB_IDS = listOf(
            "tt0944947", "tt0903747", "tt4574334", "tt0108778", "tt1475582",
            "tt7366338", "tt0773262", "tt1190634", "tt0386676", "tt3032476",
            "tt2442560", "tt2356777", "tt2085059", "tt3581920",
            "tt10048342", "tt8111088", "tt0185906", "tt0412142",
        )

        private const val CACHE_KEY = "full_browse_content"
        private const val CACHE_DURATION = 24L * 60 * 60 * 1000
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }

    suspend fun loadPinnedMovies(page: Int = 1, pageSize: Int = 20): List<MediaItem> =
        loadPinned(PINNED_MOVIE_IMDB_IDS, MediaType.MOVIE, page, pageSize)
    suspend fun loadPinnedTV(page: Int = 1, pageSize: Int = 20): List<MediaItem> =
        loadPinned(PINNED_SERIES_IMDB_IDS, MediaType.TV, page, pageSize)

    fun hasMorePinnedMovies(page: Int, pageSize: Int = 20): Boolean =
        (page - 1) * pageSize < PINNED_MOVIE_IMDB_IDS.size
    fun hasMorePinnedTV(page: Int, pageSize: Int = 20): Boolean =
        (page - 1) * pageSize < PINNED_SERIES_IMDB_IDS.size

    suspend fun loadDiscoverMovies(page: Int = 1): List<MediaItem> =
        trendingMoviesFallback(page)
    suspend fun loadDiscoverTV(page: Int = 1): List<MediaItem> =
        trendingTVFallback(page)

    suspend fun loadTrendingNowMovies(page: Int = 1): List<MediaItem> {
        return try {
            val trending = traktApi.trendingMovies(limit = 20, page = page)
            val items = coroutineScope {
                trending.mapNotNull { t ->
                    val tmdbId = t.movie.ids?.tmdb ?: return@mapNotNull null
                    async {
                        try {
                            tmdbApi.movieSimple(tmdbId, lang()).toMediaItem(MediaType.MOVIE, t.movie.ids.imdb)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) { null }
                    }
                }.awaitAll().filterNotNull()
            }
            enrichWithRatings(localizePosters(items))
        } catch (e: Exception) {
            if (e !is CancellationException) TVTrackerLogger.e("loadTrendingNowMovies failed", e)
            trendingMoviesFallback(page)
        }
    }

    private suspend fun trendingMoviesFallback(page: Int): List<MediaItem> {
        return try {
            val response = tmdbApi.discoverMovies(page = page, minVotes = 200, sortBy = "vote_count.desc", language = lang())
            enrichWithRatings(localizePosters(response.results.map { it.toMediaItem(MediaType.MOVIE) }))
        } catch (e: Exception) {
            if (e !is CancellationException) TVTrackerLogger.e("trendingMovies fallback failed", e)
            emptyList()
        }
    }

    suspend fun loadTrendingNowTV(page: Int = 1): List<MediaItem> {
        return try {
            val trending = traktApi.trendingShows(limit = 20, page = page)
            val items = coroutineScope {
                trending.mapNotNull { t ->
                    val tmdbId = t.show.ids?.tmdb ?: return@mapNotNull null
                    async {
                        try {
                            tmdbApi.tvSimple(tmdbId, lang()).toMediaItem(MediaType.TV, t.show.ids.imdb)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) { null }
                    }
                }.awaitAll().filterNotNull()
            }
            enrichWithRatings(localizePosters(items))
        } catch (e: Exception) {
            if (e !is CancellationException) TVTrackerLogger.e("loadTrendingNowTV failed", e)
            trendingTVFallback(page)
        }
    }

    private suspend fun trendingTVFallback(page: Int): List<MediaItem> {
        return try {
            val response = tmdbApi.discoverTV(page = page, minVotes = 200, sortBy = "vote_count.desc", language = lang())
            enrichWithRatings(localizePosters(response.results.map { it.toMediaItem(MediaType.TV) }))
        } catch (e: Exception) {
            if (e !is CancellationException) TVTrackerLogger.e("trendingTV fallback failed", e)
            emptyList()
        }
    }

    suspend fun searchContent(query: String, page: Int = 1): SearchPageResult {
        if (query.isBlank()) return SearchPageResult(emptyList(), 0)
        return searchMultiLanguage(query.trim(), page)
    }

    suspend fun searchPersonCredits(personId: Int): List<MediaItem> {
        return try {
            val credits = tmdbApi.personCombinedCredits(personId)
            credits.cast.map { credit ->
                val type = if (credit.mediaType == "movie") MediaType.MOVIE else MediaType.TV
                val ch = credit.character
                val item = MediaItem(
                    id = credit.id,
                    mediaType = type,
                    title = credit.title ?: credit.name ?: "",
                    posterPath = credit.posterPath?.let { "https://image.tmdb.org/t/p/w500$it" },
                    releaseDate = credit.releaseDate ?: credit.firstAirDate,
                    overview = if (ch != null && ch.isNotBlank()) "بدور $ch" else null,
                )
                applyCustomPoster(item)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TVTrackerLogger.e("searchPersonCredits failed", e)
            emptyList()
        }
    }

    private suspend fun loadPinned(imdbIds: List<String>, type: MediaType, page: Int = 1, pageSize: Int = 20): List<MediaItem> {
        val start = (page - 1) * pageSize
        if (start >= imdbIds.size) return emptyList()
        val batch = imdbIds.subList(start, minOf(start + pageSize, imdbIds.size))
        return try {
            val items = mutableListOf<MediaItem>()
            for (chunk in batch.chunked(5)) {
                items.addAll(coroutineScope {
                    chunk.map { imdbId ->
                        async {
                            try {
                                val result = tmdbApi.findByImdbId(imdbId, language = lang())
                                when (type) {
                                    MediaType.MOVIE -> result.movieResults.firstOrNull()?.toMediaItem(type, imdbId)
                                    MediaType.TV -> result.tvResults.firstOrNull()?.toMediaItem(type, imdbId)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) { null }
                        }
                    }.awaitAll().filterNotNull()
                })
            }
            enrichWithRatings(localizePosters(items))
        } catch (e: Exception) {
            if (e !is CancellationException) TVTrackerLogger.e("loadPinned failed", e)
            emptyList()
        }
    }

    private data class LangSearchBatch(
        val movies: List<MediaItem>,
        val tv: List<MediaItem>,
        val totalPages: Int,
    )

    private suspend fun searchMultiLanguage(query: String, page: Int = 1): SearchPageResult {
        try {
            val primary = lang()
            val languages = linkedSetOf(primary)
            if (!primary.startsWith("ar")) languages.add("ar")

            val seen = mutableMapOf<Int, MediaItem>()
            val arabicMovies = mutableMapOf<Int, MediaItem>()
            val arabicTV = mutableMapOf<Int, MediaItem>()
            var maxTotalPages = 0

            val batches = coroutineScope {
                languages.map { lang ->
                    async {
                        try {
                            val movieResult = tmdbApi.searchMovies(query, page, lang)
                            val tvResult = tmdbApi.searchTV(query, page, lang)
                            LangSearchBatch(
                                movies = movieResult.results.map { it.toMediaItem(MediaType.MOVIE) },
                                tv = tvResult.results.map { it.toMediaItem(MediaType.TV) },
                                totalPages = maxOf(movieResult.totalPages, tvResult.totalPages),
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            LangSearchBatch(emptyList(), emptyList(), 0)
                        }
                    }
                }.awaitAll()
            }
            for (i in batches.indices) {
                val lang = languages.elementAt(i)
                val b = batches[i]
                if (lang.startsWith("ar")) {
                    b.movies.forEach { arabicMovies[it.id] = it }
                    b.tv.forEach { arabicTV[-it.id] = it }
                } else {
                    b.movies.forEach { seen.putIfAbsent(it.id, it) }
                    b.tv.forEach { seen.putIfAbsent(-it.id, it) }
                }
                maxTotalPages = maxOf(maxTotalPages, b.totalPages)
            }
            for ((id, item) in arabicMovies) {
                val existing = seen[id]
                if (existing != null && item.overview != null) {
                    seen[id] = existing.copy(overview = item.overview)
                } else if (existing == null) {
                    seen[id] = item
                }
            }
            for ((key, item) in arabicTV) {
                val existing = seen[key]
                if (existing != null && item.overview != null) {
                    seen[key] = existing.copy(overview = item.overview)
                } else if (existing == null) {
                    seen[key] = item
                }
            }

            val queryLower = query.lowercase()
            val scored = seen.values.map { item ->
                val score = calculateRelevance(item, queryLower)
                item to score
            }.sortedByDescending { it.second }

            val minVotes = when {
                query.length <= 2 -> 0
                query.length <= 3 -> 2
                seen.size <= 10 -> 0
                seen.size > 100 -> 30
                seen.size > 50 -> 10
                else -> 5
            }

            val filtered = scored.filter { (item, _) -> (item.voteCount ?: 0) >= minVotes }
            val results = filtered.map { it.first }
            val tmdbRatings = results.take(5).mapNotNull { it.voteAverage?.let { "${(it * 100).toInt()}%" } }
            TVTrackerLogger.d("TMDB ratings: search returned ${results.size} results (before enrich), TMDB ratings sample=$tmdbRatings")
            val enriched = enrichWithRatings(results).map { applyCustomPoster(it) }
            val normRatings = enriched.take(5).map { it.normalizedRating?.let { "${(it * 10).toInt()}%" } ?: "TMDB=${(it.voteAverage ?: 0.0) * 100}%" }
            TVTrackerLogger.d("TMDB ratings: search enriched -> normalized ratings sample=$normRatings")
            return SearchPageResult(enriched, maxTotalPages)
        } catch (e: Exception) {
            if (e !is CancellationException) TVTrackerLogger.e("Search failed", e)
            return SearchPageResult(emptyList(), 0)
        }
    }

    private fun calculateRelevance(item: MediaItem, query: String): Double {
        var score = 0.0
        val name = item.title.lowercase()
        val originalName = item.originalTitle?.lowercase() ?: ""

        when {
            name == query || originalName == query -> score += 10_000_000
            name.startsWith("$query ") || originalName.startsWith("$query ") -> score += 5_000_000
            name.startsWith(query) || originalName.startsWith(query) -> score += 2_500_000
            name.contains(" $query ") || originalName.contains(" $query ") -> score += 1_000_000
            name.contains(query) || originalName.contains(query) -> score += 500_000
            else -> {
                val searchWords = query.split(Regex("\\s+"))
                val nameWords = name.split(Regex("\\s+"))
                val matched = searchWords.count { w -> nameWords.any { nw -> nw == w || nw.startsWith(w) || nw.contains(w) } }
                if (searchWords.isNotEmpty()) score += (matched.toDouble() / searchWords.size) * 100_000
            }
        }

        val rating = item.normalizedRating ?: ((item.voteAverage ?: 0.0) * 10)
        score += rating * 100
        score += ((item.voteCount ?: 0).toDouble() / 50)
        if (item.posterPath != null) score += 500

        return score
    }

    private suspend fun enrichWithRatings(items: List<MediaItem>): List<MediaItem> {
        val cached = items.filter { it.normalizedRating != null }
        val needEnrich = items.filter { it.normalizedRating == null }
        if (needEnrich.isEmpty()) {
            TVTrackerLogger.d("TMDB ratings: enrich skipped — all ${items.size} items already have normalizedRating")
            return items
        }
        TVTrackerLogger.d("TMDB ratings: enriching ${needEnrich.size}/${items.size} items (${cached.size} cached) — these will fetch OMDB ratings")
        val needImdbId = needEnrich.filter { it.imdbId == null }
        val imdbIdMap = mutableMapOf<Int, String>()

        if (needImdbId.isNotEmpty()) {
            for (batch in needImdbId.chunked(8)) {
                val ids = coroutineScope {
                    batch.map { item ->
                        async {
                            val cacheKey = "imdb_id_${item.mediaType.name.lowercase()}_${item.id}"
                            imdbIdCache[cacheKey]?.let { return@async it }

                            val roomEntry = try { browseCacheDao.get(cacheKey) } catch (_: Exception) { null }
                            if (roomEntry != null) {
                                val id = if (roomEntry.value == "null") null else roomEntry.value
                                imdbIdCache[cacheKey] = id
                                return@async id
                            }

                            try {
                                val imdbId = tmdbApi.externalIds(item.mediaType.name.lowercase(), item.id).imdbId
                                try { browseCacheDao.put(BrowseCacheEntity(cacheKey, imdbId ?: "null", System.currentTimeMillis())) } catch (_: Exception) { }
                                imdbIdCache[cacheKey] = imdbId
                                imdbId
                            } catch (_: Exception) {
                                try { browseCacheDao.put(BrowseCacheEntity(cacheKey, "null", System.currentTimeMillis())) } catch (_: Exception) { }
                                imdbIdCache[cacheKey] = null
                                null
                            }
                        }
                    }.awaitAll()
                }
                ids.forEachIndexed { index, imdbId ->
                    if (imdbId != null) imdbIdMap[batch[index].id] = imdbId
                }
            }
        }

        val enriched = mutableListOf<MediaItem>()
        for (chunk in needEnrich.chunked(10)) {
            enriched.addAll(coroutineScope {
                chunk.map { item ->
                    async {
                        val imdbId = item.imdbId ?: imdbIdMap[item.id] ?: return@async item
                        val rating = lookupRating(imdbId)
                        if (rating != null) {
                            item.copy(
                                normalizedRating = rating.first,
                                normalizedVotes = rating.second,
                            )
                        } else {
                            item.copy(imdbId = imdbId)
                        }
                    }
                }.awaitAll()
            })
        }
        return cached + enriched
    }

    private suspend fun lookupRating(imdbId: String): Pair<Double, Int>? {
        val suffix = imdbId.takeLast(2)
        val bucket = getRatingsBucket(suffix)
        bucket[imdbId]?.let {
            TVTrackerLogger.d("TMDB ratings: lookupRating $imdbId found in bucket cache (rating=${it.first})")
            return it
        }
        return try {
            TVTrackerLogger.d("TMDB ratings: fetching OMDB for $imdbId")
            val response = omdbApi.getRating(imdbId)
            if (response.Response == "True") {
                val r = response.imdbRating?.toDoubleOrNull()
                val v = response.imdbVotes?.replace(",", "")?.toIntOrNull()
                if (r != null) {
                    TVTrackerLogger.d("TMDB ratings: OMDB $imdbId returned rating=$r, votes=$v")
                    Pair(r, v ?: 0)
                } else {
                    TVTrackerLogger.d("TMDB ratings: OMDB $imdbId responded True but no rating parsed")
                    null
                }
            } else {
                TVTrackerLogger.d("TMDB ratings: OMDB $imdbId responded False (no data)")
                null
            }
        } catch (e: Exception) {
            TVTrackerLogger.d("TMDB ratings: OMDB $imdbId failed: ${e.message}")
            null
        }
    }

    private suspend fun getRatingsBucket(suffix: String): Map<String, Pair<Double, Int>> {
        ratingsCache[suffix]?.let { return it }

        val cacheKey = "rating_bucket_$suffix"
        val cached = try {
            browseCacheDao.get(cacheKey)?.let { entry ->
                val json = kotlinx.serialization.json.Json.parseToJsonElement(entry.value).jsonObject
                val map = mutableMapOf<String, Pair<Double, Int>>()
                for ((key, element) in json) {
                    val arr = element.jsonArray
                    if (arr.size >= 2) map[key] = Pair(arr[0].jsonPrimitive.double, arr[1].jsonPrimitive.int)
                }
                if (map.isNotEmpty()) {
                    ratingsCache[suffix] = map
                    return map
                }
            }
        } catch (_: Exception) { }

        return try {
            val json = imdbRatingsApi.ratingsBucket(suffix)
            val map = mutableMapOf<String, Pair<Double, Int>>()
            for ((key, element) in json) {
                val arr = element.jsonArray
                if (arr.size >= 2) {
                    map[key] = Pair(arr[0].jsonPrimitive.double, arr[1].jsonPrimitive.int)
                }
            }
            try { browseCacheDao.put(BrowseCacheEntity(cacheKey, json.toString(), System.currentTimeMillis())) } catch (_: Exception) { }
            ratingsCache[suffix] = map
            map
        } catch (_: Exception) { emptyMap() }
    }

    suspend fun saveBrowseCache(content: BrowseContent) {
        try {
            val jsonStr = json.encodeToString(content)
            browseCacheDao.put(BrowseCacheEntity(CACHE_KEY, jsonStr, System.currentTimeMillis()))
            browseCacheDao.deleteExpired(System.currentTimeMillis() - CACHE_DURATION)
            TVTrackerLogger.d("Browse cache saved (${content.pinnedMovies.size + content.pinnedTV.size + content.trendingMovies.size + content.trendingTV.size} items)")
        } catch (e: Exception) {
            TVTrackerLogger.e("Browse cache save failed", e)
        }
    }

    suspend fun loadBrowseCache(): BrowseContent? {
        return try {
            val entry = browseCacheDao.get(CACHE_KEY) ?: return null
            val age = System.currentTimeMillis() - entry.timestamp
            if (age > CACHE_DURATION) {
                TVTrackerLogger.d("Browse cache expired (${age / 1000 / 60} min old)")
                return null
            }
            val content = json.decodeFromString<BrowseContent>(entry.value)
            TVTrackerLogger.d("Browse cache loaded (${content.pinnedMovies.size + content.pinnedTV.size + content.trendingMovies.size + content.trendingTV.size} items, ${age / 1000 / 60} min old)")
            content
        } catch (e: Exception) {
            TVTrackerLogger.e("Browse cache load failed", e)
            null
        }
    }
}

fun TMDBMovie.toMediaItem(type: MediaType, imdbId: String? = null) = MediaItem(
    id = id, mediaType = type, title = title ?: "", originalTitle = originalTitle,
    overview = overview, posterPath = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" },
    backdropPath = backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" },
    releaseDate = releaseDate, voteAverage = voteAverage?.let { it / 10.0 }.also { TVTrackerLogger.d("TMDB ratings: movie $id vote_average=$voteAverage -> normalized=$it") }, voteCount = voteCount,
    genreIds = genreIds ?: emptyList(), imdbId = imdbId,
)

fun TMDBTVShow.toMediaItem(type: MediaType, imdbId: String? = null) = MediaItem(
    id = id, mediaType = type, title = name ?: "", originalTitle = originalName,
    overview = overview, posterPath = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" },
    backdropPath = backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" },
    releaseDate = firstAirDate, voteAverage = voteAverage?.let { it / 10.0 }.also { TVTrackerLogger.d("TMDB ratings: tv $id vote_average=$voteAverage -> normalized=$it") }, voteCount = voteCount,
    genreIds = genreIds ?: emptyList(), imdbId = imdbId,
)
