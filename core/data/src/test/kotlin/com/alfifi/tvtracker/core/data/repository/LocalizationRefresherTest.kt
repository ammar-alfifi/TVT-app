package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.domain.repository.LibrarySnapshotStore
import com.alfifi.tvtracker.core.domain.repository.StaleLibraryRow
import com.alfifi.tvtracker.core.domain.repository.TitleSnapshot
import com.alfifi.tvtracker.core.domain.repository.TitleSnapshotSource
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/**
 * The library's stored snapshots must follow the title language without touching the tracking
 * state, and a row that cannot be fetched now must stay stale for the next pass.
 */
class LocalizationRefresherTest {

    private val store = FakeSnapshotStore()
    private val source = FakeSnapshotSource()

    private val refresher = LocalizationRefresher(store, source)

    /** The language holder is process-wide; each test starts from the app's default pair. */
    @Before
    fun resetLanguage() {
        TmdbLanguage.update(titleLanguage = "ar", posterLanguage = "en")
    }

    @Test
    fun `only rows captured in another language are rewritten`() = runTest {
        TmdbLanguage.update(titleLanguage = "en", posterLanguage = "en")
        try {
            store.seed(id = 1, title = "الفارس", lang = "ar")
            store.seed(id = 2, title = "The Matrix", lang = "en")
            source.snapshots[1L] = TitleSnapshot("The Dark Knight", "/en.jpg", null)

            val refreshed = refresher.refreshLibrary()

            assertThat(refreshed).isEqualTo(1)
            assertThat(store.rows.single { it.mediaId == 1L }.title).isEqualTo("The Dark Knight")
            assertThat(store.rows.single { it.mediaId == 1L }.lang).isEqualTo("en")
            assertThat(store.rows.single { it.mediaId == 2L }.title).isEqualTo("The Matrix")
            assertThat(source.requested).containsExactly(1L)
        } finally {
            TmdbLanguage.update(titleLanguage = "ar", posterLanguage = "en")
        }
    }

    @Test
    fun `a row whose title cannot be fetched keeps its snapshot and stays stale`() = runTest {
        store.seed(id = 7, title = "فارس الظلام", lang = "ar")
        source.failures += 7L

        val refreshed = refresher.refreshLibrary()

        assertThat(refreshed).isEqualTo(0)
        val kept = store.rows.single()
        assertThat(kept.title).isEqualTo("فارس الظلام")
        assertThat(kept.lang).isEqualTo("ar")
    }

    @Test
    fun `a placeholder title is never written over a stored name`() = runTest {
        store.seed(id = 9, title = "اسم", lang = "ar")
        source.snapshots[9L] = TitleSnapshot("—", null, null)

        assertThat(refresher.refreshLibrary()).isEqualTo(0)
        assertThat(store.rows.single().title).isEqualTo("اسم")
    }

    @Test
    fun `the limit bounds how many rows one pass touches`() = runTest {
        (1L..5L).forEach { id -> store.seed(id = id, title = "عنوان $id", lang = "en") }
        (1L..5L).forEach { id -> source.snapshots[id] = TitleSnapshot("Title $id", null, null) }

        assertThat(refresher.refreshLibrary(limit = 2)).isEqualTo(2)
        assertThat(source.requested).hasSize(2)
    }

    private class FakeSnapshotStore : LibrarySnapshotStore {

        private data class Row(
            val mediaId: Long,
            val mediaType: String,
            var title: String,
            var posterPath: String?,
            var lang: String?,
        )

        private val backing = mutableListOf<Row>()

        val rows: List<StaleLibraryRow>
            get() = backing.map { StaleLibraryRow(it.mediaId, it.mediaType, it.title, it.posterPath, it.lang) }

        fun seed(id: Long, title: String, lang: String?) {
            backing += Row(id, "movie", title, "/old.jpg", lang)
        }

        override suspend fun staleRows(language: String, limit: Int): List<StaleLibraryRow> =
            rows.filter { it.lang == null || it.lang != language }.take(limit)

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
        ) {
            backing.firstOrNull { it.mediaId == mediaId }?.let { row ->
                row.title = title
                row.posterPath = posterPath
                row.lang = language
            }
        }
    }

    private class FakeSnapshotSource : TitleSnapshotSource {

        val snapshots = mutableMapOf<Long, TitleSnapshot>()
        val failures = mutableSetOf<Long>()
        val requested = mutableListOf<Long>()

        override suspend fun snapshot(mediaType: String, mediaId: Long): TitleSnapshot? {
            requested += mediaId
            if (mediaId in failures) error("network down")
            return snapshots[mediaId] ?: error("not stubbed")
        }
    }
}
