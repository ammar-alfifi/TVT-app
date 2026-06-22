package com.ammar.tvtracker.details

import com.ammar.tvtracker.core.database.dao.BrowseCacheDao
import com.ammar.tvtracker.core.database.dao.MediaPosterDao
import com.ammar.tvtracker.core.database.dao.RatingDao
import com.ammar.tvtracker.core.database.dao.WatchLaterDao
import com.ammar.tvtracker.core.database.entity.MediaPosterEntity
import com.ammar.tvtracker.core.database.entity.BrowseCacheEntity
import com.ammar.tvtracker.core.database.entity.RatingEntity
import com.ammar.tvtracker.core.database.entity.WatchLaterEntity
import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.model.MediaType
import com.ammar.tvtracker.core.model.Genre
import com.ammar.tvtracker.core.model.CastMember
import com.ammar.tvtracker.core.model.Season
import com.ammar.tvtracker.core.datastore.UserPreferences
import com.ammar.tvtracker.core.network.IMDbRatingsApi
import com.ammar.tvtracker.core.network.OMDBApi
import com.ammar.tvtracker.core.network.TMDBApi
import com.ammar.tvtracker.core.network.TMDBImageItem
import com.ammar.tvtracker.core.util.TVTrackerLogger
import com.ammar.tvtracker.browse.toMediaItem
import com.ammar.tvtracker.sync.SyncRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.double
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DetailsRepository @Inject constructor(
    private val tmdbApi: TMDBApi,
    private val imdbRatingsApi: IMDbRatingsApi,
    private val omdbApi: OMDBApi,
    private val ratingDao: RatingDao,
    private val watchLaterDao: WatchLaterDao,
    private val userPreferences: UserPreferences,
    private val browseCacheDao: BrowseCacheDao,
    private val mediaPosterDao: MediaPosterDao,
    private val syncRepository: SyncRepository,
) {
    private val ratingsCache = mutableMapOf<String, Map<String, Pair<Double, Int>>>()
    private suspend fun lang(): String =
        userPreferences.settings.first().titleLanguage

    private suspend fun posterLang(): String =
        userPreferences.settings.first().posterLanguage

    suspend fun details(mediaType: MediaType, id: Int): JsonObject? {
        return try {
            val l = lang()
            val pl = posterLang()
            val json = when (mediaType) {
                MediaType.MOVIE -> tmdbApi.movieDetails(id, l, includeImageLanguage = pl)
                MediaType.TV -> tmdbApi.tvDetails(id, l, includeImageLanguage = pl)
            }
            val arabicJson = if (l != "ar") {
                when (mediaType) {
                    MediaType.MOVIE -> tmdbApi.movieDetails(id, "ar")
                    MediaType.TV -> tmdbApi.tvDetails(id, "ar")
                }
            } else null
            val creditsJson = when (mediaType) {
                MediaType.MOVIE -> tmdbApi.movieCredits(id, l)
                MediaType.TV -> tmdbApi.tvCredits(id, l)
            }
            val videosJson = when (mediaType) {
                MediaType.MOVIE -> tmdbApi.movieVideos(id, l)
                MediaType.TV -> tmdbApi.tvVideos(id, l)
            }
            val videoCount = videosJson["results"]?.jsonArray?.size ?: 0
            TVTrackerLogger.d("Loaded details for $mediaType $id ($videoCount videos)")
            buildJsonObject {
                json.forEach { (k, v) -> put(k, v) }
                if (arabicJson != null) {
                    put("overview", arabicJson["overview"] ?: json["overview"] ?: JsonNull)
                    put("genres", arabicJson["genres"] ?: json["genres"] ?: JsonNull)
                }
                put("credits", creditsJson)
                put("videos", videosJson)
            }
        } catch (e: Exception) {
            if (e !is CancellationException) TVTrackerLogger.e("Failed to load details for $mediaType $id", e)
            null
        }
    }

    suspend fun rating(mediaId: Int, mediaType: String): RatingEntity? {
        val mt = mediaType.lowercase()
        return ratingDao.getRating(null, mediaId, mt, null, null, null)
            ?: ratingDao.getRating(null, mediaId, mediaType.uppercase(), null, null, null)
    }

    suspend fun saveRating(mediaId: Int, mediaType: String, title: String, posterPath: String?, rating: Float, isLiked: Boolean = false, review: String? = null, watchedDate: String? = null) {
        val mt = mediaType.lowercase()
        val existing = ratingDao.getRating(null, mediaId, mt, null, null, null)
            ?: ratingDao.getRating(null, mediaId, mediaType.uppercase(), null, null, null)
        if (existing != null) {
            ratingDao.insert(existing.copy(id = existing.id, title = title, posterPath = posterPath, rating = rating, isLiked = isLiked, isWatched = watchedDate != null || existing.isWatched, review = review, watchedDate = watchedDate, createdAt = System.currentTimeMillis(), mediaType = mt))
        } else {
            ratingDao.insert(RatingEntity(listId = null, mediaId = mediaId, mediaType = mt, seasonNum = null, episodeNum = null, isMovieChar = null, title = title, posterPath = posterPath, rating = rating, isLiked = isLiked, isWatched = watchedDate != null, review = review, watchedDate = watchedDate))
        }
        TVTrackerLogger.i("Saved rating $rating for $mediaType $mediaId")
        syncRepository.requestBackup()
    }

    suspend fun deleteRating(mediaId: Int, mediaType: String) {
        ratingDao.delete(null, mediaId, mediaType.lowercase(), null, null, null)
        ratingDao.delete(null, mediaId, mediaType.uppercase(), null, null, null)
        TVTrackerLogger.i("Deleted rating for $mediaType $mediaId")
        syncRepository.requestBackup()
    }

    suspend fun watchLater(mediaId: Int, mediaType: String): WatchLaterEntity? {
        val mt = mediaType.lowercase()
        return watchLaterDao.get(mediaId, mt) ?: watchLaterDao.get(mediaId, mediaType.uppercase())
    }

    suspend fun toggleWatchLater(mediaId: Int, mediaType: String, title: String, posterPath: String?): Boolean {
        val mt = mediaType.lowercase()
        val existing = watchLaterDao.get(mediaId, mt) ?: watchLaterDao.get(mediaId, mediaType.uppercase())
        return if (existing != null) {
            watchLaterDao.delete(mediaId, existing.mediaType)
            TVTrackerLogger.i("Removed $mediaType $mediaId from watch later")
            syncRepository.requestBackup()
            false
        } else {
            watchLaterDao.insert(WatchLaterEntity(mediaId = mediaId, mediaType = mt, title = title, posterPath = posterPath))
            TVTrackerLogger.i("Added $mediaType $mediaId to watch later")
            syncRepository.requestBackup()
            true
        }
    }

    fun parseTitle(json: JsonObject): String =
        json["title"]?.jsonPrimitive?.content ?: json["name"]?.jsonPrimitive?.content ?: ""

    fun parseOverview(json: JsonObject): String =
        json["overview"]?.jsonPrimitive?.content ?: ""

    suspend fun parsePosterPath(json: JsonObject): String? {
        val prefLang = posterLang()
        if (prefLang.isNotEmpty()) {
            val posters = json["images"]?.jsonObject?.get("posters")?.jsonArray
            if (posters != null) {
                for (poster in posters) {
                    val obj = poster.jsonObject
                    val iso = obj["iso_639_1"]?.jsonPrimitive?.content
                    if (iso == prefLang) {
                        return obj["file_path"]?.jsonPrimitive?.content?.let { "https://image.tmdb.org/t/p/w500$it" }
                    }
                }
            }
        }
        return json["poster_path"]?.jsonPrimitive?.content?.let { "https://image.tmdb.org/t/p/w500$it" }
    }

    fun parseBackdropPath(json: JsonObject): String? =
        json["backdrop_path"]?.jsonPrimitive?.content?.let { "https://image.tmdb.org/t/p/w1280$it" }

    fun parseStatus(json: JsonObject): String =
        json["status"]?.jsonPrimitive?.content ?: ""

    fun parseEpisodeRunTime(json: JsonObject): List<Int> =
        json["episode_run_time"]?.jsonArray?.mapNotNull { it.jsonPrimitive.int } ?: emptyList()

    fun parseNumberOfEpisodes(json: JsonObject): Int =
        json["number_of_episodes"]?.jsonPrimitive?.int ?: 0

    fun parseNumberOfSeasons(json: JsonObject): Int =
        json["number_of_seasons"]?.jsonPrimitive?.int ?: 0

    data class VideoItem(val key: String, val name: String, val type: String, val site: String)

    data class EpisodeItem(
        val seasonNumber: Int,
        val episodeNumber: Int,
        val name: String?,
        val overview: String?,
        val stillPath: String?,
        val airDate: String?,
        val voteAverage: Double?,
        val isEnriched: Boolean,
        val imdbId: String? = null,
    )
    fun parseVideos(json: JsonObject): List<VideoItem> {
        val result = json["videos"]?.jsonObject?.let { videos ->
            videos["results"]?.jsonArray?.mapNotNull { elem ->
                val obj = elem.jsonObject
                val key = obj["key"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.content ?: ""
                val type = obj["type"]?.jsonPrimitive?.content ?: ""
                val site = obj["site"]?.jsonPrimitive?.content ?: ""
                VideoItem(key = key, name = name, type = type, site = site)
            }
        } ?: emptyList()
        return result
    }

    data class NetworkItem(val id: Int, val name: String, val logoPath: String?)
    fun parseNetworks(json: JsonObject): List<NetworkItem> =
        json["networks"]?.jsonArray?.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.int ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val logoPath = obj["logo_path"]?.jsonPrimitive?.content?.let { "https://image.tmdb.org/t/p/w92$it" }
            NetworkItem(id = id, name = name, logoPath = logoPath)
        } ?: emptyList()

    data class ProviderItem(val id: Int, val name: String, val logoPath: String?, val type: String)
    fun parseWatchProviders(json: JsonObject): List<ProviderItem> {
        val wp = json["watch/providers"]?.jsonObject?.let { it["results"] } as? JsonObject ?: return emptyList()
        val region = wp["SA"]?.jsonObject ?: wp["AE"]?.jsonObject ?: wp["EG"]?.jsonObject ?: wp["AR"]?.jsonObject ?: return emptyList()
        val all = mutableListOf<ProviderItem>()
        for (type in listOf("flatrate", "ads", "free", "rent", "buy")) {
            region[type]?.jsonArray?.forEach { elem ->
                val obj = elem.jsonObject
                val id = obj["provider_id"]?.jsonPrimitive?.int ?: return@forEach
                val name = obj["provider_name"]?.jsonPrimitive?.content ?: return@forEach
                if (all.none { it.id == id }) {
                    val logoPath = obj["logo_path"]?.jsonPrimitive?.content?.let { "https://image.tmdb.org/t/p/w92$it" }
                    all.add(ProviderItem(id = id, name = name, logoPath = logoPath, type = type))
                }
            }
        }
        return all
    }

    fun parseImdbId(json: JsonObject): String? =
        json["external_ids"]?.jsonObject?.let { ext ->
            ext["imdb_id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        }

    fun parseHomepage(json: JsonObject): String? =
        json["homepage"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

    fun parseBackdropImages(json: JsonObject): List<String> =
        json["images"]?.jsonObject?.let { images ->
            (images["backdrops"]?.jsonArray ?: images["stills"]?.jsonArray)
                ?.mapNotNull { elem ->
                    elem.jsonObject["file_path"]?.jsonPrimitive?.content?.let { "https://image.tmdb.org/t/p/w500$it" }
                }
        }?.take(15) ?: emptyList()

    fun parseReleaseDate(json: JsonObject): String =
        json["release_date"]?.jsonPrimitive?.content ?: json["first_air_date"]?.jsonPrimitive?.content ?: ""

    fun parseVoteAverage(json: JsonObject): Double =
        json["vote_average"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0

    fun parseGenres(json: JsonObject): List<Genre> =
        json["genres"]?.jsonArray?.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.int ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            Genre(id = id, name = name)
        } ?: emptyList()

    fun parseCast(json: JsonObject): List<CastMember> =
        json["credits"]?.jsonObject?.let { credits ->
            credits["cast"]?.jsonArray?.mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.int ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val character = obj["character"]?.jsonPrimitive?.content
                val profilePath = obj["profile_path"]?.jsonPrimitive?.content?.let { "https://image.tmdb.org/t/p/w185$it" }
                val order = obj["order"]?.jsonPrimitive?.int ?: 0
                CastMember(id = id, name = name, character = character, profilePath = profilePath, order = order)
            }
        } ?: emptyList()

    fun parseSeasons(json: JsonObject): List<Season> =
        json["seasons"]?.jsonArray?.mapNotNull { elem ->
            val obj = elem.jsonObject
            val id = obj["id"]?.jsonPrimitive?.int ?: return@mapNotNull null
            val seasonNumber = obj["season_number"]?.jsonPrimitive?.int ?: return@mapNotNull null
            Season(
                id = id,
                seasonNumber = seasonNumber,
                name = obj["name"]?.jsonPrimitive?.content,
                overview = obj["overview"]?.jsonPrimitive?.content,
                posterPath = obj["poster_path"]?.jsonPrimitive?.content?.let { "https://image.tmdb.org/t/p/w185$it" },
                episodeCount = obj["episode_count"]?.jsonPrimitive?.int ?: 0,
                airDate = obj["air_date"]?.jsonPrimitive?.content,
            )
        }?.filter { it.seasonNumber > 0 } ?: emptyList()

    suspend fun similarItems(mediaType: MediaType, id: Int): List<MediaItem> {
        return try {
            val items = when (mediaType) {
                MediaType.MOVIE -> tmdbApi.similarMovies(id, language = lang()).results.map { it.toMediaItem(MediaType.MOVIE) }
                MediaType.TV -> tmdbApi.similarTV(id, language = lang()).results.map { it.toMediaItem(MediaType.TV) }
            }
            localizePosters(items).take(20)
        } catch (e: Exception) {
            if (e !is CancellationException) TVTrackerLogger.e("Failed to load similar $mediaType $id", e)
            emptyList()
        }
    }

    private suspend fun localizePosters(items: List<MediaItem>): List<MediaItem> {
        val pl = posterLang()
        if (pl.isEmpty() || items.isEmpty()) return items
        return coroutineScope {
            items.map { item ->
                async {
                    try {
                        val images = when (item.mediaType) {
                            MediaType.MOVIE -> tmdbApi.movieImages(item.id)
                            MediaType.TV -> tmdbApi.tvImages(item.id)
                        }
                        val match = images.posters.firstOrNull { it.iso6391 == pl }
                        if (match?.filePath != null) {
                            item.copy(posterPath = "https://image.tmdb.org/t/p/w500${match.filePath}")
                        } else item
                    } catch (_: Exception) { item }
                }
            }.awaitAll()
        }
    }

    suspend fun fetchImdbRating(imdbId: String): Pair<Double, Int>? =
        lookupRating(imdbId)

    suspend fun allSeasonEpisodes(seriesId: Int, numSeasons: Int): List<EpisodeItem> {
        val key = cacheKey(seriesId)
        browseCacheDao.get(key)?.let { entry ->
            val age = System.currentTimeMillis() - entry.timestamp
            if (age <= CACHE_DURATION) {
                try {
                    val cached = json.decodeFromString<List<CachedEpisode>>(entry.value)
                    TVTrackerLogger.d("Episodes cache hit for series $seriesId (${cached.size} episodes)")
                    return cached.map { it.toEpisodeItem() }
                } catch (e: Exception) {
                    TVTrackerLogger.e("Episodes cache deserialization failed for series $seriesId", e)
                }
            } else {
                TVTrackerLogger.d("Episodes cache expired for series $seriesId (${age / 1000 / 60} min old)")
            }
        }

        val episodes = coroutineScope {
            val seasonDeferred = (1..numSeasons).map { s ->
                async {
                    try {
                        val sd = tmdbApi.seasonDetailsTyped(seriesId, s, lang())
                        val imdbIdDeferred = sd.episodes.map { ep ->
                            async {
                                try {
                                    val ext = tmdbApi.episodeExternalIds(seriesId, sd.seasonNumber, ep.episodeNumber)
                                    ep.episodeNumber to ext.imdbId
                                } catch (_: Exception) { ep.episodeNumber to null }
                            }
                        }
                        val imdbIdMap = imdbIdDeferred.awaitAll().toMap()
                        sd.episodes.map { ep ->
                            val imdbId = imdbIdMap[ep.episodeNumber]
                            val bucketRating = imdbId?.let { lookupRating(it)?.first }
                            val tmdbRating = if (ep.voteAverage != null && ep.voteAverage > 0) ep.voteAverage else null
                            val rating = bucketRating ?: tmdbRating
                            if (imdbId != null && bucketRating != null) {
                                TVTrackerLogger.d("Episode S${sd.seasonNumber}E${ep.episodeNumber}: bucket rating=$bucketRating (imdb=$imdbId)")
                            }
                            EpisodeItem(
                                seasonNumber = sd.seasonNumber,
                                episodeNumber = ep.episodeNumber,
                                name = ep.name,
                                overview = ep.overview,
                                stillPath = ep.stillPath?.let { "https://image.tmdb.org/t/p/w500$it" },
                                airDate = ep.airDate,
                                voteAverage = rating,
                                isEnriched = rating != null,
                                imdbId = imdbId,
                            )
                        }
                    } catch (e: Exception) {
                        if (e !is CancellationException) TVTrackerLogger.e("Failed to fetch season $s for $seriesId", e)
                        emptyList()
                    }
                }
            }
            seasonDeferred.awaitAll().flatten()
        }

        try {
            val cachedEpisodes = episodes.map { CachedEpisode.fromEpisodeItem(it) }
            val jsonStr = json.encodeToString(cachedEpisodes)
            browseCacheDao.put(BrowseCacheEntity(key, jsonStr, System.currentTimeMillis()))
            TVTrackerLogger.d("Episodes cache saved for series $seriesId (${cachedEpisodes.size} episodes)")
        } catch (e: Exception) {
            TVTrackerLogger.e("Episodes cache save failed for series $seriesId", e)
        }

        return episodes
    }

    fun computeSeasonAverages(episodes: List<EpisodeItem>): Map<Int, String> {
        val today = Date()
        return episodes.groupBy { it.seasonNumber }.mapValues { (_, eps) ->
            val valid = eps.filter { e ->
                e.voteAverage != null && e.voteAverage > 0 &&
                    e.airDate != null && tryParseDate(e.airDate)?.let { !it.after(today) } == true
            }
            if (valid.isEmpty()) "-"
            else String.format(Locale.US, "%.1f", valid.map { it.voteAverage!! }.average())
        }
    }

    fun computeTotalEpisodesRating(episodes: List<EpisodeItem>): String {
        val today = Date()
        val valid = episodes.filter { e ->
            e.voteAverage != null && e.voteAverage > 0 &&
                e.airDate != null && tryParseDate(e.airDate)?.let { !it.after(today) } == true
        }
        if (valid.isEmpty()) return "-"
        return String.format(Locale.US, "%.1f", valid.map { it.voteAverage!! }.average())
    }

    fun topEpisodes(episodes: List<EpisodeItem>, n: Int = 3): List<EpisodeItem> {
        val today = Date()
        return episodes.filter { e ->
            e.voteAverage != null && e.voteAverage > 0 &&
                e.airDate != null && tryParseDate(e.airDate)?.let { !it.after(today) } == true
        }.sortedByDescending { it.voteAverage }.take(n)
    }

    fun worstEpisodes(episodes: List<EpisodeItem>, n: Int = 3): List<EpisodeItem> {
        val today = Date()
        return episodes.filter { e ->
            e.voteAverage != null && e.voteAverage > 0 &&
                e.airDate != null && tryParseDate(e.airDate)?.let { !it.after(today) } == true
        }.sortedBy { it.voteAverage }.take(n)
    }

    private fun tryParseDate(date: String): Date? {
        return try {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)
        } catch (_: Exception) { null }
    }

    private suspend fun lookupRating(imdbId: String): Pair<Double, Int>? {
        val suffix = imdbId.takeLast(2)
        val bucket = getRatingsBucket(suffix)
        bucket[imdbId]?.let {
            TVTrackerLogger.d("Details ratings: lookupRating $imdbId found in bucket cache (rating=${it.first})")
            return it
        }
        return try {
            TVTrackerLogger.d("Details ratings: fetching OMDB for $imdbId")
            val response = omdbApi.getRating(imdbId)
            if (response.Response == "True") {
                val r = response.imdbRating?.toDoubleOrNull()
                val v = response.imdbVotes?.replace(",", "")?.toIntOrNull()
                if (r != null) {
                    TVTrackerLogger.d("Details ratings: OMDB $imdbId returned rating=$r, votes=$v")
                    Pair(r, v ?: 0)
                } else {
                    TVTrackerLogger.d("Details ratings: OMDB $imdbId responded True but no rating parsed")
                    null
                }
            } else {
                TVTrackerLogger.d("Details ratings: OMDB $imdbId responded False (no data)")
                null
            }
        } catch (e: Exception) {
            TVTrackerLogger.d("Details ratings: OMDB $imdbId failed: ${e.message}")
            null
        }
    }

    private suspend fun getRatingsBucket(suffix: String): Map<String, Pair<Double, Int>> {
        ratingsCache[suffix]?.let { return it }
        return try {
            val json = imdbRatingsApi.ratingsBucket(suffix)
            val map = mutableMapOf<String, Pair<Double, Int>>()
            for ((key, element) in json) {
                try {
                    val arr = element.jsonArray
                    if (arr.size >= 2) {
                        val r = arr[0].jsonPrimitive.double
                        val v = arr[1].jsonPrimitive.int
                        map[key] = Pair(r, v)
                    }
                } catch (_: Exception) { }
            }
            if (ratingsCache.size > 5) ratingsCache.clear()
            ratingsCache[suffix] = map
            map
        } catch (_: Exception) { emptyMap() }
    }

    // ── Custom Poster (per-media global override, stored in media_posters table) ──
    suspend fun customPoster(mediaType: String, mediaId: Int): String? =
        customPosterResult(mediaType, mediaId) ?: customPosterResult(mediaType.uppercase(), mediaId) ?: customPosterResult(mediaType.lowercase(), mediaId)

    private suspend fun customPosterResult(mediaType: String, mediaId: Int): String? =
        mediaPosterDao.get(mediaType, mediaId)?.posterPath?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w500$it" }

    suspend fun customPoster(mediaType: String, mediaId: Int, seasonNum: Int, episodeNum: Int = -1): String? {
        val result = mediaPosterDao.get(mediaType, mediaId, seasonNum, episodeNum)
        return result?.posterPath?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w500$it" }
    }

    suspend fun setCustomPoster(mediaType: String, mediaId: Int, posterPath: String) {
        val cleaned = posterPath.replace("https://image.tmdb.org/t/p/w500", "").replace("https://image.tmdb.org/t/p/w342", "")
        mediaPosterDao.set(MediaPosterEntity(mediaType = mediaType.lowercase(), mediaId = mediaId, posterPath = cleaned))
        syncRepository.requestBackup()
    }

    suspend fun setCustomPoster(mediaType: String, mediaId: Int, seasonNum: Int, episodeNum: Int, posterPath: String) {
        val cleaned = posterPath.replace("https://image.tmdb.org/t/p/w500", "").replace("https://image.tmdb.org/t/p/w342", "")
        mediaPosterDao.set(MediaPosterEntity(mediaType = mediaType.lowercase(), mediaId = mediaId, seasonNum = seasonNum, episodeNum = episodeNum, posterPath = cleaned))
        syncRepository.requestBackup()
    }

    suspend fun deleteCustomPoster(mediaType: String, mediaId: Int) {
        mediaPosterDao.delete(mediaType.lowercase(), mediaId)
        mediaPosterDao.delete(mediaType.uppercase(), mediaId)
        syncRepository.requestBackup()
    }

    suspend fun deleteCustomPoster(mediaType: String, mediaId: Int, seasonNum: Int, episodeNum: Int = -1) {
        mediaPosterDao.delete(mediaType.lowercase(), mediaId, seasonNum, episodeNum)
        mediaPosterDao.delete(mediaType.uppercase(), mediaId, seasonNum, episodeNum)
        syncRepository.requestBackup()
    }

    // ── Poster fetching for the picker (matching web's details.js) ──
    suspend fun fetchPosterCandidates(mediaType: MediaType, mediaId: Int): List<TMDBImageItem> {
        return try {
            val images = when (mediaType) {
                MediaType.MOVIE -> tmdbApi.movieImages(mediaId)
                MediaType.TV -> tmdbApi.tvImages(mediaId)
            }
            if (images.posters.isNotEmpty()) return images.posters

            TVTrackerLogger.d("fetchPosterCandidates: /images empty for $mediaType $mediaId, falling back to details")
            val fallbackJson = when (mediaType) {
                MediaType.MOVIE -> tmdbApi.movieDetails(mediaId, includeImageLanguage = "en,null,ar")
                MediaType.TV -> tmdbApi.tvDetails(mediaId, includeImageLanguage = "en,null,ar")
            }
            parsePostersFromDetails(fallbackJson)
        } catch (_: Exception) { emptyList() }
    }

    private fun parsePostersFromDetails(detailsJson: JsonObject): List<TMDBImageItem> {
        return detailsJson["images"]?.jsonObject?.get("posters")?.jsonArray?.mapNotNull { elem ->
            val obj = elem.jsonObject
            val fp = obj["file_path"]?.jsonPrimitive?.content ?: return@mapNotNull null
            TMDBImageItem(
                filePath = fp,
                iso6391 = obj["iso_639_1"]?.jsonPrimitive?.content,
                voteAverage = obj["vote_average"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0,
                voteCount = obj["vote_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                aspectRatio = obj["aspect_ratio"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0,
                width = obj["width"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
                height = obj["height"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0,
            )
        } ?: emptyList()
    }

    suspend fun sortPosters(
        images: List<TMDBImageItem>,
        targetRatio: Double = 1.5,
    ): List<String> {
        val prefLang = posterLang()
        return images
            .filter { it.filePath != null }
            .sortedWith(compareBy<TMDBImageItem> {
                when (it.iso6391) {
                    prefLang -> 1
                    null -> 2
                    else -> 3
                }
            }.thenByDescending { it.voteAverage }
                .thenByDescending { it.voteCount }
                .thenBy {
                    val ratio = if (it.aspectRatio > 0.01) {
                        1.0 / it.aspectRatio
                    } else if (it.width > 0 && it.height > 0) {
                        it.height.toDouble() / it.width.toDouble()
                    } else {
                        1.5
                    }
                    abs(ratio - targetRatio)
                })
            .map { "https://image.tmdb.org/t/p/w342${it.filePath}" }
    }

    companion object {
        private const val CACHE_DURATION = 24L * 60 * 60 * 1000
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private fun cacheKey(seriesId: Int) = "episodes_$seriesId"
    }
}

@Serializable
data class CachedEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String?,
    val overview: String?,
    val stillPath: String?,
    val airDate: String?,
    val voteAverage: Double?,
    val isEnriched: Boolean,
    val imdbId: String? = null,
) {
    fun toEpisodeItem() = DetailsRepository.EpisodeItem(
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        name = name,
        overview = overview,
        stillPath = stillPath,
        airDate = airDate,
        voteAverage = voteAverage,
        isEnriched = isEnriched,
        imdbId = imdbId,
    )

    companion object {
        fun fromEpisodeItem(item: DetailsRepository.EpisodeItem) = CachedEpisode(
            seasonNumber = item.seasonNumber,
            episodeNumber = item.episodeNumber,
            name = item.name,
            overview = item.overview,
            stillPath = item.stillPath,
            airDate = item.airDate,
            voteAverage = item.voteAverage,
            isEnriched = item.isEnriched,
            imdbId = item.imdbId,
        )
    }
}
