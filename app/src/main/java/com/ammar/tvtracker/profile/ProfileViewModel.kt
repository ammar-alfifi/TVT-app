package com.ammar.tvtracker.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ammar.tvtracker.core.database.dao.CustomListDao
import com.ammar.tvtracker.core.database.dao.MediaPosterDao
import com.ammar.tvtracker.core.database.dao.NotificationDao
import com.ammar.tvtracker.core.database.entity.BadgeEntity
import com.ammar.tvtracker.core.database.entity.CustomListEntity
import com.ammar.tvtracker.core.database.entity.RatingEntity
import com.ammar.tvtracker.core.database.entity.UserEntity
import com.ammar.tvtracker.core.database.entity.WatchLaterEntity
import com.ammar.tvtracker.core.network.TMDBApi
import com.ammar.tvtracker.sync.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import javax.inject.Inject

enum class ProfileTab { RATED, WATCH_LATER, LISTS }
enum class ContentType { MOVIES, SERIES }

data class ProfileUiState(
    val isLoading: Boolean = true,
    val user: UserEntity? = null,
    val ratings: List<RatingEntity> = emptyList(),
    val watchLater: List<WatchLaterEntity> = emptyList(),
    val customLists: List<CustomListEntity> = emptyList(),
    val badges: List<BadgeEntity> = emptyList(),
    val unreadNotifCount: Int = 0,
    val contentType: ContentType = ContentType.MOVIES,
    val activeTab: ProfileTab = ProfileTab.RATED,
    val sortByRated: String = "date",
    val sortByWatchLater: String = "date",
    val badgeStats: BadgeStats = BadgeStats(),
    val totalPoints: Int = 0,
    val newlyUnlocked: List<String> = emptyList(),
    val errorMessage: String? = null,
    // Folder navigation state (like web's currentParentId)
    val currentFolderId: String? = null,
    val listPreviews: Map<String, ListPreview> = emptyMap(),
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val repository: ProfileRepository,
    private val notificationDao: NotificationDao,
    private val tmdbApi: TMDBApi,
    private val mediaPosterDao: MediaPosterDao,
    private val customListDao: CustomListDao,
    private val syncRepository: SyncRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }

    init {
        viewModelScope.launch {
            _uiState.update { it.copy(user = repository.user()) }
        }
        viewModelScope.launch {
            combine(
                repository.ratings(contentType = "all").map { ratings ->
                    ratings.filter { it.listId == null && it.seasonNum == null && it.episodeNum == null && it.isMovieChar != true }
                },
                repository.watchLater(contentType = "all"),
                repository.customLists(),
                repository.badges(),
                notificationDao.unreadCount(),
            ) { ratings, watchLater, customLists, badges, unreadCount ->
                _uiState.value.copy(
                    ratings = ratings,
                    watchLater = watchLater,
                    customLists = customLists,
                    badges = badges,
                    unreadNotifCount = unreadCount,
                    isLoading = false,
                )
            }.collect { _uiState.value = it }
        }
        // Check badges when data changes
        @OptIn(kotlinx.coroutines.FlowPreview::class)
        viewModelScope.launch {
            combine(
                repository.ratings(contentType = "all").map { it.size },
                repository.watchLater(contentType = "all").map { it.size },
            ) { r, w -> Pair(r, w) }
                .drop(1)
                .debounce(1500)
                .collect { checkBadges() }
        }

        // Fetch missing TMDB posters/titles for imported items (like the web does)
        viewModelScope.launch {
            delay(2000)
            fetchMissingPosters()
        }
        //  جلب صور معاينة القوائم والمجلدات بعد أن تكون البيانات جاهزة
        viewModelScope.launch {
            delay(4000) // انتظر حتى تُحمّل البيانات الأولية
            fetchListPosters()
        }

        // Rebuild list previews whenever custom lists change (so profile preview reflects list-level customPosters)
        viewModelScope.launch {
            repository.customLists()
                .drop(1)
                .debounce(800)
                .collect {
                    try {
                        fetchListPosters()
                    } catch (_: Exception) {}
                }
        }
    }

    /** Navigate into a folder (like web's currentParentId = tab.id) */
    fun openFolder(folderId: String) {
        _uiState.update { it.copy(currentFolderId = folderId) }
    }

    /** Navigate back to parent or root */
    fun navigateUp() {
        _uiState.update { currentState ->
            val currentId = currentState.currentFolderId ?: return@navigateUp
            val parentId = currentState.customLists.find { it.id == currentId }?.parentId
            currentState.copy(currentFolderId = parentId)
        }
    }

    /** Get lists for current folder view (respects currentFolderId) */
    fun getCurrentLists(): List<CustomListEntity> {
        val allLists = _uiState.value.customLists
        val currentId = _uiState.value.currentFolderId
        return allLists.filter { it.parentId == currentId }
    }

    /** Get folder name for current folder */
    fun getCurrentFolderName(): String? {
        val currentId = _uiState.value.currentFolderId ?: return null
        return _uiState.value.customLists.find { it.id == currentId }?.name
    }

    /** Check if we're inside a folder */
    fun isInFolder(): Boolean = _uiState.value.currentFolderId != null

    /**
     *   جلب صور معاينة القوائم والمجلدات (مطابق لتصميم الموقع).
     * يُجلب البوستر المناسب لكل قائمة/مجلد ويخزّنه في [listPreviews].
     */
    internal suspend fun fetchListPosters() = coroutineScope {
        val allLists = repository.customLists().first()
        if (allLists.isEmpty()) return@coroutineScope

        val previews = allLists.mapIndexed { idx, list ->
            async {
                delay(idx * 400L) // تباعد لتجنب rate limit
                if (list.type == "folder") {
                    // مجلد → أخذ حتى 4 الأبناء وبوستر أول عنصر من كل منهم
                    val childs = allLists.filter { it.parentId == list.id }.take(4)
                    val childPreviews = mutableListOf<ListPreviewItem>()
                    for (child in childs) {
                        val poster = extractPoster(child.itemsJson, child.detailsJson, forFolder = true)
                        if (poster != null) {
                            childPreviews.add(poster)
                        }
                    }
                    list.id to ListPreview(
                        posterPath = childPreviews.firstOrNull()?.url,
                        childPreviews = childPreviews.map { it.url },
                        isFolder = true,
                    )
                } else {
                    // قائمة عادية → أول بوستر من عناصرها
                    val poster = extractPoster(list.itemsJson, list.detailsJson, forFolder = false)
                    list.id to ListPreview(
                        posterPath = poster?.url,
                        isFolder = false,
                    )
                }
            }
        }.awaitAll().toMap()

        try {
            // log previews for debugging so we can confirm the preview image chosen
            previews.forEach { (id, p) ->
                try { com.ammar.tvtracker.core.util.TVTrackerLogger.d("fetchListPosters: list=$id poster=${p.posterPath}") } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        _uiState.update { it.copy(listPreviews = previews) }
    }

    data class ListPreviewItem(val url: String, val type: String = "")

    /** استخراج بوستر من [itemsJson] بالمحاولة على جميع العناصر (مثل الموقع). */
    private suspend fun extractPoster(itemsJson: String, listDetailsJson: String? = null, forFolder: Boolean): ListPreviewItem? {
        val ids = parseItemIds(itemsJson) ?: return null

        // Parse list-level customPosters once (if provided)
        val customPosters: Map<String, String> = try {
            if (listDetailsJson.isNullOrBlank()) emptyMap()
            else kotlinx.serialization.json.Json.parseToJsonElement(listDetailsJson).jsonObject["customPosters"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap()
        } catch (_: Exception) { emptyMap() }

        for (item in ids) {
            // 0) list-level custom poster override (per-list customPosters)
            try {
                val rawKey = item.raw
                val lp = customPosters[rawKey]
                if (!lp.isNullOrBlank()) {
                    val full = if (lp.startsWith("http")) lp else "https://image.tmdb.org/t/p/${if (forFolder) "w200" else "w342"}$lp"
                    return ListPreviewItem(full, item.type)
                }
            } catch (_: Exception) { }

            // 1) media_posters (global custom posters via MediaPosterDao) and TMDB fallback
            val url = fetchPosterForItem(item, forFolder)
            if (url != null) return ListPreviewItem(url, item.type)
        }
        return null
    }

    /** تحليل [itemsJson] إلى قائمة [ListItemId]. */
    private fun parseItemIds(itemsJson: String): List<ListItemId>? {
        if (itemsJson.isBlank() || itemsJson == "[]") return null
        return try {
            val arr = kotlinx.serialization.json.Json.parseToJsonElement(itemsJson).jsonArray
            arr.mapNotNull { elem ->
                try {
                    val raw = elem.jsonPrimitive.content
                    parseItemId(raw)
                } catch (_: Exception) { null }
            }.ifEmpty { null }
        } catch (_: Exception) { null }
    }

    /** تحليل رمز العنصر ("tv_1399", "movie:550", "character:123:456", "tv:1399:s2:e5") إلى [ListItemId]. */
    private fun parseItemId(raw: String): ListItemId? {
        // صيغة "type:id": movie:550, tv:1399, character:789:456
        // صيغة "tv:mediaId:s2:e5" → حلقة
        // صيغة "tv:mediaId:s2" → موسم
        val allParts = raw.split(":")
        if (allParts.size >= 2) {
            val idStr = allParts[1].filter { it.isDigit() }
            val id = idStr.toIntOrNull() ?: return null
            val type = allParts[0].lowercase().ifBlank { "tv" }

            // Check for season/episode pattern: tv:1399:s2:e5 or tv:1399:s2
            if (type == "tv" && allParts.size >= 3) {
                val seasonStr = allParts[2].filter { it.isDigit() }
                val seasonNum = seasonStr.toIntOrNull()
                if (seasonNum != null) {
                    val episodeStr = if (allParts.size >= 4) allParts[3].filter { it.isDigit() } else ""
                    val episodeNum = episodeStr.toIntOrNull()
                    return ListItemId(
                        raw = raw,
                        type = type,
                        id = id,
                        seasonNum = seasonNum,
                        episodeNum = episodeNum
                    )
                }
            }
            return ListItemId(raw = raw, type = type, id = id)
        }
        // صيغة "type_id": tv_1399, movie_550
        val us = raw.split("_", limit = 2)
        if (us.size == 2) {
            val idStr = us[1].filter { it.isDigit() }
            val id = idStr.toIntOrNull() ?: return null
            return ListItemId(raw = raw, type = us[0].lowercase().ifBlank { "tv" }, id = id)
        }
        // أرقام فقط → افتراض tv
        return if (raw.all { it.isDigit() }) {
            ListItemId(raw = raw, type = "tv", id = raw.toIntOrNull() ?: return null)
        } else null
    }

    /** جلب بوستر TMDB لعنصر واحد (tv أو movie أو person مثل الموقع).
     *  للحلقة: يجلب still_path من episodeDetails2
     *  للموسم: يجلب poster_path من seasonDetailsTyped
     *  للمسلسل فيلم شخص: البوستر العادي
     */
    private suspend fun fetchPosterForItem(item: ListItemId, forFolder: Boolean): String? {
        val tmdbType = when (item.type) {
            "movie" -> "movie"
            "tv", "series" -> "tv"
            "person", "character" -> "person"
            else -> "tv"
        }
        val imageSize = if (forFolder) "w200" else "w342"

        // 1) Check custom poster DB first (like web's getCustomPosterForId)
        val custom = try {
            val entity = when {
                tmdbType == "tv" && item.episodeNum != null ->
                    mediaPosterDao.get("TV", item.id, item.seasonNum ?: 0, item.episodeNum)
                tmdbType == "tv" && item.seasonNum != null ->
                    mediaPosterDao.getSeasonPoster("TV", item.id, item.seasonNum)
                else ->
                    mediaPosterDao.get(tmdbType.uppercase(), item.id)
            }
            entity?.posterPath?.takeIf { path -> path.isNotBlank() }
                ?.let { path -> "https://image.tmdb.org/t/p/$imageSize$path" }
        } catch (_: Exception) { null }
        if (custom != null) return custom

        // 2) Fall back to TMDB
        return try {
            when (tmdbType) {
                "movie" -> {
                    val path = tmdbApi.movieSimple(item.id, "en").posterPath
                    if (!path.isNullOrBlank()) "https://image.tmdb.org/t/p/$imageSize$path" else null
                }
                "tv" -> {
                    // حلقة → still_path
                    if (item.episodeNum != null) {
                        val epJson = tmdbApi.episodeDetails2(item.id, item.seasonNum ?: 0, item.episodeNum).jsonObject
                        val stillPath = epJson["still_path"]?.jsonPrimitive?.contentOrNull
                        if (!stillPath.isNullOrBlank()) {
                            return "https://image.tmdb.org/t/p/$imageSize$stillPath"
                        }
                        // fallback: poster الموسم ثم المسلسل
                        val seasonPath = tmdbApi.seasonDetailsTyped(item.id, item.seasonNum ?: 0).posterPath
                        if (!seasonPath.isNullOrBlank()) {
                            return "https://image.tmdb.org/t/p/$imageSize$seasonPath"
                        }
                        val showPath = tmdbApi.tvSimple(item.id, "en").posterPath
                        if (!showPath.isNullOrBlank()) "https://image.tmdb.org/t/p/$imageSize$showPath" else null
                    }
                    // موسم فقط → poster_path
                    else if (item.seasonNum != null) {
                        val seasonPath = tmdbApi.seasonDetailsTyped(item.id, item.seasonNum).posterPath
                        if (!seasonPath.isNullOrBlank()) {
                            return "https://image.tmdb.org/t/p/$imageSize$seasonPath"
                        }
                        // fallback: poster المسلسل
                        val showPath = tmdbApi.tvSimple(item.id, "en").posterPath
                        if (!showPath.isNullOrBlank()) "https://image.tmdb.org/t/p/$imageSize$showPath" else null
                    }
                    // مسلسل كامل
                    else {
                        val path = tmdbApi.tvSimple(item.id, "en").posterPath
                        if (!path.isNullOrBlank()) "https://image.tmdb.org/t/p/$imageSize$path" else null
                    }
                }
                "person" -> {
                    val person = tmdbApi.personDetails(item.id, "en")
                    val posterPath = person.profilePath
                    if (!posterPath.isNullOrBlank()) "https://image.tmdb.org/t/p/$imageSize$posterPath" else null
                }
                else -> null
            }
        } catch (_: Exception) { null }
    }

    private suspend fun fetchMissingPosters() = coroutineScope {
        val ratings = repository.ratings(contentType = "all").first()
        val missingRatings = ratings.filter { it.posterPath.isNullOrBlank() || !it.posterPath.startsWith("http") }
        val watchLaterItems = repository.watchLater(contentType = "all").first()
        val missingWatchLater = watchLaterItems.filter { it.posterPath.isNullOrBlank() || !it.posterPath.startsWith("http") }

        val relativePaths = missingRatings.filter { !it.posterPath.isNullOrBlank() && !it.posterPath.startsWith("http") }
        relativePaths.forEach { rating ->
            repository.updateRatingPosterPath(rating.id, "https://image.tmdb.org/t/p/w500${rating.posterPath}")
        }
        val trulyMissing = missingRatings.filter { it.posterPath.isNullOrBlank() }
        trulyMissing.map { rating ->
            async {
                try {
                    val path = when (rating.mediaType) {
                        "TV" -> tmdbApi.tvSimple(rating.mediaId, "en").posterPath
                        else -> tmdbApi.movieSimple(rating.mediaId, "en").posterPath
                    }
                    if (!path.isNullOrBlank()) {
                        repository.updateRatingPosterPath(rating.id, "https://image.tmdb.org/t/p/w500$path")
                    }
                } catch (_: Exception) { }
            }
        }.let { if (it.isNotEmpty()) it.awaitAll() }

        val relativeWatchLater = missingWatchLater.filter { !it.posterPath.isNullOrBlank() && !it.posterPath.startsWith("http") }
        relativeWatchLater.forEach { item ->
            repository.updateWatchLater(item.id, "https://image.tmdb.org/t/p/w500${item.posterPath}", item.title)
        }
        val trulyMissingWatchLater = missingWatchLater.filter { it.posterPath.isNullOrBlank() }
        trulyMissingWatchLater.map { item ->
            async {
                try {
                    var posterPath: String? = null
                    var title = ""
                    when (item.mediaType) {
                        "TV" -> {
                            val show = tmdbApi.tvSimple(item.mediaId, "en")
                            posterPath = show.posterPath
                            title = show.name ?: "" 
                        }
                        else -> {
                            val movie = tmdbApi.movieSimple(item.mediaId, "en")
                            posterPath = movie.posterPath
                            title = movie.title ?: "" 
                        }
                    }
                    if (!posterPath.isNullOrBlank() || title.isNotBlank()) {
                        repository.updateWatchLater(
                            id = item.id,
                            posterPath = if (!posterPath.isNullOrBlank()) "https://image.tmdb.org/t/p/w500$posterPath" else null,
                            title = title,
                        )
                    }
                } catch (_: Exception) { }
            }
        }.let { if (it.isNotEmpty()) it.awaitAll() }
    }

    private suspend fun checkBadges() {
        val newly = repository.checkAndUnlockBadges()
        val points = repository.totalPoints()
        val stats = repository.gatherStats()
        _uiState.update {
            it.copy(
                badgeStats = stats,
                totalPoints = points,
                newlyUnlocked = newly.map { it.title },
            )
        }
        if (newly.isNotEmpty()) {
            kotlinx.coroutines.delay(5000)
            _uiState.update { it.copy(newlyUnlocked = emptyList()) }
        }
    }

    fun setContentType(contentType: ContentType) {
        _uiState.update { it.copy(contentType = contentType) }
    }

    fun setActiveTab(tab: ProfileTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun createCustomList(name: String, viewType: String, contentType: String, detailsJson: String, type: String = "list", parentId: String? = null) {
        viewModelScope.launch {
            if (repository.countByName(name) > 0) {
                _uiState.update { it.copy(errorMessage = "الاسم موجود مسبقاً") }
                return@launch
            }
            val list = CustomListEntity(
                id = java.util.UUID.randomUUID().toString(),
                name = name,
                viewType = viewType,
                contentType = contentType,
                detailsJson = detailsJson,
                type = type,
                parentId = parentId ?: _uiState.value.currentFolderId,
                sortOrder = _uiState.value.customLists.size,
            )
            repository.createCustomList(list)
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun setSortByRated(sortBy: String) {
        _uiState.update { it.copy(sortByRated = sortBy) }
    }

    fun setSortByWatchLater(sortBy: String) {
        _uiState.update { it.copy(sortByWatchLater = sortBy) }
    }

    fun moveListUp(id: String) {
        viewModelScope.launch {
            val lists = _uiState.value.customLists.sortedBy { it.sortOrder }
            val idx = lists.indexOfFirst { it.id == id }
            if (idx > 0) {
                repository.reorderLists(lists[idx], lists[idx - 1])
            }
        }
    }

    fun moveListDown(id: String) {
        viewModelScope.launch {
            val lists = _uiState.value.customLists.sortedBy { it.sortOrder }
            val idx = lists.indexOfFirst { it.id == id }
            if (idx < lists.size - 1) {
                repository.reorderLists(lists[idx], lists[idx + 1])
            }
        }
    }

    fun deleteRating(mediaId: Int, mediaType: String) {
        viewModelScope.launch {
            repository.deleteRating(mediaId, mediaType)
            checkBadges()
        }
    }

    fun removeWatchLater(mediaId: Int, mediaType: String) {
        viewModelScope.launch {
            repository.removeWatchLater(mediaId, mediaType)
            checkBadges()
        }
    }

    fun deleteList(id: String) {
        viewModelScope.launch {
            repository.deleteCustomList(id)
        }
    }

    fun renameList(id: String, newName: String) {
        viewModelScope.launch {
            if (repository.countByName(newName) > 0) {
                _uiState.update { it.copy(errorMessage = "الاسم موجود مسبقاً") }
                return@launch
            }
            customListDao.rename(id, newName)
            syncRepository.requestBackup()
        }
    }

    fun moveToFolder(itemId: String, folderId: String?) {
        viewModelScope.launch {
            customListDao.updateParentId(itemId, folderId)
            syncRepository.requestBackup()
        }
    }

    /** Generate a shareable URL for a list (Base64-encoded JSON, like the website) */
    fun shareListUrl(list: CustomListEntity): String {
        val items = try {
            json.parseToJsonElement(list.itemsJson).jsonArray
        } catch (_: Exception) { kotlinx.serialization.json.JsonArray(emptyList()) }
        val listData = buildJsonObject {
            put("id", list.id)
            put("name", list.name)
            put("type", list.contentType)
            put("viewType", list.viewType)
            put("details", try {
                json.parseToJsonElement(list.detailsJson)
            } catch (_: Exception) { kotlinx.serialization.json.JsonObject(emptyMap()) })
            putJsonArray("items") { items.forEach { add(it) } }
            put("sharedAt", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date()))
        }
        val jsonStr = json.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), listData)
        val base64 = android.util.Base64.encodeToString(jsonStr.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        return "https://shownow.pages.dev/list.html?data=$base64"
    }
}
