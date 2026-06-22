package com.ammar.tvtracker.sync

import android.content.Context
import android.net.Uri
import com.ammar.tvtracker.core.database.AppDatabase
import com.ammar.tvtracker.core.database.dao.*
import com.ammar.tvtracker.core.database.entity.*
import com.ammar.tvtracker.core.datastore.UserPreferences
import com.ammar.tvtracker.core.util.TVTrackerLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val userDao: UserDao,
    private val ratingDao: RatingDao,
    private val watchLaterDao: WatchLaterDao,
    private val customListDao: CustomListDao,
    private val badgeDao: BadgeDao,
    private val browseCacheDao: BrowseCacheDao,
    private val notificationDao: NotificationDao,
    private val mediaPosterDao: MediaPosterDao,
    private val userPreferences: UserPreferences,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val importMutex = Mutex()

    suspend fun exportData(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val userJson = userDao.get()?.toJson()
            // Only export ratings that contain meaningful data to reduce export size
            val ratingsJson = ratingDao.getAllRatings().first()
                .filter { r ->
                    r.rating >= 0.5f || !r.review.isNullOrBlank() || r.isLiked || r.isWatched || !r.watchedDate.isNullOrBlank()
                }
                .map { it.toJson() }
            val watchLaterJson = watchLaterDao.getAll().first().map { it.toJson() }
            val customListsJson = customListDao.getAll().first().map { it.toJson() }
            val badgesJson = badgeDao.getAll().first().map { it.toJson() }
            // browseCache can be very large and is not essential for profile backup — omit it
            val notificationsJson = notificationDao.getAll().first().map { it.toJson() }
            // Only export media posters for media referenced in ratings or watchLater to reduce size
            val referencedMedia = mutableSetOf<Pair<String, Int>>()
            ratingsJson.forEach { jo ->
                try {
                    val obj = jo.jsonObject
                    val mediaType = obj["mediaType"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    val mediaId = obj["mediaId"]?.jsonPrimitive?.intOrNull ?: return@forEach
                    referencedMedia.add(mediaType to mediaId)
                } catch (_: Exception) {}
            }
            watchLaterJson.forEach { jo ->
                try {
                    val obj = jo.jsonObject
                    val mediaType = obj["mediaType"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    val mediaId = obj["mediaId"]?.jsonPrimitive?.intOrNull ?: return@forEach
                    referencedMedia.add(mediaType to mediaId)
                } catch (_: Exception) {}
            }
            customListsJson.forEach { jo ->
                try {
                    val obj = jo.jsonObject
                    val itemsJson = obj["itemsJson"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    val arr = Json.parseToJsonElement(itemsJson).jsonArray
                    for (elem in arr) {
                        val raw = elem.jsonPrimitive.content
                        val parts = raw.split(":")
                        val mediaType = when {
                            parts[0] == "character" -> "PERSON"
                            parts[0] == "movie" -> "MOVIE"
                            parts[0] == "tv" || parts[0] == "series" -> "TV"
                            else -> null
                        }
                        val mediaId = parts.getOrNull(1)?.filter { it.isDigit() }?.toIntOrNull()
                        if (mediaType != null && mediaId != null) {
                            referencedMedia.add(mediaType to mediaId)
                        }
                    }
                } catch (_: Exception) {}
            }
            val mediaPostersJson = mediaPosterDao.getAll().filter { mp -> referencedMedia.contains(mp.mediaType to mp.mediaId) }.map { it.toJson() }

            val backup = buildJsonObject {
                put("version", 1)
                put("exportedAt", System.currentTimeMillis())
                putJsonObject("data") {
                    putJsonArray("users") { userJson?.let { add(it) } }
                    putJsonArray("ratings") { ratingsJson.forEach { add(it) } }
                    putJsonArray("watchLater") { watchLaterJson.forEach { add(it) } }
                    putJsonArray("customLists") { customListsJson.forEach { add(it) } }
                    putJsonArray("badges") { badgesJson.forEach { add(it) } }
                    // Browsing cache intentionally excluded to keep export size small
                    putJsonArray("notifications") { notificationsJson.forEach { add(it) } }
                    putJsonArray("mediaPosters") { mediaPostersJson.forEach { add(it) } }
                }
            }
            val jsonString = json.encodeToString(JsonObject.serializer(), backup)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(jsonString.toByteArray(Charsets.UTF_8))
                true
            } ?: false
        } catch (e: Exception) {
            TVTrackerLogger.e("Export failed", e)
            false
        }
    }

    suspend fun importData(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val jsonString = context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader().readText()
            } ?: return@withContext false

            importDataFromString(jsonString)
        } catch (e: Exception) {
            TVTrackerLogger.e("Import failed", e)
            false
        }
    }

    suspend fun importDataFromString(jsonString: String): Boolean = importMutex.withLock {
        withContext(Dispatchers.IO) {
        try {
            val root = json.parseToJsonElement(jsonString).jsonObject
            if (root.containsKey("data")) {
                importStructured(root)
            } else {
                importLegacy(root)
            }
        } catch (e: Exception) {
            TVTrackerLogger.e("Import from string failed", e)
            false
        }
    }
    }

    private suspend fun importStructured(root: JsonObject): Boolean {
        val data = root["data"]?.jsonObject ?: return false
        val version = root["version"]?.jsonPrimitive?.int ?: 1

        db.clearAllTables()

        data["users"]?.jsonArray?.forEach { userDao.insert(it.toUserEntity()) }
        data["ratings"]?.jsonArray?.forEach { ratingDao.insert(it.toRatingEntity()) }
        data["watchLater"]?.jsonArray?.forEach { watchLaterDao.insert(it.toWatchLaterEntity()) }
        data["customLists"]?.jsonArray?.forEach { customListDao.insert(it.toCustomListEntity()) }
        data["badges"]?.jsonArray?.forEach { badgeDao.insert(it.toBadgeEntity()) }
        data["browseCache"]?.jsonArray?.forEach { browseCacheDao.put(it.toBrowseCacheEntity()) }
        data["notifications"]?.jsonArray?.forEach { notificationDao.insert(it.toNotificationEntity()) }
        data["mediaPosters"]?.jsonArray?.forEach {
            val mp = it.toMediaPosterEntity()
            if (mp.posterPath.isNotBlank()) mediaPosterDao.set(mp)
        }

        TVTrackerLogger.i("Import succeeded (v$version)")
        return true
    }

    private suspend fun importLegacy(root: JsonObject): Boolean {
        db.clearAllTables()

        data class RatingKey(
            val mediaType: String,
            val mediaId: Int,
            val seasonNum: Int?,
            val episodeNum: Int?,
            val listId: String?,
            val isMovieChar: Boolean? = null,
        )

        class RatingData {
            var rating: Float = 0f
            var review: String? = null
            var isLiked: Boolean = false
            var watchedDate: String? = null
            var isWatched: Boolean = false
        }

        val ratingsMap = mutableMapOf<RatingKey, RatingData>()
        val customListEntities = mutableListOf<CustomListEntity>()
        val notifEntities = mutableListOf<NotificationEntity>()
        val watchLaterEntities = mutableListOf<WatchLaterEntity>()
        val mediaPosterEntities = mutableListOf<MediaPosterEntity>()
        val badgeEntities = mutableListOf<BadgeEntity>()
        var userEntity: UserEntity? = null
        val listPosterMap = mutableMapOf<Pair<String, String>, String>()
        val listSecondaryPosterMap = mutableMapOf<Pair<String, String>, String>()
        val customTabItemsMap = mutableMapOf<String, String>()
        val posterUrlMap = mutableMapOf<Pair<String, Int>, String>()

        // First pass: collect watched flags, and process personalRating entries
        // BEFORE global keys so that global keys (rating_tv_*, like_tv_*, etc.)
        // always overwrite show-level personalRating data
        val watchedTrueTv = mutableSetOf<Int>()
        val watchedTrueMovie = mutableSetOf<Int>()
        root.forEach { (key, value) ->
            when {
                key.startsWith("personalRating_") -> {
                    val jsonStr = (value as? JsonPrimitive)?.contentOrNull ?: return@forEach
                    try {
                        val obj = json.parseToJsonElement(jsonStr).jsonObject
                        val suffix = key.removePrefix("personalRating_")
                        val parts = suffix.split(":")
                        if (parts.size >= 2) {
                            var mediaType = parts[0]
                            var listId: String? = null
                            val usIdx = mediaType.indexOf('_')
                            if (usIdx > 0) {
                                listId = mediaType.substring(0, usIdx)
                                mediaType = mediaType.substring(usIdx + 1)
                            }
                            val mediaId = parts[1].toIntOrNull()
                            if (mediaId != null) {
                                var idx = 2
                                val seasonNum = parts.getOrNull(idx)?.removePrefix("s")?.toIntOrNull()
                                if (seasonNum != null) idx++
                                val episodeNum = parts.getOrNull(idx)?.removePrefix("e")?.toIntOrNull()
                                if (episodeNum != null) idx++
                                val isMovieChar = if (parts.getOrNull(idx) == "mc") true else null
                                mediaType = mediaType.uppercase()
                                val rKey = RatingKey(
                                    mediaType = mediaType, mediaId = mediaId,
                                    seasonNum = seasonNum, episodeNum = episodeNum,
                                    listId = listId, isMovieChar = isMovieChar,
                                )
                                val data = ratingsMap.getOrPut(rKey) { RatingData() }
                                obj["rating"]?.jsonPrimitive?.floatOrNull?.let { data.rating = it }
                                obj["review"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }?.let { data.review = it }
                                obj["liked"]?.jsonPrimitive?.booleanOrNull?.let { data.isLiked = it }
                                obj["isWatched"]?.jsonPrimitive?.booleanOrNull?.let { data.isWatched = it }
                                obj["watchedDate"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }?.let { data.watchedDate = it }
                            }
                        }
                    } catch (_: Exception) {}
                }
                key.startsWith("watched_tv_") && !key.startsWith("watched_date_tv_") -> {
                    val mediaId = key.removePrefix("watched_tv_").toIntOrNull()
                    val prim = value as? JsonPrimitive
                    if (mediaId != null && prim != null && prim.content.lowercase() == "true") {
                        watchedTrueTv.add(mediaId)
                    }
                }
                key.startsWith("watched_") && !key.startsWith("watched_tv_") && !key.startsWith("watched_date_") && !key.startsWith("watch_date_") -> {
                    val mediaId = key.removePrefix("watched_").toIntOrNull()
                    val prim = value as? JsonPrimitive
                    if (mediaId != null && prim != null && prim.content.lowercase() == "true") {
                        watchedTrueMovie.add(mediaId)
                    }
                }
            }
        }

        root.forEach { (key, value) ->
            try {
                if (key == "_profile") {
                    val obj = value.jsonObject
                    userEntity = UserEntity(
                        id = 1,
                        username = obj["username"]?.jsonPrimitive?.contentOrNull ?: "",
                        passwordHash = obj["passwordHash"]?.jsonPrimitive?.contentOrNull ?: "",
                        profileImage = obj["profileImage"]?.jsonPrimitive?.contentOrNull,
                        coverImage = obj["cover"]?.jsonPrimitive?.contentOrNull,
                    )
                    return@forEach
                }
                val prim = value as? JsonPrimitive ?: return@forEach
                when {
                    key == "theme" -> {
                        if (prim.content == "dark" || prim.content == "light") {
                            userPreferences.setDarkMode(prim.content == "dark")
                        }
                    }
                    key == "animationsEnabled" -> {
                        userPreferences.setAnimationsEnabled(prim.content.lowercase() == "true")
                    }
                    key == "personalRatingScale" -> {
                        prim.content.toIntOrNull()?.let { userPreferences.setRatingScale(it) }
                    }
                    key == "posterLanguage" -> {
                        if (prim.content.isNotBlank()) userPreferences.setPosterLanguage(prim.content)
                    }
                    key == "titleLanguage" -> {
                        if (prim.content.isNotBlank()) userPreferences.setTitleLanguage(prim.content)
                    }
                    key == "profile_cover" -> {
                        if (prim.isString && prim.content.isNotBlank()) {
                            val cur = userEntity
                            userEntity = cur?.copy(coverImage = prim.content)
                                ?: UserEntity(id = 1, coverImage = prim.content)
                        }
                    }
                    key == "cloud_username" -> {
                        if (prim.content.isNotBlank()) {
                            val cur = userEntity
                            userEntity = cur?.copy(username = prim.content)
                                ?: UserEntity(id = 1, username = prim.content)
                        }
                    }
                    key == "cloud_password_hash" -> {
                        val hash = prim.contentOrNull
                        if (!hash.isNullOrBlank()) {
                            val cur = userEntity
                            userEntity = cur?.copy(passwordHash = hash)
                                ?: UserEntity(id = 1, passwordHash = hash)
                        }
                    }
                    key == "cloud_profile_image" -> {
                        if (prim.isString && prim.content.isNotBlank()) {
                            val cur = userEntity
                            userEntity = cur?.copy(profileImage = prim.content)
                                ?: UserEntity(id = 1, profileImage = prim.content)
                        }
                    }

                    key.startsWith("rating_tv_") -> {
                        val mediaId = key.removePrefix("rating_tv_").toIntOrNull()
                        val r = prim.content.toFloatOrNull()
                        if (mediaId != null && r != null && r > 0f) {
                            val rKey = RatingKey(mediaType = "TV", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                            ratingsMap.getOrPut(rKey) { RatingData() }.rating = r
                        }
                    }
                    key.startsWith("rating_") && !key.startsWith("rating_tv_") -> {
                        val mediaId = key.removePrefix("rating_").toIntOrNull()
                        val r = prim.content.toFloatOrNull()
                        if (mediaId != null && r != null && r > 0f) {
                            val rKey = RatingKey(mediaType = "MOVIE", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                            ratingsMap.getOrPut(rKey) { RatingData() }.rating = r
                        }
                    }
                    key == "customTabs" -> {
                        prim.contentOrNull?.let { parseCustomTabs(it, customListEntities) }
                    }
                    key == "notification_subscriptions" -> {
                        prim.contentOrNull?.let { parseNotifSubs(it, notifEntities) }
                    }
                    key == "tvlate" -> {
                        prim.contentOrNull?.let { parseWatchLaterArray(it, "TV", watchLaterEntities) }
                    }
                    key == "mlate" -> {
                        prim.contentOrNull?.let { parseWatchLaterArray(it, "MOVIE", watchLaterEntities) }
                    }
                    key.startsWith("seriesPoster_") -> {
                        val suffix = key.removePrefix("seriesPoster_")
                        val parts = suffix.split("_")
                        val mediaId = parts[0].toIntOrNull()
                        if (mediaId != null) {
                            val seasonNum = parts.getOrNull(1)?.removePrefix("s")?.toIntOrNull() ?: -1
                            val episodeNum = parts.getOrNull(2)?.removePrefix("e")?.toIntOrNull() ?: -1
                            if (seasonNum == -1 && episodeNum == -1) {
                                posterUrlMap["TV" to mediaId] = prim.content
                            }
                            val cleaned = cleanPosterPath(prim.content)
                            if (cleaned.isNotBlank()) {
                                mediaPosterEntities.add(MediaPosterEntity(
                                    mediaType = "TV", mediaId = mediaId,
                                    seasonNum = seasonNum, episodeNum = episodeNum,
                                    posterPath = cleaned,
                                ))
                            }
                        }
                    }
                    key.startsWith("moviePoster_") -> {
                        val mediaId = key.removePrefix("moviePoster_").toIntOrNull()
                        if (mediaId != null) {
                            posterUrlMap["MOVIE" to mediaId] = prim.content
                            val cleaned = cleanPosterPath(prim.content)
                            if (cleaned.isNotBlank()) {
                                mediaPosterEntities.add(MediaPosterEntity(mediaType = "MOVIE", mediaId = mediaId, posterPath = cleaned))
                            }
                        }
                    }
                    key.startsWith("customSecondaryPoster_") -> {
                        val suffix = key.removePrefix("customSecondaryPoster_")
                        val parts = suffix.split(":")
                        val mediaId = parts.getOrNull(1)?.toIntOrNull()
                        if (mediaId != null) {
                            val seasonStr = parts.getOrNull(2)?.removePrefix("s")
                            val episodeStr = parts.getOrNull(3)?.removePrefix("e")
                            val seasonNum = seasonStr?.toIntOrNull() ?: -1
                            val episodeNum = episodeStr?.toIntOrNull() ?: -1
                            val cleaned = cleanPosterPath(prim.content)
                            if (cleaned.isNotBlank()) {
                                mediaPosterEntities.add(MediaPosterEntity(
                                    mediaType = "TV", mediaId = mediaId,
                                    seasonNum = seasonNum, episodeNum = episodeNum,
                                    posterPath = cleaned,
                                    posterType = "secondary",
                                ))
                            }
                        }
                    }
                    key.startsWith("characterPoster_") -> {
                        val parts = key.removePrefix("characterPoster_").split(":")
                        val actorId = parts.getOrNull(1)?.toIntOrNull()
                        if (actorId != null) {
                            val cleaned = cleanPosterPath(prim.content)
                            if (cleaned.isNotBlank()) {
                                mediaPosterEntities.add(MediaPosterEntity(
                                    mediaType = "PERSON", mediaId = actorId,
                                    posterPath = cleaned,
                                ))
                            }
                        }
                    }
                    key == "unlocked_badges" -> {
                        prim.contentOrNull?.let { parseBadges(it, badgeEntities) }
                    }
                    key == "notification_history" -> {
                        prim.contentOrNull?.let { parseNotificationHistory(it, notifEntities) }
                    }
                    key.startsWith("watched_tv_") && !key.startsWith("watched_date_tv_") -> {
                        val mediaId = key.removePrefix("watched_tv_").toIntOrNull()
                        if (mediaId != null && prim.content.lowercase() == "true") {
                            val rKey = RatingKey(mediaType = "TV", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                            ratingsMap.getOrPut(rKey) { RatingData() }.isWatched = true
                        }
                    }
                    key.startsWith("watched_") && !key.startsWith("watched_tv_") && !key.startsWith("watched_date_") && !key.startsWith("watch_date_") -> {
                        val mediaId = key.removePrefix("watched_").toIntOrNull()
                        if (mediaId != null && prim.content.lowercase() == "true") {
                            val rKey = RatingKey(mediaType = "MOVIE", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                            ratingsMap.getOrPut(rKey) { RatingData() }.isWatched = true
                        }
                    }
                    key.startsWith("watch_date_") -> {
                        val mediaId = key.removePrefix("watch_date_").toIntOrNull()
                        if (mediaId != null) {
                            // Only set watchedDate if the corresponding watched_ flag was true
                            if (mediaId in watchedTrueMovie) {
                                val rKey = RatingKey(mediaType = "MOVIE", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                                val data = ratingsMap.getOrPut(rKey) { RatingData() }
                                prim.content.ifBlank { null }?.let { data.watchedDate = it }
                            }
                        }
                    }
                    key.startsWith("customTabItems_") -> {
                        val listId = key.removePrefix("customTabItems_")
                        try {
                            val arr = json.parseToJsonElement(prim.content).jsonArray
                            val itemsJson = json.encodeToString(JsonArray.serializer(), arr)
                            customTabItemsMap[listId] = itemsJson
                        } catch (_: Exception) {}
                    }
                    key.startsWith("listPoster_") -> {
                        val suffix = key.removePrefix("listPoster_")
                        val usIdx = suffix.indexOf('_')
                        if (usIdx > 0) {
                            listPosterMap[suffix.substring(0, usIdx) to suffix.substring(usIdx + 1)] = prim.content
                        }
                    }
                    key.startsWith("listSecondaryPoster_") -> {
                        val suffix = key.removePrefix("listSecondaryPoster_")
                        val usIdx = suffix.indexOf('_')
                        if (usIdx > 0) {
                            listSecondaryPosterMap[suffix.substring(0, usIdx) to suffix.substring(usIdx + 1)] = prim.content
                        }
                    }
                    key.startsWith("review_tv_") -> {
                        val mediaId = key.removePrefix("review_tv_").toIntOrNull()
                        val review = prim.content.ifBlank { null }
                        if (mediaId != null && review != null) {
                            val rKey = RatingKey(mediaType = "TV", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                            ratingsMap.getOrPut(rKey) { RatingData() }.review = review
                        }
                    }
                    key.startsWith("review_") && !key.startsWith("review_tv_") -> {
                        val mediaId = key.removePrefix("review_").toIntOrNull()
                        val review = prim.content.ifBlank { null }
                        if (mediaId != null && review != null) {
                            val rKey = RatingKey(mediaType = "MOVIE", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                            ratingsMap.getOrPut(rKey) { RatingData() }.review = review
                        }
                    }
                    key.startsWith("like_tv_") -> {
                        val mediaId = key.removePrefix("like_tv_").toIntOrNull()
                        if (mediaId != null && prim.content.lowercase() == "true") {
                            val rKey = RatingKey(mediaType = "TV", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                            ratingsMap.getOrPut(rKey) { RatingData() }.isLiked = true
                        }
                    }
                    key.startsWith("like_") && !key.startsWith("like_tv_") -> {
                        val mediaId = key.removePrefix("like_").toIntOrNull()
                        if (mediaId != null && prim.content.lowercase() == "true") {
                            val rKey = RatingKey(mediaType = "MOVIE", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                            ratingsMap.getOrPut(rKey) { RatingData() }.isLiked = true
                        }
                    }
                    key.startsWith("watched_date_tv_") -> {
                        val mediaId = key.removePrefix("watched_date_tv_").toIntOrNull()
                        if (mediaId != null) {
                            // Only set watchedDate if the corresponding watched_tv_ flag was true
                            if (mediaId in watchedTrueTv) {
                                val rKey = RatingKey(mediaType = "TV", mediaId = mediaId, seasonNum = null, episodeNum = null, listId = null)
                                val data = ratingsMap.getOrPut(rKey) { RatingData() }
                                prim.content.ifBlank { null }?.let { data.watchedDate = it }
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        fun normalizePosterUrl(url: String?): String? {
            if (url.isNullOrBlank()) return null
            // Make sure TMDB relative paths are absolute URLs
            return if (url.startsWith("/")) "https://image.tmdb.org/t/p/w500$url" else url
        }

        val ratingEntities = ratingsMap.map { (rKey, data) ->
            val posterUrl = normalizePosterUrl(posterUrlMap[rKey.mediaType to rKey.mediaId])
            RatingEntity(
                listId = rKey.listId,
                mediaId = rKey.mediaId,
                mediaType = rKey.mediaType,
                title = "",
                rating = data.rating,
                review = data.review,
                isLiked = data.isLiked,
                isWatched = data.isWatched,
                watchedDate = data.watchedDate,
                posterPath = posterUrl,
                seasonNum = rKey.seasonNum,
                episodeNum = rKey.episodeNum,
                isMovieChar = rKey.isMovieChar,
            )
        }

        customTabItemsMap.forEach { (listId, itemsJson) ->
            customListEntities.indexOfFirst { it.id == listId }.takeIf { it >= 0 }?.let { idx ->
                customListEntities[idx] = customListEntities[idx].copy(itemsJson = itemsJson)
            }
        }

        fun mergeIntoList(
            listId: String, itemKey: String, posterPath: String, isSecondary: Boolean,
        ) {
            val encodedKey = itemKey.replace("_", ":")
            val idx = customListEntities.indexOfFirst { it.id == listId }
            if (idx < 0) return
            try {
                val list = customListEntities[idx]
                val details = json.parseToJsonElement(list.detailsJson).jsonObject
                val obj = details.toMutableMap()
                val fieldName = if (isSecondary) "customSecondaryPosters" else "customPosters"
                val posters = (obj[fieldName]?.jsonObject?.toMutableMap() ?: mutableMapOf())
                posters[encodedKey] = JsonPrimitive(posterPath)
                obj[fieldName] = JsonObject(posters)
                customListEntities[idx] = list.copy(detailsJson = json.encodeToString(JsonObject(obj)))
            } catch (_: Exception) {}
        }
        listPosterMap.forEach { (key, path) -> mergeIntoList(key.first, key.second, path, false) }
        listSecondaryPosterMap.forEach { (key, path) -> mergeIntoList(key.first, key.second, path, true) }

        ratingEntities.forEach { ratingDao.insert(it) }
        customListEntities.forEach { customListDao.insert(it) }
        notifEntities.forEach { notificationDao.insert(it) }
        watchLaterEntities.forEach { watchLaterDao.insert(it) }
        mediaPosterEntities.forEach { mediaPosterDao.set(it) }
        badgeEntities.forEach { badgeDao.insert(it) }
        userEntity?.let { userDao.insert(it) }

        TVTrackerLogger.i("Legacy import complete")
        return true
    }

    private fun parseCustomTabs(jsonString: String, out: MutableList<CustomListEntity>) {
        try {
            val tabs = json.parseToJsonElement(jsonString).jsonArray
            tabs.forEach { tab ->
                val obj = tab.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val name = obj["tabName"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: "list"
                val parentId = obj["parentId"]?.jsonPrimitive?.contentOrNull
                val createdAt = obj["createdAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
                if (type == "folder") {
                    // Folder entry — no viewType/contentType/details needed
                    out.add(CustomListEntity(id = id, name = name, type = "folder", parentId = parentId, createdAt = createdAt))
                } else {
                    val viewType = obj["viewType"]?.jsonPrimitive?.contentOrNull ?: "cards"
                    val contentType = obj["contentType"]?.jsonPrimitive?.contentOrNull ?: "series"
                    val details = obj["details"]?.jsonObject
                    val detailsJson = details?.let { json.encodeToString(JsonObject.serializer(), it) } ?: "{}"
                    out.add(CustomListEntity(id = id, name = name, viewType = viewType, contentType = contentType, detailsJson = detailsJson, type = "list", parentId = parentId, createdAt = createdAt))
                }
            }
        } catch (e: Exception) {
            TVTrackerLogger.w("Failed to parse custom tabs", e)
        }
    }

    private fun parseNotifSubs(jsonString: String, out: MutableList<NotificationEntity>) {
        try {
            val subs = json.parseToJsonElement(jsonString).jsonObject
            subs.forEach { (key, value) ->
                val obj = value.jsonObject
                val parts = key.split("_")
                if (parts.size < 2) return@forEach
                val mediaType = parts[0].uppercase()
                val mediaId = parts[1].toIntOrNull() ?: return@forEach
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val posterPath = obj["poster_path"]?.jsonPrimitive?.contentOrNull
                out.add(
                    NotificationEntity(
                        title = "متابعة $name",
                        body = "مشترك في تحديثات $name",
                        mediaId = mediaId,
                        mediaType = mediaType,
                        posterPath = posterPath,
                        notifType = "subscription",
                    )
                )
            }
        } catch (e: Exception) {
            TVTrackerLogger.w("Failed to parse subscriptions", e)
        }
    }

    private fun parseWatchLaterArray(jsonString: String, mediaType: String, out: MutableList<WatchLaterEntity>) {
        try {
            val arr = json.parseToJsonElement(jsonString).jsonArray
            arr.forEach { elem ->
                val idStr = elem.jsonPrimitive.content
                val mediaId = idStr.removeSurrounding("\"").toIntOrNull() ?: return@forEach
                if (out.none { it.mediaId == mediaId && it.mediaType == mediaType }) {
                    out.add(WatchLaterEntity(mediaId = mediaId, mediaType = mediaType, title = ""))
                }
            }
        } catch (e: Exception) {
            TVTrackerLogger.w("Failed to parse $mediaType watch later", e)
        }
    }

    private fun parseBadges(jsonString: String, out: MutableList<BadgeEntity>) {
        try {
            val arr = json.parseToJsonElement(jsonString).jsonArray
            arr.forEach { elem ->
                val obj = elem.jsonObject
                val badgeKey = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val unlockedAtStr = obj["unlockedAt"]?.jsonPrimitive?.contentOrNull
                val earnedAt = try {
                    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                    }.parse(unlockedAtStr ?: return@forEach)?.time ?: System.currentTimeMillis()
                } catch (_: Exception) { System.currentTimeMillis() }
                out.add(BadgeEntity(badgeKey = badgeKey, badgeName = badgeKey, earnedAt = earnedAt))
            }
        } catch (e: Exception) {
            TVTrackerLogger.w("Failed to parse badges", e)
        }
    }

    private fun parseNotificationHistory(jsonString: String, out: MutableList<NotificationEntity>) {
        try {
            val arr = json.parseToJsonElement(jsonString).jsonArray
            arr.forEach { elem ->
                val obj = elem.jsonObject
                val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val body = obj["body"]?.jsonPrimitive?.contentOrNull
                val mediaId = obj["media_id"]?.jsonPrimitive?.intOrNull
                val mediaType = obj["media_type"]?.jsonPrimitive?.contentOrNull
                val posterPath = obj["poster_path"]?.jsonPrimitive?.contentOrNull
                val notifType = obj["type"]?.jsonPrimitive?.contentOrNull ?: "general"
                val isRead = obj["read"]?.jsonPrimitive?.booleanOrNull ?: false
                val createdAtStr = obj["created_at"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val createdAt = try {
                    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                    }.parse(createdAtStr)?.time ?: System.currentTimeMillis()
                } catch (_: Exception) { System.currentTimeMillis() }
                out.add(NotificationEntity(title = title, body = body, mediaId = mediaId, mediaType = mediaType, posterPath = posterPath, isRead = isRead, notifType = notifType, createdAt = createdAt))
            }
        } catch (e: Exception) {
            TVTrackerLogger.w("Failed to parse notification history", e)
        }
    }

    suspend fun exportLegacyFormat(
        cloudUsername: String? = null,
        cloudPasswordHash: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        try {
            val dbUser = userDao.get()
            val user = cloudUsername?.let { dbUser?.copy(username = it, passwordHash = cloudPasswordHash ?: dbUser.passwordHash) ?: UserEntity(id = 1, username = cloudUsername, passwordHash = cloudPasswordHash ?: "") } ?: dbUser
            val ratings = ratingDao.getAllRatings().first()
            val watchLater = watchLaterDao.getAll().first()
            val customLists = customListDao.getAll().first()
            val badges = badgeDao.getAll().first()
            val notifications = notificationDao.getAll().first()
            val mediaPosters = mediaPosterDao.getAll()
            val settings = userPreferences.settings.first()
            val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

            val obj = buildJsonObject {
                putJsonObject("_profile") {
                    put("username", user?.username ?: "")
                    put("passwordHash", user?.passwordHash ?: "")
                    put("profileImage", user?.profileImage ?: "")
                    put("cover", user?.coverImage ?: "")
                    put("updatedAt", isoFmt.format(Date()))
                }
                put("cloud_username", user?.username ?: "")
                put("cloud_password_hash", user?.passwordHash ?: "")
                if (user?.profileImage != null) put("cloud_profile_image", user.profileImage)
                put("theme", if (settings.isDarkMode) "dark" else "light")
                put("animationsEnabled", settings.animationsEnabled.toString())
                put("personalRatingScale", settings.ratingScale.toString())
                put("posterLanguage", settings.posterLanguage)
                put("titleLanguage", settings.titleLanguage)

                    ratings.forEach { r ->
                        // For personal/list-scoped entries (listId present or season/episode present
                        // or movie-character), only export if they contain meaningful data. This
                        // avoids emitting empty personalRating_* entries that bloat the legacy
                        // backup without carrying useful information.
                        val hasPersonalScope = r.listId != null || r.seasonNum != null || r.episodeNum != null || r.isMovieChar == true
                        val hasMeaningfulData = (r.rating >= 0.5f) || !r.review.isNullOrBlank() || r.isLiked || r.isWatched || !r.watchedDate.isNullOrBlank()

                        if (r.mediaType == "TV") {
                            if (hasPersonalScope) {
                                if (hasMeaningfulData) {
                                    val personalKey = buildString {
                                        if (r.listId != null) append("personalRating_${r.listId}_tv:") else append("personalRating_tv:")
                                        append(r.mediaId)
                                        r.seasonNum?.let { append(":s$it") }
                                        r.episodeNum?.let { append(":e$it") }
                                        if (r.isMovieChar == true) append(":mc")
                                    }
                                    put(personalKey, buildJsonObject {
                                        put("rating", r.rating)
                                        put("review", r.review ?: "")
                                        put("liked", r.isLiked)
                                        put("isWatched", r.isWatched)
                                        put("watchedDate", r.watchedDate ?: "")
                                    }.toString())
                                }
                            } else {
                                if (r.rating >= 0.5f) put("rating_tv_${r.mediaId}", r.rating)
                                if (!r.review.isNullOrBlank()) put("review_tv_${r.mediaId}", r.review)
                                if (r.isLiked) put("like_tv_${r.mediaId}", "true")
                                if (r.isWatched) put("watched_tv_${r.mediaId}", "true")
                                if (!r.watchedDate.isNullOrBlank()) put("watched_date_tv_${r.mediaId}", r.watchedDate)
                            }
                        } else {
                            if (hasPersonalScope) {
                                if (hasMeaningfulData) {
                                    val personalKey = buildString {
                                        if (r.listId != null) append("personalRating_${r.listId}_movie:") else append("personalRating_movie:")
                                        append(r.mediaId)
                                        r.seasonNum?.let { append(":s$it") }
                                        r.episodeNum?.let { append(":e$it") }
                                        if (r.isMovieChar == true) append(":mc")
                                    }
                                    put(personalKey, buildJsonObject {
                                        put("rating", r.rating)
                                        put("review", r.review ?: "")
                                        put("liked", r.isLiked)
                                        put("isWatched", r.isWatched)
                                        put("watchedDate", r.watchedDate ?: "")
                                    }.toString())
                                }
                            } else {
                                if (r.rating >= 0.5f) put("rating_${r.mediaId}", r.rating)
                                if (!r.review.isNullOrBlank()) put("review_${r.mediaId}", r.review)
                                if (r.isLiked) put("like_${r.mediaId}", "true")
                                if (r.isWatched) put("watched_${r.mediaId}", "true")
                                if (!r.watchedDate.isNullOrBlank()) put("watch_date_${r.mediaId}", r.watchedDate)
                            }
                        }
                    }

                val tvLate = watchLater.filter { it.mediaType == "TV" }.map { it.mediaId }
                val mLate = watchLater.filter { it.mediaType == "MOVIE" }.map { it.mediaId }
                if (tvLate.isNotEmpty()) put("tvlate", json.encodeToString(JsonArray.serializer(), JsonArray(tvLate.map { JsonPrimitive(it) })))
                if (mLate.isNotEmpty()) put("mlate", json.encodeToString(JsonArray.serializer(), JsonArray(mLate.map { JsonPrimitive(it) })))

                if (customLists.isNotEmpty()) {
                    val tabsArray = buildJsonArray {
                        customLists.forEach { list ->
                            add(buildJsonObject {
                                put("id", list.id)
                                put("tabName", list.name)
                                put("viewType", list.viewType)
                                put("contentType", list.contentType)
                                put("type", list.type)
                                if (list.parentId != null) put("parentId", list.parentId)
                                if (list.detailsJson != "{}") {
                                    try {
                                        val details = json.parseToJsonElement(list.detailsJson).jsonObject
                                        putJsonObject("details") { details.forEach { (k, v) -> put(k, v) } }
                                    } catch (_: Exception) {
                                        put("details", list.detailsJson)
                                    }
                                }
                            })
                        }
                    }
                    put("customTabs", tabsArray.toString())
                    customLists.forEach { list ->
                        var items = try {
                            json.parseToJsonElement(list.itemsJson).jsonArray
                        } catch (_: Exception) { null }
                        if (items == null || items.isEmpty()) {
                            items = try {
                                json.parseToJsonElement(list.detailsJson).jsonObject["items"]?.jsonArray
                            } catch (_: Exception) { null }
                        }
                        if (items != null && items.isNotEmpty()) {
                            put("customTabItems_${list.id}", json.encodeToString(items))
                        }
                    }
                }

                if (badges.isNotEmpty()) {
                    val badgesArray = buildJsonArray {
                        badges.forEach { b ->
                            add(buildJsonObject {
                                put("id", b.badgeKey)
                                put("unlockedAt", isoFmt.format(Date(b.earnedAt)))
                            })
                        }
                    }
                    put("unlocked_badges", badgesArray.toString())
                }

                val notifHistory = notifications.filter { it.notifType != "subscription" }
                val notifSubs = notifications.filter { it.notifType == "subscription" }
                if (notifHistory.isNotEmpty()) {
                    val historyArray = buildJsonArray {
                        notifHistory.forEach { n ->
                            add(buildJsonObject {
                                put("title", n.title)
                                put("body", n.body ?: "")
                                if (n.mediaId != null) put("media_id", n.mediaId)
                                if (n.mediaType != null) put("media_type", n.mediaType)
                                if (n.posterPath != null) put("poster_path", n.posterPath)
                                put("read", n.isRead)
                                put("created_at", isoFmt.format(Date(n.createdAt)))
                                put("type", n.notifType)
                            })
                        }
                    }
                    put("notification_history", historyArray.toString())
                }
                if (notifSubs.isNotEmpty()) {
                    val subsObj = buildJsonObject {
                        notifSubs.forEach { n ->
                            val subKey = "${n.mediaType}_${n.mediaId}"
                            putJsonObject(subKey) {
                                put("name", n.title)
                                put("poster_path", n.posterPath ?: "")
                            }
                        }
                    }
                    put("notification_subscriptions", subsObj.toString())
                }

                mediaPosters.filter { it.posterPath.isNotBlank() }.forEach { mp ->
                    when (mp.posterType) {
                        "character" -> {
                            val actorId = mp.actorId
                            put("characterPoster_character:${actorId}:${mp.mediaId}", mp.posterPath)
                        }
                        "secondary" -> {
                            val seasonPart = if (mp.seasonNum >= 0) ":s${mp.seasonNum}" else ""
                            val episodePart = if (mp.episodeNum >= 0) ":e${mp.episodeNum}" else ""
                            put("customSecondaryPoster_tv:${mp.mediaId}$seasonPart$episodePart", mp.posterPath)
                        }
                        else -> when (mp.mediaType) {
                            "TV" -> {
                                val key = buildString {
                                    append("seriesPoster_${mp.mediaId}")
                                    if (mp.seasonNum >= 0) append("_s${mp.seasonNum}")
                                    if (mp.episodeNum >= 0) append("_e${mp.episodeNum}")
                                }
                                put(key, mp.posterPath)
                            }
                            "MOVIE" -> put("moviePoster_${mp.mediaId}", mp.posterPath)
                            "PERSON" -> put("characterPoster_character:${mp.mediaId}:0", mp.posterPath)
                        }
                    }
                }
            }

            json.encodeToString(JsonObject.serializer(), obj)
        } catch (e: Exception) {
            TVTrackerLogger.e("Legacy export failed", e)
            null
        }
    }

    suspend fun clearCache(): Boolean = withContext(Dispatchers.IO) {
        try {
            browseCacheDao.deleteAll()
            true
        } catch (e: Exception) {
            TVTrackerLogger.e("Clear cache failed", e)
            false
        }
    }

    suspend fun clearAllData(): Boolean = withContext(Dispatchers.IO) {
        try {
            db.clearAllTables()
            true
        } catch (e: Exception) {
            TVTrackerLogger.e("Clear all failed", e)
            false
        }
    }

    private fun cleanPosterPath(path: String): String {
        return path.removePrefix("https://image.tmdb.org/t/p/w500")
            .removePrefix("https://image.tmdb.org/t/p/w780")
            .removePrefix("https://image.tmdb.org/t/p/original")
    }

    private fun UserEntity.toJson() = buildJsonObject {
        put("id", id); put("username", username); put("passwordHash", passwordHash)
        put("profileImage", profileImage); put("coverImage", coverImage); put("createdAt", createdAt)
    }

    private fun RatingEntity.toJson() = buildJsonObject {
        put("id", id); put("listId", listId); put("mediaId", mediaId); put("mediaType", mediaType)
        put("title", title); put("posterPath", posterPath); put("rating", rating)
        put("review", review); put("isLiked", isLiked); put("isWatched", isWatched); put("watchedDate", watchedDate)
        put("createdAt", createdAt); put("seasonNum", seasonNum); put("episodeNum", episodeNum)
        put("isMovieChar", isMovieChar)
    }

    private fun WatchLaterEntity.toJson() = buildJsonObject {
        put("id", id); put("mediaId", mediaId); put("mediaType", mediaType)
        put("title", title); put("posterPath", posterPath); put("addedAt", addedAt)
    }

    private fun CustomListEntity.toJson() = buildJsonObject {
        put("id", id); put("name", name); put("viewType", viewType); put("contentType", contentType)
        put("detailsJson", detailsJson); put("itemsJson", itemsJson); put("type", type)
        put("parentId", parentId); put("sortOrder", sortOrder); put("createdAt", createdAt)
    }

    private fun BadgeEntity.toJson() = buildJsonObject {
        put("id", id); put("badgeKey", badgeKey); put("badgeName", badgeName)
        put("badgeIcon", badgeIcon); put("badgeCategory", badgeCategory); put("description", description)
        put("tier", tier); put("points", points); put("earnedAt", earnedAt)
    }

    private fun BrowseCacheEntity.toJson() = buildJsonObject {
        put("key", key); put("value", value); put("timestamp", timestamp)
    }

    private fun NotificationEntity.toJson() = buildJsonObject {
        put("id", id); put("title", title); put("body", body)
        put("mediaId", mediaId); put("mediaType", mediaType); put("posterPath", posterPath)
        put("isRead", isRead); put("priority", priority); put("notifType", notifType)
        put("createdAt", createdAt)
    }

    private fun MediaPosterEntity.toJson() = buildJsonObject {
        put("mediaType", mediaType); put("mediaId", mediaId); put("posterPath", posterPath)
        put("seasonNum", seasonNum); put("episodeNum", episodeNum)
        if (posterType.isNotEmpty()) put("posterType", posterType)
        if (actorId != 0) put("actorId", actorId)
    }

    private fun JsonElement.toUserEntity() = UserEntity(
        id = jsonObject["id"]?.jsonPrimitive?.int ?: 1,
        username = jsonObject["username"]?.jsonPrimitive?.contentOrNull ?: "",
        passwordHash = jsonObject["passwordHash"]?.jsonPrimitive?.contentOrNull ?: "",
        profileImage = jsonObject["profileImage"]?.jsonPrimitive?.contentOrNull,
        coverImage = jsonObject["coverImage"]?.jsonPrimitive?.contentOrNull,
        createdAt = jsonObject["createdAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
    )

    private fun JsonElement.toRatingEntity() = RatingEntity(
        id = jsonObject["id"]?.jsonPrimitive?.longOrNull ?: 0,
        listId = jsonObject["listId"]?.jsonPrimitive?.contentOrNull,
        mediaId = jsonObject["mediaId"]?.jsonPrimitive?.int ?: 0,
        mediaType = jsonObject["mediaType"]?.jsonPrimitive?.contentOrNull ?: "",
        title = jsonObject["title"]?.jsonPrimitive?.contentOrNull ?: "",
        posterPath = jsonObject["posterPath"]?.jsonPrimitive?.contentOrNull,
        rating = jsonObject["rating"]?.jsonPrimitive?.floatOrNull ?: 0f,
        review = jsonObject["review"]?.jsonPrimitive?.contentOrNull,
        isLiked = jsonObject["isLiked"]?.jsonPrimitive?.booleanOrNull ?: false,
        isWatched = jsonObject["isWatched"]?.jsonPrimitive?.booleanOrNull ?: false,
        watchedDate = jsonObject["watchedDate"]?.jsonPrimitive?.contentOrNull,
        createdAt = jsonObject["createdAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
        seasonNum = jsonObject["seasonNum"]?.jsonPrimitive?.intOrNull,
        episodeNum = jsonObject["episodeNum"]?.jsonPrimitive?.intOrNull,
        isMovieChar = jsonObject["isMovieChar"]?.jsonPrimitive?.booleanOrNull,
    )

    private fun JsonElement.toWatchLaterEntity() = WatchLaterEntity(
        id = jsonObject["id"]?.jsonPrimitive?.longOrNull ?: 0,
        mediaId = jsonObject["mediaId"]?.jsonPrimitive?.int ?: 0,
        mediaType = jsonObject["mediaType"]?.jsonPrimitive?.contentOrNull ?: "",
        title = jsonObject["title"]?.jsonPrimitive?.contentOrNull ?: "",
        posterPath = jsonObject["posterPath"]?.jsonPrimitive?.contentOrNull,
        addedAt = jsonObject["addedAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
    )

    private fun JsonElement.toCustomListEntity() = CustomListEntity(
        id = jsonObject["id"]?.jsonPrimitive?.contentOrNull ?: "",
        name = jsonObject["name"]?.jsonPrimitive?.contentOrNull ?: "",
        viewType = jsonObject["viewType"]?.jsonPrimitive?.contentOrNull ?: "cards",
        contentType = jsonObject["contentType"]?.jsonPrimitive?.contentOrNull ?: "series",
        detailsJson = jsonObject["detailsJson"]?.jsonPrimitive?.contentOrNull ?: "{}",
        itemsJson = jsonObject["itemsJson"]?.jsonPrimitive?.contentOrNull ?: "[]",
        type = jsonObject["type"]?.jsonPrimitive?.contentOrNull ?: "list",
        parentId = jsonObject["parentId"]?.jsonPrimitive?.contentOrNull,
        sortOrder = jsonObject["sortOrder"]?.jsonPrimitive?.intOrNull ?: 0,
        createdAt = jsonObject["createdAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
    )

    private fun JsonElement.toBadgeEntity() = BadgeEntity(
        id = jsonObject["id"]?.jsonPrimitive?.longOrNull ?: 0,
        badgeKey = jsonObject["badgeKey"]?.jsonPrimitive?.contentOrNull ?: "",
        badgeName = jsonObject["badgeName"]?.jsonPrimitive?.contentOrNull ?: "",
        badgeIcon = jsonObject["badgeIcon"]?.jsonPrimitive?.contentOrNull,
        badgeCategory = jsonObject["badgeCategory"]?.jsonPrimitive?.contentOrNull ?: "general",
        description = jsonObject["description"]?.jsonPrimitive?.contentOrNull,
        tier = jsonObject["tier"]?.jsonPrimitive?.contentOrNull ?: "bronze",
        points = jsonObject["points"]?.jsonPrimitive?.intOrNull ?: 10,
        earnedAt = jsonObject["earnedAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
    )

    private fun JsonElement.toBrowseCacheEntity() = BrowseCacheEntity(
        key = jsonObject["key"]?.jsonPrimitive?.contentOrNull ?: "",
        value = jsonObject["value"]?.jsonPrimitive?.contentOrNull ?: "",
        timestamp = jsonObject["timestamp"]?.jsonPrimitive?.longOrNull ?: 0,
    )

    private fun JsonElement.toNotificationEntity() = NotificationEntity(
        id = jsonObject["id"]?.jsonPrimitive?.longOrNull ?: 0,
        title = jsonObject["title"]?.jsonPrimitive?.contentOrNull ?: "",
        body = jsonObject["body"]?.jsonPrimitive?.contentOrNull,
        mediaId = jsonObject["mediaId"]?.jsonPrimitive?.intOrNull,
        mediaType = jsonObject["mediaType"]?.jsonPrimitive?.contentOrNull,
        posterPath = jsonObject["posterPath"]?.jsonPrimitive?.contentOrNull,
        isRead = jsonObject["isRead"]?.jsonPrimitive?.booleanOrNull ?: false,
        priority = jsonObject["priority"]?.jsonPrimitive?.contentOrNull ?: "normal",
        notifType = jsonObject["notifType"]?.jsonPrimitive?.contentOrNull ?: "general",
        createdAt = jsonObject["createdAt"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
    )

    private fun JsonElement.toMediaPosterEntity() = MediaPosterEntity(
        mediaType = jsonObject["mediaType"]?.jsonPrimitive?.contentOrNull ?: "",
        mediaId = jsonObject["mediaId"]?.jsonPrimitive?.int ?: 0,
        seasonNum = jsonObject["seasonNum"]?.jsonPrimitive?.intOrNull ?: -1,
        episodeNum = jsonObject["episodeNum"]?.jsonPrimitive?.intOrNull ?: -1,
        posterPath = jsonObject["posterPath"]?.jsonPrimitive?.contentOrNull ?: "",
        posterType = jsonObject["posterType"]?.jsonPrimitive?.contentOrNull ?: "",
        actorId = jsonObject["actorId"]?.jsonPrimitive?.intOrNull ?: 0,
    )
}
