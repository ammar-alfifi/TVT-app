package com.alfifi.tvtracker.feature.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.domain.model.ANIME_EXPLORE_SECTION_TYPES
import com.alfifi.tvtracker.core.domain.model.DEFAULT_EXPLORE_SECTION_TYPES
import com.alfifi.tvtracker.core.domain.model.ExploreSection
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.isRanked
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation
import com.alfifi.tvtracker.core.domain.repository.ExploreRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * Loads the explore feed.
 *
 * The four sections are fetched concurrently — the feed is only useful when it arrives as a whole,
 * and the sections are independent enough that one slow request must not hold back the others.
 */
@HiltViewModel
@Suppress("TooManyFunctions", "TooGenericExceptionCaught") // failures are flags/logs here, by design
class ExploreViewModel @Inject constructor(
    private val repository: ExploreRepository,
    appPreferences: AppPreferencesSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExploreUiState())
    val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()

    /**
     * The last feed every kind produced, kept for the session.
     *
     * Switching movies → series → movies is common while browsing, and a feed that was just on
     * screen should not cost a skeleton again: the cached rows are shown at once and the reload
     * runs behind them. Keyed by segment, not kind: the Anime presentation has no MediaKind
     * of its own (D3).
     */
    private val feedCache = mutableMapOf<String, List<ExploreSectionState>>()

    /** The last unfiltered sections per segment, so the country chip can re-filter locally. */
    private val rawSections = mutableMapOf<String, List<ExploreSection>>()
    private val recommendationCache = mutableMapOf<String, RecommendationUiState>()

    init {
        viewModelScope.launch {
            try {
                appPreferences.preferences
                    .map { it.includeDonghuaInAnime }
                    .distinctUntilChanged()
                    .collect { donghua ->
                        _uiState.update { state ->
                            state.copy(
                                includeDonghuaInAnime = donghua,
                                // No dead chips (Card 4): turning donghua off drops a CN/KR filter.
                                animeCountry = if (!donghua && state.animeCountry in setOf("CN", "KR")) {
                                    null
                                } else {
                                    state.animeCountry
                                },
                            )
                        }
                    }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.w(error, "تعذّر مراقبة تفضيل الدونغهوا")
            }
        }
        load(MediaKind.MOVIE, animeOnly = false)
        // Both languages shape the rows: the titles and, when they differ, the posters. A change
        // has to drop what is on screen instead of waiting for the cache TTL to expire.
        viewModelScope.launch {
            // Restart after a terminal error: a `.catch` that completes the flow used to
            // kill language following for the ViewModel's whole life.
            var restarts = 0
            while (restarts < MAX_LANGUAGE_RESTARTS) {
                restarts++
                try {
                    appPreferences.preferences
                        .map { it.titleLanguage to it.posterLanguage }
                        .distinctUntilChanged()
                        .drop(1)
                        .catch { throwable ->
                            if (throwable is CancellationException) throw throwable
                            Timber.w(throwable, "تعذّر مراقبة تفضيلات اللغة")
                        }
                        .collect { load(_uiState.value.kind, _uiState.value.animeOnly) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Timber.w(error, "explore language follower restarting")
                }
                kotlinx.coroutines.delay(5_000L)
            }
        }
    }

    /** Switches the whole feed between movies and series. */
    fun onKindSelected(kind: MediaKind) = onSegmentSelected(kind, animeOnly = false)

    /**
     * Selects one of the three Explore presentations (ANIME_SUPPORT D3): Movies, Series, or
     * Anime. Anime is a presentation scope over the binary kinds, never a third kind.
     */
    fun onSegmentSelected(kind: MediaKind, animeOnly: Boolean) {
        val current = _uiState.value
        if (kind == current.kind && animeOnly == current.animeOnly) return
        val key = segmentKey(kind, animeOnly)
        val cached = feedCache[key]
        _uiState.update {
            it.copy(
                kind = kind,
                animeOnly = animeOnly,
                sections = cached.orEmpty(),
                loading = cached == null,
                refreshing = false,
                failed = false,
                refreshFailed = false,
                recommendations = recommendationCache[key] ?: RecommendationUiState(),
            )
        }
        load(kind, animeOnly)
    }

    /** The Anime tab's country chip: a local filter over the stored raw origin (Card 4). */
    fun onAnimeCountrySelect(country: String?) {
        val state = _uiState.value
        if (country == state.animeCountry) return
        val raw = rawSections[segmentKey(state.kind, state.animeOnly)] ?: run {
            _uiState.update { it.copy(animeCountry = country) }
            return
        }
        _uiState.update { it.copy(animeCountry = country) }
        applySections(state.kind, state.animeOnly, raw)
    }

    /** Collapses or expands one section. */
    fun onToggleSection(type: ExploreSectionType) {
        _uiState.update { state ->
            state.copy(
                sections = state.sections.map { section ->
                    if (section.type == type) section.copy(collapsed = !section.collapsed) else section
                },
            )
        }
    }

    /** Reloads the feed for the current kind, keeping whatever is on screen until it lands. */
    fun refresh() {
        load(_uiState.value.kind, _uiState.value.animeOnly)
    }

    /** Retries only the personalized row; the editorial feed stays untouched. */
    fun onRetryRecommendations() {
        loadRecommendations(_uiState.value.kind, _uiState.value.animeOnly)
    }

    /** Opens the «لماذا هذا؟» sheet for one pick — the visible half of the published policy. */
    fun onShowReason(recommendation: Recommendation) {
        _uiState.update { it.copy(reasonSheet = recommendation) }
    }

    /** Closes the reason sheet without changing anything. */
    fun onDismissReason() {
        _uiState.update { it.copy(reasonSheet = null) }
    }

    /**
     * Removes one pick from «مختار لك» for good and announces it with «تراجع».
     *
     * The row is edited in place (state and session cache) instead of reloading: hiding is a local
     * decision, and a network round trip would either blank the row or bring the same title back
     * for a frame before the store answered.
     */
    @Suppress("TooGenericExceptionCaught") // a failed save rolls the optimistic removal back
    fun onHideRecommendation(recommendation: Recommendation) {
        val media = recommendation.media
        val kind = _uiState.value.kind
        val animeOnly = _uiState.value.animeOnly
        val key = segmentKey(kind, animeOnly)
        val message = ExploreMessage.RecommendationHidden(media.mediaType, media.mediaId, kind, animeOnly)
        val originalIndex = _uiState.value.recommendations.items
            .indexOfFirst { it.media.mediaType == media.mediaType && it.media.mediaId == media.mediaId }
        recommendationCache[key]?.let { cached ->
            recommendationCache[key] = cached.copy(items = cached.items.without(media))
        }
        _uiState.update { state ->
            state.copy(
                reasonSheet = null,
                message = message,
                recommendations = state.recommendations.copy(items = state.recommendations.items.without(media)),
            )
        }
        viewModelScope.launch {
            try {
                repository.hideRecommendation(media.mediaType, media.mediaId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.w(error, "تعذّر حفظ إخفاء الاقتراح")
                // Roll the optimistic removal back: a failed save must not diverge the
                // screen from the store until some later reload contradicts it.
                val restore = { items: List<Recommendation> ->
                    if (items.any { it.media.mediaType == media.mediaType && it.media.mediaId == media.mediaId }) {
                        items
                    } else {
                        val at = originalIndex.coerceIn(0, items.size)
                        items.toMutableList().apply { add(at, recommendation) }
                    }
                }
                recommendationCache[key]?.let { cached ->
                    recommendationCache[key] = cached.copy(items = restore(cached.items))
                }
                _uiState.update { state ->
                    state.copy(
                        message = null,
                        recommendations = state.recommendations.copy(
                            items = restore(state.recommendations.items),
                        ),
                    )
                }
            }
        }
    }

    /** Puts a hidden pick back and re-ranks, so the restored title returns where it belongs. */
    @Suppress("TooGenericExceptionCaught") // a failed restore surfaces the refresh failure
    fun onUndoHide(
        mediaType: String,
        mediaId: Long,
        kind: MediaKind = _uiState.value.kind,
    ) {
        val animeOnly =
            (_uiState.value.message as? ExploreMessage.RecommendationHidden)?.animeOnly
                ?: _uiState.value.animeOnly
        _uiState.update { it.copy(message = null) }
        viewModelScope.launch {
            try {
                repository.restoreRecommendation(mediaType, mediaId)
                loadRecommendations(kind, animeOnly)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.w(error, "تعذّر التراجع عن إخفاء الاقتراح")
                _uiState.update { it.copy(refreshFailed = true) }
            }
        }
    }

    /** The snackbar showed the message; the next one needs a new hide to fire. */
    fun onMessageShown() {
        _uiState.update { it.copy(message = null) }
    }

    /** The failure snackbar was shown; the next one needs a new failure to fire. */
    fun onRefreshFailureDismissed() {
        _uiState.update { it.copy(refreshFailed = false) }
    }

    private var loadJob: Job? = null
    private var recommendationJob: Job? = null

    private fun load(kind: MediaKind, animeOnly: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { state ->
                val hasRows = state.sections.any { it.items.isNotEmpty() }
                state.copy(
                    kind = kind,
                    animeOnly = animeOnly,
                    loading = !hasRows,
                    refreshing = hasRows,
                    failed = false,
                    refreshFailed = false,
                    recommendations = recommendationCache[segmentKey(kind, animeOnly)]
                        ?: RecommendationUiState(),
                )
            }
            loadRecommendations(kind, animeOnly)
            val feedFlow = if (animeOnly) repository.animeFeed() else repository.feed(kind)
            feedFlow
                .catch { throwable ->
                    // A cancelled load is the previous job stepping aside, not a failure to report.
                    if (throwable is CancellationException) throw throwable
                    _uiState.update { state ->
                        val hasRows = state.sections.any { it.items.isNotEmpty() }
                        state.copy(
                            loading = false,
                            refreshing = false,
                            failed = !hasRows,
                            refreshFailed = hasRows,
                        )
                    }
                }
                .collect { sections -> applySections(kind, animeOnly, sections) }
        }
    }

    private fun loadRecommendations(kind: MediaKind, animeOnly: Boolean) {
        recommendationJob?.cancel()
        recommendationJob = viewModelScope.launch {
            val key = segmentKey(kind, animeOnly)
            val cached = recommendationCache[key]
            _uiState.update { state ->
                if (state.kind != kind || state.animeOnly != animeOnly) return@update state
                state.copy(
                    recommendations = (cached ?: state.recommendations).copy(
                        loading = cached == null && state.recommendations.items.isEmpty(),
                        refreshing = cached != null,
                        failed = false,
                    ),
                )
            }
            try {
                val feed = if (animeOnly) {
                    repository.animeRecommendations(RECOMMENDATION_LIMIT)
                } else {
                    repository.recommendations(kind, RECOMMENDATION_LIMIT)
                }
                val loaded = RecommendationUiState(
                    loading = false,
                    items = feed.items,
                )
                recommendationCache[key] = loaded
                _uiState.update { state ->
                    if (state.kind != kind || state.animeOnly != animeOnly) {
                        state
                    } else {
                        state.copy(recommendations = loaded)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { state ->
                    if (state.kind != kind || state.animeOnly != animeOnly) {
                        state
                    } else {
                        state.copy(
                            recommendations = state.recommendations.copy(
                                loading = false,
                                refreshing = false,
                                failed = state.recommendations.items.isEmpty(),
                            ),
                        )
                    }
                }
            }
        }
    }

    /**
     * The repository may emit twice (rows as published, then rows with localized posters), so the
     * state is updated in place: the rows already on screen stay, the collapsed flags survive, and
     * the loading flags only clear once real rows arrive.
     */
    private fun applySections(kind: MediaKind, animeOnly: Boolean, sections: List<ExploreSection>) {
        rawSections[segmentKey(kind, animeOnly)] = sections
        // The country chip belongs to the Anime presentation alone: it must never filter the
        // Movies/Series feeds it was carried over from a segment switch.
        val country = if (animeOnly) _uiState.value.animeCountry else null
        val byType = sections.associateBy { it.type }
        val collapsed = _uiState.value.sections.associate { it.type to it.collapsed }
        // The same title is often both trending and newly released; show it once, in the
        // first section that carries it, instead of repeating it down the feed. The two rankings
        // are exempt: there the position is the content, and a title missing from the top of the
        // chart is a wrong chart (8 of IMDb's first 14 films disappeared this way).
        val seen = mutableSetOf<String>()
        val sectionTypes = if (animeOnly) ANIME_EXPLORE_SECTION_TYPES else DEFAULT_EXPLORE_SECTION_TYPES
        val rows = sectionTypes.map { type ->
            val section = byType[type]
            val items = section?.items.orEmpty()
            val scoped = if (country == null) {
                items
            } else {
                items.filter { item -> country in item.originCountries }
            }
            val visible = if (type.isRanked) {
                scoped
            } else {
                scoped.filter { item -> seen.add(item.mediaType + ":" + item.mediaId) }
            }
            ExploreSectionState(
                type = type,
                items = visible,
                loading = false,
                failed = section == null,
                collapsed = collapsed[type] ?: false,
                airsToday = type == ExploreSectionType.NEW_RELEASES &&
                    kind == MediaKind.SERIES,
            )
        }
        val failed = sections.isEmpty() || sections.all { it.items.isEmpty() }
        // Never keep an empty feed in the cache: it would show as «loaded but blank» next time.
        if (!failed) feedCache[segmentKey(kind, animeOnly)] = rows
        _uiState.update { state ->
            if (state.kind != kind || state.animeOnly != animeOnly) return@update state
            state.copy(
                kind = kind,
                animeOnly = animeOnly,
                sections = rows,
                loading = false,
                refreshing = false,
                failed = failed,
                refreshFailed = false,
            )
        }
    }

    private companion object {
        const val RECOMMENDATION_LIMIT = 14
        const val MAX_LANGUAGE_RESTARTS = 10
    }
}

/** The cache segment of a presentation: movies, series, or the anime presentation. */
private fun segmentKey(kind: MediaKind, animeOnly: Boolean): String =
    if (animeOnly) "anime" else kind.raw

/** Drops one title from a row, by the same identity the app uses everywhere else. */
private fun List<Recommendation>.without(media: MediaSummary): List<Recommendation> =
    filterNot { it.media.mediaType == media.mediaType && it.media.mediaId == media.mediaId }
