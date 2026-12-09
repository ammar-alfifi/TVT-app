package com.alfifi.tvtracker.core.sync

import androidx.appcompat.app.AppCompatDelegate
import com.alfifi.tvtracker.core.common.datastore.DataStoreManager
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** The settings that also exist as keys in the web payload. */
data class SyncSettings(
    val theme: String,
    val titleLanguage: String,
    val posterLanguage: String,
)

/** Where the sync layer reads the user's settings from, without depending on Compose or Context. */
interface SyncSettingsSource {

    suspend fun snapshot(): SyncSettings

    /** Every settings change that travels in the backup document (theme/title/poster language). */
    val changes: Flow<SyncSettings>
        get() = throw NotImplementedError("changes not provided")
}

/**
 * The production source: the same preferences the settings screen writes.
 *
 * These keys travel to the web because the web reads `theme`, `animationsEnabled`,
 * `titleLanguage`, `posterLanguage` and `personalRatingScale` from its own `localStorage`; storing
 * them only in this app's DataStore would make the two clients disagree after a restore.
 */
@Singleton
class AppSyncSettingsSource @Inject constructor(
    private val preferences: AppPreferencesStore,
    private val appearance: DataStoreManager,
) : SyncSettingsSource {

    override suspend fun snapshot(): SyncSettings = changes.first()

    override val changes: Flow<SyncSettings> =
        combine(preferences.preferences, appearance.themeMode) { current, mode ->
            SyncSettings(
                theme = when (mode) {
                    AppCompatDelegate.MODE_NIGHT_YES -> "dark"
                    AppCompatDelegate.MODE_NIGHT_NO -> "light"
                    else -> "system"
                },
                titleLanguage = current.titleLanguage,
                posterLanguage = current.posterLanguage,
            )
        }.distinctUntilChanged()
}
