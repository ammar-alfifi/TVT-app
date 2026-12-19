package com.alfifi.tvtracker.feature.browse.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.SortOption
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistence seam for the browse query and search history. This is the Android counterpart of the
 * web's URL/query sync: the filter state survives process death and is restored on cold start.
 */
interface BrowsePreferences {
    val filters: Flow<BrowseFilters>
    val searchHistory: Flow<List<String>>

    /** Drops the restored query and search history; part of the full local wipe. */
    suspend fun clear() = Unit

    suspend fun save(filters: BrowseFilters)

    /** Prepends [term] (case-insensitively de-duplicated) and returns the new history. */
    suspend fun addSearchTerm(term: String): List<String>

    /** Clears the recent-search list and returns its new (empty) value. */
    suspend fun clearSearchHistory(): List<String> = emptyList()
}

private val Context.browseDataStore by preferencesDataStore(name = "browse_prefs")

@Singleton
class DataStoreBrowsePreferences @Inject constructor(
    @ApplicationContext private val context: Context,
) : BrowsePreferences {

    // retryWithDefault, not a terminal catch: one corrupt read emits the default once and
    // resubscribes, instead of freezing every later restore on it for the process's life.
    override val filters: Flow<BrowseFilters> = context.browseDataStore.data
        .map(::toFilters)
        .retryWithDefault(BrowseFilters())

    override val searchHistory: Flow<List<String>> = context.browseDataStore.data
        .map { prefs -> prefs[Keys.SEARCH_HISTORY].toTermList() }
        .retryWithDefault(emptyList())

    override suspend fun clear() {
        context.browseDataStore.edit { it.clear() }
    }

    override suspend fun save(filters: BrowseFilters) {
        context.browseDataStore.edit { prefs ->
            prefs[Keys.KIND] = filters.kind.raw
            prefs[Keys.MODE] = filters.mode.name
            prefs[Keys.INCLUDED] = filters.includedGenres.joinToString(SEPARATOR)
            prefs[Keys.EXCLUDED] = filters.excludedGenres.joinToString(SEPARATOR)
            prefs[Keys.YEAR] = filters.year ?: NO_YEAR
            prefs[Keys.SORT] = filters.sort.name
            prefs[Keys.MIN_VOTES] = filters.minImdbVotes
            prefs[Keys.PROVIDERS] = filters.providerIds.joinToString(SEPARATOR)
            prefs[Keys.ANIME_ONLY] = filters.animeOnly
            prefs[Keys.DONGHUA] = filters.includeDonghuaInAnime
            val country = filters.animeCountry
            if (country != null) {
                prefs[Keys.ANIME_COUNTRY] = country
            } else {
                prefs.remove(Keys.ANIME_COUNTRY)
            }
        }
    }

    override suspend fun addSearchTerm(term: String): List<String> {
        var updated = emptyList<String>()
        context.browseDataStore.edit { prefs ->
            val current = prefs[Keys.SEARCH_HISTORY].toTermList()
            updated = (listOf(term) + current.filterNot { it.equals(term, ignoreCase = true) })
                .take(MAX_HISTORY)
            prefs[Keys.SEARCH_HISTORY] = updated.joinToString(TERM_SEPARATOR)
        }
        return updated
    }

    override suspend fun clearSearchHistory(): List<String> {
        context.browseDataStore.edit { prefs -> prefs.remove(Keys.SEARCH_HISTORY) }
        return emptyList()
    }
}

/**
 * Restores a query from the persisted preferences. A missing or unrecognised value falls back to
 * the domain default — most importantly the sort, which is `POPULARITY` (الأكثر رواجاً) for a fresh
 * install and for any legacy payload that predates a sort key.
 */
internal fun toFilters(prefs: Preferences): BrowseFilters {
    val year = prefs[Keys.YEAR] ?: NO_YEAR
    return BrowseFilters(
        kind = MediaKind.fromRaw(prefs[Keys.KIND] ?: MediaKind.MOVIE.raw),
        mode = BrowseMode.entries.firstOrNull { it.name == prefs[Keys.MODE] }
            ?: BrowseMode.DISCOVER,
        includedGenres = prefs[Keys.INCLUDED].toIntSet(),
        // Absence is the new default (D2): nothing is genre-excluded, anime alone is isolated
        // by the predicate. An explicitly stored legacy `{16}` is honoured as the manual genre
        // filter it was saved as — full animation exclusion stays possible by hand.
        excludedGenres = prefs[Keys.EXCLUDED]?.toIntSet() ?: emptySet(),
        animeOnly = prefs[Keys.ANIME_ONLY] ?: false,
        includeDonghuaInAnime = prefs[Keys.DONGHUA] ?: false,
        animeCountry = prefs[Keys.ANIME_COUNTRY]?.takeIf { it.isNotBlank() },
        year = year.takeIf { it > 0 },
        sort = SortOption.entries.firstOrNull { it.name == prefs[Keys.SORT] }
            ?: SortOption.POPULARITY,
        minImdbVotes = prefs[Keys.MIN_VOTES] ?: BrowseFilters.DEFAULT_MIN_IMDB_VOTES,
        providerIds = prefs[Keys.PROVIDERS].toIntSet(),
    )
}

private object Keys {
    val KIND = stringPreferencesKey("kind")
    val MODE = stringPreferencesKey("mode")
    val INCLUDED = stringPreferencesKey("included_genres")
    val EXCLUDED = stringPreferencesKey("excluded_genres")
    val YEAR = intPreferencesKey("year")
    val SORT = stringPreferencesKey("sort")
    val MIN_VOTES = intPreferencesKey("min_votes")
    val DONGHUA = booleanPreferencesKey("donghua")
    val PROVIDERS = stringPreferencesKey("providers")
    val SEARCH_HISTORY = stringPreferencesKey("search_history")
    val ANIME_ONLY = booleanPreferencesKey("anime_only")
    val ANIME_COUNTRY = stringPreferencesKey("anime_country")
}

private const val SEPARATOR = ","
private const val TERM_SEPARATOR = "\u001F"
private const val NO_YEAR = 0
private const val MAX_HISTORY = 10

private fun String?.toIntSet(): Set<Int> =
    orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }.toSet()

private fun String?.toTermList(): List<String> =
    orEmpty().split('\u001F').map { it.trim() }.filter { it.isNotEmpty() }
