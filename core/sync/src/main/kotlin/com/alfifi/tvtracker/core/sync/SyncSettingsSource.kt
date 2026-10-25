package com.alfifi.tvtracker.core.sync

import androidx.appcompat.app.AppCompatDelegate
import com.alfifi.tvtracker.core.common.datastore.DataStoreManager
import com.alfifi.tvtracker.core.common.preference.AppPreferencesStore
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** The settings that also exist as keys in the web payload. */
data class SyncSettings(
    val theme: String,
    val reduceMotion: Boolean,
    val titleLanguage: String,
    val posterLanguage: String,
    val ratingScale: Int,
)

/** Where the sync layer reads the user's settings from, without depending on Compose or Context. */
interface SyncSettingsSource {

    suspend fun snapshot(): SyncSettings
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

    override suspend fun snapshot(): SyncSettings {
        val current = preferences.preferences.first()
        return SyncSettings(
            theme = when (appearance.themeMode.first()) {
                AppCompatDelegate.MODE_NIGHT_YES -> "dark"
                AppCompatDelegate.MODE_NIGHT_NO -> "light"
                else -> "system"
            },
            reduceMotion = current.reduceMotion,
            titleLanguage = current.titleLanguage,
            posterLanguage = current.posterLanguage,
            ratingScale = current.ratingScale,
        )
    }
}
