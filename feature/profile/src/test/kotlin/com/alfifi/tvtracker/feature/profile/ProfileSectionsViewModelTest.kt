package com.alfifi.tvtracker.feature.profile

import app.cash.turbine.test
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.ListCoverMode
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.testing.rule.TestDispatcherRule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

/** The account-tab rails are one combine over four library streams; each rail fails on its own. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSectionsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @get:Rule
    val dispatcherRule = TestDispatcherRule(testDispatcher)

    private val library = FakeSectionsLibraryRepository()

    private fun entry(
        mediaId: Long,
        isLiked: Boolean = false,
        userRating: Double? = null,
        review: String? = null,
        isInWatchlist: Boolean = false,
        ratedAt: Long? = null,
        watchedAt: Long? = null,
        updatedAt: Long = 1L,
        createdAt: Long = 0L,
    ) = LibraryEntry(
        mediaId = mediaId,
        mediaType = "movie",
        title = "Title $mediaId",
        posterPath = null,
        backdropPath = null,
        userRating = userRating,
        review = review,
        isLiked = isLiked,
        isInWatchlist = isInWatchlist,
        isWatched = watchedAt != null,
        watchedAt = watchedAt,
        updatedAt = updatedAt,
        createdAt = createdAt,
        ratedAt = ratedAt,
    )

    // Regression: the rails project liked/rated/reviewed/watchlist rows from the entry stream.
    @Test
    fun `entries project into the favorites ratings reviews and watchlist rails`() =
        runTest(testDispatcher) {
            library.entries.value = listOf(
                entry(mediaId = 1, isLiked = true),
                entry(mediaId = 2, userRating = 8.0, review = "great", ratedAt = 5L),
                entry(mediaId = 3, isInWatchlist = true, createdAt = 9L),
            )
            val viewModel = ProfileSectionsViewModel(library)

            viewModel.uiState.test {
                val sections = expectMostRecentItem()

                assertThat(sections.loaded).isTrue()
                assertThat(sections.failed).isFalse()
                assertThat(sections.favorites.map { it.mediaId }).containsExactly(1L)
                assertThat(sections.ratings.map { it.mediaId }).containsExactly(2L)
                assertThat(sections.reviews.map { it.mediaId }).containsExactly(2L)
                assertThat(sections.watchlist.map { it.mediaId }).containsExactly(3L)
            }
        }

    @Test
    fun `undated ratings sort by their watch date not by the last touch`() = runTest(testDispatcher) {
        library.entries.value = listOf(
            entry(
                mediaId = 1,
                userRating = 8.0,
                review = "old",
                ratedAt = null,
                watchedAt = 100L,
                updatedAt = 900L,
            ),
            entry(
                mediaId = 2,
                userRating = 7.0,
                review = "new",
                ratedAt = 500L,
                updatedAt = 200L,
            ),
        )
        val viewModel = ProfileSectionsViewModel(library)

        viewModel.uiState.test {
            val sections = expectMostRecentItem()

            assertThat(sections.ratings.map { it.mediaId }).containsExactly(2L, 1L).inOrder()
            assertThat(sections.reviews.map { it.mediaId }).containsExactly(2L, 1L).inOrder()
        }
    }

    // Regression: one broken stream must not wipe the other rails — it fails alone, empty.
    @Test
    fun `a failing history stream fails alone while the entry rails still load`() =
        runTest(testDispatcher) {
            library.entries.value = listOf(entry(mediaId = 1, isLiked = true))
            library.failHistory = true
            val viewModel = ProfileSectionsViewModel(library)

            viewModel.uiState.test {
                val sections = expectMostRecentItem()

                assertThat(sections.loaded).isTrue()
                assertThat(sections.failed).isTrue()
                assertThat(sections.history).isEmpty()
                assertThat(sections.favorites.map { it.mediaId }).containsExactly(1L)
            }
        }

    /** Only the four streams the sections combine read are real; the rest are never exercised. */
    private class FakeSectionsLibraryRepository : LibraryRepository {

        val entries = MutableStateFlow<List<LibraryEntry>>(emptyList())
        val history = MutableStateFlow<List<WatchLogEntry>>(emptyList())
        val continueWatching = MutableStateFlow<List<ContinueWatchingShow>>(emptyList())
        val ratedEpisodes = MutableStateFlow<List<RatedEpisode>>(emptyList())
        var failHistory = false

        override fun observeAllEntries(): Flow<List<LibraryEntry>> = entries

        override fun observeWatchLog(): Flow<List<WatchLogEntry>> =
            if (failHistory) {
                flow { throw IOException("corrupt log") }
            } else {
                history
            }

        override fun observeContinueWatching(): Flow<List<ContinueWatchingShow>> = continueWatching

        override fun observeRatedEpisodes(): Flow<List<RatedEpisode>> = ratedEpisodes

        override fun observeWatchlist(mediaType: String?): Flow<List<LibraryEntry>> = unused()
        override fun observeWatched(mediaType: String?): Flow<List<LibraryEntry>> = unused()
        override fun observeRated(): Flow<List<LibraryEntry>> = unused()
        override fun observeLiked(): Flow<List<LibraryEntry>> = unused()
        override fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>> = unused()
        override suspend fun setWatchLogDate(entry: WatchLogEntry, watchedAt: Long) = unused()
        override suspend fun removeWatchLogEntry(entry: WatchLogEntry) = unused()
        override fun observeLists(): Flow<List<CustomList>> = unused()
        override suspend fun currentList(id: Long): CustomList? = unused()
        override fun observeFolders(): Flow<List<ListFolder>> = unused()
        override fun observeListItems(listId: Long): Flow<List<ListItem>> = unused()
        override fun observeListIdsFor(itemKey: String): Flow<Set<Long>> = unused()
        override fun observeStats(mediaType: String?): Flow<LibraryStats> = unused()
        override suspend fun createList(name: String, description: String?, coverUrl: String?): Long = unused()

        override suspend fun createListWithItem(
            name: String,
            description: String?,
            coverUrl: String?,
            ref: ListItemRef,
            snapshot: ListItemSnapshot,
        ): Long = unused()

        override suspend fun updateList(id: Long, name: String, description: String?, coverUrl: String?) = unused()
        override suspend fun updateListFields(id: Long, fields: Set<ListField>) = unused()

        override suspend fun updatePresentation(
            id: Long,
            viewMode: ListViewMode,
            contentType: String?,
            coverMode: ListCoverMode,
            coverItemKey: String?,
        ) = unused()

        override suspend fun updateListView(
            id: Long,
            sortMode: ListSortMode,
            typeFilter: ListTypeFilter,
        ) = unused()

        override suspend fun moveListToFolder(listId: Long, folderId: Long?) = unused()
        override suspend fun createFolder(name: String, parentId: Long?): Long = unused()
        override suspend fun renameFolder(id: Long, name: String) = unused()
        override suspend fun deleteFolder(id: Long) = unused()
        override suspend fun deleteList(id: Long) = unused()
        override suspend fun addToList(listId: Long, ref: ListItemRef, snapshot: ListItemSnapshot) = unused()

        override suspend fun addItems(
            listId: Long,
            items: List<Pair<ListItemRef, ListItemSnapshot>>,
            afterKey: String?,
        ) = unused()

        override suspend fun removeFromList(listId: Long, itemKey: String) = unused()
        override suspend fun removeItems(listId: Long, itemKeys: List<String>): List<ListItem> = unused()

        override suspend fun restoreItems(
            listId: Long,
            items: List<ListItem>,
            orderedKeys: List<String>,
        ) = unused()

        override suspend fun reorderList(listId: Long, orderedKeys: List<String>) = unused()
        override suspend fun setItemRating(listId: Long, itemKey: String, rating: Double?) = unused()

        override suspend fun setItemPersonal(
            listId: Long,
            itemKey: String,
            rating: Double?,
            isLiked: Boolean,
            review: String?,
            watchedDate: Long?,
            reviewed: Boolean,
        ) = unused()

        override suspend fun setItemImages(
            listId: Long,
            itemKey: String,
            primaryPath: String?,
            primarySource: String?,
            secondaryPath: String?,
            secondarySource: String?,
        ) = unused()

        override suspend fun existingItemKeys(listId: Long): Set<String> = unused()
        override suspend fun exportList(listId: Long): CustomListExport? = unused()
    }
}

private fun unused(): Nothing = error("not exercised by the profile sections")
