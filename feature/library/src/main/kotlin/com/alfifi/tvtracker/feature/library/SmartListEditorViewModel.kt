package com.alfifi.tvtracker.feature.library
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListKind
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.smartRatingText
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
@Suppress("TooManyFunctions")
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
                state.definition.takeIf { it.isValid }?.let { it to state.listId }
            }
                .distinctUntilChanged()
                .flatMapLatest { request ->
                    if (request == null) {
                        flow { emit(null) }
                    } else {
                        flow {
                            delay(PREVIEW_DEBOUNCE_MS)
                            val definition = request.first
                            val count = runCatching { smartLists.preview(definition, request.second) }
                                .getOrNull()?.itemCount
                            emit(
                                count?.let {
                                    PreviewAnswer(
                                        definition = definition,
                                        listId = request.second,
                                        count = it,
                                        catalogSupported = smartLists.supportsCatalog(definition),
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
                            answer.listId == state.listId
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
            return
        }
        _uiState.value = SmartListEditorUiState(listId = listId)
        loadJob = viewModelScope.launch {
            // A failed read must not take the screen down: the editor says it could not load and
            // offers a retry, and nothing it holds can be saved over the definition it never read.
            val loaded = runCatching {
                // The row, not the shared hub flow: a just-saved name must not come back replayed.
                val list = library.currentList(listId)
                val kind = smartLists.observeKind(listId).first()
                val definition = definitionFor(listId, kind)
                LoadedEditor(list, kind, definition, genresFor(definition.scope))
            }
            loaded.fold(
                onSuccess = { editor ->
                    val list = editor.list
                    val kind = editor.kind
                    val definition = editor.definition
                    _uiState.value = SmartListEditorUiState(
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
                        minMyRating = definition.conditions.minMyRating?.let(::smartRatingText).orEmpty(),
                        maxMyRating = definition.conditions.maxMyRating?.let(::smartRatingText).orEmpty(),
                        unrated = definition.conditions.unratedOnly,
                        reviewed = definition.conditions.reviewedOnly,
                        watchedWithin = definition.conditions.watchedWithinDays?.toString().orEmpty(),
                        addedWithin = definition.conditions.addedWithinDays?.toString().orEmpty(),
                        status = definition.conditions.personalStatus,
                        genreId = definition.conditions.genreId,
                        genres = editor.genres,
                        loaded = true,
                        needsRepair = kind is CustomListKind.NeedsRepair,
                    )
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
            SmartListScope.SERIES -> MediaKind.SERIES
            SmartListScope.WORKS, SmartListScope.EPISODES -> return emptyList()
        }
        return runCatching { browse.genres(kind) }.getOrNull()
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

    /** What one load produced; named because four values in a tuple stopped being readable. */
    private data class LoadedEditor(
        val list: CustomList?,
        val kind: CustomListKind?,
        val definition: SmartListDefinition,
        val genres: List<SmartListGenre>,
    )

    /** One preview answer, with the two facts the editor needs from the same definition. */
    private data class PreviewAnswer(
        val definition: SmartListDefinition,
        val listId: Long?,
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
    fun onScopeSelect(scope: SmartListScope) {
        _uiState.update { state ->
            val episodes = scope == SmartListScope.EPISODES
            state.copy(
                scope = scope,
                minImdb = if (episodes) "" else state.minImdb,
                // Genre ids are per kind: switching kind drops the rule instead of silently
                // keeping an id that means a different genre on the other side.
                genreId = if (scope.genreSupported) state.genreId else null,
                // Episodes have no «أضيفت» date, so the rule leaves with that scope.
                addedWithin = if (episodes) "" else state.addedWithin,
                genres = if (scope.genreSupported) state.genres else emptyList(),
                status = if (episodes && state.status == SmartListPersonalStatus.WATCHLIST) {
                    SmartListPersonalStatus.ANY
                } else {
                    state.status
                },
                dirty = state.dirty || scope != state.scope,
                matchCount = null,
            ).named()
        }
        loadGenres()
    }

    /** «غير مقيّم» and «له مراجعة» are each one chip, and both can hold at once. */
    fun onUnratedOnlyChange() = _uiState.update {
        val unrated = !it.unrated
        it.copy(
            unrated = unrated,
            // The two rules cannot both hold; turning one on clears the other.
            maxMyRating = if (unrated) "" else it.maxMyRating,
            dirty = true,
            matchCount = null,
        ).named()
    }

    fun onReviewedOnlyChange() = _uiState.update {
        it.copy(reviewed = !it.reviewed, dirty = true, matchCount = null).named()
    }

    /** Picks a genre chip, or clears the rule with the same chip. */
    fun onGenreSelect(genreId: Int?) = _uiState.update { state ->
        state.copy(
            genreId = if (state.genreId == genreId) null else genreId,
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

    fun onNumberChange(field: SmartRuleField, value: String) = _uiState.update { state ->
        val cleaned = value.sanitisedNumber()
        val edited = when (field) {
            SmartRuleField.YEAR_FROM -> state.copy(yearFrom = cleaned)
            SmartRuleField.YEAR_TO -> state.copy(yearTo = cleaned)
            SmartRuleField.MIN_IMDB -> state.copy(minImdb = cleaned)
            SmartRuleField.MIN_MY_RATING -> state.copy(minMyRating = cleaned)
            // A ceiling on my score and «غير مقيّم» exclude each other; the box clears the chip.
            SmartRuleField.MAX_MY_RATING -> state.copy(
                maxMyRating = cleaned,
                unrated = if (cleaned.isBlank()) state.unrated else false,
            )
            SmartRuleField.WATCHED_WITHIN -> state.copy(watchedWithin = cleaned)
            SmartRuleField.ADDED_WITHIN -> state.copy(addedWithin = cleaned)
        }
        edited.copy(dirty = true, matchCount = null).named()
    }

    fun onStatusSelect(status: SmartListPersonalStatus) = _uiState.update {
        it.copy(status = status, dirty = true, matchCount = null).named()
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
        viewModelScope.launch {
            val outcome = runCatching {
                val id = state.listId
                if (id == null) {
                    smartLists.create(name, state.description, definition)
                } else {
                    library.updateList(id, name, state.description, state.coverUrl)
                    smartLists.updateDefinition(id, definition)
                }
            }
            _uiState.update {
                if (outcome.isSuccess) {
                    it.copy(saved = true, dirty = false, saveFailed = false, needsRepair = false)
                } else {
                    it.copy(saveFailed = true)
                }
            }
        }
    }

    /** Recomputes the suggested name while the user has not typed one of their own. */
    private fun SmartListEditorUiState.named(): SmartListEditorUiState =
        if (nameEdited) this else copy(name = names.suggested(definition, genreLabels))

    /**
     * Digits and one decimal separator only. Arabic-Indic digits are folded first: they pass
     * `Char.isDigit()` and then fail `toIntOrNull()`, so a year typed on an Arabic keyboard used to
     * be answered with an error for a perfectly valid year.
     */
    private fun String.sanitisedNumber(): String {
        val filtered = withWesternDigits().filter { it.isDigit() || it == '.' }
        val firstDot = filtered.indexOf('.')
        if (firstDot < 0) return filtered
        return filtered.take(firstDot + 1) + filtered.drop(firstDot + 1).replace(".", "")
    }
}

/** Long enough to skip a burst of keystrokes, short enough to feel live. */
private const val PREVIEW_DEBOUNCE_MS = 200L
