package com.alfifi.tvtracker.core.data.webimport

import android.util.Base64
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.database.dao.PersonalTitleRow
import com.alfifi.tvtracker.core.database.dao.SeasonNumberingDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.dao.WatchedFollowRow
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.NotificationFollowEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.domain.repository.WebExportRepository
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Builds the web-shaped payload from the app's own rows.
 *
 * Everything is read through the same projections the screen uses (`observeSummaries` + the folder
 * table), so the export cannot disagree with what the user sees, and no extra DAO surface is added
 * for a one-way path.
 *
 * The personal library is written back too: the web keeps it in a *second* store (the flat
 * `rating_tv_*` / `like_*` keys and `notification_subscriptions`), so a lists-only export would
 * hand the web a backup that silently forgets every rating made outside a list.
 */
@Singleton
@Suppress("TooManyFunctions") // one writer per export shape; splitting them would only move the DAO reads.
class WebExportRepositoryImpl @Inject constructor(
    private val customListDao: CustomListDao,
    private val listFolderDao: ListFolderDao,
    private val userMediaDao: UserMediaDao,
    private val episodeDao: EpisodeDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val notificationFollowDao: NotificationFollowDao,
    private val smartListDao: SmartListDao,
    private val seasonNumberingDao: SeasonNumberingDao,
    private val customPosters: CustomPosterRepository,
) : WebExportRepository {

    override suspend fun exportBackup(): String? {
        val summaries = customListDao.observeSummaries().first()
        // Metadata-only rows exist for shows whose episodes were logged; they carry no decision
        // and must not turn an otherwise empty backup into a non-empty one.
        // A projected read that drops the metadata-only rows in SQL: the backup never carried them,
        // and pulling the whole table to filter it in Kotlin was the widest read in the app.
        val titles = userMediaDao.personalTitles()
        val episodes = episodeDao.allWithUserData()
        val people = favoritePersonDao.all()
        // The stored rows are the web ledger (last-known pointers, per-title flags); the titles
        // the scan now follows by derivation join them, so a watched library exports its
        // subscriptions even though no row was ever toggled into being. A derived row with no
        // name yet (a series known only through its episodes) has nothing the web can title,
        // so it stays out — its watched episodes already carry it into the backup.
        val storedSubscriptions = notificationFollowDao.all()
        val storedKeys = storedSubscriptions.mapTo(mutableSetOf()) { it.mediaId to it.mediaType }
        val subscriptions = storedSubscriptions.map { it.toRow() } +
            notificationFollowDao.watchedFollows()
                .filter { (it.mediaId to it.mediaType) !in storedKeys && it.title.isNotBlank() }
                .map { it.toRow() }
        val titlePosters = customPosters.cloudSources()
        val smartLists = smartListRows(summaries)
        val hasLibrary = listOf(summaries, titles, people, subscriptions, episodes)
            .any { it.isNotEmpty() } || listFolderDao.all().isNotEmpty()
        if (!hasLibrary && titlePosters.isEmpty()) return null
        return write(
            folders = listFolderDao.all(),
            lists = summaries,
            items = summaries.flatMap { summary -> itemsOf(summary.id) },
            titles = titles.map { it.toRow() },
            episodes = episodes.withSealedTotals().map { it.toRow() },
            favoritePeople = people.map { it.toRow() },
            subscriptions = subscriptions,
            titlePosters = titlePosters,
            smartLists = smartLists,
            includeWatchlist = true,
        )
    }

    /**
     * The saved definitions and their exceptions, linked to a list by the id the tab is written with.
     *
     * A definition lives in its own table, so without this the web backup carried the list row and
     * nothing else: a restore on another device brought every smart list back as an empty manual
     * list. A list that was never exported with a tab (it cannot happen — the join is the summary
     * list) simply contributes nothing.
     */
    private suspend fun smartListRows(summaries: List<CustomListSummary>): List<WebWire.WebSmartListRow> {
        val sourceByListId = summaries.associate { it.id to it.sourceId }
        return smartListDao.observeAllDefinitions().first().mapNotNull { definition ->
            // A definition without a summary row has no tab and nothing to link it to; a summary
            // whose `sourceId` is NULL still exports, under the same `app-<id>` its tab carries.
            if (definition.listId !in sourceByListId) return@mapNotNull null
            val sourceId = sourceByListId[definition.listId]
            WebWire.WebSmartListRow(
                sourceId = sourceId ?: "app-${definition.listId}",
                payload = definition.exportPayload(),
                hidden = smartListDao.observeTargets(definition.listId).first(),
            )
        }
    }

    override suspend fun shareLinkPayload(listId: Long): String? {
        val summary = customListDao.observeSummaries().first().firstOrNull { it.id == listId }
            ?: return null
        val rows = customListDao.itemsOf(listId)
        // The app's list view needs a title and a poster per row; keys alone made the link open
        // into a bare set of counts. Four short fields per item keep the link under ~2KB.
        val items = JSONArray().apply {
            rows.forEach { row ->
                put(
                    JSONObject().apply {
                        put("k", row.itemKey)
                        row.title.takeIf { it.isNotBlank() }?.let { put("t", it) }
                        row.imagePath?.takeIf { it.isNotBlank() }?.let { put("p", it) }
                        row.metaJson
                            ?.let { raw -> runCatching { JSONObject(raw).optInt("year", 0) }.getOrNull() }
                            ?.takeIf { it > 0 }
                            ?.let { put("y", it) }
                    },
                )
            }
        }
        val document = JSONObject().apply {
            put("id", summary.id)
            put("name", summary.name)
            summary.contentType?.let { put("contentType", it) }
            put("viewType", summary.viewMode)
            put("items", items)
            summary.description?.takeIf { it.isNotBlank() }?.let { text ->
                put("details", JSONObject().put("summary", text))
            }
        }
        return Base64.encodeToString(document.toString().toByteArray(), Base64.NO_WRAP)
    }

    override suspend fun exportList(listId: Long): String? {
        val summary = customListDao.observeSummaries().first().firstOrNull { it.id == listId }
            ?: return null
        val folder = summary.folderId?.let { listFolderDao.get(it) }
        // A single-list payload is a share link in spirit: only this list travels, so the personal
        // library is deliberately left out rather than pasted onto one list's payload.
        return write(
            folders = listOfNotNull(folder),
            lists = listOf(summary),
            items = itemsOf(listId),
            includeWatchlist = false,
        )
    }

    private suspend fun itemsOf(listId: Long): List<WebItemRow> =
        customListDao.itemsOf(listId).map { it.toRow() }

    private fun write(
        folders: List<ListFolderEntity>,
        lists: List<CustomListSummary>,
        items: List<WebItemRow>,
        titles: List<WebTitleRow> = emptyList(),
        episodes: List<WebEpisodeRecord> = emptyList(),
        favoritePeople: List<WebFavoritePersonRow> = emptyList(),
        subscriptions: List<WebSubscriptionRow> = emptyList(),
        titlePosters: Map<String, String> = emptyMap(),
        smartLists: List<WebWire.WebSmartListRow> = emptyList(),
        includeWatchlist: Boolean = true,
    ): String = WebBackupWriter.write(
        folders = folders.map { it.toRow() },
        lists = lists.map { it.toRow() },
        items = items,
        titles = titles,
        episodes = episodes,
        favoritePeople = favoritePeople,
        subscriptions = subscriptions,
        titlePosters = titlePosters,
        smartLists = smartLists,
        includeWatchlist = includeWatchlist,
    )

    /**
     * The payload to write for a definition: a repair row keeps the bytes it could not read, so the
     * fact that it needs repair survives the trip instead of a guessed replacement definition.
     */
    private fun SmartListDefinitionEntity.exportPayload(): String =
        if (needsRepair) sourcePayload ?: payload else payload

    private fun ListFolderEntity.toRow() = WebFolderRow(
        id = id,
        sourceId = sourceId,
        name = name,
        parentId = parentId,
        sortOrder = sortOrder,
        createdAt = createdAt,
    )

    private fun CustomListSummary.toRow() = WebListRow(
        id = id,
        sourceId = sourceId,
        name = name,
        folderId = folderId,
        viewMode = viewMode,
        contentType = contentType,
        fieldsConfig = fieldsConfig,
        sortOrder = sortOrder,
        createdAt = createdAt,
    )

    private fun CustomListItemEntity.toRow() = WebItemRow(
        listId = listId,
        itemKey = itemKey,
        position = position,
        personalRating = personalRating,
        isLiked = isLiked,
        review = review,
        watchedDate = watchedDate,
        reviewed = reviewed,
        customImageSource = customImageSource,
        secondaryImageSource = secondaryImageSource,
    )

    private fun PersonalTitleRow.toRow() = WebTitleRow(
        mediaId = mediaId,
        mediaType = mediaType,
        userRating = userRating,
        isLiked = isLiked,
        review = review,
        isWatched = isWatched,
        watchedAt = watchedAt,
        isInWatchlist = isInWatchlist,
    )

    /**
     * Each row with its season's canonical count: the wire's `st` is the seal's number, not the
     * stale `seasonTotal` a row may carry from before the season grew.
     */
    private suspend fun List<EpisodeEntity>.withSealedTotals(): List<Pair<EpisodeEntity, Int?>> =
        map { row ->
            val seal = seasonNumberingDao.seal(row.showId, row.mediaType, row.season)
            row to (seal?.takeIf { it.sealedAt != null }?.count ?: row.seasonTotal)
        }

    private fun Pair<EpisodeEntity, Int?>.toRow(): WebEpisodeRecord {
        val (episode, seasonTotal) = this
        return WebEpisodeRecord(
            showId = episode.showId,
            mediaType = episode.mediaType,
            season = episode.season,
            episode = episode.episode,
            isWatched = episode.isWatched,
            watchedAt = episode.watchedAt,
            userRating = episode.userRating,
            ratedAt = episode.ratedAt,
            isLiked = episode.isLiked,
            review = episode.review,
            seasonTotal = seasonTotal,
        )
    }

    private fun FavoritePersonEntity.toRow() = WebFavoritePersonRow(
        personId = personId,
        name = name,
        profilePath = profilePath,
        lastCheckedWorkIds = lastCheckedWorkIds,
    )

    private fun NotificationFollowEntity.toRow() = WebSubscriptionRow(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        lastKnownSeason = lastSeenSeason,
        lastKnownEpisode = lastSeenSeason
            ?.let { season -> lastSeenEpisode?.let { episode -> "S${season}E$episode" } },
        lastAnnouncedSeason = lastSeenSeason,
        notifyNewSeason = notifyPremieres,
        notifyNewEpisodes = notifyEpisodes,
        createdAt = createdAt,
    )

    /** A derived follow carries no last-known pointer and no per-title mute: both default on. */
    private fun WatchedFollowRow.toRow() = WebSubscriptionRow(
        mediaId = mediaId,
        mediaType = mediaType,
        title = title,
        posterPath = posterPath,
        lastKnownSeason = null,
        lastKnownEpisode = null,
        lastAnnouncedSeason = null,
        notifyNewSeason = true,
        notifyNewEpisodes = true,
        createdAt = createdAt,
    )
}
