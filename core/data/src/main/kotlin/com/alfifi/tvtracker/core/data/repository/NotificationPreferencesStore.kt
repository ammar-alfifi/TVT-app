package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.domain.notification.DEFAULT_DAILY_LIMIT
import com.alfifi.tvtracker.core.domain.notification.DEFAULT_QUIET_END_MINUTE
import com.alfifi.tvtracker.core.domain.notification.DEFAULT_QUIET_START_MINUTE
import com.alfifi.tvtracker.core.domain.notification.DEFAULT_SCAN_INTERVAL_HOURS
import com.alfifi.tvtracker.core.domain.notification.NotificationKind
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import com.alfifi.tvtracker.core.domain.notification.NotificationQuietHours
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Persistence seam, so the repository stays testable without a DataStore instance. */
interface NotificationPreferencesStore {
    val preferences: Flow<NotificationPreferences>

    suspend fun update(preferences: NotificationPreferences)
}

private val Context.notificationPreferencesDataStore by preferencesDataStore("notification_preferences")

@Singleton
class NotificationPreferencesDataStore @Inject constructor(
    @ApplicationContext context: Context,
) : NotificationPreferencesStore {

    private val store = context.notificationPreferencesDataStore

    override val preferences: Flow<NotificationPreferences> = store.data.map { values ->
        NotificationPreferences(
            enabled = values[ENABLED] ?: true,
            kinds = NotificationKind.entries.associateWith { kind ->
                values[kindKey(kind)] ?: kind.defaultEnabled
            },
            quietHours = NotificationQuietHours(
                enabled = values[QUIET_ENABLED] ?: true,
                startMinute = values[QUIET_START] ?: DEFAULT_QUIET_START_MINUTE,
                endMinute = values[QUIET_END] ?: DEFAULT_QUIET_END_MINUTE,
            ),
            dailyLimit = values[DAILY_LIMIT] ?: DEFAULT_DAILY_LIMIT,
            scanIntervalHours = values[SCAN_INTERVAL] ?: DEFAULT_SCAN_INTERVAL_HOURS,
        ).sanitized()
    }

    override suspend fun update(preferences: NotificationPreferences) {
        val clean = preferences.sanitized()
        store.edit { values ->
            values[ENABLED] = clean.enabled
            values[QUIET_ENABLED] = clean.quietHours.enabled
            values[QUIET_START] = clean.quietHours.startMinute
            values[QUIET_END] = clean.quietHours.endMinute
            values[DAILY_LIMIT] = clean.dailyLimit
            values[SCAN_INTERVAL] = clean.scanIntervalHours
            NotificationKind.entries.forEach { kind ->
                values[kindKey(kind)] = clean.kinds[kind] ?: kind.defaultEnabled
            }
        }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_enabled")
        val QUIET_START = intPreferencesKey("quiet_start_minute")
        val QUIET_END = intPreferencesKey("quiet_end_minute")
        val DAILY_LIMIT = intPreferencesKey("daily_limit")
        val SCAN_INTERVAL = intPreferencesKey("scan_interval_hours")

        fun kindKey(kind: NotificationKind) = booleanPreferencesKey("kind_${kind.raw}")
    }
}
