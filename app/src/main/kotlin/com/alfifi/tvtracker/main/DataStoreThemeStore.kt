package com.alfifi.tvtracker.main

import com.alfifi.tvtracker.core.common.datastore.DataStoreManager
import com.alfifi.tvtracker.core.common.datastore.StoredThemeSelection
import com.zaki.dynamic.core.model.ThemeId
import com.zaki.dynamic.core.model.ThemeMode
import com.zaki.dynamic.core.model.ThemeSelection
import com.zaki.dynamic.core.persistance.ThemeStore
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** KMPalette's persistence hook, backed by the app's existing settings DataStore. */
@Singleton
class DataStoreThemeStore @Inject constructor(
    private val dataStore: DataStoreManager,
) : ThemeStore {

    override suspend fun load(): ThemeSelection? {
        dataStore.ensureDefaultThemeSelection()
        val stored = dataStore.storedThemeSelection.first()
        val mode = stored.mode
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: return null
        return ThemeSelection(
            mode = mode,
            explicitThemeId = stored.explicitThemeId?.let(::ThemeId),
        )
    }

    override suspend fun save(selection: ThemeSelection) {
        dataStore.setStoredThemeSelection(
            StoredThemeSelection(
                mode = selection.mode.name,
                explicitThemeId = selection.explicitThemeId?.value,
            ),
        )
    }
}
