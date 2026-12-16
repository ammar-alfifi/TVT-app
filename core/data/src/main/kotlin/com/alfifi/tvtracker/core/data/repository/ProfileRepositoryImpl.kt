package com.alfifi.tvtracker.core.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.data.mapper.CachedDetailsPayload
import com.alfifi.tvtracker.core.data.mapper.titleLogoPath
import com.alfifi.tvtracker.core.data.mapper.toUnlockedBadge
import com.alfifi.tvtracker.core.data.webimport.WebBackup
import com.alfifi.tvtracker.core.data.webimport.WebBackupReader
import com.alfifi.tvtracker.core.data.webimport.WebListRecord
import com.alfifi.tvtracker.core.data.webimport.WebPayloadSupport
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.badges.BadgeLevels
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.badges.BadgesEvaluator
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.GenreTaste
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonTaste
import com.alfifi.tvtracker.core.domain.model.PreparedProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.domain.model.RatingSource
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.model.libraryKey
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Profile + achievements store.
 *
 * The stats snapshot is one combined Room flow, so the badge check re-runs on every write anywhere
 * in the app (rating a title, creating a list, favouriting a person, …) — the same trigger the web
 * installs by patching `localStorage.setItem`.
 */
@Singleton
@Suppress("TooManyFunctions", "LargeClass") // one store: profile projections + shared-link surface.
class ProfileRepositoryImpl @Inject constructor(
    private val userMediaDao: UserMediaDao,
    private val episodeDao: EpisodeDao,
    private val customListDao: CustomListDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val subscriptionDao: NotificationFollowDao,
    private val badgeDao: BadgeDao,
    private val detailCacheDao: DetailCacheDao,
    private val profileStore: ProfileHeaderStore,
    private val sessions: SessionStorage,
    private val cloudBackup: CloudBackupRepository,
    private val webImport: WebImportRepository,
    private val json: Json,
    private val appPreferences: com.alfifi.tvtracker.core.common.preference.AppPreferencesSource,
) : ProfileRepository {

    override fun observeProfile(): Flow<UserProfile> = profileStore.profile

    override fun observeBadgeStats(): Flow<BadgeStats> = baseBadgeStats()
        .combine(customListDao.observeListCount()) { stats, value -> stats.copy(customLists = value) }
        .combine(customListDao.observeMaxItemsInList()) { stats, value -> stats.copy(maxItemsInList = value) }
        .combine(userMediaDao.observeClassicMovieCount(CLASSIC_MOVIE_BEFORE)) { stats, value ->
            stats.copy(classicMoviesCount = value)
        }
        .combine(userMediaDao.observeLowRatingCount()) { stats, value ->
            stats.copy(hasLowRating = value > 0)
        }
        .combine(favoritePersonDao.observeCount()) { stats, value ->
            stats.copy(hasFavoritePerson = value > 0)
        }
        .combine(subscriptionDao.observeCount()) { stats, value ->
            stats.copy(hasNotificationSub = value > 0)
        }
        // The cloud badge reads the live session (the account name's only writer): the
        // profile_prefs copy this used to read had no writer at all, so the badge could
        // never unlock.
        .combine(sessions.session) { stats, session ->
            stats.copy(hasCloud = !session?.username.isNullOrBlank())
        }

    override fun observeStats(): Flow<ProfileStats> = combine(
        observeBadgeStats(),
        userMediaDao.observeProfileCounts(),
        userMediaDao.observeWatchlistCount(),
        badgeDao.observeCount(),
        episodeDao.observeRatedCount(),
    ) { badgeStats, counts, watchlist, badges, ratedEpisodes ->
        ProfileStats(
            // Films and series come from the same row, so the summary is their sum by
            // construction and «الأعمال المشاهدة» can never contradict the chips beside it.
            watched = counts.movies + counts.series,
            movies = counts.movies,
            series = counts.series,
            rated = counts.rated,
            ratedEpisodes = ratedEpisodes,
            watchlist = watchlist,
            liked = counts.liked,
            lists = badgeStats.customLists,
            episodes = counts.episodes,
            badges = badges,
        )
    }

    override fun observeBadges(): Flow<List<UnlockedBadge>> =
        badgeDao.observeAll().map { rows -> rows.map { it.toUnlockedBadge() } }

    override fun observeDashboard(): Flow<ProfileDashboard> = combine(
        userMediaDao.observeAllRows(),
        episodeDao.observeWatched(),
        // The anime count reads the live «include donghua» setting: combining it (instead of
        // a one-shot first() inside the mapper) makes a toggle re-emit the dashboard at once.
        appPreferences.preferences
            .map { it.includeDonghuaInAnime }
            .distinctUntilChanged()
            .retryWithDefault(false),
    ) { rows, episodes, donghua -> Triple(rows, episodes, donghua) }
        .map { (rows, episodes, donghua) -> buildDashboard(rows, episodes, donghua) }
        // The aggregation (including decoding cached credits) is CPU-heavy: keep it off the
        // Main dispatcher the collectors run on.
        .flowOn(Dispatchers.Default)

    /** Hours, taste, streaks, summaries and highlights — computed in Kotlin (small personal set). */
    @Suppress("LongMethod", "CyclomaticComplexMethod")
    // One aggregation: watch time, taste, streaks and the month/year counters.
    private suspend fun buildDashboard(
        rows: List<UserMediaEntity>,
        episodes: List<EpisodeEntity>,
        donghua: Boolean,
    ): ProfileDashboard {
        val watched = rows.filter { it.isWatched }
        val rated = rows.filter { it.userRating != null }
        // One lookup table instead of a linear scan per episode (was O(episodes × rows)).
        // `user_media` is keyed by (mediaId, mediaType): a movie and a show may share a numeric id,
        // so the key must carry the type or the later row would answer for the earlier one.
        val rowsByKey = rows.associateBy { libraryKey(it.mediaType, it.mediaId) }

        val movieMinutes = watched
            .filter { it.mediaType == "movie" }
            .sumOf { (it.runtimeMinutes ?: 0).toLong() }

        // The anime taste category reads each row's stored raw origin under the current
        // «include donghua» setting (Card 7); watch time above already counts anime runtimes.
        val animeCount = rows
            .filter { it.isWatched || it.userRating != null }
            .count { row ->
                com.alfifi.tvtracker.core.domain.model.AnimeClassification.isAnime(
                    genreIds = row.genres?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty(),
                    originCountries = row.originCountries?.split(',')?.map { it.trim() }.orEmpty(),
                    originalLanguage = row.originalLanguage,
                    includeDonghua = donghua,
                )
            }

        val genres = rows.filter { it.isWatched || it.userRating != null }
            .flatMap { it.genres?.split(",").orEmpty() }
            .mapNotNull { it.trim().toIntOrNull() }
            .groupingBy { it }
            .eachCount()
            .map { (id, count) -> GenreTaste(id, count) }
            .sortedByDescending { it.count }
            .take(MAX_GENRES)

        val dates = (rows.mapNotNull { it.watchedAt } + episodes.mapNotNull { it.watchedAt })
            .map { Instant.ofEpochMilli(it).atZone(zone()).toLocalDate() }
            .distinct()
            .sortedDescending()
        val (currentStreak, longestStreak) = streaks(dates)

        val today = Instant.now().atZone(zone()).toLocalDate()
        val monthStart = today.withDayOfMonth(1).atStartOfDay(zone()).toInstant().toEpochMilli()
        val cached = cachedTitleData(
            tracked = rows.mapTo(HashSet()) { libraryKey(it.mediaType, it.mediaId) },
            watchedShows = episodes.mapTo(HashSet()) { libraryKey(it.mediaType, it.showId) },
        )
        // A show's row can predate any stored runtime (web import, bulk completion); the cached
        // season knows each episode's length, so 62 watched episodes are not counted as zero.
        val episodeMinutes = episodes.sumOf { episode ->
            val showKey = libraryKey(episode.mediaType, episode.showId)
            // Three sources, widest first: the season cache knows each episode's own length, the
            // library row carries the show's runtime, and the details cache carries TMDB's
            // `episode_run_time`. Without the last one a show whose row predates any runtime —
            // a search result added and watched without opening its details — contributed 0 to
            // the total, so a month of episodes read as «٠ ساعة».
            // Keyed by the TMDB episode id the row already stores, so the lookup follows the
            // spine's identity instead of re-deriving a number from a raw key.
            val minutes = episode.episodeId?.let { cached.episodeRuntime[it] }
                ?: rowsByKey[showKey]?.runtimeMinutes
                ?: cached.showRuntime[showKey]
            minutes?.toLong() ?: 0L
        }
        val monthShowIds = episodes
            .filter { (it.watchedAt ?: 0) >= monthStart }
            .map { it.showId }
            .toMutableSet()
        // A series finished from its own screen writes the row, not the episodes: counting only
        // episode ids reported «٠ مسلسلات» for a month whose series were all marked complete.
        watched.filter { it.mediaType == TV && (it.watchedAt ?: 0) >= monthStart }
            .forEach { monthShowIds += it.mediaId }
        val monthShows = monthShowIds.size

        return ProfileDashboard(
            watchMinutes = movieMinutes + episodeMinutes,
            genres = genres,
            animeCount = animeCount,
            topDirectors = cached.directors,
            topActors = cached.actors,
            coverLogos = cached.logos,
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            // Same rule as the all-time chips: a work counts once, and the total is the sum of
            // the two kinds rather than a third, differently-filtered count.
            monthWatched = watched.count {
                it.mediaType == "movie" && (it.watchedAt ?: 0) >= monthStart
            } + monthShows,
            monthRated = rated.count { (it.ratedAt ?: 0) >= monthStart },
            monthMovies = watched.count {
                it.mediaType == "movie" && (it.watchedAt ?: 0) >= monthStart
            },
            monthSeries = monthShows,
            monthEpisodes = episodes.count { (it.watchedAt ?: 0) >= monthStart },
            monthEpisodeRatings = episodes.count {
                it.userRating != null && (it.ratedAt ?: 0) >= monthStart
            },
            topRated = rated.sortedByDescending { it.userRating }
                .take(HIGHLIGHTS)
                .map { it.toDashboardSummary() },
            recentlyWatched = watched.sortedByDescending { it.watchedAt ?: 0 }
                .take(HIGHLIGHTS)
                .map { it.toDashboardSummary() },
        )
    }

    /**
     * What the profile can only learn from cached title details: top directors/cast, the wordmark
     * used on the cover, and each watched episode's length. Titles the user does not track are
     * skipped before paying the JSON cost.
     */
    @Suppress("CyclomaticComplexMethod") // one aggregation pass over the cached payloads
    private suspend fun cachedTitleData(
        tracked: Set<String>,
        watchedShows: Set<String>,
    ): CachedTitleData {
        if (tracked.isEmpty()) return CachedTitleData()
        val directors = mutableMapOf<Long, PersonTaste>()
        val actors = mutableMapOf<Long, PersonTaste>()
        val logos = mutableMapOf<String, String>()
        val showRuntime = mutableMapOf<String, Int>()
        // One payload per title: the cache holds every language the title was opened in, and
        // counting each would double-count people for titles seen in two languages.
        val counted = mutableSetOf<String>()
        detailCacheDao.allDetails()
            .sortedByDescending { it.fetchedAt }
            .forEach { entity ->
                // The cache key is `details|<type>|<id>|<lang>|<posterLang>`.
                val parts = entity.cacheKey.split(SEPARATOR)
                val type = parts.getOrNull(1) ?: return@forEach
                val mediaId = parts.getOrNull(2)?.toLongOrNull() ?: return@forEach
                val key = libraryKey(type, mediaId)
                if (key !in tracked || !counted.add(key)) return@forEach
                val payload = detailsPayload(entity) ?: return@forEach
                payload.details.credits?.crew.orEmpty()
                    .filter { it.department == DIRECTING || it.job == DIRECTOR }
                    .forEach { crew -> directors.bump(crew.id, crew.name) }
                payload.details.credits?.cast.orEmpty()
                    .sortedBy { it.order ?: Int.MAX_VALUE }
                    .take(TOP_BILLED)
                    .forEach { cast -> actors.bump(cast.id, cast.name) }
                payload.details.images?.titleLogoPath()?.let { logos[key] = it }
                // For a series TMDB's `runtime` is the episode length (the mapper falls back to
                // `episode_run_time`), which is exactly the estimate a watched episode needs.
                if (type == TV) payload.details.runtime?.takeIf { it > 0 }?.let { showRuntime[key] = it }
            }
        return CachedTitleData(
            directors = directors.ranked(),
            actors = actors.ranked(),
            logos = logos,
            showRuntime = showRuntime,
            episodeRuntime = cachedEpisodeRuntime(watchedShows),
        )
    }

    /**
     * Episode lengths from the stored season payloads, keyed by TMDB episode id.
     *
     * The watched row already carries that id (the spine's metadata wrote it), so the lookup is a
     * plain map read: no request, and no `show|season|episode` string that could describe a
     * different episode after a renumbering.
     */
    private suspend fun cachedEpisodeRuntime(watchedShows: Set<String>): Map<Long, Int> {
        if (watchedShows.isEmpty()) return emptyMap()
        val episodeRuntime = mutableMapOf<Long, Int>()
        val showIds = watchedShows.mapNotNullTo(HashSet()) { it.substringAfter(':').toLongOrNull() }
        detailCacheDao.allSeasons().forEach { entity ->
            val parts = entity.cacheKey.split(SEPARATOR)
            if (parts.getOrNull(1)?.toLongOrNull() !in showIds) return@forEach
            val season = runCatching {
                json.decodeFromString(TmdbSeasonResponse.serializer(), entity.payload)
            }.getOrNull() ?: return@forEach
            season.episodes.forEach { episode ->
                episode.runtime?.let { minutes -> episodeRuntime[episode.id] = minutes }
            }
        }
        return episodeRuntime
    }

    private fun detailsPayload(entity: DetailCacheEntity): CachedDetailsPayload? = runCatching {
        json.decodeFromString(CachedDetailsPayload.serializer(), entity.payload)
    }.getOrNull()

    private class CachedTitleData(
        val directors: List<PersonTaste> = emptyList(),
        val actors: List<PersonTaste> = emptyList(),
        val logos: Map<String, String> = emptyMap(),
        /** Episode length per show, from the cached details payload. */
        val showRuntime: Map<String, Int> = emptyMap(),
        val episodeRuntime: Map<Long, Int> = emptyMap(),
    )

    /** Consecutive watched days ending today/yesterday, plus the longest run ever. */
    private fun streaks(dates: List<LocalDate>): Pair<Int, Int> {
        if (dates.isEmpty()) return 0 to 0
        val today = LocalDate.now(zone())
        var current = 0
        var expected = dates.first().takeIf { it == today || it == today.minusDays(1) }
        if (expected != null) {
            for (date in dates) {
                if (date != expected) break
                current++
                expected = expected.minusDays(1)
            }
        }
        var longest = 1
        var run = 1
        for (index in 1 until dates.size) {
            run = if (dates[index] == dates[index - 1].minusDays(1)) run + 1 else 1
            longest = maxOf(longest, run)
        }
        return current to longest
    }

    private fun MutableMap<Long, PersonTaste>.bump(personId: Long, name: String) {
        val existing = this[personId]
        this[personId] = PersonTaste(personId, name, (existing?.count ?: 0) + 1)
    }

    private fun Map<Long, PersonTaste>.ranked(): List<PersonTaste> =
        values.sortedByDescending { it.count }.take(MAX_PEOPLE)

    private fun UserMediaEntity.toDashboardSummary(): MediaSummary = MediaSummary(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = backdropPath,
        overview = null,
        releaseDate = releaseDate,
        imdbRating = imdbRating,
        ratingSource = RatingSource.fromRaw(ratingSource),
        genreIds = genres?.split(",").orEmpty().mapNotNull { it.trim().toIntOrNull() },
        runtimeMinutes = runtimeMinutes,
    )

    override suspend fun checkBadges(): List<BadgeDefinition> {
        val unlockedIds = badgeDao.observeIds().first().toSet()
        val earned = BadgesEvaluator.evaluate(observeBadgeStats().first(), unlockedIds)
        if (earned.isNotEmpty()) {
            val now = System.currentTimeMillis()
            badgeDao.insertAll(
                earned.map { badge -> BadgeEntity(badgeId = badge.id, tier = badge.tier.raw, unlockedAt = now) },
            )
        }
        return earned
    }

    override suspend fun updateProfile(imageUrl: String?) =
        profileStore.setProfile(imageUrl)

    /**
     * A signed-in account shares its document — ratings and liked titles, plus the lists unless
     * [scope] says otherwise — through the web's `?cloudProfile=…&token=…` link. The dated
     * self-contained card is the fallback for guests and for a failed upload, so sharing never
     * dead-ends; the result names the form taken so the UI can say which one it handed out.
     */
    override suspend fun prepareShare(name: String, scope: ProfileShareScope): PreparedProfileShare {
        val cloud = cloudBackup.publishProfileShare(scope) as? CloudResult.Success
        return if (cloud != null) {
            PreparedProfileShare(link = cloud.value, isCloud = true, scope = scope)
        } else {
            PreparedProfileShare(
                link = ProfileShareCodec.encode(snapshot(name)),
                isCloud = false,
                scope = scope,
            )
        }
    }

    override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
        cloudBackup.profileShareStatus()

    override suspend fun rotateProfileShare(scope: ProfileShareScope): CloudResult<String> =
        cloudBackup.publishProfileShare(scope, rotate = true)

    override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> =
        cloudBackup.revokeProfileShare(scope)

    override fun decodeShareLink(data: String): ProfileShare? = ProfileShareCodec.decode(data)

    /**
     * Renders another account's shared document read-only: the token was already validated
     * against `_shareTokens` during the fetch, so what remains is stripping what that token
     * hides (the web's `nolists` cut, applied before parsing) and counting what it allows.
     */
    override suspend fun fetchSharedCloudProfile(
        username: String,
        token: String,
    ): CloudResult<SharedCloudProfile> {
        val document = when (val fetched = cloudBackup.fetchPublicDocument(username, token)) {
            is CloudResult.Success -> fetched.value
            is CloudResult.Failure -> return fetched
        }
        val text = if (document.noLists) stripLists(document.text) else document.text
        val backup = text?.let { WebBackupReader.readBackupObject(it) }
        return if (backup == null) {
            CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD, "بيانات الحساب تالفة")
        } else {
            val profile = backup.raw[KEY_PROFILE] as? JsonObject
            val displayName = (profile?.get("username") as? JsonPrimitive)
                ?.content?.takeIf { it.isNotBlank() } ?: username
            CloudResult.Success(backup.toSharedCloudProfile(document, displayName, text))
        }
    }

    /**
     * The shared document as the recipient draws it. A list token reveals that one list and
     * nothing else: counters and shelves of the wider profile stay out of the view, exactly
     * as the token scopes them.
     */
    private fun WebBackup.toSharedCloudProfile(
        document: PublicProfileDocument,
        displayName: String,
        text: String?,
    ): SharedCloudProfile {
        val personalItems = personalItems()
        val listScoped = document.listName != null
        return SharedCloudProfile(
            username = displayName,
            ratedCount = if (listScoped) 0 else countRated(),
            likedCount = if (listScoped) 0 else countLiked(),
            watchlistCount = if (listScoped) 0 else watchlistMovieIds.size + watchlistSeriesIds.size,
            lists = when {
                document.noLists -> emptyList()
                listScoped ->
                    lists
                        .filter { list -> list.name == document.listName }
                        .map { list -> toSharedCloudList(list, personalItems) }
                else -> lists.map { list -> toSharedCloudList(list, personalItems) }
            },
            listsHidden = document.noLists,
            imageUrl = sanitizedCloudAvatar(
                text?.let { payload -> WebPayloadSupport.cloudProfile(payload)?.imageUrl },
            ),
            likedItems = if (listScoped) emptyList() else personalItems.likedItems,
            ratedItems = if (listScoped) emptyList() else personalItems.ratedItems,
            watchlistItems = if (listScoped) {
                emptyList()
            } else {
                watchlistItems(personalItems.ratings, personalItems.reviews, personalItems.likedKeys)
            },
        )
    }

    /**
     * Copies the one list named [listName] behind a live share link into the local library:
     * the document is re-fetched behind the link's token and cut to that list before the
     * import engine applies it, so a token only ever imports what it reveals.
     */
    override suspend fun importSharedCloudList(
        username: String,
        token: String,
        listName: String,
    ): WebImportReport? {
        val document = (cloudBackup.fetchPublicDocument(username, token) as? CloudResult.Success)?.value
        val payload = document
            ?.takeUnless { document -> document.noLists }
            ?.let { document -> singleListPayload(document.text, listName) }
        return if (payload == null) {
            null
        } else {
            webImport.import(payload, WebImportSource.SHARE_LINK, WebImportMode.SKIP_EXISTING)
        }
    }

    /**
     * The raw document cut to one named list: other lists' tabs and item arrays are dropped so
     * the import engine creates exactly that list (folders stay; they carry no titles). Legacy
     * tabs addressed by position have their item key renamed to their new position.
     */
    private fun singleListPayload(text: String, listName: String): String? = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        val tabsRaw = (root[KEY_TABS] as? JsonPrimitive)?.content ?: return null
        val tabs = json.parseToJsonElement(tabsRaw).jsonArray
        val keptTabs = mutableListOf<JsonElement>()
        val droppedItemKeys = mutableSetOf<String>()
        val renames = mutableMapOf<String, String>()
        tabs.forEachIndexed { index, element ->
            val tab = element as? JsonObject ?: return@forEachIndexed
            val name = (tab["tabName"] as? JsonPrimitive)?.content
            val isFolder =
                (tab["type"] as? JsonPrimitive)?.content.equals("folder", ignoreCase = true)
            val id = (tab["id"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            if (isFolder || name == listName) {
                if (id == null && keptTabs.size != index) {
                    renames[KEY_TAB_ITEMS + index] = KEY_TAB_ITEMS + keptTabs.size
                }
                keptTabs += element
            } else {
                droppedItemKeys += KEY_TAB_ITEMS + (id ?: index.toString())
            }
        }
        val found = keptTabs.any { tab ->
            ((tab as? JsonObject)?.get("tabName") as? JsonPrimitive)?.content == listName
        }
        if (!found) return null
        val rebuilt = root.filterKeys { key -> key !in droppedItemKeys && key !in renames }.toMutableMap()
        renames.forEach { (oldKey, newKey) -> root[oldKey]?.let { rebuilt[newKey] = it } }
        rebuilt[KEY_TABS] = JsonPrimitive(JsonArray(keptTabs).toString())
        JsonObject(rebuilt).toString()
    }.getOrNull()

    /** One shared list as the recipient draws it: the owner's items with artwork and personal state. */
    private fun WebBackup.toSharedCloudList(
        list: WebListRecord,
        personalItems: PersonalItemsResult,
    ): SharedCloudList = SharedCloudList(
        name = list.name,
        itemCount = list.itemKeys.size,
        items = list.itemKeys
            .filter { key -> parseListItemKey(key) != null }
            .distinct()
            .take(MAX_SHARED_LIST_ITEMS)
            .map { key -> sharedListItem(list, key, personalItems) },
    )

    private fun WebBackup.sharedListItem(
        list: WebListRecord,
        key: String,
        personalItems: PersonalItemsResult,
    ): SharedContentItem {
        val personal = personalFor(list.sourceId, key)
        return SharedContentItem(
            key = key,
            posterPath = sanitizedShareImage(primaryImage(list.sourceId, key)),
            rating = personal?.rating ?: personalItems.ratings[key],
            review = personal?.review ?: personalItems.reviews[key],
            secondaryPosterPath = sanitizedShareImage(secondaryImage(list.sourceId, key)),
            isLiked = personal?.liked
                ?: titlePersonal[key]?.liked
                ?: globalPersonal[key]?.liked
                ?: false,
        )
    }

    /** The web's `nolists` cut on the raw document, so the parser never sees the lists. */
    private fun stripLists(text: String): String? = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        val kept = root.filterKeys { key ->
            key != KEY_TABS &&
                !key.startsWith(KEY_TAB_ITEMS) &&
                !key.startsWith(KEY_LIST_POSTER) &&
                !key.startsWith(KEY_LIST_SECONDARY_POSTER)
        }
        JsonObject(kept).toString()
    }.getOrNull()

    /** Distinct titles with a rating in either personal store (details page or lists). */
    private fun WebBackup.countRated(): Int {
        val keys = mutableSetOf<String>()
        titlePersonal.forEach { (itemKey, personal) -> if (personal.rating != null) keys += itemKey }
        listPersonal.forEach { (key, personal) -> if (personal.rating != null) keys += key.substringAfter("|") }
        globalPersonal.forEach { (itemKey, personal) -> if (personal.rating != null) keys += itemKey }
        return keys.size
    }

    /**
     * The titles a recipient can open, gathered from all three personal stores at once:
     * liked first (best rated on top), then the rest of what carries a rating. Keys are
     * held to the item grammar here so a hand-cooked document cannot put unopenable rows
     * on the shared page; display data (title, poster, year) is the caller's enrichment,
     * not the document's — the web document stores keys, and titles live on TMDB.
     */
    private fun WebBackup.personalItems(): PersonalItemsResult {
        val ratings = mutableMapOf<String, Double>()
        val reviews = mutableMapOf<String, String>()
        val liked = mutableSetOf<String>()
        fun offer(key: String, rating: Double?, isLiked: Boolean, review: String?) {
            if (parseListItemKey(key) == null) return
            rating?.let { ratings[key] = maxOf(ratings[key] ?: it, it) }
            if (isLiked) liked += key
            if (!review.isNullOrBlank() && reviews[key].isNullOrBlank()) reviews[key] = review
        }
        titlePersonal.forEach { (key, personal) ->
            offer(key, personal.rating, personal.liked, personal.review)
        }
        globalPersonal.forEach { (key, personal) ->
            offer(key, personal.rating, personal.liked, personal.review)
        }
        listPersonal.forEach { (compound, personal) ->
            offer(compound.substringAfter("|"), personal.rating, personal.liked, personal.review)
        }
        val likedItems = liked
            .sortedByDescending { key -> ratings[key] ?: -1.0 }
            .take(MAX_SHARED_LIKED_ITEMS)
            .map { key ->
                SharedContentItem(
                    key = key,
                    rating = ratings[key],
                    review = reviews[key],
                    isLiked = true,
                )
            }
        val ratedItems = ratings.keys
            .filter { key -> key !in liked }
            .sortedByDescending { key -> ratings[key] }
            .take(MAX_SHARED_RATED_ITEMS)
            .map { key -> SharedContentItem(key = key, rating = ratings[key], review = reviews[key]) }
        return PersonalItemsResult(likedItems, ratedItems, ratings, reviews, liked)
    }

    private fun WebBackup.watchlistItems(
        ratings: Map<String, Double>,
        reviews: Map<String, String>,
        likedKeys: Set<String>,
    ): List<SharedContentItem> =
        (watchlistMovieIds.map { id -> "movie:$id" } + watchlistSeriesIds.map { id -> "tv:$id" })
            .filter { key -> parseListItemKey(key) != null }
            .take(MAX_SHARED_WATCHLIST_ITEMS)
            .map { key ->
                SharedContentItem(
                    key = key,
                    rating = ratings[key],
                    review = reviews[key],
                    isLiked = key in likedKeys,
                )
            }

    /** Distinct titles liked in either personal store. */
    private fun WebBackup.countLiked(): Int {
        val keys = mutableSetOf<String>()
        titlePersonal.forEach { (itemKey, personal) -> if (personal.liked) keys += itemKey }
        listPersonal.forEach { (key, personal) -> if (personal.liked) keys += key.substringAfter("|") }
        globalPersonal.forEach { (itemKey, personal) -> if (personal.liked) keys += itemKey }
        return keys.size
    }

    /** Five counters share one `combine`; the rest are folded in one at a time. */
    private fun baseBadgeStats(): Flow<BadgeStats> = combine(
        userMediaDao.observeWatchedMovieCount(),
        userMediaDao.observeWatchedSeriesCount(),
        userMediaDao.observeRatedCount(),
        userMediaDao.observePerfectRatedCount(RatingScale.MAX),
        userMediaDao.observeLikedCount(),
    ) { movies, series, ratings, perfect, likes ->
        BadgeStats(
            moviesWatched = movies,
            seriesWatched = series,
            totalRatings = ratings,
            perfectRatings = perfect,
            totalLikes = likes,
        )
    }

    private suspend fun snapshot(name: String): ProfileShare {
        val unlockedIds = badgeDao.observeAll().first().map { it.badgeId }
        val points = BadgesCatalog.pointsOf(unlockedIds)
        return ProfileShare(
            name = name,
            points = points,
            level = BadgeLevels.levelFor(points).id,
            stats = observeStats().first(),
            badgeIds = unlockedIds,
            createdAtMillis = System.currentTimeMillis(),
            // A picked picture travels downsized (see snapshotAvatar); a remote
            // portrait (the web's ImgBB form) travels as itself through the codec.
            imageUrl = snapshotAvatar(profileStore.profile.first().imageUrl),
            highlights = snapshotHighlights(),
        )
    }

    /**
     * The titles frozen into the card: what the owner liked first, then the rest of what
     * they rated — display data included, because a snapshot link has no enrichment fetch
     * behind it. One read of the tracking rows serves both shelves.
     */
    private suspend fun snapshotHighlights(): List<SharedContentItem> {
        val rows = userMediaDao.observeAllRows().first()
        val liked = rows.filter { row -> row.isLiked }
            .sortedByDescending { row -> row.updatedAt }
            .take(MAX_SHARED_LIKED_ITEMS)
        val rated = rows.filter { row -> row.userRating != null && !row.isLiked }
            .sortedByDescending { row -> row.userRating }
            .take(MAX_SHARED_RATED_ITEMS)
        return (liked + rated).map { row ->
            SharedContentItem(
                key = libraryKey(row.mediaType, row.mediaId),
                title = row.title,
                posterPath = row.posterPath,
                year = row.releaseDate?.take(4)?.toIntOrNull(),
                rating = row.userRating,
                backdropPath = row.backdropPath,
                imdbRating = row.imdbRating,
                genreIds = row.genres?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty(),
                runtimeMinutes = row.runtimeMinutes,
            )
        }
    }

    /**
     * The zone every day boundary here is computed in, read at call time.
     *
     * These values were pinned in the companion object, so a device that changed zone kept
     * computing "today", the month window and the streaks in the zone the process started in —
     * the same defect `WebDates` documents and avoids.
     */
    private fun zone(): ZoneId = ZoneId.systemDefault()

    /**
     * The avatar a cloud document may show on the recipient's device, in the web's own
     * forms: a picked picture as a data URI (the same value the account tab mirrors
     * into the header store), an ImgBB-style https portrait as itself — the owner
     * published this link knowing their portrait is on it — and a TMDB path as a path.
     * Local schemes never travel: they name the owner's device, not an image.
     */
    private fun sanitizedCloudAvatar(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        return when {
            value.isEmpty() -> null
            value.startsWith("data:image/") -> value.takeIf { it.length <= MAX_CLOUD_AVATAR_CHARS }
            value.startsWith("https://") -> value
            else -> sanitizedShareImage(value)
        }
    }

    /**
     * The avatar frozen into a snapshot link. A picked picture lives in a local file
     * (Coil fetches `file://` only on the owner's device), so it is downsized to a
     * bounded JPEG data URI the recipient decodes locally; anything already portable
     * (a path, an https portrait, a small data URI) passes through to the codec, which
     * keeps the final word on what may travel. Every failure degrades to no picture —
     * the card then keeps the owner's initial, never a broken link.
     */
    private suspend fun snapshotAvatar(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        val bytes = when {
            value.isEmpty() -> null
            value.startsWith("file://") -> runCatching {
                java.io.File(android.net.Uri.parse(value).path.orEmpty()).readBytes()
            }.getOrNull()
            value.startsWith("data:image/") -> runCatching {
                android.util.Base64.decode(value.substringAfter(","), android.util.Base64.DEFAULT)
            }.getOrNull()
            else -> return value
        }
        val usable = bytes?.takeIf { it.isNotEmpty() && it.size <= MAX_AVATAR_SOURCE_BYTES }
        return if (usable == null) {
            null
        } else {
            withContext(Dispatchers.IO) { downscaledAvatarDataUri(usable) }
        }
    }

    /** Downsizing to a link-sized JPEG; null when the bytes are not a decodable picture. */
    private fun downscaledAvatarDataUri(bytes: ByteArray): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > AVATAR_MAX_DIMENSION ||
            bounds.outHeight / sample > AVATAR_MAX_DIMENSION
        ) {
            sample *= 2
        }
        val bitmap = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        val out = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, AVATAR_JPEG_QUALITY, out)
        bitmap.recycle()
        "data:image/jpeg;base64," + android.util.Base64.encodeToString(
            out.toByteArray(),
            android.util.Base64.NO_WRAP,
        )
    }.getOrNull()?.takeIf { it.length <= MAX_SNAPSHOT_AVATAR_CHARS }

    /** What the three personal stores merge into: the two shelves plus both lookup maps. */
    private data class PersonalItemsResult(
        val likedItems: List<SharedContentItem>,
        val ratedItems: List<SharedContentItem>,
        val ratings: Map<String, Double>,
        val reviews: Map<String, String>,
        val likedKeys: Set<String>,
    )

    private companion object {
        /** The web's `old_school` criterion: released before 1990. */
        const val CLASSIC_MOVIE_BEFORE = "1990-01-01"

        /** How many titles of each shelf a shared profile puts on screen. */
        const val MAX_SHARED_LIKED_ITEMS = 18
        const val MAX_SHARED_RATED_ITEMS = 12
        const val MAX_SHARED_WATCHLIST_ITEMS = 12
        const val MAX_SHARED_LIST_ITEMS = 12

        /** Picked pictures are capped at 2MB on the way in; a data URI past this is not one. */
        const val MAX_CLOUD_AVATAR_CHARS = 3_000_000

        /** Snapshot avatars freeze at this size — a portrait, not a photograph. */
        const val AVATAR_MAX_DIMENSION = 256
        const val AVATAR_JPEG_QUALITY = 72
        const val MAX_AVATAR_SOURCE_BYTES = 3 * 1024 * 1024
        const val MAX_GENRES = 6
        const val MAX_PEOPLE = 6
        const val HIGHLIGHTS = 10
        const val TOP_BILLED = 5
        const val TV = "tv"
        const val DIRECTING = "Directing"
        const val DIRECTOR = "Director"
        const val SEPARATOR = "|"
        const val KEY_PROFILE = "_profile"
        const val KEY_TABS = "customTabs"
        const val KEY_TAB_ITEMS = "customTabItems_"
        const val KEY_LIST_POSTER = "listPoster_"
        const val KEY_LIST_SECONDARY_POSTER = "listSecondaryPoster_"
    }
}
