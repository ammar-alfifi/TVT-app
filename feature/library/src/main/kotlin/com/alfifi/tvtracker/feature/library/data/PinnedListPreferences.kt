package com.alfifi.tvtracker.feature.library.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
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

    /** Drops the remembered view mode; part of the full local wipe. */
    suspend fun clear() = Unit

    suspend fun setViewMode(mode: PinnedListViewMode)
}

private val Context.pinnedListDataStore by preferencesDataStore("pinned_list_prefs")

@Singleton
class DataStorePinnedListPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) : PinnedListPreferences {

    // retryWithDefault after the map: a terminal catch here completed the flow, so the
    // screen kept its first (default) mode and never saw later writes in this session.
    override val viewMode: Flow<PinnedListViewMode> = context.pinnedListDataStore.data
        .map { preferences -> PinnedListViewMode.fromRaw(preferences[PinnedKeys.VIEW_MODE]) }
        .retryWithDefault(PinnedListViewMode.ROWS)

    override suspend fun clear() {
        context.pinnedListDataStore.edit { it.clear() }
    }

    override suspend fun setViewMode(mode: PinnedListViewMode) {
        context.pinnedListDataStore.edit { preferences ->
            preferences[PinnedKeys.VIEW_MODE] = mode.name
        }
    }
}

private object PinnedKeys {
    val VIEW_MODE = stringPreferencesKey("view_mode")
}
