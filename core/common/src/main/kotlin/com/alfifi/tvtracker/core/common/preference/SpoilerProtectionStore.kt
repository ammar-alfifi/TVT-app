package com.alfifi.tvtracker.core.common.preference

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.common.datastore.spoilerDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Read-only view of the per-series spoiler choices, for screens that only observe them. */
interface SpoilerProtectionSource {

    /** mediaId → protect-from-spoilers choice; an absent id follows the global preference. */
    val overrides: Flow<Map<Long, Boolean>>
}

/** The one writer behind the details screen's per-series spoiler switch. */
interface SpoilerProtectionSettings {

    suspend fun setOverride(mediaId: Long, protect: Boolean)

    suspend fun clearOverride(mediaId: Long)
}

/**
 * Per-series spoiler choices in their own DataStore (`spoiler_prefs`), never in Room and never in
 * a sync payload: which series to shield is a reading preference of this device, and a backup
 * restore must not resurrect a choice the user cleared here.
 *
 * Encoding mirrors the continue-watching dismissal pairs: `<mediaId>=<1|0>` comma-separated and
 * id-sorted, so the stored string is stable and an unreadable pair is dropped instead of failing
 * the whole map.
 */
@Singleton
class SpoilerProtectionStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpoilerProtectionSource, SpoilerProtectionSettings {

    override val overrides: Flow<Map<Long, Boolean>> = context.spoilerDataStore.data
        .map { decodeSpoilerOverrides(it[OVERRIDES]) }
        .retryWithDefault(emptyMap())

    override suspend fun setOverride(mediaId: Long, protect: Boolean) {
        require(mediaId > 0) { "spoiler override needs a real media id" }
        context.spoilerDataStore.edit { values ->
            val next = decodeSpoilerOverrides(values[OVERRIDES]) + (mediaId to protect)
            values[OVERRIDES] = encodeSpoilerOverrides(next)
        }
    }

    /** Drops every per-series choice; part of the full local wipe. */
    suspend fun clear() {
        context.spoilerDataStore.edit { it.clear() }
    }

    override suspend fun clearOverride(mediaId: Long) {
        context.spoilerDataStore.edit { values ->
            val next = decodeSpoilerOverrides(values[OVERRIDES]) - mediaId
            if (next.isEmpty()) {
                values.remove(OVERRIDES)
            } else {
                values[OVERRIDES] = encodeSpoilerOverrides(next)
            }
        }
    }

    private companion object {
        val OVERRIDES = stringPreferencesKey("spoiler_overrides")
    }
}

/** `<mediaId>=<1|0>` pairs, comma separated and id-sorted for a stable payload. */
internal fun encodeSpoilerOverrides(overrides: Map<Long, Boolean>): String =
    overrides.entries.sortedBy { it.key }
        .joinToString(PAIR_SEPARATOR) { "${it.key}$KEY_VALUE_SEPARATOR${it.value.toFlag()}" }

/** Restores the override map; an unreadable pair is dropped instead of failing the screen. */
internal fun decodeSpoilerOverrides(raw: String?): Map<Long, Boolean> =
    raw.orEmpty()
        .split(PAIR_SEPARATOR)
        .mapNotNull { pair ->
            val parts = pair.split(KEY_VALUE_SEPARATOR, limit = 2)
            if (parts.size != 2) return@mapNotNull null
            val mediaId = parts[0].trim().toLongOrNull() ?: return@mapNotNull null
            val flag = parts[1].trim()
            if (mediaId <= 0 || (flag != FLAG_ON && flag != FLAG_OFF)) return@mapNotNull null
            mediaId to (flag == FLAG_ON)
        }
        .toMap()

private fun Boolean.toFlag(): Int = if (this) 1 else 0

private const val PAIR_SEPARATOR = ","
private const val KEY_VALUE_SEPARATOR = "="
private const val FLAG_ON = "1"
private const val FLAG_OFF = "0"
