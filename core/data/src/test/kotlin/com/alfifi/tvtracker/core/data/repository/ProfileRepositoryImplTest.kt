package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.CachedDetailsPayload
import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.data.webimport.WebBackupWriter
import com.alfifi.tvtracker.core.data.webimport.WebItemRow
import com.alfifi.tvtracker.core.data.webimport.WebListRow
import com.alfifi.tvtracker.core.data.webimport.WebTitleRow
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.DetailCacheDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeTasteProjection
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.LibraryShowRow
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.database.dao.PersonalTitleRow
import com.alfifi.tvtracker.core.database.dao.ProfileCounts
import com.alfifi.tvtracker.core.database.dao.RecommendationSignalRow
import com.alfifi.tvtracker.core.database.dao.SpineCompletionRow
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.dao.WatchedFollowRow
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.DetailCacheEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.NotificationFollowEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.BackupReceipt
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.PublicProfileDocument
import com.alfifi.tvtracker.core.domain.model.RestoreReceipt
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.SessionStorage
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import com.alfifi.tvtracker.core.network.model.TmdbCastDto
import com.alfifi.tvtracker.core.network.model.TmdbCreditsDto
import com.alfifi.tvtracker.core.network.model.TmdbCrewDto
import com.alfifi.tvtracker.core.network.model.TmdbDetailsResponse
import com.alfifi.tvtracker.core.network.model.TmdbEpisodeDto
import com.alfifi.tvtracker.core.network.model.TmdbImageDto
import com.alfifi.tvtracker.core.network.model.TmdbImagesDto
import com.alfifi.tvtracker.core.network.model.TmdbSeasonResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

class ProfileRepositoryImplTest {

    private val userMediaDao = ProfileUserMediaDao()
    private val episodeDao = ProfileEpisodeDao()
    private val customListDao = ProfileCustomListDao()
    private val favoritePersonDao = ProfileFavoritePersonDao()
    private val subscriptionDao = ProfileSubscriptionDao()
    private val badgeDao = ProfileBadgeDao()
    private val detailCacheDao = ProfileDetailCacheDao()
    private val headerStore = ProfileHeaderStoreStub()
    private val sessionStore = ProfileSessionStub()
    private val cloudBackup = ProfileCloudBackup()

    private val webImport = RecordingWebImport()

    private val repository = ProfileRepositoryImpl(
        userMediaDao = userMediaDao,
        episodeDao = episodeDao,
        customListDao = customListDao,
        favoritePersonDao = favoritePersonDao,
        subscriptionDao = subscriptionDao,
        badgeDao = badgeDao,
        detailCacheDao = detailCacheDao,
        profileStore = headerStore,
        sessions = sessionStore,
        cloudBackup = cloudBackup,
        webImport = webImport,
        json = Json { ignoreUnknownKeys = true },
        appPreferences = object : com.alfifi.tvtracker.core.common.preference.AppPreferencesSource {
            override val preferences = kotlinx.coroutines.flow.flowOf(
                com.alfifi.tvtracker.core.common.preference.AppPreferences(),
            )
        },
    )

    @Test
    fun `stats aggregate every counter`() = runTest {
        userMediaDao.moviesWatched.value = 3
        userMediaDao.seriesWatched.value = 2
        userMediaDao.rated.value = 4
        userMediaDao.liked.value = 1
        userMediaDao.watchlist.value = 5
        episodeDao.watchedEpisodes.value = 7
        userMediaDao.episodeCount.value = 7
        episodeDao.ratedEpisodes.value = 3
        customListDao.listCount.value = 2

        val stats = repository.observeStats().first()

        assertThat(stats.watched).isEqualTo(5)
        assertThat(stats.movies).isEqualTo(3)
        assertThat(stats.series).isEqualTo(2)
        assertThat(stats.rated).isEqualTo(4)
        assertThat(stats.ratedEpisodes).isEqualTo(3)
        assertThat(stats.watchlist).isEqualTo(5)
        assertThat(stats.liked).isEqualTo(1)
        assertThat(stats.lists).isEqualTo(2)
        assertThat(stats.episodes).isEqualTo(7)
        assertThat(stats.badges).isEqualTo(0)
    }

    @Test
    fun `badge stats map the web projection`() = runTest {
        userMediaDao.moviesWatched.value = 100
        userMediaDao.seriesWatched.value = 4
        userMediaDao.classicMovies.value = 6
        userMediaDao.lowRatings.value = 1
        userMediaDao.perfectRatings.value = 3
        customListDao.maxItemsInList.value = 25
        favoritePersonDao.count.value = 1
        subscriptionDao.count.value = 1
        sessionStore.sessionFlow.value = cloudSession("ammar")

        val stats = repository.observeBadgeStats().first()

        assertThat(stats.moviesWatched).isEqualTo(100)
        assertThat(stats.seriesWatched).isEqualTo(4)
        assertThat(stats.watchedTotal).isEqualTo(104)
        assertThat(stats.classicMoviesCount).isEqualTo(6)
        assertThat(stats.perfectRatings).isEqualTo(3)
        assertThat(stats.hasLowRating).isTrue()
        assertThat(stats.maxItemsInList).isEqualTo(25)
        assertThat(stats.hasFavoritePerson).isTrue()
        assertThat(stats.hasNotificationSub).isTrue()
        assertThat(stats.hasCloud).isTrue()
    }

    @Test
    fun `cloud flag stays false without a username`() = runTest {
        sessionStore.sessionFlow.value = null
        assertThat(repository.observeBadgeStats().first().hasCloud).isFalse()

        sessionStore.sessionFlow.value = cloudSession("   ")
        assertThat(repository.observeBadgeStats().first().hasCloud).isFalse()
    }

    @Test
    fun `checkBadges persists the earned badges with their tier`() = runTest {
        userMediaDao.moviesWatched.value = 10

        val earned = repository.checkBadges()

        assertThat(earned.map { it.id })
            .containsExactly("watch_first_movie", "watch_10_movies").inOrder()
        assertThat(badgeDao.rows.map { it.badgeId })
            .containsExactly("watch_first_movie", "watch_10_movies").inOrder()
        assertThat(badgeDao.rows.map { it.tier }).containsExactly("bronze", "silver").inOrder()
    }

    @Test
    fun `checkBadges is idempotent`() = runTest {
        userMediaDao.moviesWatched.value = 1
        repository.checkBadges()

        assertThat(repository.checkBadges()).isEmpty()
        assertThat(badgeDao.rows).hasSize(1)
    }

    @Test
    fun `checkBadges returns nothing when no criteria are met`() = runTest {
        assertThat(repository.checkBadges()).isEmpty()
        assertThat(badgeDao.rows).isEmpty()
    }

    @Test
    fun `badges stream exposes the ledger`() = runTest {
        badgeDao.rows.add(BadgeEntity(badgeId = "first_list", tier = "bronze", unlockedAt = 10L))
        badgeDao.rows.add(BadgeEntity(badgeId = "cloud_sync", tier = "gold", unlockedAt = 20L))

        val badges = repository.observeBadges().first()

        assertThat(badges.map { it.badgeId }).containsExactly("first_list", "cloud_sync").inOrder()
        assertThat(badges.map { it.unlockedAt }).containsExactly(10L, 20L).inOrder()
        assertThat(badges.first().tier.raw).isEqualTo("bronze")
    }

    @Test
    fun `a signed-in account shares the cloud link for the asked scope`() = runTest {
        cloudBackup.link = "https://shownow.pages.dev/?cloudProfile=ammar&token=t1"

        val prepared = repository.prepareShare("أمّار", ProfileShareScope.NO_LISTS)

        assertThat(prepared.link).isEqualTo("https://shownow.pages.dev/?cloudProfile=ammar&token=t1")
        assertThat(prepared.isCloud).isTrue()
        assertThat(prepared.scope).isEqualTo(ProfileShareScope.NO_LISTS)
        assertThat(cloudBackup.lastScope).isEqualTo(ProfileShareScope.NO_LISTS)
    }

    @Test
    fun `a signed-out account gets the dated snapshot card, marked as not cloud`() = runTest {
        userMediaDao.moviesWatched.value = 2
        badgeDao.rows.add(BadgeEntity(badgeId = "first_list", tier = "bronze", unlockedAt = 1L))

        val prepared = repository.prepareShare("أمّار", ProfileShareScope.FULL)
        val decoded = repository.decodeShareLink(prepared.link)

        assertThat(prepared.isCloud).isFalse()
        assertThat(prepared.link).startsWith("https://shownow.pages.dev/profile?data=")
        assertThat(decoded?.name).isEqualTo("أمّار")
        assertThat(decoded?.points).isEqualTo(15)
        assertThat(decoded?.stats?.watched).isEqualTo(2)
        assertThat(decoded?.badgeIds).containsExactly("first_list")
        assertThat(decoded?.createdAtMillis).isGreaterThan(0L)
    }

    @Test
    fun `a snapshot freezes the avatar and the openable titles`() = runTest {
        headerStore.profileFlow.value = UserProfile(imageUrl = "/me.jpg")
        userMediaDao.allRows.value = listOf(
            trackedRow(mediaId = 603L, userRating = 8.0).copy(
                isLiked = true,
                posterPath = "/f89.jpg",
                releaseDate = "1999-03-31",
            ),
            trackedRow(mediaId = 1396L, mediaType = "tv", userRating = 9.0),
            trackedRow(mediaId = 999L),
        )

        val prepared = repository.prepareShare("أمّار", ProfileShareScope.FULL)
        val decoded = repository.decodeShareLink(prepared.link)

        assertThat(prepared.isCloud).isFalse()
        assertThat(decoded?.imageUrl).isEqualTo("/me.jpg")
        assertThat(decoded?.highlights?.map { it.key })
            .containsExactly("movie:603", "tv:1396")
        assertThat(decoded?.highlights?.first()?.posterPath).isEqualTo("/f89.jpg")
        assertThat(decoded?.highlights?.first()?.year).isEqualTo(1999)
        assertThat(decoded?.highlights?.first()?.rating).isEqualTo(8.0)
    }

    @Test
    fun `a shared cloud document renders counters and its lists`() = runTest {
        cloudBackup.publicDocument = PublicProfileDocument(sharedDocumentPayload(), noLists = false)

        val result = repository.fetchSharedCloudProfile("ammar", "token-1")

        val profile = (result as CloudResult.Success).value
        assertThat(profile.username).isEqualTo("ammar")
        assertThat(profile.ratedCount).isEqualTo(2)
        assertThat(profile.likedCount).isEqualTo(1)
        assertThat(profile.watchlistCount).isEqualTo(1)
        assertThat(profile.listsHidden).isFalse()
        assertThat(profile.lists.map { it.name }).containsExactly("قائمتي")
        assertThat(profile.lists.single().itemCount).isEqualTo(2)
        // The shelves the recipient can open, not just their counters.
        assertThat(profile.imageUrl).isEqualTo("data:image/jpeg;base64,AAAA")
        assertThat(profile.likedItems.map { it.key }).containsExactly("tv:1396")
        // The owner's best score across the stores rides along for the card badge.
        assertThat(profile.likedItems.single().rating).isEqualTo(9.0)
        assertThat(profile.ratedItems.map { it.key }).containsExactly("movie:603")
        assertThat(profile.ratedItems.single().rating).isEqualTo(7.0)
        assertThat(profile.watchlistItems.map { it.key }).containsExactly("movie:603")
        assertThat(profile.lists.single().items.map { it.key })
            .containsExactly("tv:1396", "movie:603")
        val listed = profile.lists.single().items.first()
        assertThat(listed.review).isEqualTo("رائع")
        assertThat(listed.secondaryPosterPath).isEqualTo("/second.jpg")
        assertThat(listed.isLiked).isTrue()
        assertThat(profile.likedItems.single().isLiked).isTrue()
        assertThat(cloudBackup.fetchedUsername).isEqualTo("ammar")
        assertThat(cloudBackup.fetchedToken).isEqualTo("token-1")
    }

    @Test
    fun `a no-lists token hides the lists but keeps the counters`() = runTest {
        cloudBackup.publicDocument = PublicProfileDocument(sharedDocumentPayload(), noLists = true)

        val profile = (repository.fetchSharedCloudProfile("ammar", "token-1") as CloudResult.Success).value

        assertThat(profile.listsHidden).isTrue()
        assertThat(profile.lists).isEmpty()
        assertThat(profile.ratedCount).isGreaterThan(0)
    }

    @Test
    fun `a list token reveals only its list and no wider counters`() = runTest {
        cloudBackup.publicDocument = PublicProfileDocument(
            sharedDocumentPayload(),
            noLists = false,
            listName = "قائمتي",
        )

        val profile = (repository.fetchSharedCloudProfile("ammar", "token-1") as CloudResult.Success).value

        assertThat(profile.lists.map { it.name }).containsExactly("قائمتي")
        assertThat(profile.lists.single().items.map { it.key }).containsExactly("tv:1396", "movie:603")
        assertThat(profile.ratedCount).isEqualTo(0)
        assertThat(profile.likedCount).isEqualTo(0)
        assertThat(profile.likedItems).isEmpty()
        assertThat(profile.ratedItems).isEmpty()
        assertThat(profile.listScoped).isTrue()
        assertThat(profile.lists.single().listId).isEqualTo("shared-list")
    }

    @Test
    fun `a list token whose list is gone fails invalid instead of showing a blank profile`() = runTest {
        cloudBackup.publicDocument = PublicProfileDocument(
            twoListDocumentPayload(),
            noLists = false,
            listName = "قائمة محذوفة",
            listId = "deleted-list",
        )

        val result = repository.fetchSharedCloudProfile("ammar", "token-1")

        assertThat(result).isInstanceOf(CloudResult.Failure::class.java)
    }

    @Test
    fun `importing through a list link applies only that list`() = runTest {
        cloudBackup.publicDocument = PublicProfileDocument(
            twoListDocumentPayload(),
            noLists = false,
            listName = "قائمة ب",
        )

        val report = repository.importSharedCloudList("ammar", "token-1", "قائمة ب")

        assertThat(report).isNotNull()
        assertThat(webImport.payload).contains("customTabItems_shared-b")
        assertThat(webImport.payload).doesNotContain("customTabItems_shared-a")
        assertThat(webImport.payload).doesNotContain("قائمة أ")
    }

    /** A web-shaped backup: two lists, one item each, for the list-cut import. */
    private fun twoListDocumentPayload(): String = WebBackupWriter.write(
        folders = emptyList(),
        lists = listOf(
            WebListRow(
                id = 20L,
                sourceId = "shared-a",
                name = "قائمة أ",
                folderId = null,
                viewMode = "list",
                contentType = "series",
                fieldsConfig = ListFieldsCodec.encode(setOf(ListField.TITLE)),
                sortOrder = 0,
                createdAt = 1_000L,
            ),
            WebListRow(
                id = 21L,
                sourceId = "shared-b",
                name = "قائمة ب",
                folderId = null,
                viewMode = "list",
                contentType = "series",
                fieldsConfig = ListFieldsCodec.encode(setOf(ListField.TITLE)),
                sortOrder = 1,
                createdAt = 2_000L,
            ),
        ),
        items = listOf(
            WebItemRow(
                listId = 20L,
                itemKey = "tv:1396",
                position = 0,
                personalRating = null,
                isLiked = false,
                review = null,
                watchedDate = null,
                reviewed = false,
                customImageSource = null,
                secondaryImageSource = null,
            ),
            WebItemRow(
                listId = 21L,
                itemKey = "movie:603",
                position = 0,
                personalRating = null,
                isLiked = false,
                review = null,
                watchedDate = null,
                reviewed = false,
                customImageSource = null,
                secondaryImageSource = null,
            ),
        ),
    )

    /** A web-shaped backup: one list with a rated+liked item, plus flat title state. */
    private fun sharedDocumentPayload(): String = WebBackupWriter.write(
        folders = emptyList(),
        lists = listOf(
            WebListRow(
                id = 10L,
                sourceId = "shared-list",
                name = "قائمتي",
                folderId = null,
                viewMode = "list",
                contentType = "series",
                fieldsConfig = ListFieldsCodec.encode(
                    setOf(ListField.TITLE, ListField.PERSONAL_RATING),
                ),
                sortOrder = 0,
                createdAt = 2_000L,
            ),
        ),
        items = listOf(
            WebItemRow(
                listId = 10L,
                itemKey = "tv:1396",
                position = 0,
                personalRating = 8.5,
                isLiked = true,
                review = "رائع",
                watchedDate = null,
                reviewed = false,
                customImageSource = null,
                secondaryImageSource = "https://image.tmdb.org/t/p/w500/second.jpg",
            ),
            WebItemRow(
                listId = 10L,
                itemKey = "movie:603",
                position = 1,
                personalRating = null,
                isLiked = false,
                review = null,
                watchedDate = null,
                reviewed = false,
                customImageSource = null,
                secondaryImageSource = null,
            ),
        ),
        titles = sharedTitleRows(),
        raw = mapOf(
            "_profile" to buildJsonObject {
                put("username", JsonPrimitive("ammar"))
                put("profileImage", JsonPrimitive("data:image/jpeg;base64,AAAA"))
            },
        ),
    )

    private fun sharedTitleRows() = listOf(
        WebTitleRow(
            mediaId = 1396L,
            mediaType = "tv",
            userRating = 9.0,
            isLiked = false,
            review = null,
            isWatched = true,
            watchedAt = 1_700_000_000_000L,
        ),
        WebTitleRow(
            mediaId = 603L,
            mediaType = "movie",
            userRating = 7.0,
            isLiked = false,
            review = null,
            isWatched = true,
            watchedAt = 1_700_000_000_000L,
            isInWatchlist = true,
        ),
    )

    @Test
    fun `updateProfile writes through the header store`() = runTest {
        repository.updateProfile(imageUrl = "https://img")

        assertThat(headerStore.saved).containsExactly("https://img")
    }

    @Test
    fun `profile stream follows the header store`() = runTest {
        headerStore.profileFlow.value = UserProfile(imageUrl = "https://i")

        val profile = repository.observeProfile().first()

        assertThat(profile.imageUrl).isEqualTo("https://i")
    }

    @Test
    fun `dashboard splits the current month into movies series and episodes`() = runTest {
        val now = System.currentTimeMillis()
        userMediaDao.allRows.value = listOf(
            trackedRow(mediaId = 1L, mediaType = "movie", watchedAt = now),
            trackedRow(mediaId = 2L, mediaType = "tv", watchedAt = now),
        )
        episodeDao.watchedRows.value = listOf(
            EpisodeEntity(
                episodeId = 10L,
                showId = 2L,
                mediaType = "tv",
                season = 1,
                episode = 1,
                title = "Pilot",
                isWatched = true,
                watchedAt = now,
                userRating = null,
            ),
        )

        val dashboard = repository.observeDashboard().first()

        assertThat(dashboard.monthMovies).isEqualTo(1)
        assertThat(dashboard.monthSeries).isEqualTo(1)
        assertThat(dashboard.monthEpisodes).isEqualTo(1)
    }

    @Test
    fun `monthly ratings ignore ratings with no date`() = runTest {
        val now = System.currentTimeMillis()
        userMediaDao.allRows.value = listOf(
            trackedRow(mediaId = 1L, userRating = 8.0, ratedAt = null),
            trackedRow(mediaId = 2L, userRating = 7.0, ratedAt = now),
        )

        val dashboard = repository.observeDashboard().first()

        assertThat(dashboard.monthRated).isEqualTo(1)
    }

    @Test
    fun `dashboard aggregates top people only from tracked titles`() = runTest {
        userMediaDao.allRows.value = listOf(trackedRow(mediaId = 1L))
        detailCacheDao.details = listOf(
            cacheRow(mediaId = 1L, director = "Christopher Nolan", actor = "Leonardo DiCaprio"),
            // Not in user_media: its payload must be skipped without being decoded.
            cacheRow(mediaId = 99L, director = "Untracked Director", actor = "Ghost Actor"),
        )

        val dashboard = repository.observeDashboard().first()

        assertThat(dashboard.topDirectors.map { it.name }).containsExactly("Christopher Nolan")
        assertThat(dashboard.topActors.map { it.name }).containsExactly("Leonardo DiCaprio")
    }

    @Test
    fun `dashboard carries the cached wordmark so the cover shows the title logo`() = runTest {
        userMediaDao.allRows.value = listOf(trackedRow(mediaId = 1L))
        detailCacheDao.details = listOf(
            cacheRow(mediaId = 1L, director = "D", actor = "A", logo = "/wordmark.png"),
            cacheRow(mediaId = 99L, director = "U", actor = "G", logo = "/untracked.png"),
        )

        val dashboard = repository.observeDashboard().first()

        assertThat(dashboard.coverLogos).containsExactly("movie:1", "/wordmark.png")
    }

    @Test
    fun `episode time uses the cached season runtime`() = runTest {
        userMediaDao.allRows.value = listOf(trackedRow(mediaId = 9L, mediaType = "tv"))
        episodeDao.watchedRows.value = listOf(
            EpisodeEntity(
                // The TMDB id the stored season payload carries: the runtime is joined on it.
                episodeId = 901,
                showId = 9L,
                mediaType = "tv",
                season = 1,
                episode = 1,
                title = null,
                isWatched = true,
                watchedAt = 1L,
                userRating = null,
            ),
        )
        // The tracking row has no runtime (web import / bulk completion); the season cache does.
        detailCacheDao.seasons = listOf(seasonCacheRow(showId = 9L, season = 1, runtime = 47))

        val dashboard = repository.observeDashboard().first()

        assertThat(dashboard.watchMinutes).isEqualTo(47L)
    }

    private fun trackedRow(
        mediaId: Long,
        mediaType: String = "movie",
        watchedAt: Long = 1L,
        userRating: Double? = null,
        ratedAt: Long? = null,
    ): UserMediaEntity = UserMediaEntity(
        mediaId = mediaId,
        mediaType = mediaType,
        title = "Title $mediaId",
        posterPath = null,
        backdropPath = null,
        userRating = userRating,
        review = null,
        isLiked = false,
        isInWatchlist = false,
        isWatched = true,
        watchedAt = watchedAt,
        ratedAt = ratedAt,
        createdAt = 0L,
        updatedAt = 0L,
    )

    private fun cacheRow(
        mediaId: Long,
        director: String,
        actor: String,
        mediaType: String = "movie",
        logo: String? = null,
    ): DetailCacheEntity {
        val details = TmdbDetailsResponse(
            id = mediaId,
            images = logo?.let { path ->
                TmdbImagesDto(logos = listOf(TmdbImageDto(filePath = path, language = "en")))
            },
            credits = TmdbCreditsDto(
                cast = listOf(TmdbCastDto(id = mediaId * 10, name = actor, order = 0)),
                crew = listOf(
                    TmdbCrewDto(
                        id = mediaId * 100,
                        name = director,
                        job = "Director",
                        department = "Directing",
                    ),
                ),
            ),
        )
        val payload = CachedDetailsPayload(details = details, fetchedAt = 0L)
        return DetailCacheEntity(
            cacheKey = "details|$mediaType|$mediaId|ar",
            payload = Json.encodeToString(CachedDetailsPayload.serializer(), payload),
            fetchedAt = 0L,
        )
    }

    private fun seasonCacheRow(showId: Long, season: Int, runtime: Int): DetailCacheEntity {
        val payload = TmdbSeasonResponse(
            id = showId,
            seasonNumber = season,
            episodes = listOf(
                TmdbEpisodeDto(
                    id = showId * 100 + season,
                    seasonNumber = season,
                    episodeNumber = 1,
                    runtime = runtime,
                ),
            ),
        )
        return DetailCacheEntity(
            cacheKey = "season|$showId|$season|ar",
            payload = Json.encodeToString(TmdbSeasonResponse.serializer(), payload),
            fetchedAt = 0L,
        )
    }
}

private class ProfileHeaderStoreStub : ProfileHeaderStore {
    val profileFlow = MutableStateFlow(UserProfile())
    override val profile: Flow<UserProfile> = profileFlow
    val saved = mutableListOf<String?>()

    override suspend fun setProfile(imageUrl: String?) {
        saved += imageUrl
    }

    override suspend fun syncCloud(imageUrl: String?) = Unit
}

/** Only the counters under test are wired; everything else is unreachable from the repository. */
private class ProfileUserMediaDao : UserMediaDao {
    override suspend fun watchedOrWatchlistMovieReleases(): List<UserMediaEntity> = emptyList()

    val moviesWatched = MutableStateFlow(0)
    val seriesWatched = MutableStateFlow(0)
    val rated = MutableStateFlow(0)
    val perfectRatings = MutableStateFlow(0)
    val liked = MutableStateFlow(0)
    val watchlist = MutableStateFlow(0)
    val classicMovies = MutableStateFlow(0)
    val lowRatings = MutableStateFlow(0)

    val episodeCount = MutableStateFlow(0)

    val allRows = MutableStateFlow<List<UserMediaEntity>>(emptyList())

    override fun observeWatchedMovieCount(): Flow<Int> = moviesWatched
    override fun observeWatchedSeriesCount(): Flow<Int> = seriesWatched

    // The card reads every counter from one row so they can never disagree.
    override fun observeProfileCounts(): Flow<ProfileCounts> =
        combine(moviesWatched, seriesWatched, rated, liked) { movies, series, ratings, likes ->
            ProfileCounts(
                movies = movies,
                series = series,
                episodes = episodeCount.value,
                rated = ratings,
                liked = likes,
            )
        }

    override fun observeRatedCount(mediaType: String?): Flow<Int> = rated
    override fun observePerfectRatedCount(scale: Double): Flow<Int> = perfectRatings
    override fun observeLikedCount(mediaType: String?): Flow<Int> = liked
    override fun observeWatchlistCount(mediaType: String?): Flow<Int> = watchlist
    override fun observeClassicMovieCount(before: String): Flow<Int> = classicMovies
    override fun observeLowRatingCount(): Flow<Int> = lowRatings

    override suspend fun countWatchedMoviesSince(since: Long): Int = 0

    override fun observeByType(mediaType: String): Flow<List<UserMediaEntity>> = unused()
    override fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>> = unused()
    override fun observeWatchlistAll(): Flow<List<UserMediaEntity>> = unused()
    override fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>> = unused()
    override fun observeWatchedAll(): Flow<List<UserMediaEntity>> = unused()
    override fun observeRated(): Flow<List<UserMediaEntity>> = unused()
    override fun observeLiked(): Flow<List<UserMediaEntity>> = unused()
    override fun observeAllRows(): Flow<List<UserMediaEntity>> = allRows

    override fun observeShowShelf(): Flow<List<LibraryShowRow>> = unused()
    override suspend fun recommendationSignals(): List<RecommendationSignalRow> = unused()
    override suspend fun personalTitles(): List<PersonalTitleRow> = unused()
    override fun observeWatchedCount(mediaType: String?): Flow<Int> = unused()
    override suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity? = unused()
    override fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?> = unused()

    override suspend fun insertNamed(entity: UserMediaEntity): Long {
        upsert(entity)
        return 1L
    }

    override suspend fun updateShowNaming(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        releaseDate: String?,
        runtimeMinutes: Int?,
        lang: String?,
        updatedAt: Long,
        genreIds: String?,
        originCountries: String?,
        originalLanguage: String?,
    ) {
        val current = get(mediaId, mediaType) ?: return
        upsert(
            current.copy(
                title = title,
                posterPath = posterPath ?: current.posterPath,
                backdropPath = backdropPath ?: current.backdropPath,
                releaseDate = releaseDate ?: current.releaseDate,
                runtimeMinutes = runtimeMinutes ?: current.runtimeMinutes,
                lang = lang,
                updatedAt = updatedAt
            )
        )
    }

    override suspend fun upsert(entity: UserMediaEntity) = unused()
    override suspend fun delete(mediaId: Long, mediaType: String) = unused()
    override suspend fun insertReplace(entity: UserMediaEntity) = unused()

    override suspend fun staleForLanguage(language: String, limit: Int): List<UserMediaEntity> =
        unused()

    override suspend fun updateLocalized(
        mediaId: Long,
        mediaType: String,
        title: String,
        posterPath: String?,
        backdropPath: String?,
        language: String,
        releaseDate: String?,
        runtimeMinutes: Int?,
        genreIds: String?,
        originCountries: String?,
        originalLanguage: String?,
    ) = unused()
}

private class ProfileEpisodeDao : EpisodeDao {
    override suspend fun tasteSummary(): List<EpisodeTasteProjection> = emptyList()
    override suspend fun missingArtwork(limit: Int, retryBefore: Long): List<EpisodeEntity> = emptyList()

    val watchedEpisodes = MutableStateFlow(0)
    val ratedEpisodes = MutableStateFlow(0)
    val watchedRows = MutableStateFlow<List<EpisodeEntity>>(emptyList())

    override fun observeWatchedCount(mediaType: String?): Flow<Int> = watchedEpisodes

    override fun observeWatchedShowsCount(): Flow<Int> = watchedRows.map { rows ->
        rows.map { it.showId }.distinct().size
    }

    override fun observeLikedCount(mediaType: String?): Flow<Int> =
        watchedRows.map { rows -> rows.count { it.isLiked } }

    override fun observeForShow(showId: Long, mediaType: String): Flow<List<EpisodeEntity>> = unused()
    override fun observeWatched(): Flow<List<EpisodeEntity>> = watchedRows
    override fun observeRated(): Flow<List<EpisodeEntity>> = unused()
    override fun observeRatedCount(mediaType: String?): Flow<Int> = ratedEpisodes
    override fun observeSealedSpine(mediaType: String?): Flow<List<SpineCompletionRow>> = unused()
    override suspend fun get(showId: Long, mediaType: String, season: Int, episode: Int): EpisodeEntity? = unused()
    override suspend fun allWithUserData(): List<EpisodeEntity> = unused()
    override suspend fun upsertAll(shown: List<EpisodeEntity>) = unused()
    override suspend fun countWatched(showId: Long): Int = unused()

    override suspend fun countWatchedSince(since: Long): Int = 0

    override suspend fun allForShow(showId: Long, mediaType: String): List<EpisodeEntity> = unused()
    override suspend fun watchedFor(showId: Long, mediaType: String): List<EpisodeEntity> = unused()
}

private class ProfileCustomListDao : CustomListDao {

    val listCount = MutableStateFlow(0)
    val maxItemsInList = MutableStateFlow(0)

    override fun observeListCount(): Flow<Int> = listCount
    override fun observeMaxItemsInList(): Flow<Int> = maxItemsInList

    override fun observeLists(): Flow<List<CustomListEntity>> = unused()

    /** The single-row read serves the editors; these fakes are read through the flow. */
    override suspend fun summary(id: Long): CustomListSummary? = null

    override fun observeSummaries(): Flow<List<CustomListSummary>> = unused()
    override fun observeItems(listId: Long): Flow<List<CustomListItemEntity>> = unused()
    override suspend fun itemsOf(listId: Long): List<CustomListItemEntity> = unused()
    override suspend fun get(id: Long): CustomListEntity? = unused()
    override fun observeListIdsFor(itemKey: String): Flow<List<Long>> = unused()
    override suspend fun itemKeysOf(listId: Long): List<String> = unused()
    override suspend fun maxPosition(listId: Long): Int = unused()
    override suspend fun item(listId: Long, itemKey: String): CustomListItemEntity? = unused()
    override suspend fun maxSortOrder(): Int = unused()
    override suspend fun upsertList(entity: CustomListEntity): Long = unused()
    override suspend fun updateListFields(
        id: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        updatedAt: Long,
    ) = unused()
    override suspend fun updateFieldsConfig(id: Long, config: String?, updatedAt: Long) = unused()
    override suspend fun updateDescription(id: Long, description: String?, updatedAt: Long) = unused()
    override suspend fun insertItems(items: List<CustomListItemEntity>) = unused()
    override suspend fun upsertItem(entity: CustomListItemEntity) = unused()
    override suspend fun updatePosition(listId: Long, itemKey: String, position: Int) = unused()
    override suspend fun updateItemRating(listId: Long, itemKey: String, rating: Double?) = unused()
    override suspend fun updateItemImage(listId: Long, itemKey: String, path: String?) = unused()
    override suspend fun deleteList(id: Long) = unused()
    override suspend fun deleteItemsOfList(listId: Long) = unused()
    override suspend fun deleteItem(listId: Long, itemKey: String) = unused()
    override suspend fun maxSortOrderInFolder(folderId: Long): Int = unused()
    override suspend fun updateSortOrder(id: Long, sortOrder: Int) = unused()
    override suspend fun bySourceId(sourceId: String): CustomListEntity? = unused()
    override suspend fun rename(id: Long, name: String, updatedAt: Long) = unused()
    override suspend fun updatePresentation(
        id: Long,
        viewMode: String,
        contentType: String?,
        coverMode: String,
        coverItemKey: String?,
        updatedAt: Long,
    ) = unused()

    override suspend fun moveToFolder(id: Long, folderId: Long?, updatedAt: Long) = unused()
    override suspend fun updateViewConfig(
        id: Long,
        sortMode: String,
        typeFilter: String,
    ) = unused()
    override suspend fun allIdsInFolder(folderId: Long): List<Long> = unused()
    override suspend fun insertItemsIgnoring(items: List<CustomListItemEntity>): List<Long> = unused()
    override suspend fun updateItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    ) = unused()

    override suspend fun updateItemPrimaryImage(
        listId: Long,
        itemKey: String,
        path: String?,
        source: String?,
    ) = error(
        "unused"
    )
    override suspend fun updateItemSecondaryImage(
        listId: Long,
        itemKey: String,
        path: String?,
        source: String?
    ) = error(
        "unused"
    )

    override suspend fun updateItemImages(
        listId: Long,
        itemKey: String,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    ) = unused()

    override suspend fun updateItemSnapshot(
        listId: Long,
        itemKey: String,
        title: String,
        subtitle: String?,
        workTitle: String?,
        imagePath: String?,
        imageKind: String,
        metaJson: String?,
        titleLang: String?,
    ) = unused()

    override suspend fun unenrichedItems(
        listId: Long,
        limit: Int,
        language: String,
    ): List<CustomListItemEntity> = unused()

    override suspend fun undrawnItems(listId: Long, limit: Int): List<CustomListItemEntity> = unused()
    override fun observeUndrawnCount(listId: Long): Flow<Int> = unused()
}

private class ProfileFavoritePersonDao : FavoritePersonDao {

    val count = MutableStateFlow(0)

    override fun observeCount(): Flow<Int> = count

    override fun observeAll(): Flow<List<FavoritePersonEntity>> = unused()
    override fun observe(personId: Long): Flow<FavoritePersonEntity?> = unused()
    override suspend fun all(): List<FavoritePersonEntity> = unused()
    override suspend fun setCheckedWorks(personId: Long, workIds: String) = unused()
    override suspend fun upsert(entity: FavoritePersonEntity) = unused()
    override suspend fun remove(personId: Long) = unused()
}

private class ProfileSubscriptionDao : NotificationFollowDao {

    val count = MutableStateFlow(0)

    override fun observeCount(): Flow<Int> = count

    override fun observeAll(): Flow<List<NotificationFollowEntity>> = unused()
    override suspend fun all(): List<NotificationFollowEntity> = unused()
    override suspend fun get(
        mediaId: Long,
        mediaType: String,
    ): NotificationFollowEntity? = unused()
    override fun observeForMedia(
        mediaId: Long,
        mediaType: String,
    ): Flow<NotificationFollowEntity?> = unused()
    override suspend fun upsert(entity: NotificationFollowEntity) = unused()
    override suspend fun remove(mediaId: Long, mediaType: String) = unused()
    override fun observeWatchedFollows(): Flow<List<WatchedFollowRow>> = unused()
    override suspend fun watchedFollows(): List<WatchedFollowRow> = unused()
}

private class ProfileBadgeDao : BadgeDao {

    val rows = mutableListOf<BadgeEntity>()

    override fun observeAll(): Flow<List<BadgeEntity>> = MutableStateFlow(rows.toList())

    override fun observeCount(): Flow<Int> = MutableStateFlow(rows.size)

    override fun observeIds(): Flow<List<String>> = MutableStateFlow(rows.map { it.badgeId })

    override suspend fun insertAll(badges: List<BadgeEntity>) {
        rows += badges
    }

    override suspend fun upsert(entity: BadgeEntity) {
        rows.removeAll { it.badgeId == entity.badgeId }
        rows += entity
    }

    override suspend fun get(badgeId: String): BadgeEntity? = rows.firstOrNull { it.badgeId == badgeId }
}

private fun unused(): Nothing = error("not used by ProfileRepositoryImpl")

private class ProfileDetailCacheDao : DetailCacheDao {

    var details: List<DetailCacheEntity> = emptyList()
    var seasons: List<DetailCacheEntity> = emptyList()

    override suspend fun get(cacheKey: String): DetailCacheEntity? = null

    override fun observe(cacheKey: String): Flow<DetailCacheEntity?> = MutableStateFlow(null)

    override suspend fun put(entity: DetailCacheEntity) = Unit

    override suspend fun allDetails(): List<DetailCacheEntity> = details

    override suspend fun allSeasons(): List<DetailCacheEntity> = seasons

    override suspend fun delete(cacheKey: String) = Unit

    override suspend fun clear() = Unit
}

/** Cloud sharing stub: signed out by default, so the local card is the default path. */
private class ProfileCloudBackup : CloudBackupRepository {

    var link: String? = null
    var lastScope: ProfileShareScope? = null
    var publicDocument: PublicProfileDocument? = null
    var fetchedUsername: String? = null
    var fetchedToken: String? = null

    override val lastBackupAt: Flow<Long?> = MutableStateFlow<Long?>(null)

    override suspend fun backupNow(): CloudResult<BackupReceipt> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun restore(): CloudResult<RestoreReceipt> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun publishProfileShare(
        scope: ProfileShareScope,
        rotate: Boolean,
    ): CloudResult<String> = run {
        lastScope = scope
        link?.let { CloudResult.Success(it) } ?: CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
    }

    override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun publishListShare(
        listName: String,
        listId: String?,
        rotate: Boolean,
    ): CloudResult<String> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun revokeListShare(listName: String, listId: String?): CloudResult<Unit> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun fetchPublicDocument(
        username: String,
        token: String,
    ): CloudResult<PublicProfileDocument> {
        fetchedUsername = username
        fetchedToken = token
        return publicDocument?.let { CloudResult.Success(it) }
            ?: CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
    }
}

private fun cloudSession(username: String) = CloudSession(
    username = username,
    encryptionKey = "hash",
    syncCode = 42L,
)

private class ProfileSessionStub : SessionStorage {
    val sessionFlow = MutableStateFlow<CloudSession?>(null)
    override val session: Flow<CloudSession?> = sessionFlow
    override val lastBackupAt: Flow<Long?> = MutableStateFlow(null)

    override suspend fun current(): CloudSession? = sessionFlow.value

    override suspend fun save(session: CloudSession) {
        sessionFlow.value = session
    }

    override suspend fun updateProfileImage(imageUrl: String?) = Unit

    override suspend fun updateSyncCode(syncCode: Long) = Unit

    override suspend fun markBackedUp(at: Long) = Unit

    override suspend fun savePendingPayload(documentJson: String?) = Unit

    override suspend fun pendingPayload(): String? = null

    override suspend fun clear() {
        sessionFlow.value = null
    }
}

/** Records the payload the link import hands the engine, without applying it. */
private class RecordingWebImport : WebImportRepository {

    var payload: String? = null

    override suspend fun inspect(payload: String): WebImportPreview? = null

    override suspend fun import(
        payload: String,
        source: WebImportSource,
        mode: WebImportMode,
    ): WebImportReport {
        this.payload = payload
        return WebImportReport(
            source = source,
            foldersCreated = 0,
            listsCreated = 1,
            listsMerged = 0,
            itemsImported = 1,
            itemsSkipped = 0,
            ratingsImported = 0,
            imagesImported = 0,
            imagesFailed = 0,
            pendingEnrichment = 0,
        )
    }
}
