package com.alfifi.tvtracker.feature.settings

import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.domain.model.CloudSession

/** What the screen says after an action; the UI owns the wording. */
sealed interface SettingsMessage {
    data object Exported : SettingsMessage

    data object ExportEmpty : SettingsMessage

    data class Imported(val lists: Int, val items: Int, val ratings: Int) : SettingsMessage

    /** The reader rejected the payload: not a backup this app understands. */
    data object ImportInvalid : SettingsMessage

    /** The picked file could not be read at all (gone, unreadable, or over the size cap). */
    data object ImportUnreadable : SettingsMessage

    data object BackedUp : SettingsMessage

    data class Restored(val lists: Int, val items: Int) : SettingsMessage

    data object CacheCleared : SettingsMessage

    data object Wiped : SettingsMessage

    data object Failed : SettingsMessage
}

data class SettingsUiState(
    val preferences: AppPreferences = AppPreferences(),
    val session: CloudSession? = null,
    val lastBackupAt: Long? = null,
    val appVersion: String = "",
    val busy: Boolean = false,
    val message: SettingsMessage? = null,
    val confirmingWipe: Boolean = false,
) {
    val linked: Boolean get() = session != null
}
