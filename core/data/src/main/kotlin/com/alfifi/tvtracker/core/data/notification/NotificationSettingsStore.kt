package com.alfifi.tvtracker.core.data.notification

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.domain.notification.DeliveryTime
import com.alfifi.tvtracker.core.domain.notification.NotificationPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The device-local delivery preferences: never part of a restored web payload. */
interface NotificationSettingsStore {
    val preferences: Flow<NotificationPreferences>

    suspend fun update(preferences: NotificationPreferences)
}

private val Context.notificationSettingsDataStore by preferencesDataStore("notification_preferences")

@Singleton
class DataStoreNotificationSettings @Inject constructor(
    @ApplicationContext context: Context,
) : NotificationSettingsStore {

    private val store = context.notificationSettingsDataStore

    override val preferences: Flow<NotificationPreferences> = store.data.map { values ->
        NotificationPreferences(
            enabled = values[ENABLED] ?: true,
            deliveryTime = DeliveryTime.fromRaw(values[DELIVERY_TIME].orEmpty()),
        )
    }

    override suspend fun update(preferences: NotificationPreferences) {
        store.edit { values ->
            values[ENABLED] = preferences.enabled
            values[DELIVERY_TIME] = preferences.deliveryTime.raw
        }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val DELIVERY_TIME = stringPreferencesKey("delivery_time")
    }
}
