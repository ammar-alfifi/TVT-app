package com.alfifi.tvtracker.feature.library.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The two decisions the continue-watching rail remembers, kept in DataStore rather than Room so a
 * backup restore of the library can never resurrect a rail the user folded or a show they hid.
 *
 * The dismissal stores the watched-episode count at the moment of the tap instead of a timestamp:
 * watching another episode raises the count above it and brings the show back, with no clock
 * comparison and no dependence on the order episodes were logged in.
 */
interface ContinueWatchingPreferences {

    /** True when the user folded the rail; the header still shows, the posters do not. */
    val collapsed: Flow<Boolean>

    /** Show id → watched-episode count when it was hidden from the rail. */
    val dismissed: Flow<Map<Long, Int>>

    /** Drops the rail state and dismissals; part of the full local wipe. */
    suspend fun clear() = Unit

    suspend fun setCollapsed(collapsed: Boolean)

    suspend fun dismiss(mediaId: Long, watchedEpisodes: Int)

    /** Drops one dismissal, e.g. the snackbar's «تراجع». */
    suspend fun restore(mediaId: Long)
}

private val Context.continueWatchingDataStore by preferencesDataStore("continue_watching_prefs")

@Singleton
class DataStoreContinueWatchingPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) : ContinueWatchingPreferences {

    // retryWithDefault, not a terminal catch: these feed a long-lived combine in the hub,
    // where a completed source would freeze collapsed/dismissed for the VM's whole life.
    override val collapsed: Flow<Boolean> = context.continueWatchingDataStore.data
        .map { it[Keys.COLLAPSED] ?: false }
        .retryWithDefault(false)

    override val dismissed: Flow<Map<Long, Int>> = context.continueWatchingDataStore.data
        .map { decodeDismissed(it[Keys.DISMISSED]) }
        .retryWithDefault(emptyMap())

    override suspend fun clear() {
        context.continueWatchingDataStore.edit { it.clear() }
    }

    override suspend fun setCollapsed(collapsed: Boolean) {
        context.continueWatchingDataStore.edit { it[Keys.COLLAPSED] = collapsed }
    }

    override suspend fun dismiss(mediaId: Long, watchedEpisodes: Int) {
        context.continueWatchingDataStore.edit { prefs ->
            val next = decodeDismissed(prefs[Keys.DISMISSED]) + (mediaId to watchedEpisodes)
            prefs[Keys.DISMISSED] = encodeDismissed(next)
        }
    }

    override suspend fun restore(mediaId: Long) {
        context.continueWatchingDataStore.edit { prefs ->
            val next = decodeDismissed(prefs[Keys.DISMISSED]) - mediaId
            if (next.isEmpty()) {
                prefs.remove(Keys.DISMISSED)
            } else {
                prefs[Keys.DISMISSED] = encodeDismissed(next)
            }
        }
    }
}

private object Keys {
    val COLLAPSED = booleanPreferencesKey("continue_watching_collapsed")
    val DISMISSED = stringPreferencesKey("continue_watching_dismissed")
}

/** `<showId>=<watchedEpisodes>` pairs, comma separated and id-sorted for a stable payload. */
internal fun encodeDismissed(dismissed: Map<Long, Int>): String =
    dismissed.entries.sortedBy { it.key }
        .joinToString(PAIR_SEPARATOR) { "${it.key}$KEY_VALUE_SEPARATOR${it.value}" }

/** Restores the dismissal map; an unreadable pair is dropped instead of failing the whole rail. */
internal fun decodeDismissed(raw: String?): Map<Long, Int> =
    raw.orEmpty()
        .split(PAIR_SEPARATOR)
        .mapNotNull { pair ->
            val parts = pair.split(KEY_VALUE_SEPARATOR, limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val mediaId = parts[0].trim().toLongOrNull() ?: return@mapNotNull null
            val watchedEpisodes = parts[1].trim().toIntOrNull() ?: return@mapNotNull null
            if (mediaId < 0 || watchedEpisodes < 0) return@mapNotNull null
            mediaId to watchedEpisodes
        }
        .toMap()

private const val PAIR_SEPARATOR = ","
private const val KEY_VALUE_SEPARATOR = "="
