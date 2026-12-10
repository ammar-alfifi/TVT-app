package com.alfifi.tvtracker.core.data.webimport

import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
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
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.SmartListItemRow
import com.alfifi.tvtracker.core.database.dao.SmartListPreviewRow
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
import com.alfifi.tvtracker.core.database.entity.SmartItemSnapshotEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListResultEntity
import com.alfifi.tvtracker.core.database.entity.SmartListStatsEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * The export half of the web bridge, pinned at the wire: [WebExportRepositoryImpl] must shape the
 * app's own rows exactly like the web's `localStorage` backup, so these tests seed plain DAO fakes
 * and assert the produced JSON byte-for-byte where the web compares strings (`mlate`,
 * `customTabItems_*`, `rating_*`) and field-for-field everywhere else (`customTabs`,
 * `personalRating_*`, `notification_subscriptions`). Both entry points are covered: a full backup
 * carries the personal library, a single-list copy carries one list and nothing else.
 */
class WebExportRepositoryImplTest {

    @Test
    fun `a list with the title column off exports an explicit title false`() = runTest {
        // The web reads a missing `title` flag as ON, so writing only the enabled flags would
        // silently re-enable the column on the next web import.
        val repository = fixture(
            summaries = listOf(
                summary(
                    id = 9L,
                    name = "بلا عنوان",
                    fieldsConfig = ListFieldsCodec.encode(setOf(ListField.PERSONAL_RATING)),
                    sortOrder = 0,
                    createdAt = 1_000L,
                ),
            ),
        ).repository

        val flat = payloadMap(repository.exportBackup()!!)
        val tabs = Json.parseToJsonElement(flat.getValue("customTabs")).jsonArray
        val details = tabs.single().jsonObject.getValue("details").jsonObject
        assertThat(details.getValue("title").jsonPrimitive.boolean).isFalse()
        assertThat(details.getValue("personalRating").jsonPrimitive.boolean).isTrue()
    }

    @Test
    fun `an empty library exports nothing`() = runTest {
        assertThat(fixture().repository.exportBackup()).isNull()
    }

    @Test
    fun `a metadata-only title row does not make a backup`() = runTest {
        // A blank review is no decision either — only a non-blank note counts.
        val repository = fixture(
            titles = listOf(titleRow(mediaId = 1L, mediaType = "tv", review = "   ")),
        ).repository

        assertThat(repository.exportBackup()).isNull()
    }

    @Test
    fun `a personal rating alone keeps the library exportable`() = runTest {
        val repository = fixture(
            titles = listOf(
                titleRow(mediaId = 1L, mediaType = "tv"),
                titleRow(mediaId = 42L, mediaType = "movie", userRating = 7.0),
            ),
        ).repository

        val payload = repository.exportBackup()
        assertThat(payload).isNotNull()
        val flat = payloadMap(payload!!)
        assertThat(flat["rating_42"]).isEqualTo("7")
        // The metadata-only row still writes no flat key of its own.
        assertThat(flat.keys.filter { it.endsWith("_1") }).isEmpty()
    }

    @Test
    fun `a review alone keeps the library exportable`() = runTest {
        val repository = fixture(
            titles = listOf(titleRow(mediaId = 43L, mediaType = "tv", review = "ملاحظة")),
        ).repository

        val payload = repository.exportBackup()
        assertThat(payload).isNotNull()
        val flat = payloadMap(payload!!)
        assertThat(flat["review_tv_43"]).isEqualTo("ملاحظة")
        assertThat(flat.keys.filter { it == "rating_tv_43" }).isEmpty()
    }

    @Test
    fun `a backup carries the personal library as the details pages' flat keys`() = runTest {
        val flat = payloadMap(fullFixture().repository.exportBackup()!!)

        assertThat(flat["personalRatingScale"]).isEqualTo("10")

        // WebWire.formatRating drops the ".0" the web's own input never carries.
        assertThat(flat["rating_tv_1396"]).isEqualTo("9")
        assertThat(flat["like_tv_1396"]).isEqualTo("true")
        assertThat(flat["review_tv_1396"]).isEqualTo("أفضل مسلسل")
        assertThat(flat["watched_tv_1396"]).isEqualTo("true")
        // Movies and series use different watched-date keys in the web.
        assertThat(flat["watched_date_tv_1396"]).isEqualTo(dayOf(SERIES_WATCHED_AT))
        assertThat(flat["watched_date_tv_1396"]).matches("\\d{4}-\\d{2}-\\d{2}")
        assertThat(flat["watched_603"]).isEqualTo("true")
        assertThat(flat["watch_date_603"]).isEqualTo(dayOf(MOVIE_WATCHED_AT))
        assertThat(flat["watch_date_603"]).matches("\\d{4}-\\d{2}-\\d{2}")
        // Only decisions travel: 603 has neither a rating nor a like, so no key is written for them.
        assertThat(flat.keys.filter { it == "rating_603" || it == "like_603" }).isEmpty()
        // The metadata-only row (99) writes nothing at all.
        assertThat(flat.keys.filter { it.endsWith("_99") }).isEmpty()

        assertThat(flat["mlate"]).isEqualTo("[\"603\"]")
        assertThat(flat["tvlate"]).isEqualTo("[]")

        val people = Json.parseToJsonElement(flat.getValue("favorite_people")).jsonArray
            .map { it.jsonObject }
        assertThat(people).hasSize(1)
        val person = people.single()
        assertThat(person.getValue("id").jsonPrimitive.long).isEqualTo(22L)
        assertThat(person.getValue("name").jsonPrimitive.content).isEqualTo("Bryan Cranston")
        assertThat(person.getValue("profile_path").jsonPrimitive.content).isEqualTo("/p.jpg")
        assertThat(person.getValue("last_checked_work_ids").jsonArray.map { it.jsonPrimitive.int })
            .containsExactly(11, 22).inOrder()

        assertThat(flat["moviePoster_603"]).isEqualTo("data:image/png;base64,AA")
    }

    @Test
    fun `a backup writes customTabs folders-first with the web's ids`() = runTest {
        val fixture = fullFixture()
        val flat = payloadMap(fixture.repository.exportBackup()!!)

        val tabs = Json.parseToJsonElement(flat.getValue("customTabs")).jsonArray
            .map { it.jsonObject }
        // Folders first by sortOrder, then lists by sortOrder. Rows without a sourceId keep the
        // stable app-scoped id (`webId` = `sourceId ?: "app-<id>"`); the web list keeps its UUID.
        assertThat(tabs.map { it.getValue("id").jsonPrimitive.content })
            .containsExactly("app-7", "app-2", "web-list-uuid", "app-1").inOrder()

        val folder = tabs[0]
        assertThat(folder.getValue("type").jsonPrimitive.content).isEqualTo("folder")
        assertThat(folder.getValue("tabName").jsonPrimitive.content).isEqualTo("آخر")
        assertThat(folder.getValue("createdAt").jsonPrimitive.long).isEqualTo(6_000L)
        assertThat(folder.containsKey("parentId")).isFalse()

        val secondFolder = tabs[1]
        assertThat(secondFolder.getValue("type").jsonPrimitive.content).isEqualTo("folder")
        assertThat(secondFolder.getValue("tabName").jsonPrimitive.content).isEqualTo("مجلد")
        assertThat(secondFolder.getValue("createdAt").jsonPrimitive.long).isEqualTo(5_000L)

        val webList = tabs[2]
        assertThat(webList.getValue("type").jsonPrimitive.content).isEqualTo("list")
        assertThat(webList.getValue("tabName").jsonPrimitive.content).isEqualTo("من الويب")
        assertThat(webList.getValue("viewType").jsonPrimitive.content).isEqualTo("cards")
        assertThat(webList.getValue("createdAt").jsonPrimitive.long).isEqualTo(3_000L)
        assertThat(webList.containsKey("contentType")).isFalse()
        assertThat(webList.containsKey("parentId")).isFalse()
        // A null fieldsConfig falls back to the default field set, and the title never vanishes.
        assertThat(webList.getValue("details").jsonObject.getValue("title").jsonPrimitive.boolean)
            .isTrue()

        val appList = tabs[3]
        assertThat(appList.getValue("tabName").jsonPrimitive.content).isEqualTo("قائمتي")
        assertThat(appList.getValue("viewType").jsonPrimitive.content).isEqualTo("list")
        assertThat(appList.getValue("contentType").jsonPrimitive.content).isEqualTo("movies")
        assertThat(appList.getValue("createdAt").jsonPrimitive.long).isEqualTo(2_000L)
        // The list's folder travels as the tab's parentId, using the folder's web id.
        assertThat(appList.getValue("parentId").jsonPrimitive.content).isEqualTo("app-2")
        // fieldsConfig becomes the web's `details`, with app-only flags (image) stripped.
        val details = appList.getValue("details").jsonObject
        assertThat(details.keys).containsExactly("title", "personalRating", "adult").inOrder()
        assertThat(details.values.map { it.jsonPrimitive.boolean })
            .containsExactly(true, true, true).inOrder()

        // A backup collects the items of every summary it writes.
        assertThat(fixture.listDao.itemsOfCalls).containsExactly(1L, 3L).inOrder()
    }

    @Test
    fun `a backup writes each list's items with their personal state and posters`() = runTest {
        val flat = payloadMap(fullFixture().repository.exportBackup()!!)

        assertThat(flat["customTabItems_app-1"]).isEqualTo("[\"movie:603\"]")
        assertThat(flat["customTabItems_web-list-uuid"]).isEqualTo("[\"tv:76479\"]")

        val personal = Json.parseToJsonElement(flat.getValue("personalRating_app-1_movie:603"))
            .jsonObject
        assertThat(personal.getValue("rating").jsonPrimitive.double).isEqualTo(8.5)
        assertThat(personal.getValue("reviewed").jsonPrimitive.boolean).isTrue()
        assertThat(personal.getValue("liked").jsonPrimitive.boolean).isTrue()
        assertThat(personal.getValue("review").jsonPrimitive.content).isEqualTo("ممتاز")
        assertThat(personal.getValue("watchedDate").jsonPrimitive.long).isEqualTo(ITEM_WATCHED_DATE)

        assertThat(flat["listPoster_app-1_movie:603"]).isEqualTo("data:image/png;base64,BB")
        assertThat(flat["listSecondaryPoster_app-1_movie:603"]).isEqualTo("data:image/png;base64,CC")

        // An item without personal state writes no personal object and no poster keys.
        assertThat(flat.keys.filter { it.startsWith("personalRating_web-list-uuid_") }).isEmpty()
        assertThat(flat.keys.filter { it.startsWith("listPoster_web-list-uuid_") }).isEmpty()
    }

    @Test
    fun `a backup writes subscriptions keyed by media type and id`() = runTest {
        val flat = payloadMap(fullFixture().repository.exportBackup()!!)
        val subscriptions = Json.parseToJsonElement(flat.getValue("notification_subscriptions"))
            .jsonObject
        assertThat(subscriptions.keys).containsExactly("tv_76479", "movie_550").inOrder()

        val show = subscriptions.getValue("tv_76479").jsonObject
        assertThat(show.getValue("id").jsonPrimitive.isString).isTrue()
        assertThat(show.getValue("id").jsonPrimitive.content).isEqualTo("76479")
        assertThat(show.getValue("name").jsonPrimitive.content).isEqualTo("The Boys")
        assertThat(show.getValue("type").jsonPrimitive.content).isEqualTo("tv")
        assertThat(show.getValue("poster_path").jsonPrimitive.content).isEqualTo("/boys.jpg")
        assertThat(show.getValue("last_known_season").jsonPrimitive.int).isEqualTo(5)
        assertThat(show.getValue("last_known_episode").jsonPrimitive.content).isEqualTo("S5E8")
        // The export deliberately mirrors lastSeenSeason into last_announced_season.
        assertThat(show.getValue("last_announced_season").jsonPrimitive.isString).isFalse()
        assertThat(show.getValue("last_announced_season").jsonPrimitive.int).isEqualTo(5)
        assertThat(show.getValue("subscribed_at").jsonPrimitive.content)
            .isEqualTo("2025-01-02T03:04:05Z")
        // notify_new_season follows notifyPremieres; notify_new_episodes follows notifyEpisodes.
        assertThat(show.getValue("notify_new_season").jsonPrimitive.boolean).isTrue()
        assertThat(show.getValue("notify_new_episodes").jsonPrimitive.boolean).isFalse()

        // No episode seen → no episode code at all, but the season still travels.
        val movie = subscriptions.getValue("movie_550").jsonObject
        assertThat(movie.containsKey("last_known_episode")).isFalse()
        assertThat(movie.getValue("last_known_season").jsonPrimitive.int).isEqualTo(2)
        assertThat(movie.getValue("last_announced_season").jsonPrimitive.int).isEqualTo(2)
    }

    @Test
    fun `derived watched follows join the stored subscriptions and a stored row wins`() = runTest {
        // No toggle writes these rows any more: the watched library derives them. A title with
        // both a stored ledger row and a derived one keeps the stored row's pointers and flags;
        // a nameless derived row (a series known only through its episodes) cannot be titled
        // on the web and stays out.
        val createdAt = Instant.parse("2025-01-02T03:04:05Z").toEpochMilli()
        val repository = fixture(
            subscriptions = listOf(
                subscription(76479L, "tv", "The Boys", "/boys.jpg", createdAt, 5, 8),
            ),
            watchedFollows = listOf(
                WatchedFollowRow(76479L, "tv", "Derived Boys", null, createdAt),
                WatchedFollowRow(1396L, "tv", "Breaking Bad", "/bb.jpg", createdAt),
                WatchedFollowRow(999L, "tv", "", null, createdAt),
            ),
        ).repository

        val subscriptions = Json.parseToJsonElement(
            payloadMap(repository.exportBackup()!!).getValue("notification_subscriptions"),
        ).jsonObject

        assertThat(subscriptions.keys).containsExactly("tv_76479", "tv_1396").inOrder()
        val stored = subscriptions.getValue("tv_76479").jsonObject
        assertThat(stored.getValue("name").jsonPrimitive.content).isEqualTo("The Boys")
        assertThat(stored.getValue("last_known_episode").jsonPrimitive.content).isEqualTo("S5E8")
        val derived = subscriptions.getValue("tv_1396").jsonObject
        assertThat(derived.getValue("name").jsonPrimitive.content).isEqualTo("Breaking Bad")
        assertThat(derived.getValue("poster_path").jsonPrimitive.content).isEqualTo("/bb.jpg")
        assertThat(derived.containsKey("last_known_episode")).isFalse()
        assertThat(derived.getValue("notify_new_episodes").jsonPrimitive.boolean).isTrue()
        assertThat(derived.getValue("subscribed_at").jsonPrimitive.content)
            .isEqualTo("2025-01-02T03:04:05Z")
    }

    @Test
    fun `exporting an unknown list returns nothing`() = runTest {
        val repository = fixture(
            summaries = listOf(summary(id = 1L, name = "قائمتي", sortOrder = 0, createdAt = 1L)),
        ).repository

        assertThat(repository.exportList(999L)).isNull()
    }

    @Test
    fun `exporting one list leaves the rest of the library behind`() = runTest {
        val fixture = fullFixture()
        val flat = payloadMap(fixture.repository.exportList(1L)!!)

        // Only the exported list and its own folder travel — the other folder and list stay home.
        val tabs = Json.parseToJsonElement(flat.getValue("customTabs")).jsonArray
            .map { it.jsonObject }
        assertThat(tabs.map { it.getValue("id").jsonPrimitive.content })
            .containsExactly("app-2", "app-1").inOrder()
        assertThat(tabs[1].getValue("parentId").jsonPrimitive.content).isEqualTo("app-2")

        // The single-list copy must not clear the web's watchlist arrays ...
        assertThat(flat.keys.filter { it == "mlate" || it == "tvlate" }).isEmpty()
        // ... nor paste the personal library onto one list's payload.
        assertThat(
            flat.keys.filter {
                it.startsWith("rating_") || it.startsWith("like_") || it.startsWith("review_") ||
                    it.startsWith("watched_") || it.startsWith("watch_date_")
            },
        ).isEmpty()
        assertThat(flat.keys.filter { it == "favorite_people" || it == "notification_subscriptions" })
            .isEmpty()
        assertThat(flat.keys.filter { it.startsWith("moviePoster_") || it.startsWith("seriesPoster_") })
            .isEmpty()

        // The list's own items and their personal state still travel ...
        assertThat(flat["customTabItems_app-1"]).isEqualTo("[\"movie:603\"]")
        val personal = Json.parseToJsonElement(flat.getValue("personalRating_app-1_movie:603"))
            .jsonObject
        assertThat(personal.getValue("rating").jsonPrimitive.double).isEqualTo(8.5)
        assertThat(flat["personalRatingScale"]).isEqualTo("10")
        // ... and no other list's items leak into its `customTabItems_*` key.
        assertThat(flat.keys.filter { it.startsWith("customTabItems_") })
            .containsExactly("customTabItems_app-1")

        assertThat(fixture.listDao.itemsOfCalls).containsExactly(1L)
        assertThat(fixture.folderDao.getCalls).containsExactly(2L)
    }

    @Test
    fun `watched episodes travel in the app-owned progress block`() = runTest {
        val watched = EpisodeEntity(
            episodeId = 7L,
            showId = 1396,
            mediaType = "tv",
            season = 2,
            episode = 5,
            title = "الحلقة",
            isWatched = true,
            watchedAt = 1_700_000_000_000L,
            userRating = 9.0,
            ratedAt = 1_700_000_100_000L,
            isLiked = true,
            review = "ممتازة",
            seasonTotal = 10,
        )

        // A library of watched episodes alone is a library: the backup must not come back empty.
        val payload = fixture(episodes = listOf(watched)).repository.exportBackup()
            ?: error("a library with episode progress exported nothing")

        val progress = Json.parseToJsonElement(payloadMap(payload).getValue("episodeProgress")).jsonObject
        val episode = progress.getValue("tv:1396").jsonArray.single().jsonObject
        assertThat(episode.getValue("s").jsonPrimitive.int).isEqualTo(2)
        assertThat(episode.getValue("e").jsonPrimitive.int).isEqualTo(5)
        assertThat(episode.getValue("w").jsonPrimitive.boolean).isTrue()
        assertThat(episode.getValue("at").jsonPrimitive.long).isEqualTo(1_700_000_000_000L)
        assertThat(episode.getValue("r").jsonPrimitive.double).isEqualTo(9.0)
        assertThat(episode.getValue("ra").jsonPrimitive.long).isEqualTo(1_700_000_100_000L)
        assertThat(episode.getValue("l").jsonPrimitive.boolean).isTrue()
        assertThat(episode.getValue("rv").jsonPrimitive.content).isEqualTo("ممتازة")
        assertThat(episode.getValue("st").jsonPrimitive.int).isEqualTo(10)
    }

    @Test
    fun `a smart list exports its definition and its exceptions under its own tab id`() = runTest {
        val payload = fixture(
            summaries = listOf(
                summary(id = 7L, name = "أفلام", sortOrder = 0, createdAt = 1L, sourceId = "smart-uuid"),
            ),
            smartDefinitions = listOf(
                SmartListDefinitionEntity(
                    listId = 7L,
                    schemaVersion = 1,
                    payload = """{"schemaVersion":1,"scope":"movies","conditions":{}}""",
                    needsRepair = false,
                    sourcePayload = null,
                    createdAt = 1L,
                    updatedAt = 2L,
                ),
            ),
            smartTargets = mapOf(7L to listOf("movie:550")),
        ).repository.exportBackup() ?: error("a library with a smart list exported nothing")

        val block = Json.parseToJsonElement(payloadMap(payload).getValue("smartLists")).jsonObject
        val entry = block.getValue("smart-uuid").jsonObject
        assertThat(entry.getValue("definition").jsonObject)
            .containsEntry("scope", JsonPrimitive("movies"))
        assertThat(entry.getValue("hidden").jsonArray.map { it.jsonPrimitive.content })
            .containsExactly("movie:550")
    }

    @Test
    fun `a definition that needs repair keeps the bytes it could not read`() = runTest {
        val payload = fixture(
            summaries = listOf(
                summary(id = 7L, name = "أفلام", sortOrder = 0, createdAt = 1L, sourceId = null),
            ),
            smartDefinitions = listOf(
                SmartListDefinitionEntity(
                    listId = 7L,
                    schemaVersion = 2,
                    payload = """{"schemaVersion":2,"scope":"movies"}""",
                    needsRepair = true,
                    sourcePayload = """{"schemaVersion":2,"scope":"movies","genres":[18]}""",
                    createdAt = 1L,
                    updatedAt = 2L,
                ),
            ),
        ).repository.exportBackup() ?: error("a library with a smart list exported nothing")

        val block = Json.parseToJsonElement(payloadMap(payload).getValue("smartLists")).jsonObject
        // A list that never had a web id is addressed exactly like its tab (`app-<id>`).
        val entry = block.getValue("app-7").jsonObject
        assertThat(entry.getValue("definition").jsonObject).containsKey("genres")
    }
}

// ---- Fixed instants, so the date assertions are reproducible on any machine ----

private val SERIES_WATCHED_AT: Long = Instant.parse("2025-08-13T10:30:00Z").toEpochMilli()
private val MOVIE_WATCHED_AT: Long = Instant.parse("2024-12-31T20:00:00Z").toEpochMilli()
private const val ITEM_WATCHED_DATE: Long = 1_700_000_000_000L

/** The day the user meant when the epoch was recorded, in the device's own zone. */
private fun dayOf(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

/** Every payload value is a string; this flattens the object so keys can be compared byte-exact. */
private fun payloadMap(payload: String): Map<String, String> =
    Json.parseToJsonElement(payload).jsonObject.mapValues { (_, value) -> value.jsonPrimitive.content }

// ---- Fixtures ----

/** The repository under test plus the two fakes whose reads are observable effects. */
private class ExportFixture(
    val repository: WebExportRepositoryImpl,
    val listDao: ExportListDao,
    val folderDao: ExportFolderDao,
)

private fun fixture(
    summaries: List<CustomListSummary> = emptyList(),
    items: Map<Long, List<CustomListItemEntity>> = emptyMap(),
    folders: List<ListFolderEntity> = emptyList(),
    titles: List<UserMediaEntity> = emptyList(),
    episodes: List<EpisodeEntity> = emptyList(),
    people: List<FavoritePersonEntity> = emptyList(),
    subscriptions: List<NotificationFollowEntity> = emptyList(),
    watchedFollows: List<WatchedFollowRow> = emptyList(),
    posters: Map<String, String> = emptyMap(),
    smartDefinitions: List<SmartListDefinitionEntity> = emptyList(),
    smartTargets: Map<Long, List<String>> = emptyMap(),
): ExportFixture {
    val listDao = ExportListDao(summaries, items)
    val folderDao = ExportFolderDao(folders)
    return ExportFixture(
        repository = WebExportRepositoryImpl(
            customListDao = listDao,
            listFolderDao = folderDao,
            userMediaDao = ExportUserMediaDao(titles),
            episodeDao = ExportEpisodeDao(episodes),
            favoritePersonDao = ExportPersonDao(people),
            notificationFollowDao = ExportSubscriptionDao(subscriptions, watchedFollows),
            smartListDao = ExportSmartListDao(smartDefinitions, smartTargets),
            seasonNumberingDao = com.alfifi.tvtracker.core.data.repository.FakeSeasonNumberingDao(),
            customPosters = ExportPosters(posters),
        ),
        listDao = listDao,
        folderDao = folderDao,
    )
}

/**
 * The full library every wire-shape assertion reads. Rows are deliberately seeded out of order
 * (folders and lists) so the writer's own sortOrder rules decide what the payload looks like.
 */
private fun fullFixture(): ExportFixture = fixture(
    folders = listOf(
        folder(id = 2L, name = "مجلد", sortOrder = 9, createdAt = 5_000L),
        folder(id = 7L, name = "آخر", sortOrder = 0, createdAt = 6_000L),
    ),
    summaries = listOf(
        summary(
            id = 1L,
            name = "قائمتي",
            folderId = 2L,
            viewMode = "list",
            contentType = "movies",
            fieldsConfig = ListFieldsCodec.encode(
                setOf(ListField.TITLE, ListField.PERSONAL_RATING, ListField.ADULT, ListField.IMAGE),
            ),
            sortOrder = 2,
            createdAt = 2_000L,
        ),
        summary(
            id = 3L,
            name = "من الويب",
            viewMode = "cards",
            sortOrder = 1,
            createdAt = 3_000L,
            sourceId = "web-list-uuid",
        ),
    ),
    items = mapOf(
        1L to listOf(
            item(
                listId = 1L,
                itemKey = "movie:603",
                position = 0,
                personalRating = 8.5,
                isLiked = true,
                review = "ممتاز",
                watchedDate = ITEM_WATCHED_DATE,
                reviewed = true,
                customImageSource = "data:image/png;base64,BB",
                secondaryImageSource = "data:image/png;base64,CC",
            ),
        ),
        3L to listOf(item(listId = 3L, itemKey = "tv:76479", position = 0)),
    ),
    titles = listOf(
        titleRow(
            mediaId = 1396L,
            mediaType = "tv",
            userRating = 9.0,
            review = "أفضل مسلسل",
            isLiked = true,
            isWatched = true,
            watchedAt = SERIES_WATCHED_AT,
        ),
        titleRow(
            mediaId = 603L,
            mediaType = "movie",
            isInWatchlist = true,
            isWatched = true,
            watchedAt = MOVIE_WATCHED_AT,
        ),
        titleRow(mediaId = 99L, mediaType = "movie"),
    ),
    people = listOf(person(22L, "Bryan Cranston", "/p.jpg", "[11,22]")),
    subscriptions = listOf(
        subscription(
            mediaId = 76479L,
            mediaType = "tv",
            title = "The Boys",
            posterPath = "/boys.jpg",
            createdAt = Instant.parse("2025-01-02T03:04:05Z").toEpochMilli(),
            lastSeenSeason = 5,
            lastSeenEpisode = 8,
            notifyEpisodes = false,
            notifyPremieres = true,
        ),
        subscription(
            mediaId = 550L,
            mediaType = "movie",
            title = "Fight Club",
            posterPath = null,
            createdAt = 0L,
            lastSeenSeason = 2,
            lastSeenEpisode = null,
        ),
    ),
    posters = mapOf("movie_603" to "data:image/png;base64,AA"),
)

// ---- Entity builders (named arguments mirror the columns the export reads) ----

private fun summary(
    id: Long,
    name: String,
    folderId: Long? = null,
    viewMode: String = "cards",
    contentType: String? = null,
    fieldsConfig: String? = null,
    sortOrder: Int,
    createdAt: Long,
    sourceId: String? = null,
): CustomListSummary = CustomListSummary(
    id = id,
    name = name,
    description = null,
    coverUrl = null,
    createdAt = createdAt,
    sortOrder = sortOrder,
    itemCount = 0,
    fieldsConfig = fieldsConfig,
    folderId = folderId,
    viewMode = viewMode,
    contentType = contentType,
    sourceId = sourceId,
)

private fun folder(id: Long, name: String, sortOrder: Int, createdAt: Long): ListFolderEntity =
    ListFolderEntity(id = id, name = name, sortOrder = sortOrder, createdAt = createdAt)

private fun item(
    listId: Long,
    itemKey: String,
    position: Int,
    personalRating: Double? = null,
    isLiked: Boolean = false,
    review: String? = null,
    watchedDate: Long? = null,
    reviewed: Boolean = false,
    customImageSource: String? = null,
    secondaryImageSource: String? = null,
): CustomListItemEntity = CustomListItemEntity(
    listId = listId,
    itemKey = itemKey,
    itemType = itemKey.substringBefore(':'),
    position = position,
    title = "عنوان",
    imageKind = "poster",
    addedAt = 8_000L,
    personalRating = personalRating,
    isLiked = isLiked,
    review = review,
    watchedDate = watchedDate,
    reviewed = reviewed,
    customImageSource = customImageSource,
    secondaryImageSource = secondaryImageSource,
)

private fun titleRow(
    mediaId: Long,
    mediaType: String,
    userRating: Double? = null,
    review: String? = null,
    isLiked: Boolean = false,
    isInWatchlist: Boolean = false,
    isWatched: Boolean = false,
    watchedAt: Long? = null,
): UserMediaEntity = UserMediaEntity(
    mediaId = mediaId,
    mediaType = mediaType,
    title = "عنوان",
    posterPath = null,
    backdropPath = null,
    userRating = userRating,
    review = review,
    isLiked = isLiked,
    isInWatchlist = isInWatchlist,
    isWatched = isWatched,
    watchedAt = watchedAt,
    createdAt = 0L,
    updatedAt = 0L,
)

private fun person(
    personId: Long,
    name: String,
    profilePath: String?,
    workIds: String,
): FavoritePersonEntity = FavoritePersonEntity(
    personId = personId,
    name = name,
    profilePath = profilePath,
    lastCheckedWorkIds = workIds,
    addedAt = 7_000L,
)

private fun subscription(
    mediaId: Long,
    mediaType: String,
    title: String,
    posterPath: String?,
    createdAt: Long,
    lastSeenSeason: Int?,
    lastSeenEpisode: Int?,
    notifyEpisodes: Boolean = true,
    notifyPremieres: Boolean = true,
): NotificationFollowEntity = NotificationFollowEntity(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = posterPath,
    createdAt = createdAt,
    notifyEpisodes = notifyEpisodes,
    notifyPremieres = notifyPremieres,
    lastSeenSeason = lastSeenSeason,
    lastSeenEpisode = lastSeenEpisode,
)

// ---- DAO doubles: the export path only reads, so each fake backs its reads and records them ----

private class ExportListDao(
    private val summaries: List<CustomListSummary> = emptyList(),
    private val items: Map<Long, List<CustomListItemEntity>> = emptyMap(),
) : CustomListDao {

    val itemsOfCalls = mutableListOf<Long>()

    /** The single-row read serves the editors; these fakes are read through the flow. */
    override suspend fun summary(id: Long): CustomListSummary? = null

    override fun observeSummaries(): Flow<List<CustomListSummary>> = flowOf(summaries)

    override suspend fun itemsOf(listId: Long): List<CustomListItemEntity> {
        itemsOfCalls += listId
        return items[listId].orEmpty()
    }

    override fun observeLists(): Flow<List<CustomListEntity>> = unused()
    override fun observeItems(listId: Long): Flow<List<CustomListItemEntity>> = unused()
    override suspend fun get(id: Long): CustomListEntity? = unused()
    override fun observeListIdsFor(itemKey: String): Flow<List<Long>> = unused()
    override suspend fun itemKeysOf(listId: Long): List<String> = unused()
    override suspend fun maxPosition(listId: Long): Int = unused()
    override suspend fun item(listId: Long, itemKey: String): CustomListItemEntity? = unused()
    override suspend fun maxSortOrder(): Int = unused()
    override suspend fun maxSortOrderInFolder(folderId: Long): Int = unused()
    override suspend fun bySourceId(sourceId: String): CustomListEntity? = unused()
    override suspend fun upsertList(entity: CustomListEntity): Long = unused()
    override suspend fun updateListFields(
        id: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        updatedAt: Long,
    ) = unused()
    override suspend fun rename(id: Long, name: String, updatedAt: Long) = unused()
    override suspend fun updateFieldsConfig(id: Long, config: String?, updatedAt: Long) = unused()
    override suspend fun updateDescription(id: Long, description: String?, updatedAt: Long) = unused()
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
    override suspend fun updateSortOrder(id: Long, sortOrder: Int) = unused()
    override suspend fun insertItems(items: List<CustomListItemEntity>) = unused()
    override suspend fun insertItemsIgnoring(items: List<CustomListItemEntity>): List<Long> = unused()
    override suspend fun upsertItem(entity: CustomListItemEntity) = unused()
    override suspend fun updatePosition(listId: Long, itemKey: String, position: Int) = unused()
    override suspend fun updateItemRating(listId: Long, itemKey: String, rating: Double?) = unused()
    override suspend fun updateItemPersonal(
        listId: Long,
        itemKey: String,
        rating: Double?,
        isLiked: Boolean,
        review: String?,
        watchedDate: Long?,
        reviewed: Boolean,
    ) = unused()
    override suspend fun updateItemImage(listId: Long, itemKey: String, path: String?) = unused()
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
    override suspend fun deleteList(id: Long) = unused()
    override suspend fun deleteItemsOfList(listId: Long) = unused()
    override suspend fun deleteItem(listId: Long, itemKey: String) = unused()
    override fun observeListCount(): Flow<Int> = unused()
    override fun observeMaxItemsInList(): Flow<Int> = unused()
}

private class ExportFolderDao(
    private val folders: List<ListFolderEntity> = emptyList(),
) : ListFolderDao {

    val getCalls = mutableListOf<Long>()

    override suspend fun all(): List<ListFolderEntity> = folders

    override suspend fun get(id: Long): ListFolderEntity? {
        getCalls += id
        return folders.firstOrNull { it.id == id }
    }

    override fun observeAll(): Flow<List<ListFolderEntity>> = unused()
    override suspend fun bySourceId(sourceId: String): ListFolderEntity? = unused()
    override fun observeCount(): Flow<Int> = unused()
    override suspend fun upsert(entity: ListFolderEntity): Long = unused()
    override suspend fun rename(id: Long, name: String, updatedAt: Long) = unused()
    override suspend fun moveTo(id: Long, parentId: Long?, updatedAt: Long) = unused()
    override suspend fun updateSortOrder(id: Long, sortOrder: Int) = unused()
    override suspend fun maxRootSortOrder(): Int = unused()
    override suspend fun maxSortOrderIn(parentId: Long): Int = unused()
    override suspend fun delete(id: Long) = unused()
}

private class ExportUserMediaDao(
    private val rows: List<UserMediaEntity> = emptyList(),
) : UserMediaDao {

    override fun observeAllRows(): Flow<List<UserMediaEntity>> = flowOf(rows)

    override fun observeShowShelf(): Flow<List<LibraryShowRow>> = unused()
    override suspend fun recommendationSignals(): List<RecommendationSignalRow> = unused()
    override suspend fun personalTitles(): List<PersonalTitleRow> = rows
        .filter { row ->
            // Mirrors the SQL predicate: any decision, including a review with no score.
            row.userRating != null || row.isLiked || row.isWatched || row.isInWatchlist ||
                !row.review.isNullOrBlank()
        }
        .map {
            PersonalTitleRow(
                mediaId = it.mediaId,
                mediaType = it.mediaType,
                userRating = it.userRating,
                isLiked = it.isLiked,
                review = it.review,
                isWatched = it.isWatched,
                watchedAt = it.watchedAt,
                isInWatchlist = it.isInWatchlist,
            )
        }

    override fun observeByType(mediaType: String): Flow<List<UserMediaEntity>> = unused()
    override suspend fun watchedOrWatchlistMovieReleases(): List<UserMediaEntity> = emptyList()
    override fun observeWatchlist(mediaType: String): Flow<List<UserMediaEntity>> = unused()
    override fun observeWatchlistAll(): Flow<List<UserMediaEntity>> = unused()
    override fun observeWatched(mediaType: String): Flow<List<UserMediaEntity>> = unused()
    override fun observeWatchedAll(): Flow<List<UserMediaEntity>> = unused()
    override fun observeRated(): Flow<List<UserMediaEntity>> = unused()
    override fun observeLiked(): Flow<List<UserMediaEntity>> = unused()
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
    override fun observeRatedCount(mediaType: String?): Flow<Int> = unused()
    override fun observeWatchlistCount(mediaType: String?): Flow<Int> = unused()
    override fun observeLikedCount(mediaType: String?): Flow<Int> = unused()
    override fun observeWatchedMovieCount(): Flow<Int> = unused()
    override fun observeWatchedSeriesCount(): Flow<Int> = unused()

    override fun observeProfileCounts(): Flow<ProfileCounts> =
        flowOf(ProfileCounts(0, 0, 0, 0, 0))

    override fun observePerfectRatedCount(scale: Double): Flow<Int> = unused()
    override fun observeLowRatingCount(): Flow<Int> = unused()
    override fun observeClassicMovieCount(before: String): Flow<Int> = unused()
    override suspend fun countWatchedMoviesSince(since: Long): Int = unused()
}

private class ExportPersonDao(
    private val rows: List<FavoritePersonEntity> = emptyList(),
) : FavoritePersonDao {

    override suspend fun all(): List<FavoritePersonEntity> = rows

    override fun observeAll(): Flow<List<FavoritePersonEntity>> = unused()
    override fun observe(personId: Long): Flow<FavoritePersonEntity?> = unused()
    override suspend fun upsert(entity: FavoritePersonEntity) = unused()
    override suspend fun setCheckedWorks(personId: Long, workIds: String) = unused()
    override fun observeCount(): Flow<Int> = unused()
    override suspend fun remove(personId: Long) = unused()
}

private class ExportSubscriptionDao(
    private val rows: List<NotificationFollowEntity> = emptyList(),
    private val watched: List<WatchedFollowRow> = emptyList(),
) : NotificationFollowDao {

    override suspend fun all(): List<NotificationFollowEntity> = rows

    override fun observeAll(): Flow<List<NotificationFollowEntity>> = unused()
    override suspend fun get(
        mediaId: Long,
        mediaType: String,
    ): NotificationFollowEntity? = unused()
    override fun observeForMedia(
        mediaId: Long,
        mediaType: String,
    ): Flow<NotificationFollowEntity?> = unused()
    override fun observeCount(): Flow<Int> = unused()
    override suspend fun upsert(entity: NotificationFollowEntity) = unused()
    override suspend fun remove(mediaId: Long, mediaType: String) = unused()
    override fun observeWatchedFollows(): Flow<List<WatchedFollowRow>> = flowOf(watched)
    override suspend fun watchedFollows(): List<WatchedFollowRow> = watched
}

private class ExportPosters(
    private val sources: Map<String, String> = emptyMap(),
) : CustomPosterRepository {

    override val overrides: Flow<Map<String, String>> = flowOf(emptyMap())

    override suspend fun cloudSources(): Map<String, String> = sources

    override suspend fun setPoster(mediaType: String, mediaId: Long, url: String): String? = unused()
    override suspend fun clearPoster(mediaType: String, mediaId: Long): String? = unused()
}

/** Smart-list fixture: definitions and their exceptions, keyed by list id. */
internal class ExportSmartListDao(
    private val definitions: List<SmartListDefinitionEntity> = emptyList(),
    private val targets: Map<Long, List<String>> = emptyMap(),
) : SmartListDao() {
    override suspend fun readPage(query: SupportSQLiteQuery): List<SmartListItemRow> = emptyList()

    override suspend fun readPreview(query: SupportSQLiteQuery): SmartListPreviewRow? = null

    override fun observeDefinition(listId: Long): Flow<SmartListDefinitionEntity?> =
        flowOf(definitions.firstOrNull { it.listId == listId })

    override fun observeAllDefinitions(): Flow<List<SmartListDefinitionEntity>> = flowOf(definitions)

    override fun observeTargets(listId: Long): Flow<List<String>> = flowOf(targets[listId].orEmpty())

    override suspend fun upsertDefinition(definition: SmartListDefinitionEntity) = Unit

    override suspend fun deleteDefinition(listId: Long) = Unit

    override suspend fun insertException(exclusion: SmartListExclusionEntity) = Unit

    override suspend fun clearExceptions(listId: Long) = Unit

    override suspend fun deleteException(listId: Long, targetKey: String) = Unit

    override suspend fun definition(listId: Long): SmartListDefinitionEntity? =
        definitions.firstOrNull { it.listId == listId }

    override suspend fun definitionIds(): List<Long> = definitions.map { it.listId }

    override suspend fun revision(): Long = 0L

    override fun observeRevision(): Flow<Long> = flowOf(0L)

    override fun observeResults(
        listId: Long,
        limit: Int,
        offset: Int,
    ): Flow<List<SmartListResultEntity>> = flowOf(emptyList())

    override fun observeResultsMatching(
        listId: Long,
        needle: String,
        limit: Int,
        offset: Int,
    ): Flow<List<SmartListResultEntity>> = flowOf(emptyList())

    override fun observeMatchCount(listId: Long, needle: String): Flow<Int> = flowOf(0)

    override suspend fun rowsWithoutSnapshot(
        listId: Long,
        window: Int,
        limit: Int,
    ): List<SmartListResultEntity> = emptyList()

    override fun observeUnsnapshotted(listId: Long, window: Int): Flow<Int> = flowOf(0)

    override fun observeSnapshots(): Flow<List<SmartItemSnapshotEntity>> = flowOf(emptyList())

    override suspend fun upsertSnapshot(snapshot: SmartItemSnapshotEntity) = Unit

    override fun observeStats(listId: Long): Flow<SmartListStatsEntity?> = flowOf(null)

    override fun observeAllStats(): Flow<List<SmartListStatsEntity>> = flowOf(emptyList())

    override suspend fun stats(listId: Long): SmartListStatsEntity? = null

    override suspend fun clearResults(listId: Long) = Unit

    override suspend fun insertResults(rows: List<SmartListResultEntity>) = Unit

    override suspend fun upsertStats(stats: SmartListStatsEntity) = Unit

    override suspend fun clearStats(listId: Long) = Unit
}

/** Read-only episode fixture: the export only ever asks for the rows that carry user data. */
private class ExportEpisodeDao(private val rows: List<EpisodeEntity>) : EpisodeDao {
    override suspend fun tasteSummary(): List<EpisodeTasteProjection> = emptyList()

    override suspend fun missingArtwork(limit: Int, retryBefore: Long): List<EpisodeEntity> = emptyList()

    override suspend fun allWithUserData(): List<EpisodeEntity> = rows

    override fun observeForShow(showId: Long, mediaType: String): Flow<List<EpisodeEntity>> = unused()

    override suspend fun allForShow(showId: Long, mediaType: String): List<EpisodeEntity> = unused()

    override suspend fun watchedFor(showId: Long, mediaType: String): List<EpisodeEntity> = unused()

    override fun observeWatched(): Flow<List<EpisodeEntity>> = unused()

    override fun observeRated(): Flow<List<EpisodeEntity>> = unused()

    override fun observeRatedCount(mediaType: String?): Flow<Int> = unused()

    override suspend fun get(showId: Long, mediaType: String, season: Int, episode: Int): EpisodeEntity? = unused()

    override suspend fun upsertAll(shown: List<EpisodeEntity>) = unused()

    override suspend fun countWatched(showId: Long): Int = unused()

    override fun observeWatchedCount(mediaType: String?): Flow<Int> = unused()

    override fun observeWatchedShowsCount(): Flow<Int> = unused()

    override fun observeLikedCount(mediaType: String?): Flow<Int> = unused()

    override fun observeSealedSpine(mediaType: String?): Flow<List<SpineCompletionRow>> = unused()

    override suspend fun countWatchedSince(since: Long): Int = unused()
}

private fun unused(): Nothing = error("not used by WebExportRepositoryImplTest")
