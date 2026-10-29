package com.alfifi.tvtracker.feature.library.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * How a pinned list draws its rows: the rich rows (the app's default) or the poster grid.
 *
 * Kept in DataStore, not Room: it is a reading preference, so a backup restore must never
 * resurrect a view the user has since changed, and the database schema stays untouched.
 */
enum class PinnedListViewMode {
    ROWS,
    GRID,
    ;

    companion object {
        fun fromRaw(raw: String?): PinnedListViewMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ROWS
    }
}

interface PinnedListPreferences {
    val viewMode: Flow<PinnedListViewMode>

    suspend fun setViewMode(mode: PinnedListViewMode)
}

private val Context.pinnedListDataStore by preferencesDataStore("pinned_list_prefs")

@Singleton
class DataStorePinnedListPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) : PinnedListPreferences {

    override val viewMode: Flow<PinnedListViewMode> = context.pinnedListDataStore.data
        .catch { emit(emptyPreferences()) }
        .map { preferences -> PinnedListViewMode.fromRaw(preferences[PinnedKeys.VIEW_MODE]) }

    override suspend fun setViewMode(mode: PinnedListViewMode) {
        context.pinnedListDataStore.edit { preferences ->
            preferences[PinnedKeys.VIEW_MODE] = mode.name
        }
    }
}

private object PinnedKeys {
    val VIEW_MODE = stringPreferencesKey("view_mode")
}
