package com.alfifi.tvtracker.core.domain.repository

import androidx.paging.PagingData
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import kotlinx.coroutines.flow.Flow

/**
 * Browse + search surface. Paging is offline-first: Room is the single source of truth and a
 * RemoteMediator refills it from the proxy.
 */
interface BrowseRepository {

    /** Offline-first paged browse stream for [filters]. */
    fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>>

    /** Clears the cached feed for [filters] so the next paging load refetches page one. */
    suspend fun refresh(filters: BrowseFilters)

    /** Localized genres for the filter sheet, in the user's title language. */
    suspend fun genres(kind: MediaKind): List<Genre>

    /** Watch providers available in [region], for the provider filter. */
    suspend fun watchProviders(kind: MediaKind, region: String = "SA"): List<WatchProvider>

    /** Multi-search across movies, series and people, in the user's title language. */
    suspend fun search(query: String): List<SearchResult>

    /**
     * The Anime tab's own search scope (ANIME_SUPPORT Card 5): only effective anime media hits,
     * classified with the current «include donghua» setting. The default [search] above drops
     * anime on every other surface (D2).
     */
    suspend fun searchAnime(query: String, includeDonghua: Boolean): List<SearchResult> =
        search(query)

    /** Person details with a bounded list of known-for credits. */
    suspend fun personDetail(personId: Long): PersonDetail
}
