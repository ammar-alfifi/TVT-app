package com.alfifi.tvtracker.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.model.browseQuery
import com.alfifi.tvtracker.core.domain.model.rankBy
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.RankRepository
import com.alfifi.tvtracker.feature.browse.data.BrowsePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Owns the browse query and derives the offline-first paging stream. Any filter change re-creates
 * the Pager (new label → dedicated Room row set + cursor), which is the "immediate correct result"
 * path required by the Stage 2 acceptance criteria.
 *
 * Feeds sorted by the global ranking (`POPULARITY`/`RATING`) also ask the statistics store for a
 * fresh `/top` ordering here — asynchronously and best-effort, so the seed/cache orders the first
 * render instantly and the refreshed ordering only shapes later inserts (never a re-sort of what is
 * on screen).
 */
@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val repository: BrowseRepository,
    private val preferences: BrowsePreferences,
    private val rankRepository: RankRepository,
    appPreferences: AppPreferencesSource,
) : ViewModel() {

    private val tab = MutableStateFlow(BrowseTab.MOVIES)
    private val filters = MutableStateFlow(BrowseFilters())
    private val genres = MutableStateFlow(emptyList<Genre>())
    private val providers = MutableStateFlow(emptyList<WatchProvider>())
    private val genresFailed = MutableStateFlow(false)
    private val providersFailed = MutableStateFlow(false)
    private val metadataLoading = MutableStateFlow(false)

    /** The five metadata streams bundled so the UI combine stays within combine's arity limit. */
    private val metadata = combine(
        genres,
        providers,
        genresFailed,
        providersFailed,
        metadataLoading,
    ) { currentGenres, currentProviders, genresError, providersError, loading ->
        MetadataSnapshot(
            genres = currentGenres,
            providers = currentProviders,
            genresFailed = genresError,
            providersFailed = providersError,
            loading = loading,
        )
    }

    /** Bumped on pull-to-refresh to rebuild the Pager after the cached feed is cleared. */
    private val refreshToken = MutableStateFlow(0L)

    /** The explore section this screen drills into, applied once the saved query is restored. */
    private var pendingSection: Triple<ExploreSectionType, MediaKind, Boolean>? = null

    /** True once the persisted query has been restored. */
    private var restored = false

    val uiState: StateFlow<BrowseUiState> = combine(
        tab,
        filters,
        metadata,
    ) { currentTab, currentFilters, meta ->
        BrowseUiState(
            tab = currentTab,
            filters = currentFilters,
            genres = meta.genres,
            providers = meta.providers,
            genresFailed = meta.genresFailed,
            providersFailed = meta.providersFailed,
            metadataLoading = meta.loading,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MILLIS),
        initialValue = BrowseUiState(),
    )

    /** The stored title language; it is part of the paging cache label, so a change re-fetches. */
    private val titleLanguage = appPreferences.preferences
        .map { it.titleLanguage }
        .catch { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            emit("ar")
        }
        .distinctUntilChanged()

    /** The local «include donghua» setting; part of the query identity through the label. */
    private val includeDonghua = appPreferences.preferences
        .map { it.includeDonghuaInAnime }
        .catch { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            emit(false)
        }
        .distinctUntilChanged()

    val pagingData: Flow<PagingData<MediaSummary>> = filters
        .combine(refreshToken) { current, _ -> current }
        .combine(titleLanguage) { current, language -> current.copy(language = language) }
        .combine(includeDonghua) { current, donghua ->
            // A CN/KR country with donghua off can never match the (Japanese-only) predicate:
            // clear it instead of showing an eternally empty grid with no visible cause.
            val country = current.animeCountry?.takeIf {
                donghua || it.uppercase() !in setOf("CN", "KR")
            }
            current.copy(includeDonghuaInAnime = donghua, animeCountry = country)
        }
        .flatMapLatest { current -> repository.browsePaging(current) }
        .cachedIn(viewModelScope)

    init {
        viewModelScope.launch {
            val saved = preferences.filters.first()
            filters.value = saved
            tab.value = BrowseTab.fromFilters(saved)
            loadMetadata(saved.kind)
            refreshRanking(saved)
            restored = true
            // A drill-down overrides the restored query: the section *is* the query here.
            pendingSection?.let { (section, kind, animeOnly) ->
                applySection(section, kind, animeOnly)
            }
        }
    }

    fun onTabSelected(selected: BrowseTab) {
        if (!restored) return
        tab.value = selected
        // Picking a plain tab leaves the Anime presentation: the scope is the tab's alone (D2).
        val updated = when (selected) {
            BrowseTab.MOVIES -> filters.value.copy(
                kind = MediaKind.MOVIE,
                mode = BrowseMode.DISCOVER,
                animeOnly = false,
                animeCountry = null,
            )
            BrowseTab.SERIES -> filters.value.copy(
                kind = MediaKind.SERIES,
                mode = BrowseMode.DISCOVER,
                animeOnly = false,
                animeCountry = null,
            )
            BrowseTab.TRENDING -> filters.value.copy(
                mode = BrowseMode.TRENDING,
                animeOnly = false,
                animeCountry = null,
            )
        }
        applyFilters(updated, persist = false)
    }

    /**
     * Applies the query of an explore section: the grid then shows exactly the feed of that
     * section (trending, new releases, anticipated or popular) instead of the saved browse query.
     */
    fun onSectionSelected(section: ExploreSectionType, kind: MediaKind, animeOnly: Boolean = false) {
        pendingSection = Triple(section, kind, animeOnly)
        if (restored) {
            applySection(section, kind, animeOnly)
        }
    }

    /** Opens the pure-anime scope without a section (the Anime tab's own grid entry). */
    fun onAnimeScopeSelected(kind: MediaKind) {
        if (!restored) return
        applyFilters(
            filters.value.copy(kind = kind, mode = BrowseMode.DISCOVER, animeOnly = true),
            persist = false,
        )
    }

    private fun applySection(section: ExploreSectionType, kind: MediaKind, animeOnly: Boolean = false) {
        val query = section.browseQuery
        val updated = filters.value.copy(
            kind = kind,
            mode = query.mode,
            sort = query.sort,
            animeOnly = animeOnly,
            // A fresh drill-down starts from «الكل»: the country is the grid's own filter to pick.
            animeCountry = null,
        )
        applyFilters(updated, persist = false)
        tab.value = BrowseTab.fromFilters(updated)
    }

    /** Kind switch inside the trending tab. */
    fun onTrendingKindSelected(kind: MediaKind) {
        if (!restored) return
        applyFilters(filters.value.copy(kind = kind))
    }

    fun onFiltersApplied(updated: BrowseFilters) {
        if (!restored) return
        applyFilters(updated)
    }

    private var refreshJob: kotlinx.coroutines.Job? = null

    @Suppress("TooGenericExceptionCaught") // a failed refresh still rebuilds from cache
    fun onRefresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            try {
                repository.refresh(filters.value)
                refreshRanking(filters.value)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                // A failed refresh still bumps the token below: the pager rebuilds from
                // whatever the cache holds instead of wedging on the cleared rows.
            } finally {
                refreshToken.value += 1
            }
        }
    }

    private fun applyFilters(updated: BrowseFilters, persist: Boolean = true) {
        val kindChanged = updated.kind != filters.value.kind
        filters.value = updated
        if (persist) {
            viewModelScope.launch { preferences.save(updated) }
        }
        if (kindChanged) {
            loadMetadata(updated.kind)
        }
        refreshRanking(updated)
    }

    /**
     * Best-effort `/top` refresh for the ranking-sorted feeds; fire-and-forget so the paging stream
     * never waits on the statistics store (the cached/seeded ranking already orders the feed).
     */
    @Suppress("TooGenericExceptionCaught") // fire-and-forget ranking refresh
    private fun refreshRanking(current: BrowseFilters) {
        val rankBy = current.sort.rankBy ?: return
        viewModelScope.launch {
            rankRepository.refresh(by = rankBy, minImdbVotes = current.minImdbVotes)
        }
    }

    private var metadataJob: kotlinx.coroutines.Job? = null

    @Suppress("TooGenericExceptionCaught") // metadata failure is a flag, not a crash
    private fun loadMetadata(kind: MediaKind) {
        metadataJob?.cancel()
        val job = viewModelScope.launch {
            metadataLoading.value = true
            val genresResult = try {
                Result.success(repository.genres(kind))
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
            if (!isActive) return@launch
            genresFailed.value = genresResult.isFailure
            genres.value = genresResult.getOrDefault(emptyList())
            val providersResult = try {
                Result.success(repository.watchProviders(kind))
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
            if (!isActive) return@launch
            providersFailed.value = providersResult.isFailure
            providers.value = providersResult.getOrDefault(emptyList())
            metadataLoading.value = false
        }
        metadataJob = job
    }

    /** Re-asks the repository for the filter metadata of the currently displayed content kind. */
    fun onRetryMetadata() {
        loadMetadata(filters.value.kind)
    }

    private data class MetadataSnapshot(
        val genres: List<Genre>,
        val providers: List<WatchProvider>,
        val genresFailed: Boolean,
        val providersFailed: Boolean,
        val loading: Boolean,
    )

    private companion object {
        const val SUBSCRIPTION_TIMEOUT_MILLIS = 5_000L
    }
}
