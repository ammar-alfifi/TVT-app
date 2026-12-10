package com.alfifi.tvtracker.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.data.di.ApplicationScope
import com.alfifi.tvtracker.core.domain.repository.ContentFilterSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private val Context.contentFilterDataStore by preferencesDataStore("content_filter_prefs")

/**
 * DataStore-backed adult-content toggle. The current value is mirrored into a [StateFlow] so the
 * paging/repository layer can read it synchronously when it builds a Pager.
 */
@Singleton
class ContentFilterStore @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope scope: CoroutineScope,
) : ContentFilterSettings {

    private val store = context.contentFilterDataStore

    private val _hideAdult = MutableStateFlow(true)
    override val hideAdult: StateFlow<Boolean> = _hideAdult.asStateFlow()

    init {
        scope.launch {
            // retryWithDefault keeps the mirror alive: one corrupt read used to kill this
            // collector and freeze _hideAdult on its initial `true` for the whole process.
            store.data.map { it as Preferences? }.retryWithDefault(default = null).collect { preferences ->
                _hideAdult.value = preferences?.get(HIDE_ADULT) ?: true
            }
        }
    }

    override suspend fun setHideAdult(value: Boolean) {
        store.edit { preferences -> preferences[HIDE_ADULT] = value }
    }

    /** Drops the toggle; the mirror falls back to the safe default (hide adult). */
    suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val HIDE_ADULT = booleanPreferencesKey("hide_adult_content")
    }
}
