package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListHiddenTarget
import com.alfifi.tvtracker.core.domain.model.SmartListPage
import com.alfifi.tvtracker.core.domain.model.SmartListPreview
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListStats
import com.alfifi.tvtracker.core.domain.model.SmartListTarget
import com.alfifi.tvtracker.core.domain.repository.SmartListCatalogResult
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory [SmartListRepository] used by the editor and detail ViewModel tests. */
internal class FakeSmartListRepository : SmartListRepository {

    val kinds = MutableStateFlow<Map<Long, CustomListKind>>(emptyMap())
    val page = MutableStateFlow(SmartListPage(emptyList(), 7, null))
    val preview = MutableStateFlow(SmartListPreview(7, null))
    val previews = mutableListOf<Pair<SmartListDefinition, Long?>>()
    val previewSorts = mutableListOf<SmartListSort>()

    /** The counts and cover the derived table would hold, one row per list (ك6). */
    val snapshot = MutableStateFlow<Map<Long, SmartListStats>>(emptyMap())

    /** Every page read as (offset, limit), so a test can prove the window only grows forward. */
    val pageRequests = mutableListOf<Pair<Int, Int>>()
    val created = mutableListOf<Triple<String, String?, SmartListDefinition>>()
    val createdSorts = mutableListOf<SmartListSort>()
    val updated = mutableListOf<Pair<Long, SmartListDefinition>>()
    val updatedSorts = mutableListOf<SmartListSort>()
    val hidden = mutableListOf<Pair<Long, SmartListTarget>>()
    val hiddenSnapshots = mutableListOf<Pair<Long, SmartListHiddenTarget>>()
    val unhidden = mutableListOf<Pair<Long, SmartListTarget>>()
    val targets = MutableStateFlow<List<SmartListHiddenTarget>>(emptyList())
    val restored = mutableListOf<Triple<Long, String, List<SmartListTarget>>>()
    var failPreview = false
    var failKind = false
    var failHide = false
    var failUnhide = false
    var catalogsSupported = true
    var catalogResult: SmartListCatalogResult = SmartListCatalogResult.Stored(0, true)
    val catalogFetches = mutableListOf<SmartListDefinition>()

    /** The order each fetch asked TMDB for (ك7). */
    val catalogSorts = mutableListOf<SmartListSort>()
    var failRestore = false
    var restoreCalls = 0

    override fun observeKind(listId: Long): Flow<CustomListKind?> {
        if (failKind) error("wired kind failure")
        return MutableStateFlow(kinds.value[listId])
    }

    override fun observeKinds(): Flow<Map<Long, CustomListKind>> = kinds

    override suspend fun draft(listId: Long): SmartListDefinition? = null

    override fun observePage(
        listId: Long,
        offset: Int,
        limit: Int,
        query: String,
    ): Flow<SmartListPage> {
        pageRequests += offset to limit
        return page
    }

    override suspend fun stats(listId: Long): SmartListStats? = snapshot.value[listId]

    override fun observeStats(): Flow<Map<Long, SmartListStats>> = snapshot

    override suspend fun preview(
        definition: SmartListDefinition,
        listId: Long?,
        sort: SmartListSort,
    ): SmartListPreview {
        if (failPreview) error("wired preview failure")
        previews += definition to listId
        previewSorts += sort
        return preview.value
    }

    override suspend fun create(
        name: String,
        description: String?,
        definition: SmartListDefinition,
        sort: SmartListSort,
    ): Long {
        created += Triple(name, description, definition)
        createdSorts += sort
        return 100L
    }

    override suspend fun updateDefinition(listId: Long, definition: SmartListDefinition) {
        updated += listId to definition
    }

    override suspend fun updateListAndDefinition(
        listId: Long,
        name: String,
        description: String?,
        coverUrl: String?,
        definition: SmartListDefinition,
        sort: SmartListSort,
    ) {
        updated += listId to definition
        updatedSorts += sort
    }

    override suspend fun restoreDefinition(
        listId: Long,
        payload: String,
        hidden: List<SmartListTarget>,
    ) {
        restored += Triple(listId, payload, hidden)
    }

    override fun observeHiddenTargets(listId: Long): Flow<List<SmartListHiddenTarget>> = targets

    override suspend fun hide(
        listId: Long,
        target: SmartListTarget,
        title: String?,
        imagePath: String?,
    ) {
        if (failHide) error("wired smart hide failure")
        hidden += listId to target
        hiddenSnapshots += listId to SmartListHiddenTarget(target, title, imagePath)
    }

    override suspend fun unhide(listId: Long, target: SmartListTarget) {
        if (failUnhide) error("wired smart unhide failure")
        unhidden += listId to target
    }

    override fun supportsCatalog(definition: SmartListDefinition): Boolean =
        catalogsSupported

    override suspend fun fetchCatalogPage(
        definition: SmartListDefinition,
        sort: SmartListSort,
    ): SmartListCatalogResult {
        catalogFetches += definition
        catalogSorts += sort
        return catalogResult
    }

    override suspend fun restore(listId: Long) {
        if (failRestore) error("wired smart restore failure")
        restoreCalls++
    }
}
