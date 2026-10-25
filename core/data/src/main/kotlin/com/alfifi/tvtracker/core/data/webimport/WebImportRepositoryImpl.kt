package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.NotificationSubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.NotificationSubscriptionEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one door through which a web user's lists enter the app.
 *
 * The import is idempotent by construction: folders and lists are matched through the web UUID they
 * carry, and items through `listId + itemKey`. Re-importing the same backup therefore reports
 * `listsMerged`/`itemsSkipped` instead of creating twins.
 *
 * Rows are written inside one transaction; posters are fetched **after** it, because a download
 * must never hold the database open. An item whose snapshot is not known yet is stored with its
 * `itemKey` as the temporary title — the explicit "needs enrichment" marker the DAO queries
 * (`unenrichedItems`), which the UI renders as a loading placeholder rather than as raw text.
 */
@Singleton
class WebImportRepositoryImpl @Inject constructor(
    private val customListDao: CustomListDao,
    private val listFolderDao: ListFolderDao,
    private val userMediaDao: UserMediaDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val notificationSubscriptionDao: NotificationSubscriptionDao,
    private val detailsRepository: DetailsRepository,
    private val imageStore: WebImageStore,
    private val transactionRunner: TransactionRunner,
) : WebImportRepository {

    override suspend fun inspect(payload: String): WebImportPreview? {
        val backup = WebBackupReader.read(payload) ?: return null
        val plan = WebImportPlanner.plan(backup)
        if (plan.lists.isEmpty() && plan.folders.isEmpty() && plan.userMedia.isEmpty()) return null
        return WebImportPreview(
            source = sourceOf(backup),
            listNames = plan.lists.map { it.name },
            folderCount = plan.folders.size,
            itemCount = plan.itemCount,
            ratingCount = plan.ratingCount,
            imageCount = plan.imageCount,
            titleCount = plan.userMedia.size,
            favoritePeopleCount = plan.favoritePeople.size,
            subscriptionCount = plan.subscriptions.size,
            alreadyImportedLists = plan.lists.count { customListDao.bySourceId(it.sourceId) != null },
        )
    }

    override suspend fun import(
        payload: String,
        source: WebImportSource,
        mode: WebImportMode,
    ): WebImportReport? {
        val backup = WebBackupReader.read(payload) ?: return null
        val plan = WebImportPlanner.plan(backup)
        if (plan.lists.isEmpty() && plan.folders.isEmpty() && plan.userMedia.isEmpty()) return null

        val counters = Counters()
        val imageJobs = mutableListOf<ImageJob>()
        transactionRunner.run {
            val folderIds = importFolders(plan, counters)
            plan.lists.forEach { list -> importList(list, folderIds, mode, counters, imageJobs) }
            // The per-title state is written first and enriched afterwards: a network failure then
            // leaves the row (and therefore every count) intact, only without its metadata.
            importTitles(plan, counters)
            importFavoritePeople(plan, counters)
            importSubscriptions(plan, counters)
        }
        val imageFailures = storeImages(imageJobs, counters)
        enrichTitles(plan, counters)

        return WebImportReport(
            source = source,
            foldersCreated = counters.foldersCreated,
            listsCreated = counters.listsCreated,
            listsMerged = counters.listsMerged,
            itemsImported = counters.itemsImported,
            itemsSkipped = counters.itemsSkipped,
            ratingsImported = counters.ratingsImported,
            imagesImported = counters.imagesImported,
            imagesFailed = imageFailures,
            titlesImported = counters.titlesImported,
            titlesEnriched = counters.titlesEnriched,
            titlesUnresolved = counters.titlesImported - counters.titlesEnriched,
            favoritePeopleImported = counters.favoritePeopleImported,
            subscriptionsImported = counters.subscriptionsImported,
            pendingEnrichment = counters.itemsImported,
            warnings = plan.warnings,
        )
    }

    /**
     * Writes one `user_media` row per title the details pages knew about.
     *
     * The title starts as the item key — the same "not filled in yet" marker list items use — so a
     * title whose details never arrive still carries the user's rating, like and review instead of
     * disappearing. [enrichTitles] replaces the marker once TMDB answers.
     *
     * A row that already exists keeps its `isInWatchlist` and its own snapshot: the import must not
     * silently remove a title from a watchlist the user built inside the app.
     */
    private suspend fun importTitles(plan: WebImportPlan, counters: Counters) {
        val stamp = now()
        plan.userMedia.forEach { planned ->
            val (mediaId, mediaType) = planned.ref.mediaKey() ?: return@forEach
            val existing = userMediaDao.get(mediaId, mediaType)
            counters.titlesImported++
            userMediaDao.upsert(
                UserMediaEntity(
                    mediaId = mediaId,
                    mediaType = mediaType,
                    title = existing?.title ?: planned.itemKey,
                    posterPath = existing?.posterPath,
                    backdropPath = existing?.backdropPath,
                    userRating = planned.rating ?: existing?.userRating,
                    review = planned.review ?: existing?.review,
                    isLiked = planned.isLiked || existing?.isLiked == true,
                    isInWatchlist = existing?.isInWatchlist ?: false,
                    isWatched = planned.isWatched || existing?.isWatched == true,
                    watchedAt = planned.watchedAt ?: existing?.watchedAt,
                    releaseDate = existing?.releaseDate,
                    imdbRating = existing?.imdbRating,
                    ratingSource = existing?.ratingSource,
                    ratedAt = planned.rating?.let { stamp } ?: existing?.ratedAt,
                    isAdult = existing?.isAdult ?: false,
                    genres = existing?.genres,
                    runtimeMinutes = existing?.runtimeMinutes,
                    createdAt = existing?.createdAt ?: stamp,
                    updatedAt = stamp,
                ),
            )
        }
    }

    /**
     * Fills the metadata the profile grids and the watch-hours estimate need.
     *
     * Run with a small bound rather than one at a time: each title's details are independent, and a
     * real library has dozens of them. The count comes from the results rather than a shared
     * counter, so the parallel writes cannot race each other.
     */
    private suspend fun enrichTitles(plan: WebImportPlan, counters: Counters) {
        val targets = plan.userMedia.take(MAX_TITLE_ENRICHMENT)
        val enriched = targets.mapParallel(MAX_TITLE_CONCURRENCY) { planned ->
            val (mediaId, mediaType) = planned.ref.mediaKey() ?: return@mapParallel false
            val existing = userMediaDao.get(mediaId, mediaType) ?: return@mapParallel false
            val details = runCatching { detailsRepository.refreshDetails(mediaType, mediaId) }
                .getOrNull() ?: return@mapParallel false
            userMediaDao.upsert(existing.withDetails(details))
            true
        }
        counters.titlesEnriched = enriched.count { it }
    }

    private suspend fun importFavoritePeople(plan: WebImportPlan, counters: Counters) {
        val stamp = now()
        plan.favoritePeople.forEach { planned ->
            favoritePersonDao.upsert(
                FavoritePersonEntity(
                    personId = planned.personId,
                    name = planned.name,
                    profilePath = planned.profilePath,
                    lastCheckedWorkIds = planned.lastCheckedWorkIds,
                    addedAt = stamp,
                ),
            )
            counters.favoritePeopleImported++
        }
    }

    private suspend fun importSubscriptions(plan: WebImportPlan, counters: Counters) {
        val stamp = now()
        plan.subscriptions.forEach { planned ->
            notificationSubscriptionDao.upsert(
                NotificationSubscriptionEntity(
                    mediaId = planned.mediaId,
                    mediaType = planned.mediaType,
                    title = planned.title,
                    posterPath = planned.posterPath,
                    createdAt = planned.createdAt ?: stamp,
                    notifyEpisodes = planned.notifyNewEpisodes,
                    notifyPremieres = planned.notifyNewSeason,
                    notifyUpcoming = true,
                    // A web backup carries history, not a baseline this build has verified.
                    primed = false,
                ),
            )
            counters.subscriptionsImported++
        }
    }

    /** Creates the folder tree parents-first; a payload-level cycle lands at the root. */
    private suspend fun importFolders(plan: WebImportPlan, counters: Counters): Map<String, Long> {
        val ids = mutableMapOf<String, Long>()
        plan.folders.forEach { folder ->
            listFolderDao.bySourceId(folder.sourceId)?.let { ids[folder.sourceId] = it.id }
        }
        var pending = plan.folders.filterNot { it.sourceId in ids }
        while (pending.isNotEmpty()) {
            val ready = pending.filter { it.parentSourceId == null || it.parentSourceId in ids }
            val batch = ready.ifEmpty { pending }
            batch.forEach { folder ->
                val parentId = folder.parentSourceId?.let { ids[it] }
                val stamp = now()
                val id = listFolderDao.upsert(
                    ListFolderEntity(
                        name = folder.name,
                        parentId = parentId,
                        sortOrder = folder.sortOrder,
                        sourceId = folder.sourceId,
                        createdAt = folder.createdAt.takeIf { it > 0 } ?: stamp,
                        updatedAt = stamp,
                    ),
                )
                ids[folder.sourceId] = id
                counters.foldersCreated++
            }
            pending = pending - batch.toSet()
        }
        return ids
    }

    private suspend fun importList(
        planned: PlannedList,
        folderIds: Map<String, Long>,
        mode: WebImportMode,
        counters: Counters,
        imageJobs: MutableList<ImageJob>,
    ) {
        val existing = customListDao.bySourceId(planned.sourceId)
        val folderId = planned.parentSourceId?.let { folderIds[it] }
        val listId = if (existing == null) {
            counters.listsCreated++
            customListDao.upsertList(
                CustomListEntity(
                    name = planned.name,
                    description = null,
                    coverUrl = null,
                    createdAt = planned.createdAt.takeIf { it > 0 } ?: now(),
                    sortOrder = customListDao.maxSortOrder() + 1,
                    fieldsConfig = ListFieldsCodec.encode(planned.fields),
                    folderId = folderId,
                    viewMode = planned.viewMode.raw,
                    contentType = planned.contentType,
                    sourceId = planned.sourceId,
                    updatedAt = now(),
                ),
            )
        } else {
            counters.listsMerged++
            customListDao.updatePresentation(
                id = existing.id,
                viewMode = planned.viewMode.raw,
                contentType = planned.contentType,
                coverMode = existing.coverMode,
                coverItemKey = existing.coverItemKey,
                updatedAt = now(),
            )
            customListDao.updateFieldsConfig(
                id = existing.id,
                config = ListFieldsCodec.encode(planned.fields),
                updatedAt = now(),
            )
            customListDao.moveToFolder(existing.id, folderId, now())
            existing.id
        }

        val present = customListDao.itemKeysOf(listId).toSet()
        var position = customListDao.maxPosition(listId) + 1
        val fresh = mutableListOf<CustomListItemEntity>()
        planned.items.forEach { item ->
            if (item.itemKey in present) {
                counters.itemsSkipped++
                if (mode == WebImportMode.REPLACE_EXISTING) {
                    applyPersonal(listId, item, counters)
                }
            } else {
                fresh += item.toEntity(listId, position++)
                counters.itemsImported++
                if (item.hasPersonalState) counters.ratingsImported++
            }
            if (item.primaryImageSource != null || item.secondaryImageSource != null) {
                imageJobs += ImageJob(listId, item.itemKey, item.primaryImageSource, item.secondaryImageSource)
            }
        }
        if (fresh.isNotEmpty()) customListDao.insertItemsIgnoring(fresh)
    }

    private suspend fun applyPersonal(listId: Long, item: PlannedItem, counters: Counters) {
        customListDao.updateItemPersonal(
            listId = listId,
            itemKey = item.itemKey,
            rating = item.personalRating,
            isLiked = item.isLiked,
            review = item.review,
            watchedDate = item.watchedDate,
            reviewed = item.reviewed,
        )
        if (item.hasPersonalState) counters.ratingsImported++
    }

    /** Downloads the posters after the transaction, one write per item. */
    private suspend fun storeImages(jobs: List<ImageJob>, counters: Counters): Int {
        var failures = 0
        jobs.forEach { job ->
            val primary = job.primarySource?.let { imageStore.store(it) }
            val secondary = job.secondarySource?.let { imageStore.store(it) }
            if (job.primarySource != null && primary == null) failures++
            if (job.secondarySource != null && secondary == null) failures++
            if (primary == null && secondary == null) return@forEach
            customListDao.updateItemImages(
                listId = job.listId,
                itemKey = job.itemKey,
                primaryPath = primary?.localUri,
                primarySource = primary?.source,
                secondaryPath = secondary?.localUri,
                secondarySource = secondary?.source,
            )
            if (primary != null) counters.imagesImported++
            if (secondary != null) counters.imagesImported++
        }
        return failures
    }

    private fun PlannedItem.toEntity(listId: Long, position: Int): CustomListItemEntity =
        CustomListItemEntity(
            listId = listId,
            itemKey = itemKey,
            itemType = ref.itemType.raw,
            position = position,
            // The key is the explicit "not enriched yet" marker the DAO and the UI both understand.
            title = itemKey,
            imageKind = ListImageKind.POSTER.name,
            personalRating = personalRating,
            addedAt = now(),
            isLiked = isLiked,
            review = review,
            watchedDate = watchedDate,
            reviewed = reviewed,
        )

    private fun sourceOf(backup: WebBackup): WebImportSource =
        if (backup.folders.isNotEmpty() || backup.lists.size > 1) {
            WebImportSource.BACKUP_FILE
        } else {
            WebImportSource.SHARE_LINK
        }

    private fun now(): Long = System.currentTimeMillis()

    private data class ImageJob(
        val listId: Long,
        val itemKey: String,
        val primarySource: String?,
        val secondarySource: String?,
    )

    private class Counters {
        var foldersCreated = 0
        var listsCreated = 0
        var listsMerged = 0
        var itemsImported = 0
        var itemsSkipped = 0
        var ratingsImported = 0
        var imagesImported = 0
        var titlesImported = 0
        var titlesEnriched = 0
        var favoritePeopleImported = 0
        var subscriptionsImported = 0
    }

    private companion object {
        /**
         * A ceiling on the post-import detail fetches. A real library is far below it; a malformed
         * payload claiming a million titles must not turn one import into a million requests.
         */
        const val MAX_TITLE_ENRICHMENT = 300

        /** Detail fetches in flight at once: enough to matter, few enough to stay welcome. */
        const val MAX_TITLE_CONCURRENCY = 4
    }
}

private const val MEDIA_MOVIE = "movie"
private const val MEDIA_TV = "tv"

/** The `user_media` key of a title; null for a season or an episode, which have no such row. */
private fun ListItemRef.mediaKey(): Pair<Long, String>? = when (this) {
    is ListItemRef.Movie -> mediaId to MEDIA_MOVIE
    is ListItemRef.Series -> mediaId to MEDIA_TV
    else -> null
}

/**
 * The row with TMDB's metadata folded in — the same fields the app writes when the user tracks a
 * title themselves, so an imported row is indistinguishable from one the app created.
 */
internal fun UserMediaEntity.withDetails(details: MediaDetails): UserMediaEntity = copy(
    title = details.title.takeIf { it.isNotBlank() } ?: title,
    posterPath = details.posterPath ?: posterPath,
    backdropPath = details.backdropPath ?: backdropPath,
    releaseDate = details.releaseDate ?: releaseDate,
    imdbRating = details.imdbRating?.rating ?: imdbRating,
    ratingSource = details.imdbRating?.source ?: ratingSource,
    isAdult = details.isAdult,
    genres = details.genres.map { it.id }.takeIf { it.isNotEmpty() }?.joinToString(",") ?: genres,
    runtimeMinutes = details.runtime ?: runtimeMinutes,
    updatedAt = System.currentTimeMillis(),
)
