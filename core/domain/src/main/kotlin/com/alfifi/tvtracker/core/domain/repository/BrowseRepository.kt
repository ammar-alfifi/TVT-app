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

    /** Localized genres for the filter sheet. */
    suspend fun genres(kind: MediaKind, language: String = "ar"): List<Genre>

    /** Watch providers available in [region], for the provider filter. */
    suspend fun watchProviders(
        kind: MediaKind,
        region: String = "SA",
        language: String = "ar",
    ): List<WatchProvider>

    /** Multi-search across movies, series and people. */
    suspend fun search(query: String, language: String = "ar"): List<SearchResult>

    /** Person details with a bounded list of known-for credits. */
    suspend fun personDetail(personId: Long, language: String = "ar"): PersonDetail
}
