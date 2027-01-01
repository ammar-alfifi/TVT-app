package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.data.mapper.toRatedEpisode
import com.alfifi.tvtracker.core.data.repository.EpisodeArtworkRepair
import com.alfifi.tvtracker.core.data.repository.ProfileHeaderStore
import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.EpisodeTasteProjection
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.LibraryShowRow
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.database.dao.PersonalTitleRow
import com.alfifi.tvtracker.core.database.dao.ProfileCounts
import com.alfifi.tvtracker.core.database.dao.RecommendationSignalRow
import com.alfifi.tvtracker.core.database.dao.SpineCompletionRow
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.dao.WatchedFollowRow
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.NotificationFollowEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeMark
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.ImdbRating
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListHiddenTarget
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListStats
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.model.UserMediaState
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

/**
 * The web-import orchestration layer ([WebImportRepositoryImpl]): one payload in, counted rows out.
 *
 * The contract under test is the one the class documents — idempotent re-import (matched through
 * the web UUIDs), a merge that never deletes local items, per-title state that survives enrichment
 * failures, and a report that counts what was skipped as faithfully as what was written.
 *
 * [WebImageStore] is bound to `android.content.Context`, so it is allocated without its constructor
 * (see [uninitializedImageStore]); the only sources these payloads hand it are `data:` URIs, which
 * every test asserts fail into the report's image counters instead of reaching the network.
 */
@Suppress("LargeClass") // one orchestration under test; its fakes are file-private.
class WebImportRepositoryImplTest {

    private val listDao = ImportListDao()
    private val folderDao = ImportFolderDao()
    private val userMediaDao = ImportUserMediaDao()
    private val episodeDao = ImportEpisodeDao()
    private val personDao = ImportPersonDao()
    private val subscriptionDao = ImportSubscriptionDao()
    private val detailsRepo = ImportDetails()
    private val profileHeader = ImportProfileHeader()
    private val posters = ImportPosters()
    private val smartLists = ImportSmartLists()
    private val transactions = ImportTransactionRunner()

    private val repository = WebImportRepositoryImpl(
        customListDao = listDao,
        listFolderDao = folderDao,
        userMediaDao = userMediaDao,
        episodeDao = episodeDao,
        favoritePersonDao = personDao,
        notificationFollowDao = subscriptionDao,
        detailsRepository = detailsRepo,
        imageStore = uninitializedImageStore(),
        profileHeaderStore = profileHeader,
        customPosters = posters,
        smartLists = smartLists,
        transactionRunner = transactions,
        text = DefaultWebImportText,
    )

    @Test
    fun `inspect counts a multi-list payload and writes nothing`() = runTest {
        val preview = repository.inspect(multiListPayload()) ?: error("payload was rejected")

        assertThat(preview.source).isEqualTo(WebImportSource.BACKUP_FILE)
        assertThat(preview.listNames).containsExactly("المفضلة", "لاحقاً").inOrder()
        assertThat(preview.folderCount).isEqualTo(1)
        // Three valid keys in list A plus one in list B.
        assertThat(preview.itemCount).isEqualTo(4)
        // Only `movie:603` carries a personal record with a rating.
        assertThat(preview.ratingCount).isEqualTo(1)
        // Only `movie:603` has a `listPoster_` value.
        assertThat(preview.imageCount).isEqualTo(1)
        // `like_tv_2288` is a title the details pages knew outside any list.
        assertThat(preview.titleCount).isEqualTo(1)
        assertThat(preview.favoritePeopleCount).isEqualTo(1)
        assertThat(preview.subscriptionCount).isEqualTo(1)
        assertThat(preview.alreadyImportedLists).isEqualTo(0)

        assertThat(transactions.runs).isEqualTo(0)
        assertThat(listDao.upsertListCalls).isEmpty()
        assertThat(listDao.presentationCalls).isEmpty()
        assertThat(listDao.fieldsConfigCalls).isEmpty()
        assertThat(listDao.moveCalls).isEmpty()
        assertThat(listDao.insertedItems).isEmpty()
        assertThat(listDao.personalCalls).isEmpty()
        assertThat(listDao.imageCalls).isEmpty()
        assertThat(listDao.positionCalls).isEmpty()
        assertThat(folderDao.upserted).isEmpty()
        assertThat(userMediaDao.upserted).isEmpty()
        assertThat(episodeDao.upsertBatches).isEmpty()
        assertThat(personDao.upserted).isEmpty()
        assertThat(subscriptionDao.upserted).isEmpty()
        assertThat(posters.setCalls).isEmpty()
        assertThat(posters.clearCalls).isEmpty()
        assertThat(profileHeader.syncCalls).isEmpty()
    }

    @Test
    fun `inspect reports the lists whose source id already exists`() = runTest {
        listDao.seedList(listRow(id = 7, name = "قديمة", sourceId = LIST_A))
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"أ","parentId":null,"viewType":"cards","createdAt":1},{"id":"$LIST_B","type":"list","tabName":"ب","parentId":null,"viewType":"cards","createdAt":2}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""["movie:603"]""")},
                  "customTabItems_$LIST_B": ${quoted("""["movie:550"]""")}
                }
            """.trimIndent()

        val preview = repository.inspect(payload) ?: error("payload was rejected")

        assertThat(preview.alreadyImportedLists).isEqualTo(1)
    }

    @Test
    fun `inspect classifies a lone list as a share link`() = runTest {
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""["movie:603"]""")}
                }
            """.trimIndent()

        val preview = repository.inspect(payload) ?: error("payload was rejected")

        assertThat(preview.source).isEqualTo(WebImportSource.SHARE_LINK)
    }

    @Test
    fun `inspect classifies a payload with a folder as a backup file`() = runTest {
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$FOLDER_ID","type":"folder","tabName":"مجلد","parentId":null,"createdAt":1},{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":"$FOLDER_ID","viewType":"cards","createdAt":2}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""["movie:603"]""")}
                }
            """.trimIndent()

        val preview = repository.inspect(payload) ?: error("payload was rejected")

        assertThat(preview.source).isEqualTo(WebImportSource.BACKUP_FILE)
    }

    @Test
    fun `inspect and import return null for unreadable and for empty payloads`() = runTest {
        assertThat(repository.inspect("hello")).isNull()
        assertThat(repository.import("hello", WebImportSource.SHARE_LINK, WebImportMode.SKIP_EXISTING))
            .isNull()

        val unrelated = """{"theme":"\"dark\""}"""
        assertThat(repository.inspect(unrelated)).isNull()
        assertThat(repository.import(unrelated, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING))
            .isNull()

        assertThat(transactions.runs).isEqualTo(0)
    }

    @Test
    fun `importing the same payload twice merges the list and skips its items`() = runTest {
        val payload =
            """
                {
                  "personalRatingScale": "10",
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""["movie:603","tv:1396"]""")},
                  "personalRating_${LIST_A}_movie:603": ${quoted(
                """{"rating":8,"reviewed":true,"liked":true,"review":"رائع","watchedDate":1700000000000}"""
            )}
                }
            """.trimIndent()

        val first = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")
        assertThat(first.listsCreated).isEqualTo(1)
        assertThat(first.listsMerged).isEqualTo(0)
        assertThat(first.itemsImported).isEqualTo(2)
        assertThat(first.itemsSkipped).isEqualTo(0)
        assertThat(first.ratingsImported).isEqualTo(1)

        val second = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")
        assertThat(second.listsCreated).isEqualTo(0)
        assertThat(second.listsMerged).isEqualTo(1)
        assertThat(second.itemsImported).isEqualTo(0)
        assertThat(second.itemsSkipped).isEqualTo(2)

        // Exactly one copy per item, and the merge went through the update path, not a new row.
        assertThat(listDao.items.value.map { it.itemKey })
            .containsExactly("movie:603", "tv:1396")
        assertThat(listDao.presentationCalls).hasSize(1)
        assertThat(listDao.fieldsConfigCalls).hasSize(1)
        assertThat(listDao.moveCalls).hasSize(1)
        assertThat(listDao.moveCalls.single().folderId).isNull()
    }

    @Test
    fun `a share link imports the list as curated, never the sender wider library`() = runTest {
        // The same payload a backup would restore whole: opened from a stranger's link it
        // lands as the list the sender curated — per-item rating, like and review ride along
        // with the list's own rows — while the sender's wider library state never crosses over.
        val payload =
            """
                {
                  "personalRatingScale": "10",
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""["movie:603","tv:1396"]""")},
                  "personalRating_${LIST_A}_movie:603": ${quoted(
                """{"rating":8,"reviewed":true,"liked":true,"review":"رائع","watchedDate":1700000000000}"""
            )}
                }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.SHARE_LINK, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(report.listsCreated).isEqualTo(1)
        assertThat(report.itemsImported).isEqualTo(2)
        // No title rows and no episode progress: the personal library stays the recipient's.
        assertThat(report.titlesImported).isEqualTo(0)
        assertThat(userMediaDao.upserted).isEmpty()
        val imported = listDao.items.value.single { it.itemKey == "movie:603" }
        // The list's own row keeps what the owner wrote on it.
        assertThat(imported.personalRating).isEqualTo(8.0)
        assertThat(imported.isLiked).isTrue()
        assertThat(imported.review).isEqualTo("رائع")
        // The watched date is library state, not list curation, so it is dropped.
        assertThat(imported.watchedDate).isNull()
    }

    @Test
    fun `a list description travels with the payload and is never overwritten`() = runTest {
        // The web keeps it in `details.summary`; the app's own export writes it at the root and the
        // reader moves it there. Both used to be dropped on the way into the row.
        val tab = "{\"id\":\"$LIST_A\",\"tabName\":\"قائمة\",\"details\":{\"summary\":\"وصف من الملف\"}}"
        val tabs = quoted("[$tab]")
        val items = quoted("""["movie:603"]""")
        val payload = "{\n" +
            "  \"customTabs\": $tabs,\n" +
            "  \"customTabItems_$LIST_A\": $items\n" +
            "}"

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(listDao.lists.value.single().description).isEqualTo("وصف من الملف")

        // A merge fills a missing description but never replaces the one the user wrote here.
        listDao.lists.value = listDao.lists.value.map { it.copy(description = "وصف محلي") }
        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(listDao.lists.value.single().description).isEqualTo("وصف محلي")
    }

    @Test
    fun `replace mode re-applies an existing item's personal state while skip leaves it alone`() =
        runTest {
            listDao.seedList(listRow(id = 7, name = "قائمة", sourceId = LIST_A))
            listDao.seedItem(itemRow(listId = 7, itemKey = "movie:603", position = 0))
            val payload =
                """
                    {
                      "personalRatingScale": "10",
                      "customTabs": ${quoted(
                    """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
                )},
                      "customTabItems_$LIST_A": ${quoted("""["movie:603"]""")},
                      "personalRating_${LIST_A}_movie:603": ${quoted(
                    """{"rating":4,"reviewed":true,"liked":true,"review":"رائع","watchedDate":1700000000000}"""
                )}
                    }
                """.trimIndent()

            val skipped = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
                ?: error("payload was rejected")
            assertThat(skipped.itemsSkipped).isEqualTo(1)
            assertThat(skipped.ratingsImported).isEqualTo(0)
            assertThat(listDao.personalCalls).isEmpty()

            val replaced = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.REPLACE_EXISTING)
                ?: error("payload was rejected")
            assertThat(replaced.itemsSkipped).isEqualTo(1)
            assertThat(replaced.itemsImported).isEqualTo(0)
            assertThat(replaced.ratingsImported).isEqualTo(1)
            assertThat(listDao.personalCalls).containsExactly(
                ImportListDao.PersonalCall(
                    listId = 7,
                    itemKey = "movie:603",
                    rating = 4.0,
                    isLiked = true,
                    review = "رائع",
                    watchedDate = 1_700_000_000_000L,
                    reviewed = true,
                ),
            )
        }

    @Test
    fun `folders are created parents-first and an existing folder is reused`() = runTest {
        folderDao.seed(
            ListFolderEntity(
                id = 42,
                name = "جذر",
                parentId = null,
                sortOrder = 0,
                sourceId = FOLDER_ID,
                createdAt = 1L,
                updatedAt = 1L,
            ),
        )
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$FOLDER_ID","type":"folder","tabName":"جذر","parentId":null,"createdAt":1700000000000},{"id":"$FOLDER_CHILD","type":"folder","tabName":"طفل","parentId":"$FOLDER_ID","createdAt":1700000001000},{"id":"$FOLDER_GRANDCHILD","type":"folder","tabName":"حفيد","parentId":"$FOLDER_CHILD","createdAt":1700000002000}]"""
            )}
                }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        // The seeded root is reused and never rewritten.
        assertThat(report.foldersCreated).isEqualTo(2)
        assertThat(folderDao.upserted.map { it.sourceId })
            .containsExactly(FOLDER_CHILD, FOLDER_GRANDCHILD).inOrder()
        // Parents-first: the child points at the reused root, the grandchild at the fresh child.
        assertThat(folderDao.upserted[0].parentId).isEqualTo(42L)
        assertThat(folderDao.upserted[1].parentId).isEqualTo(folderDao.upserted[0].id)
        assertThat(folderDao.upserted[0].name).isEqualTo("طفل")
        assertThat(folderDao.upserted[0].createdAt).isEqualTo(1_700_000_001_000L)
    }

    @Test
    fun `the web item order wins and local-only items stay after it`() = runTest {
        listDao.seedList(listRow(id = 7, name = "قائمة", sourceId = LIST_A))
        listDao.seedItem(itemRow(listId = 7, itemKey = "person:1", position = 0, itemType = "person"))
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""["movie:603","tv:1396"]""")}
                }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(report.itemsImported).isEqualTo(2)
        // `person:1` is local-only: the payload never mentions it, so it is neither imported nor skipped.
        assertThat(report.itemsSkipped).isEqualTo(0)
        // The order is written as one batch (ج3), so it is read back from the rows themselves.
        assertThat(listDao.items.value.sortedBy { it.position }.map { it.itemKey to it.position })
            .containsExactly(
                "movie:603" to 0,
                "tv:1396" to 1,
                "person:1" to 2,
            ).inOrder()
        assertThat(listDao.positionCalls).isEmpty()
    }

    @Test
    fun `a new title row keeps its item key and an existing row keeps its own snapshot`() = runTest {
        val start = System.currentTimeMillis()
        userMediaDao.seed(
            UserMediaEntity(
                mediaId = 550,
                mediaType = "movie",
                title = "Fight Club",
                posterPath = "/p.jpg",
                backdropPath = "/b.jpg",
                userRating = 7.0,
                review = "قديم",
                isLiked = false,
                isInWatchlist = true,
                isWatched = true,
                watchedAt = 1_234L,
                releaseDate = "1999-10-15",
                imdbRating = 8.8,
                ratingSource = "imdb",
                ratedAt = 999L,
                genres = "18",
                runtimeMinutes = 139,
                createdAt = 5L,
                updatedAt = 5L,
            ),
        )
        val payload =
            """
            {
              "personalRatingScale": "10",
              "rating_603": "8",
              "review_603": "فكرة",
              "watched_603": "true",
              "watch_date_603": "2025-08-13",
              "like_550": "true"
            }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(report.titlesImported).isEqualTo(2)
        // No details fetch is wired, so both rows stay on their item key / own title.
        assertThat(report.titlesEnriched).isEqualTo(0)
        assertThat(report.titlesUnresolved).isEqualTo(2)

        val fresh = userMediaDao.rows.value.first { it.mediaId == 603L }
        // The item key is the explicit "needs enrichment" marker.
        assertThat(fresh.title).isEqualTo("movie:603")
        assertThat(fresh.userRating).isEqualTo(8.0)
        assertThat(fresh.review).isEqualTo("فكرة")
        assertThat(fresh.isWatched).isTrue()
        assertThat(fresh.watchedAt).isEqualTo(WebDates.parseDay("2025-08-13"))
        assertThat(fresh.createdAt).isAtLeast(start)
        assertThat(fresh.createdAt).isAtMost(System.currentTimeMillis())

        val merged = userMediaDao.rows.value.first { it.mediaId == 550L }
        // The import must not strip a watchlist entry or snapshot the app already had.
        assertThat(merged.title).isEqualTo("Fight Club")
        assertThat(merged.isInWatchlist).isTrue()
        assertThat(merged.userRating).isEqualTo(7.0)
        assertThat(merged.isWatched).isTrue()
        assertThat(merged.watchedAt).isEqualTo(1_234L)
        // A payload without the app-owned block keeps the local rating date.
        assertThat(merged.ratedAt).isEqualTo(999L)
        assertThat(merged.posterPath).isEqualTo("/p.jpg")
        assertThat(merged.createdAt).isEqualTo(5L)
        // The payload's like is OR-merged into the row.
        assertThat(merged.isLiked).isTrue()
    }

    @Test
    fun `the app-owned title rating date block restores the score date`() = runTest {
        val payload = buildJsonObject {
            put("personalRatingScale", "10")
            put("rating_tv_1396", "8")
            put("titleRatingDates", """{"tv:1396":1700000001000}""")
        }.toString()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        val row = userMediaDao.rows.value.single { it.mediaId == 1396L && it.mediaType == "tv" }
        assertThat(row.userRating).isEqualTo(8.0)
        assertThat(row.ratedAt).isEqualTo(1_700_000_001_000L)
    }

    @Test
    fun `a malformed title rating date block leaves the rating undated`() = runTest {
        val payload = buildJsonObject {
            put("personalRatingScale", "10")
            put("rating_603", "8")
            put("titleRatingDates", "not-json")
        }.toString()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        val row = userMediaDao.rows.value.single { it.mediaId == 603L && it.mediaType == "movie" }
        assertThat(row.userRating).isEqualTo(8.0)
        assertThat(row.ratedAt).isNull()
    }

    @Test
    fun `a failed details fetch leaves the imported title row intact`() = runTest {
        detailsRepo.onRefresh = { _, _ -> throw IllegalStateException("network down") }
        val payload =
            """
            {
              "personalRatingScale": "10",
              "rating_603": "8"
            }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(report.titlesImported).isEqualTo(1)
        assertThat(report.titlesEnriched).isEqualTo(0)
        assertThat(report.titlesUnresolved).isEqualTo(1)
        assertThat(detailsRepo.refreshCalls).containsExactly("movie" to 603L)
        val row = userMediaDao.rows.value.single()
        assertThat(row.mediaId).isEqualTo(603L)
        assertThat(row.title).isEqualTo("movie:603")
        assertThat(row.userRating).isEqualTo(8.0)
    }

    @Test
    fun `enrichment folds fetched details into the imported title row`() = runTest {
        detailsRepo.onRefresh = { _, _ ->
            details(
                title = "Breaking Bad",
                posterPath = "/poster.jpg",
                releaseDate = "2008-01-20",
                runtime = 47,
                genres = listOf(Genre(18, "دراما"), Genre(80, "جريمة")),
                imdbRating = ImdbRating(rating = 9.5, votes = 2_692_312, source = "imdb"),
            )
        }
        val payload =
            """
            {
              "personalRatingScale": "10",
              "rating_tv_1396": "8"
            }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(report.titlesEnriched).isEqualTo(1)
        assertThat(report.titlesUnresolved).isEqualTo(0)
        val row = userMediaDao.rows.value.single()
        assertThat(row.title).isEqualTo("Breaking Bad")
        assertThat(row.posterPath).isEqualTo("/poster.jpg")
        assertThat(row.releaseDate).isEqualTo("2008-01-20")
        assertThat(row.runtimeMinutes).isEqualTo(47)
        assertThat(row.genres).isEqualTo("18,80")
        assertThat(row.imdbRating).isEqualTo(9.5)
        assertThat(row.ratingSource).isEqualTo("imdb")
        // The user's own decision is not an enrichment field.
        assertThat(row.userRating).isEqualTo(8.0)
    }

    @Test
    fun `episode records become rows that stay unwatched without a watched date`() = runTest {
        val payload = buildJsonObject {
            put("personalRatingScale", "10")
            put("customTabs", """[{"id":"$LIST_A","type":"list","tabName":"قائمة"}]""")
            put("customTabItems_$LIST_A", """["tv:1396:s1:e2","tv:1396:s1:e3"]""")
            // The episode's own records (unscoped), not a list row's personal state.
            put("personalRating_tv:1396:s1:e2", """{"rating":8,"liked":true,"review":"رائع"}""")
            put("personalRating_tv:1396:s1:e3", """{"rating":7,"watchedDate":1700000000000}""")
        }.toString()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        // A rating decision without a watched date is not a viewing decision.
        assertThat(episodeDao.rows.value).containsExactly(
            EpisodeEntity(
                episodeId = null,
                showId = 1396,
                mediaType = "tv",
                season = 1,
                episode = 2,
                title = null,
                isWatched = false,
                watchedAt = null,
                userRating = 8.0,
                isLiked = true,
                review = "رائع",
                seasonTotal = null,
            ),
            EpisodeEntity(
                episodeId = null,
                showId = 1396,
                mediaType = "tv",
                season = 1,
                episode = 3,
                title = null,
                isWatched = true,
                watchedAt = 1_700_000_000_000L,
                userRating = 7.0,
                isLiked = false,
                review = null,
                seasonTotal = null,
            ),
        )
        // The season lookup that would name the rows is tolerated when it fails.
        assertThat(detailsRepo.seasonCalls).containsExactly(1396L to 1)
    }

    @Test
    fun `restored episodes keep the tmdb id so watch hours can read their runtime`() = runTest {
        detailsRepo.onSeason = { _, season -> seasonDetails(season) }
        val payload = buildJsonObject {
            put("personalRatingScale", "10")
            put(
                "episodeProgress",
                """{"tv:1396":[{"s":1,"e":2,"w":true,"at":1700000000000}]}""",
            )
        }.toString()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        val row = episodeDao.get(1396L, "tv", 1, 2)
        assertThat(row?.episodeId).isEqualTo(10_002L)
        assertThat(row?.title).isEqualTo("الحلقة 2")
    }

    @Test
    fun `a score given inside a list never becomes the episode's own rating`() = runTest {
        val payload = buildJsonObject {
            put("personalRatingScale", "10")
            put("customTabs", """[{"id":"$LIST_A","type":"list","tabName":"قائمة"}]""")
            put("customTabItems_$LIST_A", """["tv:1396:s1:e2"]""")
            put(
                "personalRating_${LIST_A}_tv:1396:s1:e2",
                """{"rating":9,"liked":true,"review":"رائعة"}""",
            )
        }.toString()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        // The list row keeps the score that was given inside it…
        val row = listDao.insertedItems.single { it.itemKey == "tv:1396:s1:e2" }
        assertThat(row.personalRating).isEqualTo(9.0)
        assertThat(row.isLiked).isTrue()
        assertThat(row.review).isEqualTo("رائعة")
        // …and the episode itself stays unrated, so neither the series page nor «تقييماتي» picks
        // a list's score up as the episode's own.
        assertThat(episodeDao.rows.value).isEmpty()
    }

    @Test
    fun `episode progress restores watched rows with their date`() = runTest {
        val progress = """{"tv:1396":[{"s":2,"e":5,"w":true,"at":1700000000000,"st":10}]}"""
        val payload = buildJsonObject {
            put("personalRatingScale", "10")
            put("episodeProgress", progress)
        }.toString()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        val row = episodeDao.rows.value.single()
        assertThat(row.showId).isEqualTo(1396)
        assertThat(row.mediaType).isEqualTo("tv")
        assertThat(row.season).isEqualTo(2)
        assertThat(row.episode).isEqualTo(5)
        assertThat(row.isWatched).isTrue()
        assertThat(row.watchedAt).isEqualTo(1_700_000_000_000L)
        assertThat(row.seasonTotal).isEqualTo(10)
    }

    @Test
    fun `episode progress carries the episode's own rating and review`() = runTest {
        val progress = """{"tv:1396":[{"s":1,"e":2,"r":8.5,"ra":1700000001000,"l":true,"rv":"جيدة"}]}"""
        val payload = buildJsonObject {
            put("personalRatingScale", "10")
            put("episodeProgress", progress)
        }.toString()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        val row = episodeDao.rows.value.single()
        assertThat(row.isWatched).isFalse()
        assertThat(row.userRating).isEqualTo(8.5)
        assertThat(row.ratedAt).isEqualTo(1_700_000_001_000L)
        assertThat(row.isLiked).isTrue()
        assertThat(row.review).isEqualTo("جيدة")
    }

    @Test
    fun `a completed series keeps the personal state its own episodes arrived with`() = runTest {
        val payload = buildJsonObject {
            put("personalRatingScale", "10")
            put("customTabs", """[{"id":"$LIST_A","type":"list","tabName":"قائمة"}]""")
            put("customTabItems_$LIST_A", """["tv:1396"]""")
            put("personalRating_tv:1396", """{"watchedDate":1700000000000}""")
            put(
                "personalRating_tv:1396:s1:e2",
                """{"rating":9,"liked":true,"review":"رائعة"}""",
            )
        }.toString()
        detailsRepo.onRefresh = { _, _ ->
            details(
                title = "Breaking Bad",
                posterPath = "/poster.jpg",
                releaseDate = "2008-01-20",
                runtime = 47,
                genres = emptyList(),
                imdbRating = null,
                seasons = listOf(
                    SeasonSummary(
                        seasonNumber = 1,
                        name = null,
                        overview = null,
                        posterPath = null,
                        airDate = null,
                        episodeCount = 3,
                    ),
                ),
            )
        }

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        // Completion expands the season to every episode…
        val rows = episodeDao.rows.value.filter { it.season == 1 }.sortedBy { it.episode }
        assertThat(rows.map { it.episode }).containsExactly(1, 2, 3).inOrder()
        assertThat(rows.all { it.isWatched }).isTrue()
        assertThat(rows.all { it.watchedAt == 1_700_000_000_000L }).isTrue()
        // …without rebuilding the one the payload had already written: extending the show to
        // "watched" must not delete a rating, a like or a review the user recorded per episode.
        val rated = rows.single { it.episode == 2 }
        assertThat(rated.userRating).isEqualTo(9.0)
        assertThat(rated.isLiked).isTrue()
        assertThat(rated.review).isEqualTo("رائعة")
    }

    @Test
    fun `subscriptions keep the web timestamp and start from a neutral baseline`() = runTest {
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""[]""")},
                  "notification_subscriptions": ${quoted(
                """{"tv_76479":{"id":"76479","name":"الرفاق","type":"tv","poster_path":"/x.jpg","last_known_season":5,"last_known_episode":"S5E8","subscribed_at":"2025-08-13T10:30:00Z","notify_new_season":false,"notify_new_episodes":true}}"""
            )}
                }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(report.subscriptionsImported).isEqualTo(1)
        val subscription = subscriptionDao.upserted.single()
        assertThat(subscription.mediaId).isEqualTo(76_479L)
        assertThat(subscription.mediaType).isEqualTo("tv")
        assertThat(subscription.title).isEqualTo("الرفاق")
        assertThat(subscription.posterPath).isEqualTo("/x.jpg")
        assertThat(subscription.createdAt).isEqualTo(WebDates.parseInstant("2025-08-13T10:30:00Z"))
        assertThat(subscription.notifyEpisodes).isTrue()
        assertThat(subscription.notifyPremieres).isFalse()
        assertThat(subscription.notifyUpcoming).isTrue()
        // A backup carries history, not a verified release baseline.
        assertThat(subscription.primed).isFalse()
    }

    @Test
    fun `a list image that cannot be stored counts as a failure without touching the item`() = runTest {
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""["movie:603"]""")},
                  "listPoster_${LIST_A}_movie:603": "data:image/png;base64,AA"
                }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(report.imagesFailed).isEqualTo(1)
        assertThat(report.imagesImported).isEqualTo(0)
        // The item itself still lands; only the artwork update is held back.
        assertThat(report.itemsImported).isEqualTo(1)
        assertThat(listDao.imageCalls).isEmpty()
    }

    @Test
    fun `title poster keys are applied, cleared or ignored`() = runTest {
        val posterUrl = "https://image.tmdb.org/t/p/w500/x.jpg"
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
            )},
                  "moviePoster_603": "",
                  "seriesPoster_1396": "$posterUrl",
                  "moviePoster_abc": "data:image/png;base64,AA",
                  "moviePoster_603x": "data:image/png;base64,AA",
                  "seriesPoster_": "data:image/png;base64,AA"
                }
            """.trimIndent()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        // A blank value is the web's clear tombstone; a URL travels verbatim.
        assertThat(posters.clearCalls).containsExactly("movie" to 603L)
        assertThat(posters.setCalls).containsExactly(ImportPosters.SetCall("tv", 1396L, posterUrl))
        // The malformed keys contributed nothing (one clear + one set is all there is).
        assertThat(listDao.imageCalls).isEmpty()
    }

    @Test
    fun `the cloud profile image is mirrored to the header store`() = runTest {
        val payload =
            """
                {
                  "customTabs": ${quoted(
                """[{"id":"$LIST_A","type":"list","tabName":"قائمة","parentId":null,"viewType":"cards","createdAt":1}]"""
            )},
                  "customTabItems_$LIST_A": ${quoted("""[]""")},
                  "_profile": {"username":"u","profileImage":"data:image/png;base64,AA","updatedAt":"2025-08-13T10:30:00Z"}
                }
            """.trimIndent()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(profileHeader.syncCalls).containsExactly("data:image/png;base64,AA")
    }

    @Test
    fun `a profile-only payload restores the avatar`() = runTest {
        val payload = """{"_profile":{"username":"u","profileImage":"data:image/png;base64,AA"}}"""

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)

        assertThat(report).isNotNull()
        assertThat(profileHeader.syncCalls).containsExactly("data:image/png;base64,AA")
    }

    @Test
    fun `a blank cloud avatar clears the local header`() = runTest {
        val tab = buildJsonObject {
            put("id", LIST_A)
            put("type", "list")
            put("tabName", "قائمة")
            put("viewType", "cards")
            put("createdAt", 1)
        }
        val payload = buildJsonObject {
            put("customTabs", buildJsonArray { add(tab) }.toString())
            put("customTabItems_$LIST_A", "[]")
            put(
                "_profile",
                buildJsonObject {
                    put("username", "u")
                    put("profileImage", "")
                },
            )
        }.toString()

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(profileHeader.syncCalls).containsExactly(null)
    }

    @Test
    fun `an unreadable customTabs value becomes a report warning`() = runTest {
        val payload =
            """
            {
              "personalRatingScale": "10",
              "customTabs": ${quoted("not-json")},
              "rating_tv_1396": "8"
            }
            """.trimIndent()

        val report = repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)
            ?: error("payload was rejected")

        assertThat(report.warnings).contains("تعذّرت قراءة إحدى القوائم.")
        // The unreadable list is gone but everything else still imports.
        assertThat(report.listsCreated).isEqualTo(0)
        assertThat(report.titlesImported).isEqualTo(1)
    }

    private fun quoted(value: String): String = "\"" + value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n") + "\""

    private fun listRow(id: Long, name: String, sourceId: String) = CustomListEntity(
        id = id,
        name = name,
        description = null,
        coverUrl = null,
        createdAt = 1L,
        sortOrder = 0,
        sourceId = sourceId,
    )

    private fun itemRow(listId: Long, itemKey: String, position: Int, itemType: String = "movie") =
        CustomListItemEntity(
            listId = listId,
            itemKey = itemKey,
            itemType = itemType,
            position = position,
            title = itemKey,
            imageKind = "POSTER",
            addedAt = 1L,
        )

    private fun details(
        title: String,
        posterPath: String?,
        releaseDate: String?,
        runtime: Int?,
        genres: List<Genre>,
        imdbRating: ImdbRating?,
        seasons: List<SeasonSummary> = emptyList(),
    ) = MediaDetails(
        mediaId = 1396,
        mediaType = "tv",
        title = title,
        originalTitle = null,
        tagline = null,
        overview = null,
        posterPath = posterPath,
        backdropPath = null,
        releaseDate = releaseDate,
        runtime = runtime,
        status = null,
        homepage = null,
        genres = genres,
        externalIds = null,
        imdbRating = imdbRating,
        numberOfSeasons = null,
        numberOfEpisodes = null,
        seasons = seasons,
        cast = emptyList(),
        crew = emptyList(),
        videos = emptyList(),
        images = emptyList(),
        recommendations = emptyList(),
        providers = emptyList(),
        networks = emptyList(),
        isAdult = false,
        fetchedAt = 1L,
    )

    /**
     * The end-to-end display contract, on the synthetic backup fixture
     * (`webimport/synthetic-backup.json`, three rated episodes): after import, every rated episode
     * must know the series it belongs to, its own name, and its own still. Before [enrichShows] and
     * the still backfill, all four were missing and the ratings screen drew a bare «مسلسل» card per
     * episode.
     */
    @Test
    fun `a synthetic backup restores every rated episode with its series, name and still`() = runTest {
        detailsRepo.onRefresh = { mediaType, mediaId -> showDetails(mediaId, mediaType) }
        detailsRepo.onSeason = { _, season -> seasonDetails(season) }

        val report = repository.import(
            syntheticBackup(),
            WebImportSource.BACKUP_FILE,
            WebImportMode.SKIP_EXISTING,
        ) ?: error("the synthetic backup was rejected")
        assertThat(report.itemsImported).isGreaterThan(0)

        val shows = userMediaDao.rows.value.associate { user ->
            (user.mediaId to user.mediaType) to LibraryShowRow(
                mediaId = user.mediaId,
                mediaType = user.mediaType,
                title = user.title,
                posterPath = user.posterPath,
                backdropPath = user.backdropPath,
                isWatched = user.isWatched,
                watchedAt = user.watchedAt,
            )
        }
        val rated = episodeDao.rows.value.filter { it.userRating != null }
        assertThat(rated).hasSize(3)

        val displayed = rated.map { it.toRatedEpisode(shows[it.showId to it.mediaType]) }
        assertThat(displayed.filter { it.showTitle.isBlank() }).isEmpty()
        assertThat(displayed.filter { it.posterPath.isNullOrBlank() }).isEmpty()
        assertThat(displayed.filter { it.episodeTitle.isNullOrBlank() }).isEmpty()
        assertThat(displayed.filter { it.stillPath.isNullOrBlank() }).isEmpty()
    }

    /**
     * The state the defective import left behind: an episode scored inside a list, with no record
     * for the series at all. The row that names the series is created from the details API, and it
     * carries no decision — the series must not surface in the watchlist or the ratings.
     */
    @Test
    fun `an episode rating with no title record still gets its series named`() = runTest {
        detailsRepo.onRefresh = { mediaType, mediaId -> showDetails(mediaId, mediaType) }
        detailsRepo.onSeason = { _, season -> seasonDetails(season) }

        repository.import(
            episodeOnlyPayload(),
            WebImportSource.BACKUP_FILE,
            WebImportMode.SKIP_EXISTING,
        )

        val show = userMediaDao.rows.value.single { it.mediaId == 1396L && it.mediaType == "tv" }
        assertThat(show.title).isEqualTo("مسلسل 1396")
        assertThat(show.posterPath).isEqualTo("/poster1396.jpg")
        assertThat(show.isWatched || show.isInWatchlist || show.isLiked || show.userRating != null)
            .isFalse()
    }

    /**
     * The state a cut-short import leaves: a rated episode with no name and no still. The repair
     * pass asks the season endpoint once per season and writes both, without touching the mark.
     */
    @Test
    fun `the repair pass names and illustrates an episode a shortened import left bare`() = runTest {
        detailsRepo.onSeason = { _, season -> seasonDetails(season) }
        episodeDao.upsertAll(
            listOf(
                EpisodeEntity(
                    episodeId = null,
                    showId = 1396L,
                    mediaType = "tv",
                    season = 1,
                    episode = 2,
                    title = null,
                    isWatched = true,
                    watchedAt = 1_700_000_000_000L,
                    userRating = 8.0,
                ),
            ),
        )

        val written = EpisodeArtworkRepair(episodeDao, userMediaDao, detailsRepo).repair()

        assertThat(written).isEqualTo(1)
        val repaired = episodeDao.get(1396L, "tv", 1, 2)
        assertThat(repaired?.episodeId).isEqualTo(10_002L)
        assertThat(repaired?.title).isEqualTo("الحلقة 2")
        assertThat(repaired?.stillPath).isEqualTo("/still-s1-e2.jpg")
        // The user's own mark is not the repair's business.
        assertThat(repaired?.userRating).isEqualTo(8.0)
        assertThat(repaired?.watchedAt).isEqualTo(1_700_000_000_000L)
    }

    /**
     * An old import already has its title and still from the pre-fix enrichment, but no TMDB id;
     * the repair pass must still pick it up and fill the id so watch hours can resolve its runtime.
     */
    @Test
    fun `the repair pass fills the tmdb id on an otherwise complete imported episode`() = runTest {
        detailsRepo.onSeason = { _, season -> seasonDetails(season) }
        episodeDao.upsertAll(
            listOf(
                EpisodeEntity(
                    episodeId = null,
                    showId = 1396L,
                    mediaType = "tv",
                    season = 1,
                    episode = 2,
                    title = "الحلقة 2",
                    isWatched = true,
                    watchedAt = 1_700_000_000_000L,
                    userRating = null,
                    stillPath = "/still-s1-e2.jpg",
                ),
            ),
        )

        val written = EpisodeArtworkRepair(episodeDao, userMediaDao, detailsRepo).repair()

        assertThat(written).isEqualTo(1)
        val repaired = episodeDao.get(1396L, "tv", 1, 2)
        assertThat(repaired?.episodeId).isEqualTo(10_002L)
        assertThat(repaired?.title).isEqualTo("الحلقة 2")
        assertThat(repaired?.stillPath).isEqualTo("/still-s1-e2.jpg")
        assertThat(repaired?.watchedAt).isEqualTo(1_700_000_000_000L)
    }

    /** A season the API will not answer leaves the row exactly as it was, for a later pass. */
    @Test
    fun `a season the repair cannot reach leaves the episode untouched`() = runTest {
        detailsRepo.onSeason = { _, _ -> error("no network") }
        episodeDao.upsertAll(
            listOf(
                EpisodeEntity(
                    episodeId = 2L,
                    showId = 1399L,
                    mediaType = "tv",
                    season = 3,
                    episode = 9,
                    title = null,
                    isWatched = false,
                    watchedAt = null,
                    userRating = 10.0,
                ),
            ),
        )

        val written = EpisodeArtworkRepair(episodeDao, userMediaDao, detailsRepo).repair()

        assertThat(written).isEqualTo(0)
        val untouched = episodeDao.get(1399L, "tv", 3, 9)
        assertThat(untouched?.title).isNull()
        assertThat(untouched?.stillPath).isNull()
    }

    /** One episode, one score, no title keys: the payload a list-only rating produces. */
    private fun episodeOnlyPayload(): String = buildJsonObject {
        put("personalRatingScale", "10")
        put("customTabs", "[]")
        put("episodeProgress", ONE_EPISODE_PROGRESS)
    }.toString()

    private fun showDetails(mediaId: Long, mediaType: String) = details(
        title = "مسلسل $mediaId",
        posterPath = "/poster$mediaId.jpg",
        releaseDate = null,
        runtime = null,
        genres = emptyList(),
        imdbRating = null,
    ).copy(mediaId = mediaId, mediaType = mediaType)

    private fun seasonDetails(season: Int) = SeasonDetails(
        seasonNumber = season,
        name = "الموسم $season",
        overview = null,
        posterPath = null,
        episodes = (1..FAKE_EPISODE_COUNT).map { number ->
            EpisodeItem(
                episodeId = season * 10_000L + number,
                seasonNumber = season,
                episodeNumber = number,
                name = "الحلقة $number",
                overview = null,
                stillPath = "/still-s$season-e$number.jpg",
                airDate = null,
                runtime = null,
            )
        },
    )

    private fun syntheticBackup(): String = checkNotNull(
        javaClass.classLoader?.getResourceAsStream("webimport/synthetic-backup.json"),
    ) { "the synthetic backup fixture is missing from test resources" }
        .bufferedReader()
        .use { it.readText() }

    @Test
    fun `a smart definition is restored onto the list its tab id names`() = runTest {
        val tabs = "[{\"id\":\"$LIST_A\",\"type\":\"list\",\"tabName\":\"أفلام\"," +
            "\"viewType\":\"cards\",\"createdAt\":1700000001000}]"
        val smart = "{\"$LIST_A\":{\"v\":1,\"definition\":{\"schemaVersion\":1," +
            "\"scope\":\"movies\",\"conditions\":{\"yearFrom\":2010}}," +
            "\"hidden\":[\"movie:550\",\"tv:1396:s1:e1\",\"nonsense\"]}}"
        val emptyItems = "[]"
        val payload = "{\n" +
            "  \"customTabs\": ${quoted(tabs)},\n" +
            "  \"customTabItems_$LIST_A\": ${quoted(emptyItems)},\n" +
            "  \"smartLists\": ${quoted(smart)}\n" +
            "}"

        repository.import(payload, WebImportSource.BACKUP_FILE, WebImportMode.SKIP_EXISTING)

        val restored = smartLists.restored.single()
        assertThat(restored.listId).isEqualTo(listDao.bySourceId(LIST_A)!!.id)
        assertThat(restored.payload).contains("\"yearFrom\":2010")
        // A key the domain cannot name would hide nothing; it never reaches storage.
        assertThat(restored.hidden).containsExactly(
            SmartListTarget.Work("movie", 550),
            SmartListTarget.Episode("tv", 1396, 1, 1),
        )
    }

    @Test
    fun `a smart list the payload does not mention keeps its local definition`() = runTest {
        val tabs = "[{\"id\":\"$LIST_B\",\"type\":\"list\",\"tabName\":\"لاحقاً\"," +
            "\"viewType\":\"cards\",\"createdAt\":1700000002000}]"
        repository.import(
            """
            {
              "customTabs": ${quoted(tabs)},
              "customTabItems_$LIST_B": ${quoted("[]")}
            }
            """.trimIndent(),
            WebImportSource.BACKUP_FILE,
            WebImportMode.SKIP_EXISTING,
        )

        // Nothing was named, so nothing is overwritten: an import adds, it never deletes.
        assertThat(smartLists.restored).isEmpty()
    }

    private fun multiListPayload(): String =
        """
            {
              "personalRatingScale": "10",
              "customTabs": ${quoted(
            """[{"id":"$FOLDER_ID","type":"folder","tabName":"مجلد","parentId":null,"createdAt":1700000000000},{"id":"$LIST_A","type":"list","tabName":"المفضلة","parentId":"$FOLDER_ID","viewType":"cards","contentType":"movies","createdAt":1700000001000},{"id":"$LIST_B","type":"list","tabName":"لاحقاً","parentId":null,"viewType":"list","createdAt":1700000002000}]"""
        )},
              "customTabItems_$LIST_A": ${quoted("""["movie:603","tv:1396","tv:1396:s1:e2"]""")},
              "customTabItems_$LIST_B": ${quoted("""["movie:550"]""")},
              "personalRating_${LIST_A}_movie:603": ${quoted(
            """{"rating":8,"reviewed":true,"liked":true,"review":"رائع","watchedDate":1700000000000}"""
        )},
              "listPoster_${LIST_A}_movie:603": "data:image/jpeg;base64,AAAA",
              "like_tv_2288": "true",
              "favorite_people": ${quoted(
            """[{"id":19498,"name":"Jon Bernthal","profile_path":"/p.jpg","last_checked_work_ids":[1852]}]"""
        )},
              "notification_subscriptions": ${quoted(
            """{"tv_76479":{"id":"76479","name":"الرفاق","type":"tv","poster_path":"/x.jpg","subscribed_at":"2025-08-13T10:30:00Z","notify_new_season":true,"notify_new_episodes":false}}"""
        )}
            }
        """.trimIndent()

    private companion object {
        /** Wider than any season the synthetic fixture uses, so every planned episode has a name. */
        const val FAKE_EPISODE_COUNT = 30

        /** A single scored episode with no title-level record beside it. */
        const val ONE_EPISODE_PROGRESS = "{\"tv:1396\":[{\"s\":1,\"e\":2,\"r\":8,\"l\":true}]}"
        const val LIST_A = "8f3a1c1e-0000-4000-8000-aaaaaaaaaaaa"
        const val LIST_B = "99999999-0000-4000-8000-bbbbbbbbbbbb"
        const val FOLDER_ID = "11111111-2222-4333-8444-555555555555"
        const val FOLDER_CHILD = "22222222-3333-4444-8555-666666666666"
        const val FOLDER_GRANDCHILD = "33333333-4444-5555-8666-777777777777"
    }
}

/**
 * [WebImageStore] is bound to `android.content.Context`, which a JVM unit test cannot provide
 * (the mockable android.jar throws on every constructor). Every store call these tests drive
 * fails inside the store's own `runCatching` and returns null — `data:` payloads hit
 * `android.util.Base64`, which is equally unmocked — so an uninitialized instance behaves as a
 * permanently-failing store without touching production code.
 */
private fun uninitializedImageStore(): WebImageStore {
    val unsafeClass = Class.forName("sun.misc.Unsafe")
    val theUnsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
    return WebImageStore::class.java.cast(allocate.invoke(theUnsafe, WebImageStore::class.java))
}

private fun importUnused(): Nothing = error("not used by WebImportRepositoryImpl")

/** Stores lists and items, records every write the import performs; the rest is unsupported. */
private class ImportListDao : CustomListDao {

    data class PersonalCall(
        val listId: Long,
        val itemKey: String,
        val rating: Double?,
        val isLiked: Boolean,
        val review: String?,
        val watchedDate: Long?,
        val reviewed: Boolean,
    )

    data class ImageCall(
        val listId: Long,
        val itemKey: String,
        val primaryPath: String?,
        val primarySource: String?,
        val secondaryPath: String?,
        val secondarySource: String?,
    )

    data class PositionCall(val listId: Long, val itemKey: String, val position: Int)

    data class PresentationCall(val id: Long, val viewMode: String, val contentType: String?)

    data class FieldsConfigCall(val id: Long, val config: String?)

    data class MoveCall(val id: Long, val folderId: Long?)

    val lists = MutableStateFlow<List<CustomListEntity>>(emptyList())
    val items = MutableStateFlow<List<CustomListItemEntity>>(emptyList())
    val upsertListCalls = mutableListOf<CustomListEntity>()
    val presentationCalls = mutableListOf<PresentationCall>()
    val fieldsConfigCalls = mutableListOf<FieldsConfigCall>()
    val moveCalls = mutableListOf<MoveCall>()
    val insertedItems = mutableListOf<CustomListItemEntity>()
    val positionCalls = mutableListOf<PositionCall>()
    val personalCalls = mutableListOf<PersonalCall>()
    val imageCalls = mutableListOf<ImageCall>()

    fun seedList(entity: CustomListEntity) {
        lists.value = lists.value.filterNot { it.id == entity.id } + entity
    }

    fun seedItem(entity: CustomListItemEntity) {
        items.value = items.value.filterNot {
            it.listId == entity.listId && it.itemKey == entity.itemKey
        } + entity
    }

    override suspend fun upsertList(entity: CustomListEntity): Long {
        val id = if (entity.id == 0L) (lists.value.maxOfOrNull { it.id } ?: 0L) + 1 else entity.id
        val row = entity.copy(id = id)
        lists.value = lists.value.filterNot { it.id == id } + row
        upsertListCalls += row
        return id
    }

    override suspend fun bySourceId(sourceId: String): CustomListEntity? =
        lists.value.firstOrNull { it.sourceId == sourceId }

    override suspend fun maxSortOrder(): Int = lists.value.maxOfOrNull { it.sortOrder } ?: -1

    override suspend fun itemsOf(listId: Long): List<CustomListItemEntity> =
        items.value.filter { it.listId == listId }.sortedBy { it.position }

    override suspend fun insertItemsIgnoring(items: List<CustomListItemEntity>): List<Long> {
        val present = this.items.value.map { it.listId to it.itemKey }.toSet()
        val fresh = items.filterNot { (it.listId to it.itemKey) in present }
        this.items.value = this.items.value + fresh
        insertedItems += fresh
        return fresh.indices.map { it.toLong() }
    }

    override suspend fun updatePresentation(
        id: Long,
        viewMode: String,
        contentType: String?,
        coverMode: String,
        coverItemKey: String?,
        updatedAt: Long,
    ) {
        presentationCalls += PresentationCall(id, viewMode, contentType)
        lists.value = lists.value.map {
            if (it.id == id) {
                it.copy(
                    viewMode = viewMode,
                    contentType = contentType,
                    coverMode = coverMode,
                    coverItemKey = coverItemKey,
                    updatedAt = updatedAt,
                )
            } else {
                it
            }
        }
    }

    override suspend fun updateFieldsConfig(id: Long, config: String?, updatedAt: Long) {
        fieldsConfigCalls += FieldsConfigCall(id, config)
        lists.value = lists.value.map {
            if (it.id == id) it.copy(fieldsConfig = config, updatedAt = updatedAt) else it
        }
    }
    override suspend fun updateDescription(id: Long, description: String?, updatedAt: Long) {
        lists.value = lists.value.map {
            if (it.id == id) it.copy(description = description, updatedAt = updatedAt) else it
        }
    }

    override suspend fun moveToFolder(id: Long, folderId: Long?, updatedAt: Long) {
        moveCalls += MoveCall(id, folderId)
        lists.value = lists.value.map {
            if (it.id == id) it.copy(folderId = folderId, updatedAt = updatedAt) else it
        }
    }

    override suspend fun updateItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    ) {
        personalCalls += PersonalCall(listId, itemKey, rating, isLiked, review, watchedDate, reviewed)
        items.value = items.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    personalRating = rating,
                    isLiked = isLiked,
                    review = review,
                    watchedDate = watchedDate,
                    reviewed = reviewed,
                )
            } else {
                it
            }
        }
    }

    override suspend fun updateItemPrimaryImage(
        listId: Long,
        itemKey: String,
        path: String?,
        source: String?,
    ) {
        items.value = items.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    imagePath = path,
                    customImageSource = source
                )
            } else {
                it
            }
        }
    }

    override suspend fun updateItemSecondaryImage(
        listId: Long,
        itemKey: String,
        path: String?,
        source: String?,
    ) {
        items.value = items.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    secondaryImagePath = path,
                    secondaryImageSource = source
                )
            } else {
                it
            }
        }
    }

    override suspend fun updateItemImages(
        listId: Long,
        itemKey: String,
        primaryPath: String?,
        primarySource: String?,
        secondaryPath: String?,
        secondarySource: String?,
    ) {
        imageCalls += ImageCall(listId, itemKey, primaryPath, primarySource, secondaryPath, secondarySource)
        items.value = items.value.map {
            if (it.listId == listId && it.itemKey == itemKey) {
                it.copy(
                    imagePath = primaryPath,
                    customImageSource = primarySource,
                    secondaryImagePath = secondaryPath,
                    secondaryImageSource = secondarySource,
                )
            } else {
                it
            }
        }
    }

    /** The single-row read serves the editors; these fakes are read through the flow. */
    override suspend fun summary(id: Long): CustomListSummary? = null

    override fun observeSummaries(): Flow<List<CustomListSummary>> =
        lists.map { rows ->
            rows.map { row ->
                CustomListSummary(
                    id = row.id,
                    name = row.name,
                    description = row.description,
                    coverUrl = row.coverUrl,
                    createdAt = row.createdAt,
                    sortOrder = row.sortOrder,
                    itemCount = items.value.count { it.listId == row.id },
                )
            }
        }

    override suspend fun get(id: Long): CustomListEntity? = lists.value.firstOrNull { it.id == id }

    override fun observeListCount(): Flow<Int> = importUnused()
    override fun observeLists(): Flow<List<CustomListEntity>> = importUnused()
    override fun observeItems(listId: Long): Flow<List<CustomListItemEntity>> = importUnused()
    override fun observeListIdsFor(itemKey: String): Flow<List<Long>> = importUnused()
    override suspend fun itemKeysOf(listId: Long): List<String> = importUnused()
    override suspend fun maxPosition(listId: Long): Int = importUnused()
    override suspend fun item(listId: Long, itemKey: String): CustomListItemEntity? = importUnused()
    override suspend fun updateListFields(
        id: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        updatedAt: Long,
    ) = importUnused()
    override suspend fun updateSortMode(id: Long, sortMode: String, updatedAt: Long) = importUnused()

    override suspend fun rename(id: Long, name: String, updatedAt: Long) = importUnused()
    override suspend fun updateViewConfig(id: Long, sortMode: String, typeFilter: String) =
        importUnused()

    override suspend fun allIdsInFolder(folderId: Long): List<Long> = importUnused()

    /** The position batch: one write that replaces the rows it names, keyed by `(listId, itemKey)`. */
    override suspend fun insertItems(items: List<CustomListItemEntity>) {
        val incoming = items.map { it.listId to it.itemKey }.toSet()
        this.items.value = this.items.value.filterNot { (it.listId to it.itemKey) in incoming } + items
    }
    override suspend fun upsertItem(entity: CustomListItemEntity) = importUnused()
    override suspend fun updateItemRating(listId: Long, itemKey: String, rating: Double?) =
        importUnused()

    override suspend fun updateItemImage(listId: Long, itemKey: String, path: String?) =
        importUnused()

    override suspend fun deleteList(id: Long) = importUnused()
    override suspend fun deleteItemsOfList(listId: Long) = importUnused()
    override suspend fun deleteItem(listId: Long, itemKey: String) = importUnused()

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
    ) = importUnused()

    override suspend fun unenrichedItems(
        listId: Long,
        limit: Int,
        language: String,
    ): List<CustomListItemEntity> = importUnused()

    override suspend fun undrawnItems(listId: Long, limit: Int): List<CustomListItemEntity> = importUnused()
    override fun observeUndrawnCount(listId: Long): Flow<Int> = importUnused()
}

/** Folder rows with their web UUIDs; records the inserted tree and reuses what already exists. */
private class ImportFolderDao : ListFolderDao {

    val rows = MutableStateFlow<List<ListFolderEntity>>(emptyList())
    val upserted = mutableListOf<ListFolderEntity>()

    fun seed(entity: ListFolderEntity) {
        rows.value = rows.value.filterNot { it.id == entity.id } + entity
    }

    override suspend fun upsert(entity: ListFolderEntity): Long {
        val id = if (entity.id == 0L) (rows.value.maxOfOrNull { it.id } ?: 0L) + 1 else entity.id
        val row = entity.copy(id = id)
        rows.value = rows.value.filterNot { it.id == id } + row
        upserted += row
        return id
    }

    override suspend fun bySourceId(sourceId: String): ListFolderEntity? =
        rows.value.firstOrNull { it.sourceId == sourceId }

    override suspend fun all(): List<ListFolderEntity> = rows.value

    override suspend fun get(id: Long): ListFolderEntity? = rows.value.firstOrNull { it.id == id }

    override fun observeAll(): Flow<List<ListFolderEntity>> = rows

    override suspend fun rename(id: Long, name: String, updatedAt: Long) = importUnused()
    override suspend fun moveTo(id: Long, parentId: Long?, updatedAt: Long) = importUnused()
    override suspend fun maxRootSortOrder(): Int = importUnused()
    override suspend fun maxSortOrderIn(parentId: Long): Int = importUnused()
    override suspend fun delete(id: Long) = importUnused()
}

/** The `user_media` store the title import and its enrichment pass share. */
private class ImportUserMediaDao : UserMediaDao {
    override suspend fun watchedOrWatchlistMovieReleases(): List<UserMediaEntity> = emptyList()

    val rows = MutableStateFlow<List<UserMediaEntity>>(emptyList())
    val upserted = mutableListOf<UserMediaEntity>()

    fun seed(entity: UserMediaEntity) {
        rows.value = rows.value.filterNot {
            it.mediaId == entity.mediaId && it.mediaType == entity.mediaType
        } + entity
    }

    override suspend fun get(mediaId: Long, mediaType: String): UserMediaEntity? =
        rows.value.firstOrNull { it.mediaId == mediaId && it.mediaType == mediaType }

    override suspend fun insertNamed(entity: UserMediaEntity): Long {
        // Mirror the real INSERT IGNORE: an existing row is kept and reported as -1, so the
        // concurrent-writer path in ensureShowNamed stays testable through this fake.
        if (get(entity.mediaId, entity.mediaType) != null) return -1L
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
                genres = genreIds ?: current.genres,
                originCountries = originCountries ?: current.originCountries,
                originalLanguage = originalLanguage ?: current.originalLanguage,
                lang = lang,
                updatedAt = updatedAt
            )
        )
    }

    override suspend fun upsert(entity: UserMediaEntity) {
        rows.value = rows.value.filterNot {
            it.mediaId == entity.mediaId && it.mediaType == entity.mediaType
        } + entity
        upserted += entity
    }

    override fun observeAllRows(): Flow<List<UserMediaEntity>> = rows

    override fun observeShowShelf(): Flow<List<LibraryShowRow>> = importUnused()
    override suspend fun recommendationSignals(): List<RecommendationSignalRow> = importUnused()
    override suspend fun personalTitles(): List<PersonalTitleRow> = importUnused()

    override fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>> = importUnused()
    override fun observeWatchlistAll(): Flow<List<UserMediaEntity>> = importUnused()
    override fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>> = importUnused()
    override fun observeWatchedAll(): Flow<List<UserMediaEntity>> = importUnused()
    override fun observeRated(): Flow<List<UserMediaEntity>> = importUnused()
    override fun observeLiked(): Flow<List<UserMediaEntity>> = importUnused()
    override fun observe(mediaId: Long, mediaType: String): Flow<UserMediaEntity?> = importUnused()
    override fun observeRatedCount(mediaType: String?): Flow<Int> = importUnused()
    override fun observeWatchlistCount(mediaType: String?): Flow<Int> = importUnused()
    override fun observeWatchedCount(mediaType: String?): Flow<Int> = importUnused()
    override fun observeLikedCount(mediaType: String?): Flow<Int> = importUnused()
    override fun observeProfileCounts(): Flow<ProfileCounts> =
        flowOf(ProfileCounts(0, 0, 0, 0, 0))

    override suspend fun staleForLanguage(language: String, limit: Int): List<UserMediaEntity> =
        importUnused()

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
    ) = importUnused()

    override suspend fun delete(mediaId: Long, mediaType: String) = importUnused()
}

/** Materialized episode rows, keyed like the DAO reads them (all four identity columns). */
private class ImportEpisodeDao : EpisodeDao {
    override suspend fun tasteSummary(): List<EpisodeTasteProjection> = emptyList()

    val rows = MutableStateFlow<List<EpisodeEntity>>(emptyList())

    override suspend fun missingArtwork(limit: Int, retryBefore: Long): List<EpisodeEntity> = rows.value
        .filter { row ->
            val bare = row.title.isNullOrBlank() || row.stillPath == null || row.episodeId == null
            val marked = row.isWatched || row.userRating != null || row.isLiked ||
                !row.review.isNullOrBlank()
            bare && marked
        }
        .take(limit)

    val upsertBatches = mutableListOf<List<EpisodeEntity>>()

    override suspend fun get(showId: Long, mediaType: String, season: Int, episode: Int): EpisodeEntity? =
        rows.value.firstOrNull {
            it.showId == showId && it.mediaType == mediaType && it.season == season && it.episode == episode
        }

    override suspend fun allWithUserData(): List<EpisodeEntity> =
        rows.value.filter {
            it.isWatched || it.userRating != null || it.isLiked || !it.review.isNullOrBlank()
        }

    override suspend fun upsertAll(shown: List<EpisodeEntity>) {
        upsertBatches += shown
        shown.forEach { row ->
            rows.value = rows.value.filterNot {
                it.showId == row.showId && it.mediaType == row.mediaType &&
                    it.season == row.season && it.episode == row.episode
            } + row
        }
    }

    override fun observeForShow(showId: Long, mediaType: String): Flow<List<EpisodeEntity>> = importUnused()
    override fun observeWatched(): Flow<List<EpisodeEntity>> = importUnused()
    override fun observeRated(): Flow<List<EpisodeEntity>> = importUnused()
    override fun observeRatedCount(mediaType: String?): Flow<Int> = importUnused()
    override fun observeWatchedCount(mediaType: String?): Flow<Int> = importUnused()
    override fun observeSealedSpine(mediaType: String?): Flow<List<SpineCompletionRow>> = importUnused()
    override suspend fun countWatched(showId: Long): Int = importUnused()
    override suspend fun allForShow(showId: Long, mediaType: String): List<EpisodeEntity> =
        rows.value.filter { it.showId == showId && it.mediaType == mediaType }

    override suspend fun watchedFor(showId: Long, mediaType: String): List<EpisodeEntity> =
        rows.value.filter { it.showId == showId && it.isWatched }
    override fun observeLikedCount(mediaType: String?): Flow<Int> = importUnused()
}

/** Favorite people as the import writes them: one upsert per row. */
private class ImportPersonDao : FavoritePersonDao {

    val upserted = mutableListOf<FavoritePersonEntity>()

    override suspend fun upsert(entity: FavoritePersonEntity) {
        upserted += entity
    }

    override suspend fun all(): List<FavoritePersonEntity> = upserted.toList()

    override fun observeAll(): Flow<List<FavoritePersonEntity>> = importUnused()
    override fun observe(personId: Long): Flow<FavoritePersonEntity?> = importUnused()
    override suspend fun remove(personId: Long) = importUnused()
}

/** Notification subscriptions as the import writes them: one upsert per row. */
private class ImportSubscriptionDao : NotificationFollowDao {

    val upserted = mutableListOf<NotificationFollowEntity>()

    override suspend fun upsert(entity: NotificationFollowEntity) {
        upserted += entity
    }

    override suspend fun all(): List<NotificationFollowEntity> = upserted.toList()

    override fun observeAll(): Flow<List<NotificationFollowEntity>> = importUnused()
    override suspend fun get(
        mediaId: Long,
        mediaType: String,
    ): NotificationFollowEntity? = importUnused()

    override suspend fun remove(mediaId: Long, mediaType: String) = importUnused()
    override fun observeWatchedFollows(): Flow<List<WatchedFollowRow>> = importUnused()
    override suspend fun watchedFollows(): List<WatchedFollowRow> = importUnused()
}

/** The enrichment backend: records what was fetched and returns what each test queued. */
private class ImportDetails : DetailsRepository {

    val refreshCalls = mutableListOf<Pair<String, Long>>()
    val seasonCalls = mutableListOf<Pair<Long, Int>>()
    var onRefresh: suspend (String, Long) -> MediaDetails? = { _, _ -> null }
    var onSeason: suspend (Long, Int) -> SeasonDetails = { _, _ -> error("no season details queued") }

    override suspend fun refreshDetails(
        mediaType: String,
        mediaId: Long,
        force: Boolean,
    ): MediaDetails? {
        refreshCalls += mediaType to mediaId
        return onRefresh(mediaType, mediaId)
    }

    override suspend fun season(mediaId: Long, seasonNumber: Int, force: Boolean): SeasonDetails {
        seasonCalls += mediaId to seasonNumber
        return onSeason(mediaId, seasonNumber)
    }

    override fun observeDetails(mediaType: String, mediaId: Long): Flow<MediaDetails?> = importUnused()
    override fun observeUserState(mediaId: Long, mediaType: String): Flow<UserMediaState?> =
        importUnused()

    override suspend fun setInWatchlist(media: MediaSummary, inWatchlist: Boolean) = importUnused()
    override suspend fun setLiked(media: MediaSummary, liked: Boolean) = importUnused()
    override suspend fun setWatched(media: MediaSummary, watched: Boolean, watchedAt: Long?) =
        importUnused()

    override suspend fun setRating(media: MediaSummary, rating: Double?) = importUnused()
    override suspend fun setReview(media: MediaSummary, review: String?) = importUnused()
    override suspend fun rememberTitle(media: MediaSummary) = importUnused()
    override fun observeEpisodeStates(showId: Long): Flow<List<EpisodeWatchState>> = importUnused()

    override suspend fun setEpisodeWatched(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        watched: Boolean,
        seasonTotal: Int?,
        watchedAt: Long?,
        stillPath: String?,
    ) = importUnused()

    override suspend fun setEpisodeFeedback(
        showId: Long,
        mediaType: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeId: Long?,
        title: String?,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
    ) = importUnused()

    override fun observeIsFavoritePerson(personId: Long): Flow<Boolean> = importUnused()
    override suspend fun setFavoritePerson(person: PersonSummary, favorite: Boolean) = importUnused()
    override suspend fun parentsGuide(imdbId: String): ParentsGuide? = importUnused()

    override suspend fun setEpisodesWatched(
        showId: Long,
        mediaType: String,
        episodes: List<EpisodeMark>,
        watched: Boolean,
        watchedAt: Long?,
    ) = Unit

    override suspend fun watchedEpisodeCount(showId: Long): Int = 0
}

/** Records the cloud avatar the import mirrors; nothing else is reachable. */
private class ImportProfileHeader : ProfileHeaderStore {

    val syncCalls = mutableListOf<String?>()
    val setCalls = mutableListOf<String?>()

    override val profile: Flow<UserProfile> = MutableStateFlow(UserProfile())

    override suspend fun setProfile(imageUrl: String?) {
        setCalls += imageUrl
    }

    override suspend fun syncCloud(imageUrl: String?) {
        syncCalls += imageUrl
    }
}

/** Records the poster overrides the title keys resolve to. */
private class ImportPosters : CustomPosterRepository {

    data class SetCall(val mediaType: String, val mediaId: Long, val url: String)

    val setCalls = mutableListOf<SetCall>()
    val clearCalls = mutableListOf<Pair<String, Long>>()

    override val overrides: Flow<Map<String, String>> =
        MutableStateFlow<Map<String, String>>(emptyMap())

    override suspend fun setPoster(mediaType: String, mediaId: Long, url: String): String? {
        setCalls += SetCall(mediaType, mediaId, url)
        return null
    }

    override suspend fun clearPoster(mediaType: String, mediaId: Long): String? {
        clearCalls += mediaType to mediaId
        return null
    }

    override suspend fun cloudSources(): Map<String, String> = importUnused()
}

/** Runs the write block inline and counts how often the import opened a transaction. */
private class ImportTransactionRunner : TransactionRunner {

    var runs = 0

    override suspend fun run(block: suspend () -> Unit) {
        runs++
        block()
    }
}

/**
 * Records what the import asked the one smart-list writer to restore.
 *
 * The definition's own encoding and its repair marking belong to that writer, so the import's job is
 * only to name the right list and hand over the payload it read.
 */
private class ImportSmartLists : SmartListRepository {
    data class Restored(val listId: Long, val payload: String, val hidden: List<SmartListTarget>)

    val restored = mutableListOf<Restored>()

    override fun observeKind(listId: Long): Flow<CustomListKind?> = flowOf(null)

    override fun observeKinds(): Flow<Map<Long, CustomListKind>> = flowOf(emptyMap())

    override suspend fun draft(listId: Long): SmartListDefinition? = null

    override fun observePage(
        listId: Long,
        offset: Int,
        limit: Int,
        query: String,
    ): Flow<SmartListPage> = flowOf(SmartListPage(emptyList(), 0, null))

    override suspend fun stats(listId: Long): SmartListStats? = null

    override fun observeStats(): Flow<Map<Long, SmartListStats>> = flowOf(emptyMap())

    override suspend fun preview(
        definition: SmartListDefinition,
        listId: Long?,
        sort: SmartListSort,
    ): SmartListPreview = SmartListPreview(0, null)

    override suspend fun create(
        name: String,
        description: String?,
        definition: SmartListDefinition,
        sort: SmartListSort,
    ): Long = 0L

    override suspend fun updateListAndDefinition(
        listId: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        definition: SmartListDefinition,
        sort: SmartListSort,
    ) = updateDefinition(listId, definition)

    override suspend fun updateDefinition(listId: Long, definition: SmartListDefinition) = Unit

    override suspend fun restoreDefinition(
        listId: Long,
        payload: String,
        hidden: List<SmartListTarget>,
    ) {
        restored += Restored(listId, payload, hidden)
    }

    override fun observeHiddenTargets(listId: Long): Flow<List<SmartListHiddenTarget>> = flowOf(emptyList())

    override suspend fun hide(
        listId: Long,
        target: SmartListTarget,
        title: String?,
        imagePath: String?,
    ) = Unit

    override suspend fun unhide(listId: Long, target: SmartListTarget) = Unit

    override suspend fun restore(listId: Long) = Unit
    override fun supportsCatalog(definition: SmartListDefinition): Boolean = false
    override suspend fun fetchCatalogPage(
        definition: SmartListDefinition,
        sort: SmartListSort,
    ): SmartListCatalogResult = SmartListCatalogResult.Unsupported
}
