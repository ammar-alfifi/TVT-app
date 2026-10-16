package com.alfifi.tvtracker.feature.browse.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.alfifi.tvtracker.core.domain.model.SortOption
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Restoring the browse query: the defaults a fresh install (or a legacy payload) lands on. */
class BrowsePreferencesStoreTest {

    private val sortKey = stringPreferencesKey("sort")

    @Test
    fun `a fresh install defaults to the popularity sort`() {
        assertThat(toFilters(mutablePreferencesOf()).sort).isEqualTo(SortOption.POPULARITY)
    }

    @Test
    fun `an unknown stored sort falls back to popularity`() {
        val prefs = mutablePreferencesOf(sortKey to "SOMETHING_OLD")

        assertThat(toFilters(prefs).sort).isEqualTo(SortOption.POPULARITY)
    }

    @Test
    fun `a stored sort is restored as written`() {
        val prefs = mutablePreferencesOf(sortKey to SortOption.RATING.name)

        assertThat(toFilters(prefs).sort).isEqualTo(SortOption.RATING)
    }
}
