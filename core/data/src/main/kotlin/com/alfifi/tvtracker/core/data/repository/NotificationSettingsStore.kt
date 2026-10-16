package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.domain.model.DEFAULT_CHECK_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.model.DEFAULT_DAILY_CAP
import com.alfifi.tvtracker.core.domain.model.DEFAULT_QUIET_HOURS_END
import com.alfifi.tvtracker.core.domain.model.DEFAULT_QUIET_HOURS_START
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
 * The notification settings object, kept outside the sync payload. Per-type toggles are stored one
 * boolean per key so an unknown/removed type simply falls back to its default.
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
                preferences[typeKey(type)] ?: (type != NotificationType.WEEKLY_DIGEST)
            },
            checkIntervalHours = (preferences[CHECK_INTERVAL] ?: DEFAULT_CHECK_INTERVAL_HOURS)
                .coerceIn(MIN_CHECK_INTERVAL_HOURS, MAX_CHECK_INTERVAL_HOURS),
            quietHoursStart = preferences[QUIET_START] ?: DEFAULT_QUIET_HOURS_START,
            quietHoursEnd = preferences[QUIET_END] ?: DEFAULT_QUIET_HOURS_END,
            dailyCap = preferences[DAILY_CAP] ?: DEFAULT_DAILY_CAP,
            weeklyDigestEnabled = preferences[WEEKLY_DIGEST] ?: false,
        )
    }

    override suspend fun update(settings: NotificationSettings) {
        store.edit { preferences ->
            preferences[ENABLED] = settings.enabled
            preferences[CHECK_INTERVAL] = settings.checkIntervalHours
                .coerceIn(MIN_CHECK_INTERVAL_HOURS, MAX_CHECK_INTERVAL_HOURS)
            preferences[QUIET_START] = settings.quietHoursStart
            preferences[QUIET_END] = settings.quietHoursEnd
            preferences[DAILY_CAP] = settings.dailyCap
            preferences[WEEKLY_DIGEST] = settings.weeklyDigestEnabled
            NotificationType.entries.forEach { type ->
                preferences[typeKey(type)] = settings.types[type]
                    ?: (type != NotificationType.WEEKLY_DIGEST)
            }
        }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val CHECK_INTERVAL = intPreferencesKey("check_interval_hours")
        val QUIET_START = intPreferencesKey("quiet_hours_start")
        val QUIET_END = intPreferencesKey("quiet_hours_end")
        val DAILY_CAP = intPreferencesKey("daily_cap")
        val WEEKLY_DIGEST = booleanPreferencesKey("weekly_digest_enabled")

        fun typeKey(type: NotificationType) = booleanPreferencesKey("type_${type.raw}")
    }
}
