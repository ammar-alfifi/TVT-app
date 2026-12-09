package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.ListMetaCodec
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.entity.CustomListEntity
import com.alfifi.tvtracker.core.database.entity.CustomListItemEntity
import com.alfifi.tvtracker.core.database.entity.CustomListSummary
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.repository.ListItemResolver
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.Collections

/**
 * The enrichment contract: an imported key gets a real
 * snapshot when the source knows it, and is **kept** when the source does not — never dropped, never
 * left showing a raw key that we silently stopped retrying.
 */
class ListEnrichmentRepositoryImplTest {

    private val dao = FakeCustomListDao()
    private val resolver = FakeResolver()
    private val smartDao = StubSmartListDao()
    private val repository = ListEnrichmentRepositoryImpl(dao, smartDao, resolver)

    @Test
    fun `a resolvable key gets its real title and poster`() = runTest {
        dao.seed("movie:603", "tv:1396")
        resolver.known("movie:603") { snapshot("The Matrix") }

        val filled = repository.enrichList(listId = 1L)

        assertThat(filled).isEqualTo(1)
        val row = dao.rows.value.first { it.itemKey == "movie:603" }
        assertThat(row.title).isEqualTo("The Matrix")
        assertThat(row.imagePath).isEqualTo("/p.jpg")
        assertThat(row.imageKind).isEqualTo(ListImageKind.POSTER.name)
    }

    @Test
    fun `an unresolvable key keeps its marker and stays pending`() = runTest {
        dao.seed("movie:603", "person:999")
        resolver.known("movie:603") { snapshot("The Matrix") }

        repository.enrichList(listId = 1L)

        val pending = dao.rows.value.first { it.itemKey == "person:999" }
        assertThat(pending.title).isEqualTo("person:999")
        assertThat(repository.observePendingCount(1L).first()).isEqualTo(1)
    }

    @Test
    fun `a snapshot captured in another language is resolved again`() = runTest {
        TmdbLanguage.update(titleLanguage = "en", posterLanguage = "en")
        try {
            dao.seed("movie:603")
            dao.setTitleLang(1L, "movie:603", language = "ar", title = "المصفوفة")
            resolver.known("movie:603") { snapshot("The Matrix") }

            val filled = repository.enrichList(listId = 1L)

            assertThat(filled).isEqualTo(1)
            assertThat(dao.rows.value.single().title).isEqualTo("The Matrix")
            assertThat(dao.rows.value.single().titleLang).isEqualTo("en")
        } finally {
            TmdbLanguage.update(titleLanguage = "ar", posterLanguage = "en")
        }
    }

    @Test
    fun `a snapshot captured in the current language is left alone`() = runTest {
        TmdbLanguage.update(titleLanguage = "ar", posterLanguage = "en")
        dao.seed("movie:603")
        dao.setTitleLang(1L, "movie:603", language = "ar")

        val filled = repository.enrichList(listId = 1L)

        assertThat(filled).isEqualTo(0)
        assertThat(resolver.calls).isEmpty()
    }

    @Test
    fun `work arrives in bounded batches and a later pass finishes the rest`() = runTest {
        val keys = (1L..5L).map { "movie:$it" }
        dao.seed(*keys.toTypedArray())
        keys.forEach { key -> resolver.known(key) { snapshot("Title $key") } }

        val first = repository.enrichList(listId = 1L, limit = 2)
        assertThat(first).isEqualTo(2)
        assertThat(repository.observePendingCount(1L).first()).isEqualTo(3)

        repository.enrichList(listId = 1L, limit = 10)
        assertThat(repository.observePendingCount(1L).first()).isEqualTo(0)
    }

    @Test
    fun `a malformed key is skipped without touching the row`() = runTest {
        dao.seed("movie:603", "garbage")
        resolver.known("movie:603") { snapshot("The Matrix") }

        repository.enrichList(listId = 1L)

        assertThat(dao.rows.value.first { it.itemKey == "garbage" }.title).isEqualTo("garbage")
    }

    @Test
    fun `a row resolved before the meta column existed is visited again and gains its values`() = runTest {
        dao.seedLegacy("tv:1396" to "Breaking Bad")
        resolver.known("tv:1396") { snapshot("Breaking Bad", meta = ListMeta(rating = 9.5, year = 2008)) }

        val filled = repository.enrichList(listId = 1L)

        assertThat(filled).isEqualTo(1)
        val row = dao.rows.value.single()
        assertThat(ListMetaCodec.decode(row.metaJson)?.rating).isEqualTo(9.5)
        assertThat(ListMetaCodec.decode(row.metaJson)?.year).isEqualTo(2008)
        // One pass is enough: the row must not be re-fetched on every later open.
        assertThat(repository.observePendingCount(1L).first()).isEqualTo(0)
    }

    /**
     * The screen must not call a card «loading» when it already draws its title and poster: only a
     * row with nothing to draw is pending, and only that row may drive the progress banner.
     */
    @Test
    fun `a row the add sheet completed is never counted as pending`() = runTest {
        dao.seedLegacy("movie:603" to "المصفوفة")

        assertThat(repository.observePendingCount(1L).first()).isEqualTo(0)

        // Its metadata still arrives, but silently: the pass runs, the banner does not.
        resolver.known("movie:603") { snapshot("المصفوفة", meta = ListMeta(rating = 8.7)) }
        assertThat(repository.enrichList(listId = 1L)).isEqualTo(1)
        assertThat(repository.observePendingCount(1L).first()).isEqualTo(0)
    }

    /** The undrawn pass leaves complete cards alone: it is the banner's work, not a re-resolve. */
    @Test
    fun `the undrawn pass fills only rows with nothing to show`() = runTest {
        dao.seedLegacy("movie:603" to "المصفوفة")
        dao.seed("tv:1396")
        resolver.known("tv:1396") { snapshot("Breaking Bad") }

        assertThat(repository.observePendingCount(1L).first()).isEqualTo(1)
        assertThat(repository.enrichUndrawn(listId = 1L)).isEqualTo(1)
        assertThat(repository.observePendingCount(1L).first()).isEqualTo(0)
        assertThat(resolver.calls).containsExactly("tv:1396")
    }

    @Test
    fun `a resolved row with nothing to keep stops being pending`() = runTest {
        dao.seedLegacy("person:1" to "Someone")
        resolver.known("person:1") { snapshot("Someone") }

        repository.enrichList(listId = 1L)

        assertThat(dao.rows.value.single().metaJson).isEqualTo(ListMetaCodec.NONE)
        assertThat(repository.observePendingCount(1L).first()).isEqualTo(0)
    }

    private fun snapshot(title: String, meta: ListMeta? = null) = ListItemSnapshot(
        title = title,
        subtitle = "1999",
        imagePath = "/p.jpg",
        imageKind = ListImageKind.POSTER,
        meta = meta,
    )

    /** Only the three members the enrichment loop uses are implemented; the rest is unsupported. */
    private class FakeCustomListDao : CustomListDao by UnsupportedCustomListDao() {

        val rows = MutableStateFlow<List<CustomListItemEntity>>(emptyList())

        fun seed(vararg keys: String) {
            rows.value = keys.mapIndexed { index, key ->
                CustomListItemEntity(
                    listId = 1L,
                    itemKey = key,
                    itemType = key.substringBefore(':'),
                    position = index,
                    // The pending marker the importer writes.
                    title = key,
                    imageKind = ListImageKind.POSTER.name,
                    addedAt = 1L,
                )
            }
        }

        /** A row a previous pass already resolved in [language] — title, chips and its language. */
        fun setTitleLang(
            listId: Long,
            itemKey: String,
            language: String,
            title: String = "The Matrix",
        ) {
            this.rows.value = this.rows.value.map { row ->
                if (row.listId == listId && row.itemKey == itemKey) {
                    row.copy(
                        title = title,
                        metaJson = ListMetaCodec.encode(ListMeta()),
                        titleLang = language,
                    )
                } else {
                    row
                }
            }
        }

        fun seedLegacy(vararg rows: Pair<String, String>) {
            this.rows.value = rows.mapIndexed { index, (key, title) ->
                CustomListItemEntity(
                    listId = 1L,
                    itemKey = key,
                    itemType = key.substringBefore(':'),
                    position = index,
                    title = title,
                    imageKind = ListImageKind.POSTER.name,
                    addedAt = 1L,
                )
            }
        }

        // Mirrors the SQL in CustomListDao.unenrichedItems.
        private fun CustomListItemEntity.isPending(listId: Long, language: String) =
            this.listId == listId && (
                title == itemKey || metaJson == null || titleLang == null || titleLang != language
                )

        /** Mirrors the SQL in CustomListDao.undrawnItems. */
        private fun CustomListItemEntity.isUndrawn(listId: Long) =
            this.listId == listId && (title == itemKey || title.isBlank())

        override suspend fun unenrichedItems(
            listId: Long,
            limit: Int,
            language: String,
        ): List<CustomListItemEntity> = rows.value
            .filter { it.isPending(listId, language) }
            .take(limit)

        override suspend fun undrawnItems(listId: Long, limit: Int): List<CustomListItemEntity> =
            rows.value.filter { it.isUndrawn(listId) }.take(limit)

        override fun observeUndrawnCount(listId: Long): Flow<Int> =
            rows.map { all -> all.count { it.isUndrawn(listId) } }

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
        ) {
            rows.value = rows.value.map {
                if (it.listId == listId && it.itemKey == itemKey) {
                    it.copy(
                        title = title,
                        subtitle = subtitle,
                        workTitle = workTitle,
                        imagePath = imagePath,
                        imageKind = imageKind,
                        metaJson = metaJson,
                        titleLang = titleLang,
                    )
                } else {
                    it
                }
            }
        }
    }

    private class FakeResolver : ListItemResolver {

        /**
         * `fill` resolves on several IO threads at once, so the log must tolerate concurrent adds:
         * a plain `mutableListOf` corrupted itself under load (IndexOutOfBounds inside ArrayList.add)
         * and failed the gate intermittently.
         */
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
        private val snapshots = mutableMapOf<String, ListItemSnapshot>()

        fun known(key: String, snapshot: () -> ListItemSnapshot) {
            snapshots[key] = snapshot()
        }

        override suspend fun resolve(ref: ListItemRef): ListItemSnapshot? {
            calls += ref.itemKey
            return snapshots[ref.itemKey]
        }
    }

    /** Delegation base so this test file only spells out the members it actually exercises. */
    private class UnsupportedCustomListDao : CustomListDao {
        override fun observeLists(): Flow<List<CustomListEntity>> = unsupported()

        /** The single-row read serves the editors; these fakes are read through the flow. */
        override suspend fun summary(id: Long): CustomListSummary? = null

        override fun observeSummaries(): Flow<List<CustomListSummary>> = unsupported()
        override fun observeItems(listId: Long): Flow<List<CustomListItemEntity>> = unsupported()
        override suspend fun itemsOf(listId: Long): List<CustomListItemEntity> = unsupported()
        override suspend fun get(id: Long): CustomListEntity? = unsupported()
        override fun observeListIdsFor(itemKey: String): Flow<List<Long>> = unsupported()
        override suspend fun itemKeysOf(listId: Long): List<String> = unsupported()
        override suspend fun maxPosition(listId: Long): Int = unsupported()
        override suspend fun item(listId: Long, itemKey: String): CustomListItemEntity? = unsupported()
        override suspend fun maxSortOrder(): Int = unsupported()
        override suspend fun maxSortOrderInFolder(folderId: Long): Int = unsupported()
        override suspend fun bySourceId(sourceId: String): CustomListEntity? = unsupported()
        override suspend fun upsertList(entity: CustomListEntity): Long = unsupported()
        override suspend fun updateListFields(
            id: Long,
            name: String,
            description: String?,
            coverUrl: String?,
            updatedAt: Long,
        ) = unsupported()

        override suspend fun rename(id: Long, name: String, updatedAt: Long) = unsupported()
        override suspend fun updateFieldsConfig(id: Long, config: String?, updatedAt: Long) = unsupported()
        override suspend fun updateDescription(id: Long, description: String?, updatedAt: Long) = unsupported()
        override suspend fun updatePresentation(
            id: Long,
            viewMode: String,
            contentType: String?,
            coverMode: String,
            coverItemKey: String?,
            updatedAt: Long,
        ) = unsupported()

        override suspend fun moveToFolder(id: Long, folderId: Long?, updatedAt: Long) = unsupported()
        override suspend fun updateViewConfig(
            id: Long,
            sortMode: String,
            typeFilter: String,
        ) = unsupported()
        override suspend fun updateSortOrder(id: Long, sortOrder: Int) = unsupported()
        override suspend fun allIdsInFolder(folderId: Long): List<Long> = unsupported()
        override suspend fun insertItems(items: List<CustomListItemEntity>) = unsupported()
        override suspend fun insertItemsIgnoring(items: List<CustomListItemEntity>): List<Long> = unsupported()
        override suspend fun upsertItem(entity: CustomListItemEntity) = unsupported()
        override suspend fun updatePosition(listId: Long, itemKey: String, position: Int) = unsupported()
        override suspend fun updateItemRating(listId: Long, itemKey: String, rating: Double?) = unsupported()
        override suspend fun updateItemPersonal(
            listId: Long,
            itemKey: String,
            rating: Double?,
            isLiked: Boolean,
            review: String?,
            watchedDate: Long?,
            reviewed: Boolean,
        ) = unsupported()

        override suspend fun updateItemImage(listId: Long, itemKey: String, path: String?) = unsupported()
        override suspend fun updateItemPrimaryImage(
            listId: Long,
            itemKey: String,
            path: String?,
            source: String?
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
        ) = unsupported()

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
        ) = unsupported()

        override suspend fun unenrichedItems(
            listId: Long,
            limit: Int,
            language: String,
        ): List<CustomListItemEntity> = unsupported()

        override suspend fun undrawnItems(listId: Long, limit: Int): List<CustomListItemEntity> =
            unsupported()

        override fun observeUndrawnCount(listId: Long): Flow<Int> = unsupported()
        override suspend fun deleteList(id: Long) = unsupported()
        override suspend fun deleteItemsOfList(listId: Long) = unsupported()
        override suspend fun deleteItem(listId: Long, itemKey: String) = unsupported()
        override fun observeListCount(): Flow<Int> = unsupported()
        override fun observeMaxItemsInList(): Flow<Int> = unsupported()

        private fun unsupported(): Nothing = error("not used by this test")
    }
}
