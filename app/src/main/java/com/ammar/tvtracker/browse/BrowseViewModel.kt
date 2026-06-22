package com.ammar.tvtracker.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ammar.tvtracker.core.datastore.UserPreferences
import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.util.TVTrackerLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

const val SECTION_POPULAR_MOVIES = 0
const val SECTION_POPULAR_TV = 1
const val SECTION_TRENDING_MOVIES = 2
const val SECTION_TRENDING_TV = 3
private const val SECTION_ALL = 0b1111

data class BrowseUiState(
    val trendingMovies: List<MediaItem> = emptyList(),
    val trendingTV: List<MediaItem> = emptyList(),
    val popularMovies: List<MediaItem> = emptyList(),
    val popularTV: List<MediaItem> = emptyList(),
    val isLoading: Boolean = true,
    val sectionsLoaded: Int = 0,
    val isLoadingMoreMovies: Boolean = false,
    val isLoadingMoreTV: Boolean = false,
    val isLoadingMorePopularMovies: Boolean = false,
    val isLoadingMorePopularTV: Boolean = false,
    val isError: Boolean = false,
    val errorMessage: String = "",
    val hasMoreTrendingMovies: Boolean = true,
    val hasMoreTrendingTV: Boolean = true,
    val hasMorePopularMovies: Boolean = true,
    val hasMorePopularTV: Boolean = true,
)

@HiltViewModel
class BrowseViewModel @Inject constructor(
    private val repository: BrowseRepository,
    private val userPreferences: UserPreferences,
) : ViewModel() {
    private val _uiState = MutableStateFlow(BrowseUiState())
    val uiState: StateFlow<BrowseUiState> = _uiState.asStateFlow()
    private var trendingMoviesPage = 1
    private var trendingTVPage = 1
    private var popularMoviesPage = 1  // last loaded pinned page
    private var popularTVPage = 1
    private var popularMoviesDiscoverPage = 0  // 0 = not started, 1+ = current discover page
    private var popularTVDiscoverPage = 0
    private val trendingMovieIds = mutableSetOf<Int>()
    private val trendingTVIds = mutableSetOf<Int>()
    private val popularMovieIds = mutableSetOf<Int>()
    private val popularTVIds = mutableSetOf<Int>()

    private var cachedBrowseContent: BrowseContent? = null
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { repository.loadBrowseCache() }
            if (cached != null) {
                TVTrackerLogger.d("Browse cache hit, restoring ${cached.pinnedMovies.size + cached.pinnedTV.size + cached.trendingMovies.size + cached.trendingTV.size} items")
                restoreFromCache(cached)
            }
            loadContent()
        }
        viewModelScope.launch {
            userPreferences.settings
                .map { it.titleLanguage }
                .distinctUntilChanged()
                .drop(1)
                .collect { titleLang ->
                    TVTrackerLogger.d("Title language changed to $titleLang, full reload")
                    cachedBrowseContent = null
                    loadContent(showSkeletonUntilAllReady = true)
                }
        }
        viewModelScope.launch {
            userPreferences.settings
                .map { it.posterLanguage }
                .distinctUntilChanged()
                .drop(1)
                .collect { posterLang ->
                    TVTrackerLogger.d("Poster language changed to $posterLang, re-localizing posters")
                    reloadPosters()
                }
        }
    }

    fun loadContent(showSkeletonUntilAllReady: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, sectionsLoaded = 0, isError = false)
            try {
                trendingMoviesPage = 1; trendingTVPage = 1
                popularMoviesPage = 1; popularTVPage = 1
                popularMoviesDiscoverPage = 0; popularTVDiscoverPage = 0
                trendingMovieIds.clear(); trendingTVIds.clear()
                popularMovieIds.clear(); popularTVIds.clear()

                suspend fun loadSection(
                    sectionBlock: suspend () -> List<MediaItem>,
                    idSet: MutableSet<Int>,
                    updateState: BrowseUiState.(List<MediaItem>) -> BrowseUiState,
                    sectionBit: Int,
                ): List<MediaItem> {
                    val items = withContext(Dispatchers.IO) { sectionBlock() }
                    idSet.addAll(items.map { it.id })
                    if (!showSkeletonUntilAllReady) {
                        _uiState.value = _uiState.value.updateState(items)
                        onSectionLoaded(sectionBit)
                    }
                    return items
                }

                val pm = loadSection(repository::loadPinnedMovies, popularMovieIds,
                    { items -> copy(popularMovies = items, hasMorePopularMovies = true) }, SECTION_POPULAR_MOVIES)
                val pt = loadSection(repository::loadPinnedTV, popularTVIds,
                    { items -> copy(popularTV = items, hasMorePopularTV = true) }, SECTION_POPULAR_TV)
                val tm = loadSection(repository::loadTrendingNowMovies, trendingMovieIds,
                    { items -> copy(trendingMovies = items, hasMoreTrendingMovies = items.size >= 20) }, SECTION_TRENDING_MOVIES)
                val tt = loadSection(repository::loadTrendingNowTV, trendingTVIds,
                    { items -> copy(trendingTV = items, hasMoreTrendingTV = items.size >= 20) }, SECTION_TRENDING_TV)

                if (showSkeletonUntilAllReady) {
                    _uiState.value = _uiState.value.copy(
                        popularMovies = pm, hasMorePopularMovies = true,
                        popularTV = pt, hasMorePopularTV = true,
                        trendingMovies = tm, hasMoreTrendingMovies = tm.size >= 20,
                        trendingTV = tt, hasMoreTrendingTV = tt.size >= 20,
                    )
                    onSectionLoaded(SECTION_POPULAR_MOVIES)
                    onSectionLoaded(SECTION_POPULAR_TV)
                    onSectionLoaded(SECTION_TRENDING_MOVIES)
                    onSectionLoaded(SECTION_TRENDING_TV)
                }

                withContext(Dispatchers.IO) { saveBrowseCache() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TVTrackerLogger.e("Browse loadContent failed", e)
                _uiState.value = _uiState.value.copy(
                    isLoading = false, isError = true,
                    errorMessage = "فشل في تحميل البيانات",
                )
            }
        }
    }

    private fun onSectionLoaded(sectionBit: Int) {
        val s = _uiState.value
        val newBits = s.sectionsLoaded or (1 shl sectionBit)
        _uiState.value = s.copy(sectionsLoaded = newBits, isLoading = false)
        val items = when (sectionBit) {
            SECTION_POPULAR_MOVIES -> s.popularMovies
            SECTION_POPULAR_TV -> s.popularTV
            SECTION_TRENDING_MOVIES -> s.trendingMovies
            SECTION_TRENDING_TV -> s.trendingTV
            else -> emptyList()
        }
        val sectionName = listOf("popularMovies", "popularTV", "trendingMovies", "trendingTV").getOrElse(sectionBit) { "?" }
        val fromBucket = items.count { it.normalizedRating != null }
        val bucketValues = items.mapNotNull { it.normalizedRating?.let { (it * 10).toInt() } }
        val avgBucket = bucketValues.ifEmpty { null }?.let { "${"%.0f".format(it.average())}%" } ?: "N/A"
        val sample = items.take(3).mapNotNull {
            val r = it.normalizedRating?.let { v -> "${(v * 10).toInt()}%" }
            if (r != null) "${it.title}=$r" else null
        }.ifEmpty { listOf("(none)") }
        TVTrackerLogger.d("RATINGS | $sectionName: ${items.size} items, $fromBucket have bucket rating, avg=$avgBucket, sample=$sample")
        if (newBits == SECTION_ALL) {
            cachedBrowseContent = BrowseContent(s.popularMovies, s.popularTV, s.trendingMovies, s.trendingTV)
            val allFromBucket = listOf(
                s.popularMovies, s.popularTV, s.trendingMovies, s.trendingTV
            ).flatten().mapNotNull { it.normalizedRating?.let { (it * 10).toInt() } }
            val allAvg = if (allFromBucket.isNotEmpty()) "${"%.0f".format(allFromBucket.average())}%" else "N/A"
            TVTrackerLogger.d("Progressive load complete: ${s.trendingMovies.size} trending movies, ${s.trendingTV.size} trending TV, ${s.popularMovies.size} popular movies, ${s.popularTV.size} popular TV — bucket rating avg=$allAvg")
        }
    }

    fun reloadPosters() {
        val cached = cachedBrowseContent ?: return
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) { repository.updatePosters(cached) }
                cachedBrowseContent = updated
                _uiState.value = _uiState.value.copy(
                    trendingMovies = updated.trendingMovies,
                    trendingTV = updated.trendingTV,
                    popularMovies = updated.pinnedMovies,
                    popularTV = updated.pinnedTV,
                )
                TVTrackerLogger.d("Posters re-localized")
            } catch (e: Exception) {
                TVTrackerLogger.e("Poster re-localization failed", e)
            }
        }
    }

    private suspend fun restoreFromCache(cached: BrowseContent) {
        popularMovieIds.clear(); popularTVIds.clear()
        trendingMovieIds.clear(); trendingTVIds.clear()
        trendingMoviesPage = 1; trendingTVPage = 1
        popularMoviesPage = 1; popularTVPage = 1
        popularMoviesDiscoverPage = 0; popularTVDiscoverPage = 0
        popularMovieIds.addAll(cached.pinnedMovies.map { it.id })
        popularTVIds.addAll(cached.pinnedTV.map { it.id })
        trendingMovieIds.addAll(cached.trendingMovies.map { it.id })
        trendingTVIds.addAll(cached.trendingTV.map { it.id })
        val updated = withContext(Dispatchers.IO) { repository.updatePosters(cached) }
        cachedBrowseContent = updated
        _uiState.value = _uiState.value.copy(
            popularMovies = updated.pinnedMovies, hasMorePopularMovies = true,
            popularTV = updated.pinnedTV, hasMorePopularTV = true,
            trendingMovies = updated.trendingMovies, hasMoreTrendingMovies = updated.trendingMovies.size >= 20,
            trendingTV = updated.trendingTV, hasMoreTrendingTV = updated.trendingTV.size >= 20,
            sectionsLoaded = SECTION_ALL, isLoading = false,
        )
    }

    private suspend fun saveBrowseCache() {
        val s = _uiState.value
        if (s.sectionsLoaded != SECTION_ALL) return
        val content = BrowseContent(s.popularMovies, s.popularTV, s.trendingMovies, s.trendingTV)
        cachedBrowseContent = content
        repository.saveBrowseCache(content)
    }

    fun loadMoreTrendingMovies() {
        val s = _uiState.value
        TVTrackerLogger.d("loadMoreTrendingMovies called: isLoading=${s.isLoadingMoreMovies}, hasMore=${s.hasMoreTrendingMovies}, page=$trendingMoviesPage")
        if (s.isLoadingMoreMovies || !s.hasMoreTrendingMovies) return
        _uiState.value = _uiState.value.copy(isLoadingMoreMovies = true)
        viewModelScope.launch {
            try {
                trendingMoviesPage++
                TVTrackerLogger.d("loadMoreTrendingMovies: loading page $trendingMoviesPage")
                val more = repository.loadTrendingNowMovies(trendingMoviesPage)
                val deduped = more.filter { trendingMovieIds.add(it.id) }
                val exhausted = deduped.isEmpty()
                TVTrackerLogger.d("loadMoreTrendingMovies: got ${more.size} items, ${deduped.size} new, exhausted=$exhausted, page=$trendingMoviesPage")
                _uiState.value = _uiState.value.copy(
                    trendingMovies = _uiState.value.trendingMovies + deduped,
                    isLoadingMoreMovies = false,
                    hasMoreTrendingMovies = !exhausted,
                )
                if (exhausted) trendingMoviesPage--
            } catch (e: Exception) {
                trendingMoviesPage--
                _uiState.value = _uiState.value.copy(isLoadingMoreMovies = false)
                TVTrackerLogger.e("loadMoreTrendingMovies failed", e)
            }
        }
    }

    fun loadMoreTrendingTV() {
        val s = _uiState.value
        TVTrackerLogger.d("loadMoreTrendingTV called: isLoading=${s.isLoadingMoreTV}, hasMore=${s.hasMoreTrendingTV}, page=$trendingTVPage")
        if (s.isLoadingMoreTV || !s.hasMoreTrendingTV) return
        _uiState.value = _uiState.value.copy(isLoadingMoreTV = true)
        viewModelScope.launch {
            try {
                trendingTVPage++
                TVTrackerLogger.d("loadMoreTrendingTV: loading page $trendingTVPage")
                val more = repository.loadTrendingNowTV(trendingTVPage)
                val deduped = more.filter { trendingTVIds.add(it.id) }
                val exhausted = deduped.isEmpty()
                TVTrackerLogger.d("loadMoreTrendingTV: got ${more.size} items, ${deduped.size} new, exhausted=$exhausted, page=$trendingTVPage")
                _uiState.value = _uiState.value.copy(
                    trendingTV = _uiState.value.trendingTV + deduped,
                    isLoadingMoreTV = false,
                    hasMoreTrendingTV = !exhausted,
                )
                if (exhausted) trendingTVPage--
            } catch (e: Exception) {
                trendingTVPage--
                _uiState.value = _uiState.value.copy(isLoadingMoreTV = false)
                TVTrackerLogger.e("loadMoreTrendingTV failed", e)
            }
        }
    }

    fun loadMorePopularMovies() {
        val s = _uiState.value
        TVTrackerLogger.d("loadMorePopularMovies called: isLoading=${s.isLoadingMorePopularMovies}, hasMore=${s.hasMorePopularMovies}, pinnedPage=$popularMoviesPage, discoverPage=$popularMoviesDiscoverPage")
        if (s.isLoadingMorePopularMovies || !s.hasMorePopularMovies) return
        _uiState.value = _uiState.value.copy(isLoadingMorePopularMovies = true)
        viewModelScope.launch {
            try {
                val nextPinned = popularMoviesPage + 1
                if (popularMoviesDiscoverPage == 0 && repository.hasMorePinnedMovies(nextPinned)) {
                    val more = repository.loadPinnedMovies(nextPinned)
                    popularMoviesPage = nextPinned
                    val deduped = more.filter { popularMovieIds.add(it.id) }
                    if (deduped.isNotEmpty()) {
                        TVTrackerLogger.d("loadMorePopularMovies: got ${more.size} pinned items, ${deduped.size} new, page=$nextPinned")
                        _uiState.value = _uiState.value.copy(
                            popularMovies = _uiState.value.popularMovies + deduped,
                            isLoadingMorePopularMovies = false,
                            hasMorePopularMovies = true,
                        )
                        return@launch
                    }
                }
                popularMoviesDiscoverPage = if (popularMoviesDiscoverPage == 0) 1 else popularMoviesDiscoverPage + 1
                val more = repository.loadDiscoverMovies(popularMoviesDiscoverPage)
                val deduped = more.filter { popularMovieIds.add(it.id) }
                val exhausted = deduped.isEmpty()
                TVTrackerLogger.d("loadMorePopularMovies: got ${more.size} discover items, ${deduped.size} new, exhausted=$exhausted, page=$popularMoviesDiscoverPage")
                _uiState.value = _uiState.value.copy(
                    popularMovies = _uiState.value.popularMovies + deduped,
                    isLoadingMorePopularMovies = false,
                    hasMorePopularMovies = !exhausted,
                )
                if (exhausted) popularMoviesDiscoverPage--
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoadingMorePopularMovies = false)
                TVTrackerLogger.e("loadMorePopularMovies failed", e)
            }
        }
    }

    fun loadMorePopularTV() {
        val s = _uiState.value
        TVTrackerLogger.d("loadMorePopularTV called: isLoading=${s.isLoadingMorePopularTV}, hasMore=${s.hasMorePopularTV}, pinnedPage=$popularTVPage, discoverPage=$popularTVDiscoverPage")
        if (s.isLoadingMorePopularTV || !s.hasMorePopularTV) return
        _uiState.value = _uiState.value.copy(isLoadingMorePopularTV = true)
        viewModelScope.launch {
            try {
                val nextPinned = popularTVPage + 1
                if (popularTVDiscoverPage == 0 && repository.hasMorePinnedTV(nextPinned)) {
                    val more = repository.loadPinnedTV(nextPinned)
                    popularTVPage = nextPinned
                    val deduped = more.filter { popularTVIds.add(it.id) }
                    if (deduped.isNotEmpty()) {
                        TVTrackerLogger.d("loadMorePopularTV: got ${more.size} pinned items, ${deduped.size} new, page=$nextPinned")
                        _uiState.value = _uiState.value.copy(
                            popularTV = _uiState.value.popularTV + deduped,
                            isLoadingMorePopularTV = false,
                            hasMorePopularTV = true,
                        )
                        return@launch
                    }
                }
                popularTVDiscoverPage = if (popularTVDiscoverPage == 0) 1 else popularTVDiscoverPage + 1
                val more = repository.loadDiscoverTV(popularTVDiscoverPage)
                val deduped = more.filter { popularTVIds.add(it.id) }
                val exhausted = deduped.isEmpty()
                TVTrackerLogger.d("loadMorePopularTV: got ${more.size} discover items, ${deduped.size} new, exhausted=$exhausted, page=$popularTVDiscoverPage")
                _uiState.value = _uiState.value.copy(
                    popularTV = _uiState.value.popularTV + deduped,
                    isLoadingMorePopularTV = false,
                    hasMorePopularTV = !exhausted,
                )
                if (exhausted) popularTVDiscoverPage--
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(isLoadingMorePopularTV = false)
                TVTrackerLogger.e("loadMorePopularTV failed", e)
            }
        }
    }
}
