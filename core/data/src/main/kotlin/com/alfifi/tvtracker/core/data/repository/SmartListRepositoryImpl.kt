package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.mapper.SmartListDefinitionCodec
import com.alfifi.tvtracker.core.data.mapper.toListItem
import com.alfifi.tvtracker.core.data.mapper.toResultEntity
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.SmartListQuery
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListExclusionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListStatsEntity
import com.alfifi.tvtracker.core.domain.format.arabicCollator
import com.alfifi.tvtracker.core.domain.format.foldForSearch
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListRepair
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListStats
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.model.toSmartSort
import com.alfifi.tvtracker.core.domain.model.toViewSort
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The new smart-list store. A definition is validated before it is written; every read uses the
 * one query plan, and the adult-content setting travels with the read, never with the payload.
 */
@Singleton
@Suppress("TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
class SmartListRepositoryImpl @Inject constructor(
    private val smartListDao: SmartListDao,
    private val customListDao: CustomListDao,
    private val transactionRunner: TransactionRunner,
    private val contentFilter: ContentFilterSettings,
    private val catalogSource: SmartListCatalogSource,
    private val appPreferences: com.alfifi.tvtracker.core.common.preference.AppPreferencesSource,
) : SmartListRepository {

    /** One refresh per list at a time: two screens opening one list must not rebuild it twice. */
    private val mutexes = ConcurrentHashMap<Long, Mutex>()

    /**
     * Lists already refreshed by this process. Until a list is here its snapshot is treated as
     * stale, which is the plan's «كل القوائم قذرة عند إقلاع العملية»: the derived tables are
     * disposable, so a new process never trusts a row it did not build itself.
     */
    private val freshSinceBoot = ConcurrentHashMap.newKeySet<Long>()

    /**
     * The «include donghua» setting each list's snapshot was built under. The setting lives
     * only in DataStore (no stats column), so it is tracked in memory beside [freshSinceBoot]:
     * toggling donghua mid-process mismatches here and forces a rebuild, while a cold process
     * rebuilds everything anyway via [freshSinceBoot].
     */
    private val freshDonghua = ConcurrentHashMap<Long, Boolean>()

    /** The live «include donghua» setting; a broken read falls back to Japanese only. */
    private val includeDonghuaFlow: Flow<Boolean> = appPreferences.preferences
        .map { it.includeDonghuaInAnime }
        .distinctUntilChanged()

    private suspend fun donghuaNow(): Boolean = runCatchingCancellable {
        appPreferences.preferences.first().includeDonghuaInAnime
    }.getOrDefault(false)

    override fun observeKind(listId: Long): Flow<CustomListKind?> =
        smartListDao.observeDefinition(listId).map { entity -> entity?.toKind() }

    override fun observeKinds(): Flow<Map<Long, CustomListKind>> =
        smartListDao.observeAllDefinitions()
            .map { rows -> rows.associate { it.listId to it.toKind() } }

    /**
     * One page of the list's materialised rows.
     *
     * The freshness pass runs on every revision emission — a write on any watched table bumps it
     * inside the writing transaction — and only then is the page query subscribed, so the rows a
     * reader sees are never older than the last write.
     */
    override fun observePage(
        listId: Long,
        offset: Int,
        limit: Int,
        query: String,
    ): Flow<SmartListPage> {
        require(offset >= 0 && limit > 0) { "A page window must be positive" }
        // Folded once here: the column stores the folded text, so both sides are compared folded.
        // LIKE metacharacters in the user's text are literal text, not wildcards.
        val needle = query.trim().foldForSearch()
            .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return contentFilter.hideAdult.flatMapLatest { hideAdult ->
            includeDonghuaFlow.flatMapLatest { donghua ->
                smartListDao.observeRevision().flatMapLatest {
                    flow {
                        ensureFresh(listId, hideAdult, donghua)
                        emitAll(pageFlow(listId, offset, limit, needle))
                    }
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    private fun pageFlow(
        listId: Long,
        offset: Int,
        limit: Int,
        needle: String,
    ): Flow<SmartListPage> {
        val rows = if (needle.isEmpty()) {
            smartListDao.observeResults(listId, limit, offset)
        } else {
            smartListDao.observeResultsMatching(listId, needle, limit, offset)
        }
        val total = if (needle.isEmpty()) {
            smartListDao.observeStats(listId).map { it?.totalCount }
        } else {
            smartListDao.observeMatchCount(listId, needle)
        }
        return combine(
            rows,
            smartListDao.observeStats(listId),
            total,
            // The shared enrichment: a filler for the chips the device does not know (D-H).
            smartListDao.observeSnapshots(),
        ) { page, stats, count, snapshots ->
            val byKey = snapshots.associateBy { it.targetKey }
            SmartListPage(
                items = page.map { row -> row.toListItem(byKey[row.targetKey]) },
                // While searching the count is the matches', so the header and the footer agree
                // with what is on screen; otherwise it is the snapshot's own total.
                totalCount = count ?: stats?.totalCount ?: page.size,
                coverPath = stats?.coverPath,
            )
        }
    }

    override suspend fun stats(listId: Long): SmartListStats? {
        ensureFresh(listId, contentFilter.hideAdult.value, donghuaNow())
        return smartListDao.stats(listId)?.toDomain()
    }

    override fun observeStats(): Flow<Map<Long, SmartListStats>> =
        contentFilter.hideAdult.flatMapLatest { hideAdult ->
            includeDonghuaFlow.flatMapLatest { donghua ->
                smartListDao.observeRevision().flatMapLatest {
                    flow {
                        ensureFreshAll(hideAdult, donghua)
                        emitAll(
                            smartListDao.observeAllStats().map { rows ->
                                rows.associate { it.listId to it.toDomain() }
                            },
                        )
                    }
                }
            }
        }.flowOn(Dispatchers.IO)

    private fun SmartListStatsEntity.toDomain() = SmartListStats(
        totalCount = totalCount,
        movieCount = movieCount,
        seriesCount = seriesCount,
        episodeCount = episodeCount,
        coverPath = coverPath,
    )

    /** The hub's pass: every list that has a definition is brought up to date once. */
    private suspend fun ensureFreshAll(hideAdult: Boolean, donghua: Boolean) {
        smartListDao.definitionIds().forEach { listId -> ensureFresh(listId, hideAdult, donghua) }
    }

    /** One list's snapshot is stale when its revision or the content policy it was built under moved. */
    private suspend fun ensureFresh(listId: Long, hideAdult: Boolean, donghua: Boolean) {
        if (isFresh(listId, hideAdult, donghua)) return
        mutexFor(listId).withLock { refresh(listId, hideAdult, donghua) }
    }

    private suspend fun isFresh(listId: Long, hideAdult: Boolean, donghua: Boolean): Boolean {
        val stats = smartListDao.stats(listId)
        return listId in freshSinceBoot &&
            freshDonghua[listId] == donghua &&
            stats != null &&
            stats.hideAdult == hideAdult &&
            stats.revision == smartListDao.revision()
    }

    private fun mutexFor(listId: Long): Mutex = mutexes.getOrPut(listId) { Mutex() }

    /**
     * Rebuilds one list's rows from the plan, in one transaction.
     *
     * The revision is read *before* the plan runs and stored with the snapshot: a write that lands
     * while this refresh is running bumps it again, so the next read sees the mismatch and refreshes
     * rather than serving a half-old answer.
     */
    private suspend fun refresh(listId: Long, hideAdult: Boolean, donghua: Boolean) {
        // Re-checked under the lock: another collector may have finished this list while we waited.
        val revision = smartListDao.revision()
        val existing = smartListDao.stats(listId)
        val alreadyFresh = listId in freshSinceBoot &&
            freshDonghua[listId] == donghua &&
            existing != null &&
            existing.hideAdult == hideAdult &&
            existing.revision == revision
        if (alreadyFresh) return
        val definition = storedDefinition(listId)
        if (definition == null || !definition.isValid) {
            clearSnapshot(listId)
            return
        }
        val sort = savedSort(listId)
        val planRows = smartListDao.readPage(
            SmartListQuery.page(definition.toParams(listId, sort, 0, ALL_ROWS, hideAdult, donghua)),
        )
        // A name order is not an SQL order: «أ» and «ا» are one letter to a reader, and `COLLATE`
        // cannot know that. The ranks are assigned here with the very comparator the manual lists
        // sort by, so the same titles read in the same order on both kinds of list (ع4).
        val rows = if (sort == SmartListSort.NAME) {
            planRows.sortedWith(compareBy(arabicCollator) { it.title.orEmpty() })
        } else {
            planRows
        }
        val snapshot = SmartListStatsEntity(
            listId = listId,
            totalCount = rows.size,
            movieCount = rows.count { it.season == null && it.mediaType == "movie" },
            seriesCount = rows.count { it.season == null && it.mediaType != "movie" },
            episodeCount = rows.count { it.season != null },
            coverPath = rows.firstOrNull()?.posterPath,
            refreshedAt = System.currentTimeMillis(),
            revision = revision,
            hideAdult = hideAdult,
        )
        val results = rows.mapIndexed { rank, row -> row.toResultEntity(listId, rank) }
        transactionRunner.run {
            smartListDao.clearResults(listId)
            if (results.isNotEmpty()) smartListDao.insertResults(results)
            smartListDao.upsertStats(snapshot)
        }
        freshSinceBoot += listId
        freshDonghua[listId] = donghua
    }

    /** A definition this build cannot read leaves no derived rows behind. */
    private suspend fun clearSnapshot(listId: Long) = transactionRunner.run {
        smartListDao.clearResults(listId)
        smartListDao.clearStats(listId)
    }

    /**
     * The stored definition, and only when this build fully understands it.
     *
     * A definition that «تحتاج إصلاح» has no honest answer, so it gets no derived rows and no
     * counts: the hub keeps showing «تحتاج إصلاح» instead of a number an invented rule produced.
     * The partial read stays the editor's business ([draft]).
     */
    private suspend fun storedDefinition(listId: Long): SmartListDefinition? {
        val row = smartListDao.definition(listId) ?: return null
        return SmartListDefinitionCodec.decode(row.payload)
    }

    /** The order the ranks are built in: the list's own, never the caller's. */
    private suspend fun savedSort(listId: Long): SmartListSort =
        customListDao.get(listId)?.sortMode
            ?.let { ListSortMode.fromRaw(it).toSmartSort() }
            ?: SmartListSort.RELEVANCE

    override suspend fun draft(listId: Long): SmartListDefinition? {
        val row = smartListDao.observeDefinition(listId).first() ?: return null
        return SmartListDefinitionCodec.decode(row.payload)
            ?: SmartListDefinitionCodec.decodePartially(row.sourcePayload ?: row.payload)
    }

    override suspend fun preview(
        definition: SmartListDefinition,
        listId: Long?,
        sort: SmartListSort,
    ): SmartListPreview {
        require(definition.isValid) { "An invalid definition cannot be previewed" }
        val params = definition.toParams(
            listId = listId,
            sort = sort,
            offset = 0,
            limit = SmartListRepository.DEFAULT_PAGE_SIZE,
            hideAdult = contentFilter.hideAdult.value,
        )
        val row = smartListDao.readPreview(SmartListQuery.preview(params))
        return SmartListPreview(row?.itemCount ?: 0, row?.coverPath)
    }

    override suspend fun create(
        name: String,
        description: String?,
        definition: SmartListDefinition,
    ): Long {
        require(definition.isValid) { "An invalid definition cannot be saved" }
        var id = 0L
        transactionRunner.run {
            val stamp = System.currentTimeMillis()
            id = customListDao.upsertList(
                CustomListEntity(
                    name = name.trim(),
                    description = description?.trim()?.takeIf(String::isNotBlank),
                    coverUrl = null,
                    createdAt = stamp,
                    sortOrder = customListDao.maxSortOrder() + 1,
                    updatedAt = stamp,
                    sortMode = SmartListSort.RELEVANCE.toViewSort().raw,
                    // The same identity rule every other list row follows: a smart list is a list.
                    sourceId = UUID.randomUUID().toString(),
                ),
            )
            smartListDao.upsertDefinition(definition.toEntity(id, stamp))
        }
        return id
    }

    override suspend fun updateDefinition(listId: Long, definition: SmartListDefinition) {
        require(definition.isValid) { "An invalid definition cannot be saved" }
        requireNotNewerStoredPayload(listId)
        smartListDao.upsertDefinition(definition.toEntity(listId, System.currentTimeMillis()))
    }

    override suspend fun updateListAndDefinition(
        listId: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        definition: SmartListDefinition,
    ) {
        require(definition.isValid) { "An invalid definition cannot be saved" }
        requireNotNewerStoredPayload(listId)
        transactionRunner.run {
            customListDao.updateListFields(
                listId,
                name.trim(),
                description?.trim()?.takeIf { it.isNotEmpty() },
                coverUrl?.trim()?.takeIf { it.isNotEmpty() },
                System.currentTimeMillis(),
            )
            smartListDao.upsertDefinition(definition.toEntity(listId, System.currentTimeMillis()))
        }
    }

    /**
     * Refuses to overwrite a definition stored by a newer schema: re-encoding the editor's
     * partial read of it would silently drop the fields this build does not understand, while
     * the stored bytes (kept for repair) would survive untouched behind this refusal.
     */
    private suspend fun requireNotNewerStoredPayload(listId: Long) {
        val existing = smartListDao.observeDefinition(listId).first() ?: return
        val stored = existing.sourcePayload ?: existing.payload
        require(!SmartListDefinitionCodec.isNewerThanCurrent(stored)) {
            "A definition from a newer version cannot be overwritten by this build"
        }
    }

    override suspend fun restoreDefinition(
        listId: Long,
        payload: String,
        hidden: List<SmartListTarget>,
    ) {
        val definition = SmartListDefinitionCodec.decode(payload)
        transactionRunner.run {
            val stamp = System.currentTimeMillis()
            val existing = smartListDao.observeDefinition(listId).first()
            smartListDao.upsertDefinition(
                SmartListDefinitionEntity(
                    listId = listId,
                    schemaVersion = definition?.schemaVersion
                        ?: SmartListDefinitionCodec.versionOf(payload),
                    // A definition this build cannot read keeps its original bytes; re-encoding an
                    // understood one makes a restore and an export byte-equal.
                    payload = definition?.let(SmartListDefinitionCodec::encode) ?: payload,
                    needsRepair = definition == null,
                    sourcePayload = if (definition == null) payload else null,
                    createdAt = existing?.createdAt ?: stamp,
                    updatedAt = stamp,
                ),
            )
            smartListDao.clearExceptions(listId)
            hidden.forEach { target ->
                require(SmartListTarget.fromKey(target.key) == target) { "Illegal smart-list target" }
                smartListDao.insertException(
                    SmartListExclusionEntity(
                        listId = listId,
                        targetKey = target.key,
                        createdAt = stamp,
                    ),
                )
            }
        }
    }

    override fun observeHiddenTargets(listId: Long): Flow<List<SmartListTarget>> =
        smartListDao.observeTargets(listId).map { keys ->
            keys.mapNotNull(SmartListTarget::fromKey)
        }

    override suspend fun hide(listId: Long, target: SmartListTarget) {
        require(SmartListTarget.fromKey(target.key) == target) { "Illegal smart-list target" }
        smartListDao.insertException(
            SmartListExclusionEntity(
                listId = listId,
                targetKey = target.key,
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun unhide(listId: Long, target: SmartListTarget) {
        require(SmartListTarget.fromKey(target.key) == target) { "Illegal smart-list target" }
        smartListDao.deleteException(listId, target.key)
    }

    override suspend fun restore(listId: Long) = smartListDao.clearExceptions(listId)

    override fun supportsCatalog(definition: SmartListDefinition): Boolean =
        catalogSource.supports(definition)

    override suspend fun fetchCatalogPage(
        definition: SmartListDefinition,
        sort: SmartListSort,
    ): SmartListCatalogResult = catalogSource.fetchPage(definition, sort)

    private companion object {
        /** The refresh reads the whole answer; a page read never goes through this limit. */
        const val ALL_ROWS = Int.MAX_VALUE
    }

    private fun SmartListDefinition.toEntity(listId: Long, stamp: Long) =
        SmartListDefinitionEntity(
            listId = listId,
            schemaVersion = schemaVersion,
            payload = SmartListDefinitionCodec.encode(this),
            needsRepair = false,
            sourcePayload = null,
            createdAt = stamp,
            updatedAt = stamp,
        )

    private fun SmartListDefinitionEntity.toKind(): CustomListKind = when {
        needsRepair -> CustomListKind.NeedsRepair(
            SmartListRepair(sourcePayload ?: payload, "definition needs repair"),
        )

        else -> SmartListDefinitionCodec.decode(payload)?.let(CustomListKind::Smart)
            ?: CustomListKind.NeedsRepair(SmartListRepair(sourcePayload ?: payload, "unreadable"))
    }

    private suspend fun SmartListDefinition.toParams(
        listId: Long?,
        sort: SmartListSort,
        offset: Int,
        limit: Int,
        hideAdult: Boolean,
        donghua: Boolean? = null,
    ): SmartListQuery.Params {
        // The anime rule reads the effective classification, so it follows the current
        // «include donghua» setting (Card 7): toggling it re-evaluates existing lists as-is.
        val includeDonghua = donghua ?: donghuaNow()
        return SmartListQuery.Params(
            scope = scope,
            yearFrom = conditions.yearFrom,
            yearTo = conditions.yearTo,
            minImdb = conditions.minImdbRating,
            minMyRating = conditions.minMyRating,
            personalStatus = conditions.personalStatus,
            genreIds = conditions.genreIds.sorted(),
            maxMyRating = conditions.maxMyRating,
            unratedOnly = conditions.unratedOnly,
            reviewedOnly = conditions.reviewedOnly,
            watchedWithinDays = conditions.watchedWithinDays,
            addedWithinDays = conditions.addedWithinDays,
            ratedWithinDays = conditions.ratedWithinDays,
            inLibrary = conditions.inLibrary,
            memberOfListId = conditions.memberOfListId,
            showId = conditions.showId,
            animeOnly = conditions.animeOnly,
            includeDonghua = includeDonghua,
            // The window rules are measured from now, and now is the repository's to read: the plan
            // itself stays a pure function of its parameters.
            nowMillis = System.currentTimeMillis(),
            hideAdult = hideAdult,
            excludedListId = listId,
            sort = sort,
            offset = offset,
            limit = limit,
        )
    }
}
