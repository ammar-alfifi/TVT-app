package com.alfifi.tvtracker.core.database

import androidx.sqlite.db.SupportSQLiteProgram
import androidx.sqlite.db.SupportSQLiteQuery
import com.alfifi.tvtracker.core.database.dao.SmartListQueryParams
import com.alfifi.tvtracker.core.database.dao.SmartListSql
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The smart list's rules live in generated SQL, so their shape is checked without a device. */
class SmartListSqlTest {

    @Test
    fun `watched status looks for a watched episode or a watched library row`() {
        val sql = SmartListSql.matches(SmartListQueryParams(status = STATUS_WATCHED)).sql

        assertThat(sql).contains("EXISTS (SELECT 1 FROM episodes")
        assertThat(sql).contains("e.isWatched = 1")
        assertThat(sql).doesNotContain("NOT EXISTS")
    }

    @Test
    fun `unwatched status excludes watched episodes and library rows alike`() {
        val sql = SmartListSql.matches(SmartListQueryParams(status = STATUS_UNWATCHED)).sql

        assertThat(sql).contains("NOT EXISTS (SELECT 1 FROM episodes")
        assertThat(sql).contains("e.isWatched = 1")
        assertThat(sql).contains("COALESCE(um.isWatched, 0) = 0")
    }

    @Test
    fun `the hub revision watches every table a match can depend on`() {
        // A rule can depend on a watched episode, and a hidden work changes a list without
        // changing any row count in the catalog or the library.
        assertThat(SmartListSql.REVISION_SQL).contains("FROM browse_items")
        assertThat(SmartListSql.REVISION_SQL).contains("FROM user_media")
        assertThat(SmartListSql.REVISION_SQL).contains("FROM episodes")
        assertThat(SmartListSql.REVISION_SQL).contains("FROM custom_list_exclusions")
    }

    @Test
    fun `every placeholder is bound in matches and twice in preview`() {
        val params = SmartListQueryParams(
            mediaType = MEDIA_TYPE,
            yearFrom = YEAR_FROM,
            yearTo = YEAR_TO,
            minImdb = MIN_IMDB,
            minUserRating = MIN_RATING,
            status = STATUS_WATCHED,
            excludedListId = LIST_ID,
        )
        val matches = SmartListSql.matches(params)
        val preview = SmartListSql.preview(params)

        val matchedValues = boundValues(matches)
        assertThat(matchedValues).containsExactly(
            MEDIA_TYPE,
            YEAR_FROM.toLong(),
            YEAR_TO.toLong(),
            MIN_IMDB,
            MIN_RATING,
            LIST_ID,
        ).inOrder()
        assertThat(matches.argCount).isEqualTo(matches.sql.count { it == '?' })
        assertThat(preview.argCount).isEqualTo(2 * matches.argCount)
        assertThat(boundValues(preview)).hasSize(preview.argCount)
        assertThat(preview.sql.count { it == '?' }).isEqualTo(preview.argCount)
    }

    private fun boundValues(query: SupportSQLiteQuery): List<Any> {
        val recorder = RecordingProgram()
        query.bindTo(recorder)
        assertThat(recorder.wasClosed).isFalse()
        return recorder.values
    }

    private class RecordingProgram : SupportSQLiteProgram {
        private val byIndex = mutableMapOf<Int, Any>()
        val values: List<Any> get() = byIndex.toSortedMap().values.toList()
        var wasClosed: Boolean = false
            private set

        override fun bindNull(index: Int) {
            byIndex[index] = NULL
        }

        override fun bindLong(index: Int, value: Long) {
            byIndex[index] = value
        }

        override fun bindDouble(index: Int, value: Double) {
            byIndex[index] = value
        }

        override fun bindString(index: Int, value: String) {
            byIndex[index] = value
        }

        override fun bindBlob(index: Int, value: ByteArray) {
            byIndex[index] = value
        }

        override fun clearBindings() {
            byIndex.clear()
        }

        override fun close() {
            wasClosed = true
        }

        private companion object {
            const val NULL = "null"
        }
    }

    private companion object {
        const val STATUS_UNWATCHED = 1
        const val STATUS_WATCHED = 2
        const val MEDIA_TYPE = "tv"
        const val YEAR_FROM = 2000
        const val YEAR_TO = 2020
        const val MIN_IMDB = 7.5
        const val MIN_RATING = 8.0
        const val LIST_ID = 41L
    }
}
