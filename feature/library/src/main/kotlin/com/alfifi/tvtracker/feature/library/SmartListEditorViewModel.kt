package com.alfifi.tvtracker.feature.library
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import com.alfifi.tvtracker.core.domain.model.smartRatingText
import com.alfifi.tvtracker.core.domain.model.toSmartSort
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.SmartListRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Create or edit a saved definition.
 *
 * A preview belongs to exactly one definition: as soon as a rule changes its old count is cleared,
 * and a late answer is ignored. An invalid box blocks the save instead of being dropped, because
 * dropping it would silently widen the list.
 */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
// One screen's form: a handler per rule plus its preview and its genre chips.
@Suppress("TooManyFunctions", "ComplexCondition")
class SmartListEditorViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val smartLists: SmartListRepository,
    private val browse: BrowseRepository,
    private val names: SmartListNameFormatter,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SmartListEditorUiState())
    val uiState: StateFlow<SmartListEditorUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            _uiState.map { state ->
                state.definition.takeIf { it.isValid }?.let {
                    PreviewRequest(definition = it, listId = state.listId, sort = state.sort)
                }
            }
                .distinctUntilChanged()
                .flatMapLatest { request ->
                    if (request == null) {
                        flow { emit(null) }
                    } else {
                        flow {
                            delay(PREVIEW_DEBOUNCE_MS)
                            val count = runCatchingCancellable {
                                smartLists.preview(request.definition, request.listId, request.sort)
                            }.getOrNull()?.itemCount
                            emit(
                                count?.let {
                                    PreviewAnswer(
                                        definition = request.definition,
                                        listId = request.listId,
                                        sort = request.sort,
                                        count = it,
                                        catalogSupported = smartLists.supportsCatalog(request.definition),
                                    )
                                },
                            )
                        }
                    }
                }
                .collect { answer ->
                    // A debounced preview from an older rule set must never become the count of
                    // the current form, even if its query completed later.
                    _uiState.update { state ->
                        if (answer != null && answer.definition == state.definition &&
                            answer.listId == state.listId && answer.sort == state.sort
                        ) {
                            state.copy(
                                matchCount = answer.count,
                                catalogSupported = answer.catalogSupported,
                            )
                        } else {
                            state
                        }
                    }
                }
        }
    }

    fun load(listId: Long?) {
        if (loadJob != null && _uiState.value.listId == listId) return
        loadJob?.cancel()
        if (listId == null) {
            _uiState.value = SmartListEditorUiState(loaded = true).named()
            // A new list still needs the chips its rules pick from: its own manual lists and,
            // once the scope is «حلقات», the shows being followed.
            loadJob = viewModelScope.launch {
                val lists = memberListOptions(selfId = null)
                _uiState.update { state -> state.copy(lists = lists) }
                loadShows()
            }
            return
        }
        _uiState.value = SmartListEditorUiState(listId = listId)
        loadJob = viewModelScope.launch {
            // A failed read must not take the screen down: the editor says it could not load and
            // offers a retry, and nothing it holds can be saved over the definition it never read.
            val loaded = runCatchingCancellable {
                // The row, not the shared hub flow: a just-saved name must not come back replayed.
                val list = library.currentList(listId)
                val kind = smartLists.observeKind(listId).first()
                val definition = definitionFor(listId, kind)
                LoadedEditor(
                    list = list,
                    kind = kind,
                    definition = definition,
                    genres = genresFor(definition.scope),
                    lists = memberListOptions(listId),
                    shows = showsFor(definition.scope),
                )
            }
            loaded.fold(
                onSuccess = { editor ->
                    _uiState.value = editor.toForm(listId)
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    _uiState.value = SmartListEditorUiState(
                        listId = listId,
                        loaded = true,
                        loadError = true,
                    )
                },
            )
        }
    }

    /** The genres of one kind, localized by the catalogue; empty for a scope without a genre rule. */
    private suspend fun genresFor(scope: SmartListScope): List<SmartListGenre> {
        val kind = when (scope) {
            SmartListScope.MOVIES -> MediaKind.MOVIE
            SmartListScope.SERIES, SmartListScope.ANIME -> MediaKind.SERIES
            SmartListScope.WORKS, SmartListScope.EPISODES,
            SmartListScope.CHARACTERS, SmartListScope.PERSONS, SmartListScope.SEASONS,
            -> return emptyList()
        }
        return runCatchingCancellable { browse.genres(kind) }.getOrNull()
            .orEmpty()
            .map { genre -> SmartListGenre(genre.id, genre.name) }
    }

    /** The definition of an existing list, with the understood part of one that needs repair. */
    private suspend fun definitionFor(listId: Long, kind: CustomListKind?): SmartListDefinition =
        when (kind) {
            is CustomListKind.Smart -> kind.definition
            is CustomListKind.NeedsRepair -> smartLists.draft(listId) ?: SmartListDefinition.ALL
            CustomListKind.Manual, null -> SmartListDefinition.ALL
        }

    /** The form of one loaded list: the row's own words and the definition's rules, one per box. */
    private fun LoadedEditor.toForm(listId: Long): SmartListEditorUiState = SmartListEditorUiState(
        listId = listId,
        // An existing list keeps the name its user gave it: editing rules never renames it.
        name = list?.name.orEmpty(),
        nameEdited = true,
        coverUrl = list?.coverUrl.orEmpty(),
        description = list?.description.orEmpty(),
        scope = definition.scope,
        yearFrom = definition.conditions.yearFrom?.toString().orEmpty(),
        yearTo = definition.conditions.yearTo?.toString().orEmpty(),
        minImdb = definition.conditions.minImdbRating?.let(::smartRatingText).orEmpty(),
        maxImdb = definition.conditions.maxImdbRating?.let(::smartRatingText).orEmpty(),
        minMyRating = definition.conditions.minMyRating?.let(::smartRatingText).orEmpty(),
        maxMyRating = definition.conditions.maxMyRating?.let(::smartRatingText).orEmpty(),
        unrated = definition.conditions.unratedOnly,
        reviewed = definition.conditions.reviewed,
        watchedWithin = definition.conditions.watchedWithinDays?.toString().orEmpty(),
        addedWithin = definition.conditions.addedWithinDays?.toString().orEmpty(),
        ratedWithin = definition.conditions.ratedWithinDays?.toString().orEmpty(),
        limit = definition.conditions.limit?.toString().orEmpty(),
        sort = list?.sortMode?.toSmartSort() ?: SmartListSort.RELEVANCE,
        watchState = definition.conditions.watchState,
        inWatchlist = definition.conditions.inWatchlist,
        liked = definition.conditions.liked,
        genreIds = definition.conditions.genreIds,
        animeOnly = definition.conditions.animeOnly,
        genres = genres,
        inLibrary = definition.conditions.inLibrary,
        memberOfListId = definition.conditions.memberOfListId,
        showId = definition.conditions.showId,
        seasonNumber = definition.conditions.seasonNumber?.toString().orEmpty(),
        lists = lists,
        shows = shows,
        loaded = true,
        needsRepair = kind is CustomListKind.NeedsRepair,
    )

    /** What one load produced; named because five values in a tuple stopped being readable. */
    private data class LoadedEditor(
        val list: CustomList?,
        val kind: CustomListKind?,
        val definition: SmartListDefinition,
        val genres: List<SmartListGenre>,
        val lists: List<SmartListOption>,
        val shows: List<SmartListShow>,
    )

    /**
     * The lists «من قائمة» may name: the user's own manual lists, never this one.
     *
     * A smart list stores no rows, so `EXISTS` on its id could never match; offering it would be a
     * rule the screen promises and the plan cannot honour.
     */
    private suspend fun memberListOptions(selfId: Long?): List<SmartListOption> {
        val kinds = runCatchingCancellable { smartLists.observeKinds().first() }.getOrDefault(emptyMap())
        return runCatchingCancellable { library.observeLists().first() }
            .getOrDefault(emptyList())
            .filter { list -> list.id != selfId && kinds[list.id] !is CustomListKind.Smart }
            .map { list -> SmartListOption(list.id, list.name) }
    }

    /**
     * The shows «حلقات مسلسل بعينه» may name: every series the user has on the device.
     *
     * «أتابعها الآن» alone was too narrow — a finished series drops out of it, so a list of its
     * episodes could not be built at all. The library's own series are added, deduplicated by id.
     */
    private suspend fun showsFor(scope: SmartListScope): List<SmartListShow> {
        if (!scope.isEpisodes) return emptyList()
        val watching = runCatchingCancellable { library.observeContinueWatching().first() }
            .getOrDefault(emptyList())
            .map { show -> SmartListShow(show.mediaId, show.title) }
        val inLibrary = runCatchingCancellable { library.observeAllEntries().first() }
            .getOrDefault(emptyList())
            .filter { entry -> entry.mediaType == "tv" }
            .map { entry -> SmartListShow(entry.mediaId, entry.title) }
        return (watching + inLibrary).distinctBy { it.id }.sortedBy { it.title }
    }

    /** One preview answer, with the two facts the editor needs from the same definition. */
    private data class PreviewRequest(
        val definition: SmartListDefinition,
        val listId: Long?,
        val sort: SmartListSort,
    )

    /** One preview answer, with the two facts the editor needs from the same definition. */
    private data class PreviewAnswer(
        val definition: SmartListDefinition,
        val listId: Long?,
        val sort: SmartListSort,
        val count: Int,
        val catalogSupported: Boolean,
    )

    /** Retries the read after a failure, so the screen has a way back that is not «رجوع». */
    fun retry() {
        val listId = _uiState.value.listId ?: return
        loadJob?.cancel()
        loadJob = null
        load(listId)
    }

    fun onNameChange(value: String) = _uiState.update {
        it.copy(name = value, nameEdited = true, nameError = false, dirty = true)
    }

    fun onDescriptionChange(value: String) =
        _uiState.update { it.copy(description = value, dirty = true) }

    /** Changing scope removes rules the new scope cannot honour; no illegal state reaches storage. */
    @Suppress("CyclomaticComplexMethod")
    fun onScopeSelect(scope: SmartListScope) {
        _uiState.update { state ->
            val episodes = scope == SmartListScope.EPISODES
            val cleanedSort = when {
                !scope.supportsYear && state.sort == SmartListSort.YEAR -> SmartListSort.RELEVANCE
                !scope.supportsImdb && state.sort == SmartListSort.PUBLIC_RATING ->
                    SmartListSort.RELEVANCE
                else -> state.sort
            }
            state.copy(
                scope = scope,
                yearFrom = if (scope.supportsYear) state.yearFrom else "",
                yearTo = if (scope.supportsYear) state.yearTo else "",
                minImdb = if (scope.supportsImdb) state.minImdb else "",
                maxImdb = if (scope.supportsImdb) state.maxImdb else "",
                // Genre ids are per kind: switching kind drops the rule instead of silently
                // keeping ids that mean different genres on the other side.
                genreIds = if (scope.genreSupported) state.genreIds else emptySet(),
                animeOnly = if (scope.animeSupported) state.animeOnly else false,
                watchedWithin = if (scope.supportsWatchedWithin) state.watchedWithin else "",
                // Episodes have no «أضيفت» date, so the rule leaves with that scope.
                addedWithin = if (scope.supportsAddedWithin) state.addedWithin else "",
                // «حلقات مسلسل بعينه» and its season are episode rules alone.
                showId = if (episodes) state.showId else null,
                seasonNumber = if (episodes) state.seasonNumber else "",
                genres = if (scope.genreSupported) state.genres else emptyList(),
                watchState = when {
                    !scope.supportsWatchState -> SmartListWatchState.ANY
                    state.watchState == SmartListWatchState.IN_PROGRESS &&
                        !scope.inProgressSupported -> SmartListWatchState.ANY
                    else -> state.watchState
                },
                // Episodes and manual-item rows have no watchlist row; the rule leaves.
                inWatchlist = if (scope.supportsWatchlist) state.inWatchlist else null,
                inLibrary = if (scope.supportsLibrary) state.inLibrary else null,
                sort = cleanedSort,
                dirty = state.dirty || scope != state.scope,
                matchCount = null,
            ).named()
        }
        loadGenres()
        loadShows()
    }

    /** Fills the show chips once the scope is «حلقات»; an episode rule needs a show to name. */
    private fun loadShows() {
        val scope = _uiState.value.scope
        if (!scope.isEpisodes) return
        viewModelScope.launch {
            val shows = showsFor(scope)
            _uiState.update { state ->
                if (state.scope == scope) state.copy(shows = shows) else state
            }
        }
    }

    /**
     * «غير مقيّم» is a chip of its own: it never rewrites another box (D-E).
     *
     * Turning it on while a score bound is typed is a contradiction the form shows and refuses to
     * save — silently clearing the bound would quietly widen the list.
     */
    fun onUnratedOnlyChange() = _uiState.update {
        it.copy(
            unrated = !it.unrated,
            dirty = true,
            matchCount = null,
        ).named()
    }

    /** «أنمي فقط»: a work rule over the stored origin; an episode scope can never hold it. */
    fun onAnimeOnlyChange() = _uiState.update {
        it.copy(animeOnly = !it.animeOnly, dirty = true, matchCount = null).named()
    }

    /** Toggles one genre chip: several ids mean «أي من هذه», never «كلها» together. */
    fun onGenreSelect(genreId: Int?) = _uiState.update { state ->
        val selected = state.genreIds
        val updated = when {
            genreId == null -> emptySet()
            genreId in selected -> selected - genreId
            else -> selected + genreId
        }
        state.copy(genreIds = updated, dirty = true, matchCount = null).named()
    }

    /** «في مكتبتي» / «ليست في مكتبتي»: a second tap on the chosen answer clears the rule. */
    fun onLibraryMembershipSelect(inLibrary: Boolean?) = _uiState.update { state ->
        if (!state.scope.supportsLibrary) {
            state
        } else {
            state.copy(
                inLibrary = if (state.inLibrary == inLibrary) null else inLibrary,
                dirty = true,
                matchCount = null,
            ).named()
        }
    }

    /** «قائمة الانتظار»: in, not in, or unconstrained (second tap on the chosen answer clears it). */
    fun onWatchlistSelect(inWatchlist: Boolean?) = _uiState.update { state ->
        state.copy(
            inWatchlist = if (state.inWatchlist == inWatchlist) null else inWatchlist,
            dirty = true,
            matchCount = null,
        ).named()
    }

    /** «أعجبني»: liked, not liked, or unconstrained. */
    fun onLikedSelect(liked: Boolean?) = _uiState.update { state ->
        state.copy(
            liked = if (state.liked == liked) null else liked,
            dirty = true,
            matchCount = null,
        ).named()
    }

    /** «المراجعة»: has a review, no review, or unconstrained. */
    fun onReviewSelect(reviewed: Boolean?) = _uiState.update { state ->
        state.copy(
            reviewed = if (state.reviewed == reviewed) null else reviewed,
            dirty = true,
            matchCount = null,
        ).named()
    }

    /**
     * Applies a ready-made definition to a new list as its first edit.
     *
     * Every condition box is replaced (the template is a complete definition); the user can then
     * loosen or replace any rule. The name stays generated until they type their own.
     */
    fun onTemplateSelect(template: SmartListTemplate) {
        val definition = template.definition
        val conditions = definition.conditions
        _uiState.update { state ->
            state.copy(
                scope = definition.scope,
                yearFrom = conditions.yearFrom?.toString().orEmpty(),
                yearTo = conditions.yearTo?.toString().orEmpty(),
                minImdb = conditions.minImdbRating?.let(::smartRatingText).orEmpty(),
                maxImdb = conditions.maxImdbRating?.let(::smartRatingText).orEmpty(),
                minMyRating = conditions.minMyRating?.let(::smartRatingText).orEmpty(),
                maxMyRating = conditions.maxMyRating?.let(::smartRatingText).orEmpty(),
                unrated = conditions.unratedOnly,
                watchedWithin = conditions.watchedWithinDays?.toString().orEmpty(),
                addedWithin = conditions.addedWithinDays?.toString().orEmpty(),
                ratedWithin = conditions.ratedWithinDays?.toString().orEmpty(),
                limit = conditions.limit?.toString().orEmpty(),
                watchState = conditions.watchState,
                inWatchlist = conditions.inWatchlist,
                liked = conditions.liked,
                reviewed = conditions.reviewed,
                genreIds = conditions.genreIds,
                animeOnly = conditions.animeOnly,
                inLibrary = conditions.inLibrary,
                memberOfListId = conditions.memberOfListId,
                showId = conditions.showId,
                seasonNumber = conditions.seasonNumber?.toString().orEmpty(),
                genres = if (definition.scope.genreSupported) state.genres else emptyList(),
                sort = template.sort,
                nameEdited = false,
                dirty = true,
                matchCount = null,
            ).named()
        }
        loadGenres()
        loadShows()
    }

    /** «من قائمة»: picks a manual list, or clears the rule with the same chip. */
    fun onMemberListSelect(listId: Long?) = _uiState.update { state ->
        state.copy(
            memberOfListId = if (state.memberOfListId == listId) null else listId,
            dirty = true,
            matchCount = null,
        ).named()
    }

    /** «حلقات مسلسل بعينه»: picks a show, or clears the rule with the same chip. */
    fun onShowSelect(showId: Long?) = _uiState.update { state ->
        state.copy(
            showId = if (state.showId == showId) null else showId,
            dirty = true,
            matchCount = null,
        ).named()
    }

    /** Fills the chip row for the active kind, once per switch. */
    private fun loadGenres() {
        val scope = _uiState.value.scope
        if (!scope.genreSupported) return
        viewModelScope.launch {
            val genres = genresFor(scope)
            _uiState.update { state ->
                if (state.scope == scope) state.copy(genres = genres) else state
            }
        }
    }

    @Suppress("CyclomaticComplexMethod")
    fun onNumberChange(field: SmartRuleField, value: String) = _uiState.update { state ->
        val decimal = field == SmartRuleField.MIN_IMDB ||
            field == SmartRuleField.MAX_IMDB ||
            field == SmartRuleField.MIN_MY_RATING ||
            field == SmartRuleField.MAX_MY_RATING
        val cleaned = value.sanitisedNumber(allowDecimal = decimal)
        val edited = when (field) {
            SmartRuleField.YEAR_FROM -> state.copy(yearFrom = cleaned)
            SmartRuleField.YEAR_TO -> state.copy(yearTo = cleaned)
            SmartRuleField.MIN_IMDB -> state.copy(minImdb = cleaned)
            SmartRuleField.MAX_IMDB -> state.copy(maxImdb = cleaned)
            SmartRuleField.MIN_MY_RATING -> state.copy(minMyRating = cleaned)
            // The box keeps what the user typed; «غير مقيّم» is not silently switched off (D-E).
            SmartRuleField.MAX_MY_RATING -> state.copy(maxMyRating = cleaned)
            SmartRuleField.WATCHED_WITHIN -> state.copy(watchedWithin = cleaned)
            SmartRuleField.ADDED_WITHIN -> state.copy(addedWithin = cleaned)
            SmartRuleField.RATED_WITHIN -> state.copy(ratedWithin = cleaned)
            SmartRuleField.SEASON -> state.copy(seasonNumber = cleaned)
            SmartRuleField.LIMIT -> state.copy(limit = cleaned)
        }
        edited.copy(dirty = true, matchCount = null).named()
    }

    /** «المشاهدة»: any, unwatched, watched or «أتابعها الآن» (offered only where it applies). */
    fun onWatchStateSelect(watchState: SmartListWatchState) = _uiState.update {
        it.copy(watchState = watchState, dirty = true, matchCount = null).named()
    }

    /** The order the list is ranked in; a Top-N cap takes the first N rows of this order. */
    fun onSortSelect(sort: SmartListSort) = _uiState.update { state ->
        state.copy(dirty = state.dirty || state.sort != sort, sort = sort, matchCount = null).named()
    }

    fun onSave() {
        val state = _uiState.value
        if (state.name.isBlank()) {
            _uiState.update { it.copy(nameError = true) }
            return
        }
        if (!state.canSave) return
        val name = state.name.trim()
        val definition = state.definition
        _uiState.update { it.copy(saving = true, saveFailed = false) }
        viewModelScope.launch {
            val outcome = runCatchingCancellable {
                val id = state.listId
                if (id == null) {
                    smartLists.create(name, state.description, definition, state.sort)
                } else {
                    smartLists.updateListAndDefinition(
                        id,
                        name,
                        state.description,
                        state.coverUrl,
                        definition,
                        state.sort,
                    )
                }
            }
            _uiState.update {
                if (outcome.isSuccess) {
                    it.copy(saved = true, dirty = false, saveFailed = false, needsRepair = false, saving = false)
                } else {
                    it.copy(saveFailed = true, saving = false)
                }
            }
        }
    }

    /** Recomputes the suggested name while the user has not typed one of their own. */
    private fun SmartListEditorUiState.named(): SmartListEditorUiState =
        if (nameEdited) this else copy(name = names.suggested(definition, nameSource))

    /**
     * Digits and one decimal separator only. Arabic-Indic digits are folded first: they pass
     * `Char.isDigit()` and then fail `toIntOrNull()`, so a year typed on an Arabic keyboard used to
     * be answered with an error for a perfectly valid year.
     */
    private fun String.sanitisedNumber(allowDecimal: Boolean): String {
        val filtered = withWesternDigits()
            .filter { it.isDigit() || (allowDecimal && it == '.') }
        val firstDot = filtered.indexOf('.')
        return if (firstDot < 0) {
            filtered
        } else {
            filtered.take(firstDot + 1) + filtered.drop(firstDot + 1).replace(".", "")
        }
    }
}

/** Long enough to skip a burst of keystrokes, short enough to feel live. */
private const val PREVIEW_DEBOUNCE_MS = 200L
