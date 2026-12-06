package com.alfifi.tvtracker.core.data.repository
import com.alfifi.tvtracker.core.data.mapper.SmartListDefinitionCodec
import com.alfifi.tvtracker.core.data.mapper.toListItem
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.SmartListDao
import com.alfifi.tvtracker.core.database.dao.SmartListQuery
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.SmartListDefinitionEntity
import com.alfifi.tvtracker.core.database.entity.SmartListExclusionEntity
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListRepair
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.model.toViewSort
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.util.UUID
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
) : SmartListRepository {

    override fun observeKind(listId: Long): Flow<CustomListKind?> =
        smartListDao.observeDefinition(listId).map { entity -> entity?.toKind() }

    override fun observeKinds(): Flow<Map<Long, CustomListKind>> =
        smartListDao.observeAllDefinitions()
            .map { rows -> rows.associate { it.listId to it.toKind() } }

    override fun observePage(
        definition: SmartListDefinition,
        listId: Long?,
        sort: SmartListSort,
        offset: Int,
        limit: Int,
    ): Flow<SmartListPage> {
        require(definition.isValid) { "An invalid definition cannot be queried" }
        require(offset >= 0 && limit > 0) { "A page window must be positive" }
        return contentFilter.hideAdult.flatMapLatest { hideAdult ->
            val params = definition.toParams(listId, sort, offset, limit, hideAdult)
            combine(
                smartListDao.observePage(SmartListQuery.page(params)),
                smartListDao.observePreview(SmartListQuery.preview(params)),
            ) { rows, preview ->
                SmartListPage(
                    items = rows.mapIndexed { index, row -> row.toListItem(index) },
                    totalCount = preview?.itemCount ?: rows.size,
                    coverPath = preview?.coverPath,
                )
            }
        }.flowOn(Dispatchers.IO)
    }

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
        val row = smartListDao.observePreview(SmartListQuery.preview(params)).first()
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
        smartListDao.upsertDefinition(definition.toEntity(listId, System.currentTimeMillis()))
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

    private fun SmartListDefinition.toParams(
        listId: Long?,
        sort: SmartListSort,
        offset: Int,
        limit: Int,
        hideAdult: Boolean,
    ) = SmartListQuery.Params(
        scope = scope,
        yearFrom = conditions.yearFrom,
        yearTo = conditions.yearTo,
        minImdb = conditions.minImdbRating,
        minMyRating = conditions.minMyRating,
        personalStatus = conditions.personalStatus,
        genreId = conditions.genreId,
        maxMyRating = conditions.maxMyRating,
        unratedOnly = conditions.unratedOnly,
        reviewedOnly = conditions.reviewedOnly,
        watchedWithinDays = conditions.watchedWithinDays,
        addedWithinDays = conditions.addedWithinDays,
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
