package com.ammar.tvtracker.listdetail

import android.content.Context
import android.net.Uri
import com.ammar.tvtracker.core.database.dao.CustomListDao
import com.ammar.tvtracker.core.database.dao.MediaPosterDao
import com.ammar.tvtracker.core.database.dao.RatingDao
import com.ammar.tvtracker.core.database.entity.CustomListEntity
import com.ammar.tvtracker.core.database.entity.ItemKey
import com.ammar.tvtracker.core.database.entity.RatingEntity
import com.ammar.tvtracker.core.datastore.UserPreferences
import com.ammar.tvtracker.core.network.ImgBBApi
import com.ammar.tvtracker.core.network.TMDBApi
import com.ammar.tvtracker.core.network.TMDBImageCollection
import com.ammar.tvtracker.core.network.TMDBImageItem
import com.ammar.tvtracker.core.network.TVMazeApi
import com.ammar.tvtracker.core.util.TVTrackerLogger
import com.ammar.tvtracker.sync.SyncRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ListDetailRepository @Inject constructor(
    private val customListDao: CustomListDao,
    private val mediaPosterDao: MediaPosterDao,
    private val tmdbApi: TMDBApi,
    private val tvMazeApi: TVMazeApi,
    private val ratingDao: RatingDao,
    private val userPreferences: UserPreferences,
    private val syncRepository: SyncRepository,
    private val imgBBApi: ImgBBApi,
    @ApplicationContext private val context: Context,
) {
    private suspend fun lang(): String =
        userPreferences.settings.first().titleLanguage

    private suspend fun posterLang(): String =
        userPreferences.settings.first().posterLanguage

    private val json = Json { ignoreUnknownKeys = true }

    fun getList(id: String): Flow<CustomListEntity?> = customListDao.getById(id)

    suspend fun getListOnce(id: String): CustomListEntity? = customListDao.getByIdOnce(id)

    suspend fun renameList(id: String, name: String) {
        customListDao.rename(id, name)
        syncRepository.requestBackup()
    }

    suspend fun countByNameExcluding(name: String, excludeId: String): Int =
        customListDao.countByNameExcluding(name, excludeId)

    suspend fun countByName(name: String): Int =
        customListDao.countByName(name)

    suspend fun updateDetails(id: String, detailsJson: String) {
        customListDao.updateDetails(id, detailsJson)
        syncRepository.requestBackup()
    }

    // ── Items ──
    suspend fun getItemsKeys(listId: String): List<ItemKey> {
        val entity = customListDao.getByIdOnce(listId) ?: return emptyList()
        if (entity.itemsJson.isNotBlank() && entity.itemsJson != "[]") {
            return try {
                json.parseToJsonElement(entity.itemsJson).jsonArray.mapNotNull { elem ->
                    ItemKey.decode(elem.jsonPrimitive.content)
                }
            } catch (_: Exception) { emptyList() }
        }
        return try {
            val details = json.parseToJsonElement(entity.detailsJson).jsonObject
            val itemsArr = details["items"]?.jsonArray ?: return emptyList()
            itemsArr.mapNotNull { elem ->
                ItemKey.decode(elem.jsonPrimitive.content)
            }
        } catch (_: Exception) { emptyList() }
    }

    private suspend fun saveItemsJson(listId: String, keys: List<ItemKey>) {
        val raw = json.encodeToString(kotlinx.serialization.json.JsonArray(keys.map { JsonPrimitive(it.encode()) }))
        updateDetails(listId, customListDao.getByIdOnce(listId)?.detailsJson?.let { details ->
            try {
                val obj = json.parseToJsonElement(details).jsonObject.toMutableMap()
                obj["items"] = json.parseToJsonElement(raw)
                json.encodeToString(JsonObject(obj))
            } catch (_: Exception) { """{"items":$raw}""" }
        } ?: """{"items":$raw}""")
        customListDao.updateItems(listId, raw)
    }

    suspend fun addItem(listId: String, key: ItemKey) {
        val keys = getItemsKeys(listId).toMutableList()
        keys.add(key)
        saveItemsJson(listId, keys)
    }

    suspend fun removeItem(listId: String, index: Int) {
        val keys = getItemsKeys(listId).toMutableList()
        if (index in keys.indices) keys.removeAt(index)
        saveItemsJson(listId, keys)
    }

    suspend fun moveItem(listId: String, from: Int, to: Int) {
        val keys = getItemsKeys(listId).toMutableList()
        if (from in keys.indices && to in keys.indices) {
            val item = keys.removeAt(from)
            keys.add(to, item)
            saveItemsJson(listId, keys)
        }
    }

    // ── Data fetching ──
    suspend fun fetchItemData(key: ItemKey): ListItemData? {
        return try {
            when (key.type) {
                "movie" -> fetchMovieData(key)
                "tv" -> fetchTvData(key)
                "character", "person" -> fetchCharacterData(key)
                else -> null
            }
        } catch (_: Exception) { null }
    }

    private suspend fun fetchMovieData(key: ItemKey): ListItemData {
        val d = tmdbApi.movieDetails(key.mediaId)
        return ListItemData(
            key = key,
            title = d["title"]?.jsonPrimitive?.contentOrNull ?: "",
            posterPath = d["poster_path"]?.jsonPrimitive?.contentOrNull,
            overview = d["overview"]?.jsonPrimitive?.contentOrNull,
            voteAverage = d["vote_average"]?.jsonPrimitive?.content?.toDoubleOrNull(),
            voteCount = d["vote_count"]?.jsonPrimitive?.content?.toIntOrNull(),
            year = try {
                d["release_date"]?.jsonPrimitive?.content?.take(4)
            } catch (_: Exception) { null },
            mediaType = "movie",
            runtime = d["runtime"]?.jsonPrimitive?.content?.toIntOrNull(),
            genres = d["genres"]?.jsonArray?.mapNotNull {
                it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
            } ?: emptyList(),
        )
    }

    private suspend fun fetchTvData(key: ItemKey): ListItemData {
        if (key.episodeNum != null) return fetchEpisodeData(key)
        if (key.seasonNum != null) return fetchSeasonData(key)
        val d = tmdbApi.tvDetails(key.mediaId)
        val externalIds = d["external_ids"]?.jsonObject
        return ListItemData(
            key = key,
            title = d["name"]?.jsonPrimitive?.contentOrNull ?: "",
            posterPath = d["poster_path"]?.jsonPrimitive?.contentOrNull,
            overview = d["overview"]?.jsonPrimitive?.contentOrNull,
            voteAverage = d["vote_average"]?.jsonPrimitive?.content?.toDoubleOrNull(),
            voteCount = d["vote_count"]?.jsonPrimitive?.content?.toIntOrNull(),
            year = try {
                d["first_air_date"]?.jsonPrimitive?.content?.take(4)
            } catch (_: Exception) { null },
            mediaType = "tv",
            genres = d["genres"]?.jsonArray?.mapNotNull {
                it.jsonObject["name"]?.jsonPrimitive?.contentOrNull
            } ?: emptyList(),
            episodeRuntime = d["episode_run_time"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content?.toIntOrNull(),
            episodeCount = d["number_of_episodes"]?.jsonPrimitive?.content?.toIntOrNull(),
            seasonCount = d["number_of_seasons"]?.jsonPrimitive?.content?.toIntOrNull(),
            networkName = d["networks"]?.jsonArray?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull,
            networkLogo = d["networks"]?.jsonArray?.firstOrNull()?.jsonObject?.get("logo_path")?.jsonPrimitive?.contentOrNull,
        )
    }

    private suspend fun fetchSeasonData(key: ItemKey): ListItemData {
        val season = tmdbApi.seasonDetails(key.mediaId, key.seasonNum ?: 0)
        val showD = tmdbApi.tvDetails(key.mediaId)
        return ListItemData(
            key = key,
            title = season["name"]?.jsonPrimitive?.contentOrNull ?: "Season ${key.seasonNum}",
            posterPath = season["poster_path"]?.jsonPrimitive?.contentOrNull,
            overview = season["overview"]?.jsonPrimitive?.contentOrNull,
            year = try {
                season["air_date"]?.jsonPrimitive?.content?.take(4)
            } catch (_: Exception) { null },
            mediaType = "season",
            seasonNumber = key.seasonNum,
            episodeCount = season["episodes"]?.jsonArray?.size,
            seriesName = showD["name"]?.jsonPrimitive?.contentOrNull,
            networkName = showD["networks"]?.jsonArray?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull,
            networkLogo = showD["networks"]?.jsonArray?.firstOrNull()?.jsonObject?.get("logo_path")?.jsonPrimitive?.contentOrNull,
            episodeRuntime = showD["episode_run_time"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content?.toIntOrNull(),
        )
    }

    private suspend fun fetchEpisodeData(key: ItemKey): ListItemData {
        val ep = tmdbApi.episodeDetails2(key.mediaId, key.seasonNum ?: 0, key.episodeNum ?: 0)
        val showD = tmdbApi.tvDetails(key.mediaId)
        return ListItemData(
            key = key,
            title = ep["name"]?.jsonPrimitive?.contentOrNull ?: "Episode ${key.episodeNum}",
            posterPath = ep["still_path"]?.jsonPrimitive?.contentOrNull,
            overview = ep["overview"]?.jsonPrimitive?.contentOrNull,
            voteAverage = ep["vote_average"]?.jsonPrimitive?.content?.toDoubleOrNull(),
            voteCount = ep["vote_count"]?.jsonPrimitive?.content?.toIntOrNull(),
            year = try {
                ep["air_date"]?.jsonPrimitive?.content?.take(4)
            } catch (_: Exception) { null },
            mediaType = "episode",
            seasonNumber = key.seasonNum,
            episodeNumber = key.episodeNum,
            seriesName = showD["name"]?.jsonPrimitive?.contentOrNull,
            stillPath = ep["still_path"]?.jsonPrimitive?.contentOrNull,
            networkName = showD["networks"]?.jsonArray?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull,
            networkLogo = showD["networks"]?.jsonArray?.firstOrNull()?.jsonObject?.get("logo_path")?.jsonPrimitive?.contentOrNull,
        )
    }

    private suspend fun fetchCharacterData(key: ItemKey): ListItemData {
        val person = try { tmdbApi.personDetails(key.mediaId) } catch (_: Exception) { null }
        val personName = person?.name ?: key.mediaId.toString()
        val workId = key.seasonNum ?: return ListItemData(
            key = key, title = personName,
            posterPath = person?.profilePath,
            mediaType = "person",
        )
        val isMovie = key.isMovieChar
        var workName: String = ""
        var workMediaType: String = ""
        var runtime: Int? = null
        var episodeCount: Int? = null
        var networkName: String? = null
        var networkLogo: String? = null
        var characterName: String? = null
        val actorName: String = personName

        if (isMovie) {
            try {
                val d = tmdbApi.movieDetails(workId)
                workName = d["title"]?.jsonPrimitive?.contentOrNull ?: ""
                workMediaType = "movie"
                runtime = d["runtime"]?.jsonPrimitive?.content?.toIntOrNull()
                characterName = try {
                    tmdbApi.movieCredits(workId)["cast"]?.jsonArray?.find {
                        it.jsonObject["id"]?.jsonPrimitive?.content?.toIntOrNull() == key.mediaId
                    }?.jsonObject?.get("character")?.jsonPrimitive?.contentOrNull
                } catch (_: Exception) { null }
            } catch (_: Exception) { }
        } else {
            try {
                val d = tmdbApi.tvDetails(workId)
                workName = d["name"]?.jsonPrimitive?.contentOrNull ?: ""
                workMediaType = "tv"
                runtime = d["episode_run_time"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content?.toIntOrNull()
                networkName = d["networks"]?.jsonArray?.firstOrNull()?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                networkLogo = d["networks"]?.jsonArray?.firstOrNull()?.jsonObject?.get("logo_path")?.jsonPrimitive?.contentOrNull
                episodeCount = d["number_of_episodes"]?.jsonPrimitive?.content?.toIntOrNull()
            } catch (_: Exception) { }
            try {
                val combined = tmdbApi.personCombinedCredits(key.mediaId).cast.firstOrNull { it.id == workId }
                characterName = combined?.character
                episodeCount = combined?.episodeCount ?: episodeCount
            } catch (_: Exception) { }
        }

        val tvmazeImage = try {
            fetchTvMazeActorImages(key).firstOrNull()?.filePath?.takeIf { it.startsWith("http") }
        } catch (_: Exception) { null }

        return ListItemData(
            key = key,
            title = characterName ?: actorName,
            posterPath = tvmazeImage ?: person?.profilePath,
            mediaType = "character",
            characterName = characterName,
            actorName = actorName,
            workName = workName,
            workMediaType = workMediaType,
            runtime = runtime,
            episodeCount = episodeCount,
            networkName = networkName,
            networkLogo = networkLogo,
        )
    }

    // ── Search ──
    suspend fun searchMulti(query: String): List<SearchResultItem> {
        val personRes = tmdbApi.searchPerson(query)
        val movieRes = tmdbApi.searchMovies(query)
        val tvRes = tmdbApi.searchTV(query)
        return personRes.results.map {
            SearchResultItem(it.id, it.name ?: "", it.profilePath, mediaType = "person")
        } + movieRes.results.map {
            SearchResultItem(it.id, it.title ?: "", it.posterPath, mediaType = "movie")
        } + tvRes.results.map {
            SearchResultItem(it.id, it.name ?: "", it.posterPath, mediaType = "tv")
        }
    }

    suspend fun searchMovies(query: String): List<SearchResultItem> {
        return tmdbApi.searchMovies(query).results.map {
            SearchResultItem(it.id, it.title ?: "", it.posterPath, mediaType = "movie")
        }
    }

    suspend fun searchShows(query: String): List<SearchResultItem> {
        return tmdbApi.searchTV(query).results.map {
            SearchResultItem(it.id, it.name ?: "", it.posterPath, mediaType = "tv")
        }
    }

    data class PickerItem(
        val key: ItemKey,
        val title: String,
        val posterPath: String? = null,
        val label: String = title,
    )

    suspend fun getSeasons(showId: Int): List<PickerItem> {
        val show = tmdbApi.tvDetails(showId)
        val seasons = show["seasons"]?.jsonArray?.mapNotNull { elem ->
            val num = elem.jsonObject["season_number"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
            if (num == 0) return@mapNotNull null
            PickerItem(
                key = ItemKey("tv", showId, seasonNum = num),
                title = elem.jsonObject["name"]?.jsonPrimitive?.contentOrNull ?: "Season $num",
                posterPath = elem.jsonObject["poster_path"]?.jsonPrimitive?.contentOrNull,
            )
        } ?: emptyList()
        return seasons
    }

    suspend fun getEpisodes(showId: Int, seasonNum: Int): List<PickerItem> {
        val season = tmdbApi.seasonDetailsTyped(showId, seasonNum)
        return season.episodes.map { ep ->
            PickerItem(
                key = ItemKey("tv", showId, seasonNum = seasonNum, episodeNum = ep.episodeNumber),
                title = "E${ep.episodeNumber} ${ep.name}",
                posterPath = ep.stillPath,
            )
        }
    }

    suspend fun getCredits(mediaId: Int, isMovie: Boolean): List<PickerItem> {
        val credits = if (isMovie) tmdbApi.movieCredits(mediaId)
        else tmdbApi.tvCredits(mediaId)
        return credits["cast"]?.jsonArray?.mapNotNull { elem ->
            val personId = elem.jsonObject["id"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
            val name = elem.jsonObject["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val character = elem.jsonObject["character"]?.jsonPrimitive?.contentOrNull
            val profilePath = elem.jsonObject["profile_path"]?.jsonPrimitive?.contentOrNull
            val title = if (character != null) "$name بدور $character" else name
            val key = if (isMovie) ItemKey("character", personId, seasonNum = mediaId, isMovieChar = true)
            else ItemKey("character", personId, seasonNum = mediaId)
            PickerItem(key = key, title = title, posterPath = profilePath)
        }?.sortedBy { it.title } ?: emptyList()
    }

    // ── Custom Posters ──
    suspend fun getCustomPosters(listId: String): Map<String, String> {
        val raw = customListDao.getByIdOnce(listId)?.detailsJson ?: return emptyMap()
        return try {
            val map = json.parseToJsonElement(raw).jsonObject["customPosters"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
            try { TVTrackerLogger.d("getCustomPosters: list=$listId posters=${map.entries.joinToString { "${it.key}=${it.value}" }}") } catch (_: Exception) {}
            map
        } catch (_: Exception) { emptyMap() }
    }

    fun parseCustomPosters(detailsJson: String): Map<String, String> {
        return try {
            json.parseToJsonElement(detailsJson).jsonObject["customPosters"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
        } catch (_: Exception) { emptyMap() }
    }

    suspend fun setCustomPoster(listId: String, encodedKey: String, posterPath: String) {
        val raw = customListDao.getByIdOnce(listId)?.detailsJson ?: "{}"
        try {
            val obj = json.parseToJsonElement(raw).jsonObject.toMutableMap()
            val posters = (obj["customPosters"]?.jsonObject?.toMutableMap() ?: mutableMapOf())
            posters[encodedKey] = JsonPrimitive(posterPath)
            obj["customPosters"] = JsonObject(posters)
            TVTrackerLogger.d("setCustomPoster: list=$listId key=$encodedKey stored=$posterPath")
            updateDetails(listId, json.encodeToString(JsonObject(obj)))
            syncRepository.requestBackup()
        } catch (_: Exception) {}
    }

    suspend fun removeCustomPoster(listId: String, encodedKey: String) {
        val raw = customListDao.getByIdOnce(listId)?.detailsJson ?: "{}"
        try {
            val obj = json.parseToJsonElement(raw).jsonObject.toMutableMap()
            val posters = obj["customPosters"]?.jsonObject?.toMutableMap() ?: return
            posters.remove(encodedKey)
            obj["customPosters"] = JsonObject(posters)
            updateDetails(listId, json.encodeToString(JsonObject(obj)))
            syncRepository.requestBackup()
        } catch (_: Exception) {}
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

    // ── TVmaze actor character images ──
    private suspend fun fetchTvMazeActorImages(key: ItemKey): List<TMDBImageItem> {
        return try {
            val person = tmdbApi.personDetails(key.mediaId)
            val personName = person.name ?: return emptyList()
            val personImdbId = person.imdbId
            val workId = key.seasonNum ?: return emptyList()
            val isMovie = key.isMovieChar
            TVTrackerLogger.d("fetchTvMazeActorImages: person=$personName imdb=$personImdbId workId=$workId isMovie=$isMovie")

            val englishName = if (personName.any { it in '\u0600'..'\u06FF' }) {
                try {
                    tmdbApi.personDetails(key.mediaId, language = "en").name ?: personName
                } catch (_: Exception) { personName }
            } else personName

            val showImdbId = if (isMovie) {
                val movieJson = tmdbApi.movieDetails(workId, append = "external_ids")
                movieJson["external_ids"]?.jsonObject?.get("imdb_id")?.jsonPrimitive?.contentOrNull
            } else {
                val tvJson = tmdbApi.tvDetails(workId, append = "external_ids")
                tvJson["external_ids"]?.jsonObject?.get("imdb_id")?.jsonPrimitive?.contentOrNull
            }
            TVTrackerLogger.d("fetchTvMazeActorImages: showImdbId=$showImdbId")
            if (showImdbId == null) {
                TVTrackerLogger.d("fetchTvMazeActorImages: no show IMDb ID, skipping TVmaze")
                return emptyList()
            }

            val mazeShow = tvMazeApi.lookupShow(showImdbId)
            TVTrackerLogger.d("fetchTvMazeActorImages: mazeShow=${mazeShow?.id} ${mazeShow?.name}")
            if (mazeShow == null) {
                TVTrackerLogger.d("fetchTvMazeActorImages: show not found on TVmaze")
                return emptyList()
            }

            val cast = tvMazeApi.showCast(mazeShow.id)
            TVTrackerLogger.d("fetchTvMazeActorImages: cast size=${cast.size}")

            val castMember = cast.find { c ->
                (personImdbId != null && c.person?.imdbId == personImdbId) ||
                (c.person?.name?.equals(englishName, ignoreCase = true) == true) ||
                (c.person?.name?.equals(personName, ignoreCase = true) == true)
            }
            TVTrackerLogger.d("fetchTvMazeActorImages: castMember=${castMember?.person?.name}")
            if (castMember == null) {
                TVTrackerLogger.d("fetchTvMazeActorImages: actor not found in TVmaze cast")
                return emptyList()
            }

            val images = mutableListOf<TMDBImageItem>()
            val charImg = castMember.character?.image
            if (charImg != null) {
                TVTrackerLogger.d("fetchTvMazeActorImages: adding character image ${charImg.original ?: charImg.medium}")
                images.add(TMDBImageItem(
                    filePath = charImg.original ?: charImg.medium ?: "",
                    iso6391 = null, voteAverage = 0.0, voteCount = 0,
                    aspectRatio = 1.5, width = 0, height = 0,
                ))
            }
            TVTrackerLogger.d("fetchTvMazeActorImages: returning ${images.size} images")
            images
        } catch (e: Exception) {
            TVTrackerLogger.d("fetchTvMazeActorImages: error ${e.message}")
            emptyList()
        }
    }

    // ── Unified poster candidate fetch with fallback chain (matching web's showPosterModalForList) ──
    private suspend fun fetchPosterCandidates(key: ItemKey): List<TMDBImageItem> {
        return try {
            when (key.type) {
                "movie" -> {
                    val images = tmdbApi.movieImages(key.mediaId)
                    if (images.posters.isNotEmpty()) {
                        images.posters
                    } else {
                        TVTrackerLogger.d("fetchPosterCandidates: /images empty for movie ${key.mediaId}, falling back to details")
                        val fallbackJson = tmdbApi.movieDetails(key.mediaId, includeImageLanguage = "en,null,ar")
                        parsePostersFromDetails(fallbackJson)
                    }
                }
                "tv" -> {
                    val res: TMDBImageCollection = try {
                        when {
                            key.episodeNum != null -> tmdbApi.episodeImages(key.mediaId, key.seasonNum ?: 0, key.episodeNum)
                            key.seasonNum != null -> tmdbApi.seasonImages(key.mediaId, key.seasonNum)
                            else -> tmdbApi.tvImages(key.mediaId)
                        }
                    } catch (_: Exception) {
                        tmdbApi.tvImages(key.mediaId)
                    }

                    val primaryResult = if (key.episodeNum != null) {
                        res.stills + res.posters
                    } else if (key.seasonNum != null) {
                        res.posters + res.stills
                    } else {
                        res.posters
                    }

                    if (primaryResult.isNotEmpty()) primaryResult else {
                        TVTrackerLogger.d("fetchPosterCandidates: /images empty for tv ${key.mediaId}, falling back to details")
                        val fallbackJson = tmdbApi.tvDetails(key.mediaId, includeImageLanguage = "en,null,ar")
                        parsePostersFromDetails(fallbackJson)
                    }
                }
                "character", "person" -> tmdbApi.personImages(key.mediaId).profiles
                else -> emptyList()
            }
        } catch (_: Exception) { emptyList() }
    }

    // ── Sorting matching web's details.js showPosterSelectionModal ──
    private fun sortByAspectRatio(
        images: List<TMDBImageItem>,
        targetRatio: Double,
        posterLang: String,
    ): List<String> {
        return images
            .filter { it.filePath != null }
            .sortedWith(compareBy<TMDBImageItem> {
                when (it.iso6391) {
                    posterLang -> 1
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
            .map { it.filePath!! }
            .map { fp -> if (fp.startsWith("http")) fp else "https://image.tmdb.org/t/p/w342$fp" }
    }

    suspend fun fetchAlternativePosters(key: ItemKey, targetRatio: Double = 1.5): List<String> {
        val isCharacter = key.type == "character" || key.type == "person"
        return if (isCharacter) {
            val tvmazeImages = fetchTvMazeActorImages(key)
            val tmdbProfiles = tmdbApi.personImages(key.mediaId).profiles
            val tvmazeUrls = tvmazeImages.mapNotNull { img ->
                val fp = img.filePath ?: return@mapNotNull null
                if (fp.startsWith("http")) fp else "https://image.tmdb.org/t/p/w342$fp"
            }
            val tmdbUrls = sortByAspectRatio(tmdbProfiles, targetRatio, posterLang())
            tvmazeUrls + tmdbUrls
        } else {
            sortByAspectRatio(fetchPosterCandidates(key), targetRatio, posterLang())
        }
    }

    suspend fun fetchWorkPosters(key: ItemKey, targetRatio: Double = 1.5): List<String> {
        val workId = key.seasonNum ?: return emptyList()
        return try {
            val workImages = if (key.isMovieChar) tmdbApi.movieImages(workId).posters
            else tmdbApi.tvImages(workId).posters
            sortByAspectRatio(workImages, targetRatio, posterLang())
        } catch (_: Exception) { emptyList() }
    }

    // ── Secondary Posters (for episodes) ──
    suspend fun getCustomSecondaryPosters(listId: String): Map<String, String> {
        val raw = customListDao.getByIdOnce(listId)?.detailsJson ?: return emptyMap()
        return try {
            json.parseToJsonElement(raw).jsonObject["customSecondaryPosters"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
        } catch (_: Exception) { emptyMap() }
    }
    

    suspend fun setCustomSecondaryPoster(listId: String, encodedKey: String, posterPath: String) {
        val raw = customListDao.getByIdOnce(listId)?.detailsJson ?: "{}"
        try {
            val obj = json.parseToJsonElement(raw).jsonObject.toMutableMap()
            val posters = (obj["customSecondaryPosters"]?.jsonObject?.toMutableMap() ?: mutableMapOf())
            posters[encodedKey] = JsonPrimitive(posterPath)
            obj["customSecondaryPosters"] = JsonObject(posters)
            updateDetails(listId, json.encodeToString(JsonObject(obj)))
            syncRepository.requestBackup()
        } catch (_: Exception) {}
    }

    suspend fun removeCustomSecondaryPoster(listId: String, encodedKey: String) {
        val raw = customListDao.getByIdOnce(listId)?.detailsJson ?: "{}"
        try {
            val obj = json.parseToJsonElement(raw).jsonObject.toMutableMap()
            val posters = obj["customSecondaryPosters"]?.jsonObject?.toMutableMap() ?: return
            posters.remove(encodedKey)
            obj["customSecondaryPosters"] = JsonObject(posters)
            updateDetails(listId, json.encodeToString(JsonObject(obj)))
            syncRepository.requestBackup()
        } catch (_: Exception) {}
    }

    suspend fun fetchSecondaryPosters(key: ItemKey, targetRatio: Double = 1.5): List<String> {
        return sortByAspectRatio(fetchPosterCandidates(key), targetRatio, posterLang())
    }

    // Check global media_posters table for a custom poster for the given ItemKey.
    suspend fun getGlobalCustomPoster(key: ItemKey): String? {
        return try {
            when {
                key.type == "character" || key.type == "person" ->
                    mediaPosterDao.get("PERSON", key.mediaId) ?: mediaPosterDao.get(key.type, key.mediaId)
                key.seasonNum != null && key.episodeNum != null -> mediaPosterDao.get("tv", key.mediaId, key.seasonNum, key.episodeNum)
                key.seasonNum != null -> mediaPosterDao.getSeasonPoster(key.type, key.mediaId, key.seasonNum)
                else -> mediaPosterDao.get(key.type, key.mediaId)
            }?.posterPath
        } catch (_: Exception) { null }
    }

    // ── Ratings ──
    suspend fun saveRating(listId: String, key: ItemKey, title: String, posterPath: String?,
                           rating: Float, isLiked: Boolean, review: String?, watchedDate: String?) {
        ratingDao.insert(RatingEntity(
            listId = listId, mediaId = key.mediaId, mediaType = key.type.lowercase(), title = title,
            posterPath = posterPath, rating = rating, isLiked = isLiked, review = review,
            watchedDate = watchedDate, seasonNum = key.seasonNum, episodeNum = key.episodeNum,
            isMovieChar = if (key.type == "character") key.isMovieChar else null,
        ))
        syncRepository.requestBackup()
    }

    suspend fun getRating(listId: String, key: ItemKey): RatingEntity? {
        val mt = key.type.lowercase()
        val charFlag = if (key.type == "character") key.isMovieChar else null
        val opposite = if (mt == "movie") "MOVIE" else if (mt == "tv") "TV" else null

        val r1 = ratingDao.getRating(listId, key.mediaId, mt, key.seasonNum, key.episodeNum, charFlag)
        if (r1 != null) return r1
        if (opposite != null) {
            val r2 = ratingDao.getRating(listId, key.mediaId, opposite, key.seasonNum, key.episodeNum, charFlag)
            if (r2 != null) return r2
        }

        val r3 = ratingDao.getRating(null, key.mediaId, mt, key.seasonNum, key.episodeNum, charFlag)
        if (r3 != null) return r3
        if (opposite != null) {
            return ratingDao.getRating(null, key.mediaId, opposite, key.seasonNum, key.episodeNum, charFlag)
        }
        return null
    }

    suspend fun getRatingsForItems(listId: String, keys: List<ItemKey>): Map<String, RatingEntity> {
        val all = ratingDao.getRatingsWithNullListId() + ratingDao.getRatingsByListId(listId)
        val encoded = keys.map { it.encode() }.toSet()
        return all.filter { rating ->
            val k = try {
                ItemKey(rating.mediaType.lowercase(), rating.mediaId, rating.seasonNum, rating.episodeNum, rating.isMovieChar ?: false).encode()
            } catch (_: Exception) { null }
            k in encoded
        }.associateBy {
            ItemKey(it.mediaType.lowercase(), it.mediaId, it.seasonNum, it.episodeNum, it.isMovieChar ?: false).encode()
        }
    }

    suspend fun deleteRating(listId: String, key: ItemKey) {
        val mt = key.type.lowercase()
        val charFlag = if (key.type == "character") key.isMovieChar else null
        val opposite = if (mt == "movie") "MOVIE" else if (mt == "tv") "TV" else null

        ratingDao.delete(listId, key.mediaId, mt, key.seasonNum, key.episodeNum, charFlag)
        ratingDao.delete(null, key.mediaId, mt, key.seasonNum, key.episodeNum, charFlag)
        if (opposite != null) {
            ratingDao.delete(listId, key.mediaId, opposite, key.seasonNum, key.episodeNum, charFlag)
            ratingDao.delete(null, key.mediaId, opposite, key.seasonNum, key.episodeNum, charFlag)
        }
        syncRepository.requestBackup()
    }

    // ── Image Upload ──
    suspend fun uploadImage(uri: Uri): String? {
        return try {
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val imageBytes = inputStream.readBytes()
            inputStream.close()
            val requestBody = imageBytes.toRequestBody("image/*".toMediaTypeOrNull())
            val imagePart = MultipartBody.Part.createFormData("image", "upload.jpg", requestBody)
            val response = imgBBApi.uploadImage(imagePart)
            response.data?.url
        } catch (e: Exception) {
            TVTrackerLogger.d("uploadImage: error ${e.message}")
            null
        }
    }
}
