package com.alfifi.tvtracker.feature.explore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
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
@Suppress("TooManyFunctions") // one verb per user action: kind, section, refresh, retry, reason, hide, undo.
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
     * runs behind them.
     */
    private val feedCache = mutableMapOf<MediaKind, List<ExploreSectionState>>()
    private val recommendationCache = mutableMapOf<MediaKind, RecommendationUiState>()

    init {
        load(MediaKind.MOVIE)
        // Both languages shape the rows: the titles and, when they differ, the posters. A change
        // has to drop what is on screen instead of waiting for the cache TTL to expire.
        viewModelScope.launch {
            appPreferences.preferences
                .map { it.titleLanguage to it.posterLanguage }
                .distinctUntilChanged()
                .drop(1)
                .catch { throwable ->
                    if (throwable is CancellationException) throw throwable
                    Timber.w(throwable, "تعذّر مراقبة تفضيلات اللغة")
                }
                .collect { load(_uiState.value.kind) }
        }
    }

    /** Switches the whole feed between movies and series. */
    fun onKindSelected(kind: MediaKind) {
        if (kind == _uiState.value.kind) return
        val cached = feedCache[kind]
        _uiState.update {
            it.copy(
                kind = kind,
                sections = cached.orEmpty(),
                loading = cached == null,
                refreshing = false,
                failed = false,
                refreshFailed = false,
                recommendations = recommendationCache[kind] ?: RecommendationUiState(),
            )
        }
        load(kind)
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
        load(_uiState.value.kind)
    }

    /** Retries only the personalized row; the editorial feed stays untouched. */
    fun onRetryRecommendations() {
        loadRecommendations(_uiState.value.kind)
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
    fun onHideRecommendation(recommendation: Recommendation) {
        val media = recommendation.media
        val kind = _uiState.value.kind
        val message = ExploreMessage.RecommendationHidden(media.mediaType, media.mediaId)
        recommendationCache[kind]?.let { cached ->
            recommendationCache[kind] = cached.copy(items = cached.items.without(media))
        }
        _uiState.update { state ->
            state.copy(
                reasonSheet = null,
                message = message,
                recommendations = state.recommendations.copy(items = state.recommendations.items.without(media)),
            )
        }
        viewModelScope.launch {
            runCatching { repository.hideRecommendation(media.mediaType, media.mediaId) }
                .onFailure { Timber.w(it, "تعذّر حفظ إخفاء الاقتراح") }
        }
    }

    /** Puts a hidden pick back and re-ranks, so the restored title returns where it belongs. */
    fun onUndoHide(mediaType: String, mediaId: Long) {
        _uiState.update { it.copy(message = null) }
        viewModelScope.launch {
            runCatching { repository.restoreRecommendation(mediaType, mediaId) }
                .onFailure { Timber.w(it, "تعذّر التراجع عن إخفاء الاقتراح") }
            loadRecommendations(_uiState.value.kind)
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

    private fun load(kind: MediaKind) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { state ->
                val hasRows = state.sections.any { it.items.isNotEmpty() }
                state.copy(
                    kind = kind,
                    loading = !hasRows,
                    refreshing = hasRows,
                    failed = false,
                    refreshFailed = false,
                    recommendations = recommendationCache[kind] ?: RecommendationUiState(),
                )
            }
            loadRecommendations(kind)
            repository.feed(kind)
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
                .collect { sections -> applySections(kind, sections) }
        }
    }

    private fun loadRecommendations(kind: MediaKind) {
        recommendationJob?.cancel()
        recommendationJob = viewModelScope.launch {
            val cached = recommendationCache[kind]
            _uiState.update { state ->
                if (state.kind != kind) return@update state
                state.copy(
                    recommendations = (cached ?: state.recommendations).copy(
                        loading = cached == null && state.recommendations.items.isEmpty(),
                        refreshing = cached != null,
                        failed = false,
                    ),
                )
            }
            try {
                val feed = repository.recommendations(kind, RECOMMENDATION_LIMIT)
                val loaded = RecommendationUiState(
                    loading = false,
                    items = feed.items,
                )
                recommendationCache[kind] = loaded
                _uiState.update { state ->
                    if (state.kind != kind) state else state.copy(recommendations = loaded)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { state ->
                    if (state.kind != kind) {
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
    private fun applySections(kind: MediaKind, sections: List<ExploreSection>) {
        val byType = sections.associateBy { it.type }
        val collapsed = _uiState.value.sections.associate { it.type to it.collapsed }
        // The same title is often both trending and newly released; show it once, in the
        // first section that carries it, instead of repeating it down the feed. The two rankings
        // are exempt: there the position is the content, and a title missing from the top of the
        // chart is a wrong chart (8 of IMDb's first 14 films disappeared this way).
        val seen = mutableSetOf<String>()
        val rows = ExploreSectionType.entries.map { type ->
            val section = byType[type]
            val items = section?.items.orEmpty()
            val visible = if (type.isRanked) {
                items
            } else {
                items.filter { item -> seen.add(item.mediaType + ":" + item.mediaId) }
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
        if (!failed) feedCache[kind] = rows
        _uiState.update { state ->
            if (state.kind != kind) return@update state
            state.copy(
                kind = kind,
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
    }
}

/** Drops one title from a row, by the same identity the app uses everywhere else. */
private fun List<Recommendation>.without(media: MediaSummary): List<Recommendation> =
    filterNot { it.media.mediaType == media.mediaType && it.media.mediaId == media.mediaId }
