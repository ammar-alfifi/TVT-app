package com.alfifi.tvtracker.feature.library.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.domain.model.ListViewMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pinned lists use the same [ListViewMode] as every other list: `cards` (the web's cards grid) and
 * `list` (its rows). The old DataStore values `ROWS`/`GRID` are still read, so an upgrade keeps the
 * view the user chose instead of silently resetting it.
 */
interface PinnedListPreferences {
    val viewMode: Flow<ListViewMode>

    suspend fun setViewMode(mode: ListViewMode)
}

internal fun pinnedViewMode(raw: String?): ListViewMode = when (raw?.uppercase()) {
    "GRID", "CARDS" -> ListViewMode.CARDS
    else -> ListViewMode.LIST
}

private val Context.pinnedListDataStore by preferencesDataStore("pinned_list_prefs")

@Singleton
class DataStorePinnedListPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) : PinnedListPreferences {

    override val viewMode: Flow<ListViewMode> = context.pinnedListDataStore.data
        .catch { emit(emptyPreferences()) }
        .map { preferences -> pinnedViewMode(preferences[PinnedKeys.VIEW_MODE]) }

    override suspend fun setViewMode(mode: ListViewMode) {
        context.pinnedListDataStore.edit { preferences ->
            preferences[PinnedKeys.VIEW_MODE] = mode.raw
        }
    }
}

private object PinnedKeys {
    val VIEW_MODE = stringPreferencesKey("view_mode")
}
