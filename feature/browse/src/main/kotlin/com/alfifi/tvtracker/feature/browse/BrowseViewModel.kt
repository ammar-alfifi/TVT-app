package com.alfifi.tvtracker.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.alfifi.tvtracker.core.common.base.retryWithDefault
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RankBy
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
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
@Suppress("TooManyFunctions") // tabs, sections, anime scope, filters and ranking refresh in one hub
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

    /** A section-less entry's anime scope, likewise applied once the saved query is restored. */
    private var pendingAnimeScope: Pair<MediaKind, Boolean>? = null

    /** True once the persisted query has been restored; the paging flow waits on it. */
    private val restored = MutableStateFlow(false)

    /**
     * The local «include donghua» setting; part of the query identity through the label.
     * retryWithDefault, not a terminal catch: this source feeds long-lived combines, and a
     * catch that completes would freeze the setting at false for the VM's whole life.
     */
    private val includeDonghua = appPreferences.preferences
        .map { it.includeDonghuaInAnime }
        .retryWithDefault(default = false)
        .distinctUntilChanged()

    val uiState: StateFlow<BrowseUiState> = combine(
        tab,
        filters,
        metadata,
        includeDonghua,
    ) { currentTab, currentFilters, meta, donghua ->
        BrowseUiState(
            tab = currentTab,
            // The sheet reads the live setting (CN/KR chips), not the snapshot in the
            // persisted query: both uiState and the paging query sanitize through one helper.
            filters = currentFilters.withLiveDonghua(donghua),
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
        .retryWithDefault(default = "ar")
        .distinctUntilChanged()

    val pagingData: Flow<PagingData<MediaSummary>> = restored
        .filter { it }
        .combine(filters) { _, current -> current }
        .combine(refreshToken) { current, _ -> current }
        .combine(titleLanguage) { current, language -> current.copy(language = language) }
        .combine(includeDonghua) { current, donghua -> current.withLiveDonghua(donghua) }
        .flatMapLatest { current -> repository.browsePaging(current) }
        .cachedIn(viewModelScope)

    /**
     * Overlays the live «include donghua» setting on a stored query snapshot. A CN/KR country
     * with donghua off can never match the (Japanese-only) predicate: clear it instead of
     * showing an eternally empty grid with no visible cause.
     */
    private fun BrowseFilters.withLiveDonghua(donghua: Boolean): BrowseFilters {
        val liveCountry = animeCountry?.takeIf {
            donghua || it.uppercase() !in DONGHUA_BLOCKED_COUNTRIES
        }
        return copy(includeDonghuaInAnime = donghua, animeCountry = liveCountry)
    }

    init {
        viewModelScope.launch {
            val saved = preferences.filters.first()
            filters.value = saved
            tab.value = BrowseTab.fromFilters(saved)
            loadMetadata(saved.kind)
            refreshRanking(saved)
            restored.value = true
            // A drill-down overrides the restored query: the section *is* the query here.
            pendingSection?.let { (section, kind, animeOnly) ->
                applySection(section, kind, animeOnly)
            }
            // Same for a section-less entry's scope: the entry effect fires before the
            // restore lands, so it waits here instead of being dropped (which secretly
            // resurrected a persisted anime scope on Movies/Series entries).
            pendingAnimeScope?.let { (kind, animeOnly) ->
                applyAnimeScopeEntry(kind, animeOnly)
            }
        }
    }

    fun onTabSelected(selected: BrowseTab) {
        if (!restored.value) return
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
        if (restored.value) {
            applySection(section, kind, animeOnly)
        }
    }

    /**
     * Sets the pure-anime scope for a section-less grid entry (search icon / deep link): the
     * navigation key's flag is authoritative at entry time in both directions — a persisted
     * `animeOnly=true` must not resurrect the scope when entering from Movies/Series.
     */
    fun onAnimeScopeSelected(kind: MediaKind, animeOnly: Boolean) {
        pendingAnimeScope = kind to animeOnly
        if (restored.value) {
            applyAnimeScopeEntry(kind, animeOnly)
        }
    }

    private fun applyAnimeScopeEntry(kind: MediaKind, animeOnly: Boolean) {
        val updated = filters.value.copy(
            kind = kind,
            mode = if (animeOnly) BrowseMode.DISCOVER else filters.value.mode,
            animeOnly = animeOnly,
            animeCountry = if (animeOnly) filters.value.animeCountry else null,
        )
        applyFilters(updated, persist = false)
        // The selected tab must describe the grid actually drawn: a deep link to `?type=tv` or
        // `?type=anime` left «أفلام» highlighted while the grid showed series/anime.
        tab.value = BrowseTab.fromFilters(updated)
    }

    private fun applySection(section: ExploreSectionType, kind: MediaKind, animeOnly: Boolean = false) {
        val query = section.browseQuery
        // The section's own query exactly — not the previous session's persisted filters
        // riding along (genres/year/providers made the grid disagree with the row tapped).
        val updated = BrowseFilters(
            kind = kind,
            mode = query.mode,
            sort = query.sort,
            animeOnly = animeOnly,
        )
        applyFilters(updated, persist = false)
        tab.value = BrowseTab.fromFilters(updated)
    }

    /** Kind switch inside the trending tab. */
    fun onTrendingKindSelected(kind: MediaKind) {
        if (!restored.value) return
        applyFilters(filters.value.copy(kind = kind))
    }

    fun onFiltersApplied(updated: BrowseFilters) {
        if (!restored.value) return
        applyFilters(updated)
    }

    private var refreshJob: kotlinx.coroutines.Job? = null

    @Suppress("TooGenericExceptionCaught") // a failed refresh still rebuilds from cache
    fun onRefresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            try {
                // The overlaid (live-donghua) filters the pager actually runs: refreshing
                // with the raw snapshot cleared a donghua=0 label and never rebuilt ours.
                val current = uiState.value.filters
                repository.refresh(current)
                refreshRanking(current)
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
            // Guarded: a corrupt browse_prefs file must fail the save quietly, not crash the
            // screen from an uncaught viewModelScope launch (the optimistic state already moved).
            viewModelScope.launch { runCatchingCancellable { preferences.save(updated) } }
        }
        if (kindChanged) {
            loadMetadata(updated.kind)
        }
        refreshRanking(updated)
    }

    /** The single in-flight ranking refresh, if any; tracked so filter changes coalesce it. */
    private var rankingJob: kotlinx.coroutines.Job? = null

    /** The `(rankBy, minImdbVotes)` the in-flight [rankingJob] is refreshing, for dedupe. */
    private var rankingKey: Pair<RankBy, Int>? = null

    /**
     * Best-effort `/top` refresh for the ranking-sorted feeds; fire-and-forget so the paging stream
     * never waits on the statistics store (the cached/seeded ranking already orders the feed).
     *
     * One job at a time: an identical refresh already in flight is not duplicated, and a different
     * one cancels its predecessor before launching. The body runs under [runCatchingCancellable],
     * so a statistics-store failure can never crash the screen — it is retried by the next filter
     * change (the completed job is no longer active, so the dedupe above lets it through).
     */
    private fun refreshRanking(current: BrowseFilters) {
        val rankBy = current.sort.rankBy ?: return
        val key = rankBy to current.minImdbVotes
        if (rankingJob?.isActive == true && rankingKey == key) return
        rankingJob?.cancel()
        rankingKey = key
        rankingJob = viewModelScope.launch {
            runCatchingCancellable {
                rankRepository.refresh(by = rankBy, minImdbVotes = current.minImdbVotes)
            }
        }
    }

    private var metadataJob: kotlinx.coroutines.Job? = null

    private fun loadMetadata(kind: MediaKind) {
        metadataJob?.cancel()
        val job = viewModelScope.launch {
            metadataLoading.value = true
            val genresResult = metadataResult { repository.genres(kind) }
            if (!isActive) return@launch
            genresFailed.value = genresResult.isFailure
            genres.value = genresResult.getOrDefault(emptyList())
            val providersResult = metadataResult { repository.watchProviders(kind) }
            if (!isActive) return@launch
            providersFailed.value = providersResult.isFailure
            providers.value = providersResult.getOrDefault(emptyList())
            metadataLoading.value = false
        }
        metadataJob = job
    }

    /** One metadata fetch as a [Result]: cancellation passes through; any other failure is a flag, not a crash. */
    @Suppress("TooGenericExceptionCaught") // metadata failure is a flag, not a crash
    private suspend fun <T> metadataResult(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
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

        /** Countries the Japanese-only anime predicate can never match while donghua is off. */
        val DONGHUA_BLOCKED_COUNTRIES = setOf("CN", "KR")
    }
}
