package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.mapper.ListFieldsCodec
import com.alfifi.tvtracker.core.data.repository.ProfileHeaderStore
import com.alfifi.tvtracker.core.data.repository.TransactionRunner
import com.alfifi.tvtracker.core.data.repository.writePositions
import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.ListFolderDao
import com.alfifi.tvtracker.core.database.dao.NotificationFollowDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.EpisodeEntity
import com.alfifi.tvtracker.core.database.entity.FavoritePersonEntity
import com.alfifi.tvtracker.core.database.entity.ListFolderEntity
import com.alfifi.tvtracker.core.database.entity.NotificationFollowEntity
import com.alfifi.tvtracker.core.database.entity.UserMediaEntity
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.model.WebImportMode
import com.alfifi.tvtracker.core.domain.model.WebImportPreview
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.model.WebImportSource
import com.alfifi.tvtracker.core.domain.repository.CustomPosterRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import com.alfifi.tvtracker.core.domain.repository.WebImportRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    private val episodeDao: EpisodeDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val notificationFollowDao: NotificationFollowDao,
    private val detailsRepository: DetailsRepository,
    private val imageStore: WebImageStore,
    private val profileHeaderStore: ProfileHeaderStore,
    private val customPosters: CustomPosterRepository,
    private val smartLists: SmartListRepository,
    private val transactionRunner: TransactionRunner,
    private val text: WebImportText,
) : WebImportRepository {

    /** Parses and plans [payload], or null when there is nothing to import. */
    private suspend fun prepare(payload: String): Triple<WebBackup, WebImportPlan, CloudProfile?>? =
        // Parsing a multi-MB backup builds a JSON tree roughly ten times the payload, and planning
        // walks the whole library: on the caller's Main dispatcher that is a frozen spinner.
        withContext(Dispatchers.Default) {
            WebBackupReader.read(payload, text)?.let { backup -> backup to WebImportPlanner.plan(backup, text) }
        }?.let { parsed ->
            val backup = parsed.first
            val plan = parsed.second
            val cloudProfile = WebPayloadSupport.cloudProfile(payload)
            if (listOf(plan.lists, plan.folders, plan.userMedia, plan.episodes).all { it.isEmpty() } &&
                backup.images.isEmpty() && cloudProfile == null
            ) {
                null
            } else {
                Triple(backup, plan, cloudProfile)
            }
        }

    override suspend fun inspect(payload: String): WebImportPreview? {
        val (backup, plan) = prepare(payload) ?: return null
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
        val (backup, prepared, cloudProfile) = prepare(payload) ?: return null
        // A share link is another user's list, however the payload was cooked: saving it copies
        // the list as the sender curated it — its items with the per-item ratings, likes,
        // reviews and artwork that are part of that list's own rows — but never the sender's
        // wider library state: no title ratings, episode progress, favorite people,
        // subscriptions or cloud avatar cross over. The guard lives here, at the write, because
        // the caller-chosen source is the only signal that distinguishes "restore my own
        // backup" from "open a stranger's link".
        val shareLink = source == WebImportSource.SHARE_LINK
        val plan = if (shareLink) prepared.asShareLink() else prepared

        val counters = Counters()
        val imageJobs = mutableListOf<ImageJob>()
        transactionRunner.run {
            val folderIds = importFolders(plan, counters)
            val listIds = plan.lists.associate { list ->
                list.sourceId to importList(list, folderIds, mode, counters, imageJobs)
            }
            // A definition only ever lands on the list row the payload named: a local smart list
            // with no record in this payload keeps its own rules (an import adds, it never deletes).
            plan.smartLists.forEach { planned ->
                listIds[planned.sourceId]?.let { listId -> importSmartList(planned, listId) }
            }
            // The per-title state is written first and enriched afterwards: a network failure then
            // leaves the row (and therefore every count) intact, only without its metadata.
            importTitles(plan, counters)
            importEpisodes(plan.episodes)
            importFavoritePeople(plan, counters)
            importSubscriptions(plan, counters)
        }
        val imageFailures = storeImages(imageJobs, counters)
        if (!shareLink) importTitlePosters(backup.images)
        enrichTitles(plan, counters)
        enrichEpisodes(plan.episodes)
        enrichShows(plan.episodes)
        if (!shareLink) {
            cloudProfile?.let { profile ->
                runCatchingCancellable {
                    profile.displayName?.let { name -> profileHeaderStore.setDisplayName(name) }
                    profileHeaderStore.syncCloud(profile.imageUrl)
                }
            }
        }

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
                    isInWatchlist = planned.isInWatchlist || existing?.isInWatchlist == true,
                    isWatched = planned.isWatched || existing?.isWatched == true,
                    watchedAt = planned.watchedAt ?: existing?.watchedAt,
                    releaseDate = existing?.releaseDate,
                    imdbRating = existing?.imdbRating,
                    ratingSource = existing?.ratingSource,
                    // The web stores no rating date (`watchedDate` is when a title was watched,
                    // not when it was rated); the app-owned titleRatingDates block carries it.
                    // A payload without the block keeps the local date instead of stamping the
                    // import time on an entire web history.
                    ratedAt = planned.ratedAt ?: existing?.ratedAt,
                    isAdult = existing?.isAdult ?: false,
                    genres = existing?.genres,
                    // The import rebuilds the row whole: dropping the stored raw origin here
                    // silently un-animes rows the user had already classified (a second
                    // import/sync must never erase what the first one learned).
                    originCountries = existing?.originCountries,
                    originalLanguage = existing?.originalLanguage,
                    runtimeMinutes = existing?.runtimeMinutes,
                    createdAt = existing?.createdAt ?: stamp,
                    updatedAt = stamp,
                ),
            )
        }
    }

    /**
     * Materializes every episode the payload carries as an `episodes` row.
     *
     * A row is watched when the payload says so — the `episodeProgress` block is explicit about it,
     * and a web rating record counts only when it carried a `watchedDate`. An existing row (perhaps
     * already opened from the details screen) keeps its real TMDB id, title and season size, and no
     * stored flag is ever cleared by an import that does not mention it.
     */
    private suspend fun importEpisodes(episodes: List<PlannedEpisode>) {
        episodes.forEach { planned ->
            val existing = episodeDao.get(planned.showId, DEFAULT_MEDIA_TYPE, planned.season, planned.episode)
            episodeDao.upsertAll(
                listOf(
                    EpisodeEntity(
                        episodeId = existing?.episodeId,
                        showId = planned.showId,
                        mediaType = existing?.mediaType ?: "tv",
                        season = planned.season,
                        episode = planned.episode,
                        title = existing?.title,
                        isWatched = planned.isWatched || existing?.isWatched == true,
                        watchedAt = planned.watchedAt ?: existing?.watchedAt,
                        userRating = planned.userRating ?: existing?.userRating,
                        ratedAt = planned.ratedAt ?: existing?.ratedAt,
                        isLiked = planned.isLiked || existing?.isLiked == true,
                        review = planned.review ?: existing?.review,
                        seasonTotal = planned.seasonTotal ?: existing?.seasonTotal,
                        // The episode's own artwork is captured when it is marked, not carried by
                        // the web payload; a re-import must not blank the watch log's stills.
                        stillPath = existing?.stillPath,
                        // The «no metadata» stamp is local repair state, like the still above:
                        // dropping it made every later repair pass re-ask for this episode.
                        noMetadataAt = existing?.noMetadataAt,
                    ),
                ),
            )
        }
    }

    /**
     * Gives every show that exists only through its episodes a row of its own.
     *
     * A backup lists an episode as `tv:<show>:s<n>:e<m>` and drops title rows that carry no user
     * decision, so a restored library knows «الحلقة 10» but not which series it belongs to: the
     * ratings screen joins on that row and falls back to a bare «مسلسل» with no artwork. One
     * details request per show fills the row the display reads. No flag is set, so these rows stay
     * out of the watchlist, watched and rating surfaces until the user commits to the show.
     */
    private suspend fun enrichShows(episodes: List<PlannedEpisode>) {
        episodes
            .distinctBy { it.showId }
            .mapParallel(MAX_TITLE_CONCURRENCY) { planned ->
                userMediaDao.ensureShowNamed(
                    detailsRepository = detailsRepository,
                    showId = planned.showId,
                    mediaType = mediaTypeOf(planned),
                )
            }
    }

    /** The row's own type when it exists; episode payloads are series by construction. */
    private suspend fun mediaTypeOf(planned: PlannedEpisode): String =
        episodeDao.get(planned.showId, DEFAULT_MEDIA_TYPE, planned.season, planned.episode)
            ?.mediaType ?: DEFAULT_MEDIA_TYPE

    /**
     * Marks every regular episode of a completed series watched.
     *
     * Runs after the title details arrive, not inside the import transaction: the season sizes come
     * from TMDB, and a network failure must not hold the database. The plan carries nothing but the
     * completion date, so an existing row is updated in place — rebuilding it from a fresh
     * constructor would reset the like, the review, the rating date and the still this same import
     * just wrote in [importEpisodes].
     */
    private suspend fun importCompletedSeries(episodes: List<PlannedCompletedEpisode>) {
        episodes.groupBy { it.season }.forEach { (_, seasonEpisodes) ->
            val rows = seasonEpisodes.map { planned ->
                val existing = episodeDao.get(planned.showId, DEFAULT_MEDIA_TYPE, planned.season, planned.episode)
                    ?: EpisodeEntity(
                        episodeId = null,
                        showId = planned.showId,
                        mediaType = "tv",
                        season = planned.season,
                        episode = planned.episode,
                        title = null,
                        isWatched = false,
                        watchedAt = null,
                        userRating = null,
                    )
                existing.copy(
                    isWatched = true,
                    watchedAt = existing.watchedAt ?: planned.watchedAt,
                    seasonTotal = planned.seasonTotal ?: existing.seasonTotal,
                )
            }
            episodeDao.upsertAll(rows)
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
            val details = runCatchingCancellable { detailsRepository.refreshDetails(mediaType, mediaId) }
                .getOrNull() ?: return@mapParallel false
            // Re-read after the network fetch: a write made while the fetch was in flight (the
            // details screen is usable during an import) must not be overwritten by the stale
            // full-row snapshot read before it — ShowRowNaming exists for exactly this hazard.
            val fresh = userMediaDao.get(mediaId, mediaType) ?: return@mapParallel false
            userMediaDao.upsert(fresh.withDetails(details))
            if (details.isSeries) {
                importCompletedSeries(WebImportPlanner.completedSeriesEpisodes(planned, details.seasons))
            }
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
            notificationFollowDao.upsert(
                NotificationFollowEntity(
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

    /** Returns the row the payload's list lives in, so its definition can be attached to it. */
    private suspend fun importList(
        planned: PlannedList,
        folderIds: Map<String, Long>,
        mode: WebImportMode,
        counters: Counters,
        imageJobs: MutableList<ImageJob>,
    ): Long {
        val existing = customListDao.bySourceId(planned.sourceId)
        val folderId = planned.parentSourceId?.let { folderIds[it] }
        val listId = if (existing == null) {
            counters.listsCreated++
            customListDao.upsertList(
                CustomListEntity(
                    name = planned.name,
                    description = planned.description,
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
            mergeList(existing, planned, folderId)
        }

        val currentItems = customListDao.itemsOf(listId)
        val present = currentItems.map { it.itemKey }.toSet()
        val fresh = mutableListOf<CustomListItemEntity>()
        planned.items.forEach { item ->
            if (item.itemKey in present) {
                counters.itemsSkipped++
                if (mode == WebImportMode.REPLACE_EXISTING) {
                    applyPersonal(listId, item, counters)
                }
            } else {
                fresh += item.toEntity(listId, item.position)
                counters.itemsImported++
                if (item.hasPersonalState) counters.ratingsImported++
            }
            if (item.primaryImageSource != null || item.secondaryImageSource != null) {
                imageJobs += ImageJob(listId, item.itemKey, item.primaryImageSource, item.secondaryImageSource)
            }
        }
        if (fresh.isNotEmpty()) customListDao.insertItemsIgnoring(fresh)
        reindexList(listId, planned.items, currentItems)
        return listId
    }

    /**
     * Restores one definition and its exceptions onto the list the payload linked it to.
     *
     * The payload is the state of that list, so its exceptions replace the local ones. A definition
     * this build cannot read keeps its bytes and is marked for repair by the one writer that owns
     * that decision ([SmartListRepository.restoreDefinition]); nothing is invented here.
     */
    private suspend fun importSmartList(planned: PlannedSmartList, listId: Long) {
        smartLists.restoreDefinition(
            listId = listId,
            payload = planned.payload,
            hidden = planned.hidden.mapNotNull(SmartListTarget::fromKey),
        )
    }

    /**
     * Applies a payload list onto the row it already has: presentation, fields, description, folder.
     *
     * The description lives in `details.summary` on the web and at the root of the app's own
     * export; it used to be dropped on both paths. It is filled only when the row has none — an
     * import adds, it never overwrites what the user wrote here.
     */
    private suspend fun mergeList(
        existing: CustomListEntity,
        planned: PlannedList,
        folderId: Long?,
    ): Long {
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
        if (existing.description.isNullOrBlank() && planned.description != null) {
            customListDao.updateDescription(existing.id, planned.description, now())
        }
        customListDao.moveToFolder(existing.id, folderId, now())
        return existing.id
    }

    /**
     * Applies the payload array's order. Local-only items that the payload did not mention stay at
     * the end instead of being deleted, but every shared key takes the position the web gave it —
     * in **both** modes: a list's order is part of the payload, and a file import is a restore of
     * that list, not a merge that keeps the device's arrangement (BUG-12 is this rule not being
     * stated where the user can see it, not the rule itself).
     */
    private suspend fun reindexList(
        listId: Long,
        plannedItems: List<PlannedItem>,
        currentItems: List<CustomListItemEntity>,
    ) {
        val plannedKeys = plannedItems.map { it.itemKey }.distinct()
        val finalKeys = plannedKeys + currentItems.map { it.itemKey }.filterNot { it in plannedKeys }
        // Read back inside: the payload's fresh rows were inserted a line above and are not in
        // [currentItems], yet they need the position the web gave them.
        customListDao.writePositions(listId, finalKeys)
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

    /**
     * Gives the imported episode records the names and season sizes the web never stored.
     *
     * The web keeps a list item's episode rating only as `tv:<show>:s<n>:e<m>`, so the row starts
     * with no title and no season total. One season request per (show, season) fills every episode
     * of that group; a failure leaves the existing values alone.
     */
    private suspend fun enrichEpisodes(episodes: List<PlannedEpisode>) {
        episodes.groupBy { it.showId to it.season }
            .entries
            .mapParallel(MAX_TITLE_CONCURRENCY) { entry ->
                val (showId, season) = entry.key
                val details = runCatchingCancellable { detailsRepository.season(showId, season) }
                    .getOrNull() ?: return@mapParallel
                val byNumber = details.episodes.associateBy { it.episodeNumber }
                val total = details.numbers.size
                entry.value.forEach { planned ->
                    val existing = episodeDao.get(showId, DEFAULT_MEDIA_TYPE, season, planned.episode)
                        ?: return@forEach
                    val match = byNumber[planned.episode]
                    val title = match?.name?.takeIf { it.isNotBlank() } ?: existing.title
                    episodeDao.upsertAll(
                        listOf(
                            existing.copy(
                                // The TMDB id is what the profile's watch-hours lookup keys on;
                                // dropping it made every restored episode read as zero minutes even
                                // though the season payload with its runtime was already cached.
                                episodeId = match?.episodeId ?: existing.episodeId,
                                title = title,
                                seasonTotal = total.takeIf { it > 0 } ?: existing.seasonTotal,
                                // The payload has no episode artwork, so a restored row starts bare
                                // and the ratings screen falls back to the show's poster. The season
                                // response is already in hand; take the still from it.
                                stillPath = match?.stillPath?.takeIf { it.isNotBlank() }
                                    ?: existing.stillPath,
                            ),
                        ),
                    )
                }
            }
    }

    /**
     * The web keeps a title's chosen artwork in `moviePoster_<id>` / `seriesPoster_<id>`. Season and
     * episode keys are list artwork and already travel through the list item, so only the exact
     * title keys are applied here. An empty value is the web's way of clearing the poster.
     */
    private suspend fun importTitlePosters(images: Map<String, String>) {
        images.forEach { (key, value) ->
            val (mediaType, mediaId) = titlePosterKey(key) ?: return@forEach
            if (value.isBlank()) {
                customPosters.clearPoster(mediaType, mediaId)
                return@forEach
            }
            val display = if (value.startsWith("data:")) {
                imageStore.store(value)?.localUri ?: value
            } else {
                value
            }
            customPosters.setPoster(mediaType, mediaId, display)
        }
    }

    @Suppress("ReturnCount") // prefix/id grammar guards.
    private fun titlePosterKey(key: String): Pair<String, Long>? {
        val (mediaType, suffix) = when {
            key.startsWith("moviePoster_") -> "movie" to key.removePrefix("moviePoster_")
            key.startsWith("seriesPoster_") -> "tv" to key.removePrefix("seriesPoster_")
            else -> return null
        }
        if (suffix.isEmpty() || suffix.any { !it.isDigit() }) return null
        return suffix.toLongOrNull()?.let { mediaType to it }
    }

    private suspend fun storeImages(jobs: List<ImageJob>, counters: Counters): Int {
        // Each job is an independent download; fetching them one by one made 69 covers a 20-second
        // wait on the emulator — longer than the whole database import. The counter is updated
        // after the fact, on this coroutine, so the parallel bodies touch no shared state.
        val stored = jobs.mapParallel(MAX_IMAGE_CONCURRENCY) { job ->
            val primary = job.primarySource?.let { imageStore.store(it) }
            val secondary = job.secondarySource?.let { imageStore.store(it) }
            // Per slot: a failed download (null) must never overwrite the held image.
            if (primary != null) {
                customListDao.updateItemPrimaryImage(job.listId, job.itemKey, primary.localUri, primary.source)
            }
            if (secondary != null) {
                customListDao.updateItemSecondaryImage(job.listId, job.itemKey, secondary.localUri, secondary.source)
            }
            StoredImages(
                primary = primary != null,
                secondary = secondary != null,
                primaryFailed = job.primarySource != null && primary == null,
                secondaryFailed = job.secondarySource != null && secondary == null,
            )
        }
        stored.forEach { outcome ->
            if (outcome.primary) counters.imagesImported++
            if (outcome.secondary) counters.imagesImported++
        }
        return stored.count { it.primaryFailed } + stored.count { it.secondaryFailed }
    }

    private data class StoredImages(
        val primary: Boolean,
        val secondary: Boolean,
        val primaryFailed: Boolean,
        val secondaryFailed: Boolean,
    )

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

    /**
     * The same plan with the sender's wider library removed: the list travels as curated —
     * its items keep the rating, like, review and artwork written on the list's own rows —
     * while watched dates, title rows, episode progress, favorite people and subscriptions
     * never cross into the importer's library.
     */
    private fun WebImportPlan.asShareLink(): WebImportPlan = copy(
        lists = lists.map { list ->
            list.copy(
                items = list.items.map { item ->
                    item.copy(
                        watchedDate = null,
                        reviewed = false,
                    )
                },
            )
        },
        userMedia = emptyList(),
        favoritePeople = emptyList(),
        subscriptions = emptyList(),
        episodes = emptyList(),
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

        /**
         * Detail fetches in flight at once. An import issues one request per title and one per
         * (show, season); at 4 the emulator needed ~31s on a real 1049-episode backup, nearly all
         * of it waiting. 8 halves the wait and is still a small, polite burst.
         */
        const val MAX_TITLE_CONCURRENCY = 8

        /** Cover downloads in flight at once; they are the slowest part of a large restore. */
        const val MAX_IMAGE_CONCURRENCY = 6

        /** Episode records carry no type of their own; the app stores series only. */
        const val DEFAULT_MEDIA_TYPE = "tv"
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
    originCountries = details.originCountries.takeIf { it.isNotEmpty() }?.joinToString(",")
        ?: originCountries,
    originalLanguage = details.originalLanguage ?: originalLanguage,
    runtimeMinutes = details.runtime ?: runtimeMinutes,
    updatedAt = System.currentTimeMillis(),
)
