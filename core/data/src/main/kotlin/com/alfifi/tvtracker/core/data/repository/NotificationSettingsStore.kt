package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.domain.model.DEFAULT_CHECK_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.model.DEFAULT_PASSIVE_CHECK_HOURS
import com.alfifi.tvtracker.core.domain.model.MAX_CHECK_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.model.MIN_CHECK_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.model.NotificationSettings
import com.alfifi.tvtracker.core.domain.model.NotificationType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistence seam for the notification settings, so the repository stays unit-testable without a
 * DataStore instance (production implementation: [NotificationSettingsDataStore]).
 */
interface NotificationSettingsStore {

    val settings: Flow<NotificationSettings>

    suspend fun update(settings: NotificationSettings)
}

private val Context.notificationSettingsDataStore by preferencesDataStore("notification_settings")

/**
 * The web's `notification_settings` object, kept outside the sync payload exactly as the plan
 * requires (`notification_settings` is never uploaded). Per-type toggles are stored one boolean per
 * key so an unknown/removed type simply falls back to "enabled".
 */
@Singleton
class NotificationSettingsDataStore @Inject constructor(
    @ApplicationContext context: Context,
) : NotificationSettingsStore {

    private val store = context.notificationSettingsDataStore

    override val settings: Flow<NotificationSettings> = store.data.map { preferences ->
        NotificationSettings(
            enabled = preferences[ENABLED] ?: true,
            types = NotificationType.entries.associateWith { type ->
                preferences[typeKey(type)] ?: true
            },
            checkIntervalHours = (preferences[CHECK_INTERVAL] ?: DEFAULT_CHECK_INTERVAL_HOURS)
                .coerceIn(MIN_CHECK_INTERVAL_HOURS, MAX_CHECK_INTERVAL_HOURS),
            passiveCheckHours = preferences[PASSIVE_INTERVAL] ?: DEFAULT_PASSIVE_CHECK_HOURS,
        )
    }

    override suspend fun update(settings: NotificationSettings) {
        store.edit { preferences ->
            preferences[ENABLED] = settings.enabled
            preferences[CHECK_INTERVAL] = settings.checkIntervalHours
                .coerceIn(MIN_CHECK_INTERVAL_HOURS, MAX_CHECK_INTERVAL_HOURS)
            preferences[PASSIVE_INTERVAL] = settings.passiveCheckHours
            NotificationType.entries.forEach { type ->
                preferences[typeKey(type)] = settings.types[type] ?: true
            }
        }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val CHECK_INTERVAL = intPreferencesKey("check_interval_hours")
        val PASSIVE_INTERVAL = intPreferencesKey("passive_check_hours")

        fun typeKey(type: NotificationType) = booleanPreferencesKey("type_${type.raw}")
    }
}
