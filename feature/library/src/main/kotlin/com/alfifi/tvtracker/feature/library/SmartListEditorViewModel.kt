package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.alfifi.tvtracker.core.domain.model.SmartListStatus
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
 * Create/edit a smart list: its name, its description and the rules its items are computed from.
 *
 * The name follows the rules until the user types one of their own — a smart list is named after
 * what it contains («لم أشاهدها · 2000–2016 · IMDb ≥ 8»), and renaming it never changes the rules.
 */
@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class SmartListEditorViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val names: SmartListNameFormatter,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SmartListEditorUiState())
    val uiState: StateFlow<SmartListEditorUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        // The count follows the rules, not the save button: the user sees whether a rule is useful
        // while picking it. A short debounce keeps a half-typed year from firing a query per key;
        // flatMapLatest cancels the pending one as soon as the next value arrives.
        viewModelScope.launch {
            _uiState.map { it.rules }
                .distinctUntilChanged()
                .flatMapLatest { rules ->
                    flow {
                        delay(PREVIEW_DEBOUNCE_MS)
                        emit(rules)
                    }
                }
                .collect { rules ->
                    val preview = runCatching {
                        repository.previewSmartList(rules, _uiState.value.listId)
                    }.getOrNull()
                    _uiState.update { it.copy(matchCount = preview?.itemCount) }
                }
        }
    }

    fun load(listId: Long?) {
        if (loadJob != null && _uiState.value.listId == listId) return
        loadJob?.cancel()
        if (listId == null) {
            // A new smart list starts as the widest rule set, which is also its generated name.
            _uiState.value = SmartListEditorUiState(loaded = true, matchCount = null).named()
            return
        }
        _uiState.value = SmartListEditorUiState(listId = listId, matchCount = null)
        loadJob = viewModelScope.launch {
            val list = repository.observeLists().first().firstOrNull { it.id == listId }
            val rules = list?.rules ?: SmartListRules.ALL
            _uiState.value = SmartListEditorUiState(
                listId = listId,
                // An existing list keeps the name the user gave it, even when it equals the
                // generated one; editing the rules must not silently rename it.
                name = list?.name.orEmpty(),
                nameEdited = true,
                coverUrl = list?.coverUrl.orEmpty(),
                description = list?.description.orEmpty(),
                mediaType = rules.mediaType,
                yearFrom = rules.yearFrom?.toString().orEmpty(),
                yearTo = rules.yearTo?.toString().orEmpty(),
                minImdb = rules.minImdbRating?.let { SmartListRules.ratingText(it) }.orEmpty(),
                minUserRating = rules.minUserRating?.let { SmartListRules.ratingText(it) }.orEmpty(),
                status = rules.status,
                loaded = true,
            )
        }
    }

    fun onNameChange(value: String) = _uiState.update {
        it.copy(name = value, nameEdited = true, nameError = false, dirty = true)
    }

    fun onDescriptionChange(value: String) =
        _uiState.update { it.copy(description = value, dirty = true) }

    fun onMediaTypeSelect(mediaType: String?) = _uiState.update { state ->
        // Episodes have no per-episode IMDb score and no watchlist row in the local store. Clear
        // those rules when the kind changes so the saved list never carries a rule it cannot honour.
        val episodes = mediaType == SmartListRules.MEDIA_TYPE_EPISODE
        state.copy(
            mediaType = mediaType,
            minImdb = if (episodes) "" else state.minImdb,
            status = if (episodes && state.status == SmartListStatus.WATCHLIST) {
                SmartListStatus.ANY
            } else {
                state.status
            },
            dirty = state.dirty || mediaType != state.mediaType,
        ).named()
    }

    /** One entry point for the four number boxes; each one writes its own field. */
    fun onNumberChange(field: SmartRuleField, value: String) = _uiState.update { state ->
        val cleaned = value.sanitisedNumber()
        val edited = when (field) {
            SmartRuleField.YEAR_FROM -> state.copy(yearFrom = cleaned)
            SmartRuleField.YEAR_TO -> state.copy(yearTo = cleaned)
            SmartRuleField.MIN_IMDB -> state.copy(minImdb = cleaned)
            SmartRuleField.MIN_USER_RATING -> state.copy(minUserRating = cleaned)
        }
        edited.copy(dirty = true).withValidation().named()
    }

    fun onStatusSelect(status: SmartListStatus) = _uiState.update {
        it.copy(status = status, dirty = true).named()
    }

    fun onSave() {
        val state = _uiState.value
        if (state.name.isBlank()) {
            _uiState.update { it.copy(nameError = true) }
            return
        }
        if (!state.canSave) return
        val name = state.name.trim()
        val rules = state.rules
        viewModelScope.launch {
            val outcome = runCatching {
                val id = state.listId
                if (id == null) {
                    repository.createSmartList(name, state.description, rules)
                } else {
                    repository.updateList(id, name, state.description, state.coverUrl)
                    repository.updateSmartRules(id, rules)
                }
            }
            _uiState.update {
                if (outcome.isSuccess) {
                    it.copy(saved = true, dirty = false, saveFailed = false)
                } else {
                    it.copy(saveFailed = true)
                }
            }
        }
    }

    /** Recomputes the generated name while the user has not named the list themselves. */
    private fun SmartListEditorUiState.named(): SmartListEditorUiState =
        if (nameEdited) this else copy(name = names.suggested(rules))

    /**
     * Flags a box that holds text this form cannot read, without clearing it: a half-typed year
     * must stay on screen while the user finishes it.
     */
    private fun SmartListEditorUiState.withValidation(): SmartListEditorUiState = copy(
        yearError = listOf(yearFrom, yearTo).any { box ->
            box.isNotBlank() && box.toIntOrNull()?.let { it in SMART_LIST_YEAR_RANGE } != true
        },
        ratingError = listOf(minImdb, minUserRating).any { box ->
            box.isNotBlank() &&
                box.toDoubleOrNull()?.let { it in SMART_LIST_RATING_RANGE } != true
        },
    )

    /**
     * Digits and one decimal separator only: the field is a number, not free text.
     *
     * Arabic-Indic digits are folded to `0-9` first: they pass `Char.isDigit()` and then fail
     * `toIntOrNull()`, so a year typed on an Arabic keyboard was answered with «أدخل سنة بين 1900
     * و2100» for a perfectly valid year. The same fold turns `٫` into `.`.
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
