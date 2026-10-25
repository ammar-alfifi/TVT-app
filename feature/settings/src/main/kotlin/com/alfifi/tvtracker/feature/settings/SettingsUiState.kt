package com.alfifi.tvtracker.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import com.alfifi.tvtracker.core.common.preference.AppPreferences
import com.alfifi.tvtracker.core.domain.model.CloudSession

/** What the screen says after an action; the UI owns the wording. */
sealed interface SettingsMessage {
    data object Exported : SettingsMessage

    data object ExportEmpty : SettingsMessage

    data object BackedUp : SettingsMessage

    data class Restored(val lists: Int, val items: Int) : SettingsMessage

    data object CacheCleared : SettingsMessage

    data object Wiped : SettingsMessage

    data object Failed : SettingsMessage
}

data class SettingsUiState(
    val preferences: AppPreferences = AppPreferences(),
    val themeMode: Int = AppCompatDelegate.MODE_NIGHT_UNSPECIFIED,
    val session: CloudSession? = null,
    val lastBackupAt: Long? = null,
    val appVersion: String = "",
    val busy: Boolean = false,
    val message: SettingsMessage? = null,
    val confirmingWipe: Boolean = false,
    val privacyOpen: Boolean = false,
) {
    val linked: Boolean get() = session != null
}
