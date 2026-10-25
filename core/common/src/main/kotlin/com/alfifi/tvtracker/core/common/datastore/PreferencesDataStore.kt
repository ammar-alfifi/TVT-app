package com.alfifi.tvtracker.core.common.datastore

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

/**
 * The single preferences file, declared once.
 *
 * Two `preferencesDataStore("settings")` delegates in one process would throw at runtime
 * (“multiple DataStores active for the same file”), so every store in the app reads this one and
 * only picks its own keys.
 */
internal val Context.appSettingsDataStore by preferencesDataStore(name = "settings")
