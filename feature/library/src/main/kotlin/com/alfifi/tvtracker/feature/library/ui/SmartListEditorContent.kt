@file:Suppress("TooManyFunctions") // one screen: its sections, its number rows and its save bar.

package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.SMART_LIST_NAME_SEPARATOR
import com.alfifi.tvtracker.core.domain.model.SmartListField
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListSort
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.SmartListEditorUiState
import com.alfifi.tvtracker.feature.library.SmartListGenre
import com.alfifi.tvtracker.feature.library.SmartListTemplate
import com.alfifi.tvtracker.feature.library.SmartRuleField

/** The collapsible groups of the rule builder. Scope, name and description stay above them. */
private enum class SmartEditorSection {
    YEARS,
    GENRE,
    ANIME,
    RATINGS,
    STATUS,
    LIBRARY,
    HISTORY,
    ORDERING,
    SHOW,
}

/**
 * The rule editor of a smart list: a name, an optional description and the conditions the list is
 * computed from.
 *
 * Every rule is optional and "empty" means off, so the screen opens as the widest possible list and
 * the user narrows it. Inactive groups stay collapsed as one compact row; a group opens when it
 * already holds an active rule or an error (or when the user taps it), so the form never shows a
 * wall of empty boxes. A new list also offers ready-made starting templates.
 *
 * The name follows the rules until they type one — a name the user chose must never be rewritten
 * by a later edit of the rules.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
internal fun SmartListEditorContent(
    state: SmartListEditorUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onScopeSelect: (SmartListScope) -> Unit,
    onTemplateSelect: (SmartListTemplate) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onWatchStateSelect: (SmartListWatchState) -> Unit,
    onWatchlistSelect: (Boolean?) -> Unit,
    onLikedSelect: (Boolean?) -> Unit,
    onReviewSelect: (Boolean?) -> Unit,
    onSortSelect: (SmartListSort) -> Unit,
    onGenreSelect: (Int?) -> Unit,
    onLibraryMembershipSelect: (Boolean?) -> Unit,
    onMemberListSelect: (Long?) -> Unit,
    onShowSelect: (Long?) -> Unit,
    onUnratedOnlyChange: () -> Unit,
    onAnimeOnlyChange: () -> Unit,
    onSave: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by remember { mutableStateOf(false) }
    val requestBack = { if (state.dirty) confirmDiscard = true else onBack() }
    BackHandler(enabled = state.dirty) { confirmDiscard = true }

    Scaffold(
        modifier = modifier,
        topBar = { SmartEditorTopBar(isNewList = state.listId == null, onBack = requestBack) },
        bottomBar = {
            // Nothing of a screen whose read failed may be saved over the definition it never saw.
            if (state.loaded && !state.loadError) {
                SmartEditorSaveBar(
                    onSave = onSave,
                    enabled = state.canSave,
                    failed = state.saveFailed,
                    matchCount = state.matchCount,
                )
            }
        },
    ) { padding ->
        if (!state.loaded) {
            LibraryFormSkeleton(modifier = Modifier.padding(padding))
        } else if (state.loadError) {
            LibraryErrorState(onRetry = onRetry, modifier = Modifier.padding(padding))
        } else {
            SmartEditorForm(
                state = state,
                onNameChange = onNameChange,
                onDescriptionChange = onDescriptionChange,
                onScopeSelect = onScopeSelect,
                onTemplateSelect = onTemplateSelect,
                onNumberChange = onNumberChange,
                onWatchStateSelect = onWatchStateSelect,
                onWatchlistSelect = onWatchlistSelect,
                onLikedSelect = onLikedSelect,
                onReviewSelect = onReviewSelect,
                onSortSelect = onSortSelect,
                onGenreSelect = onGenreSelect,
                onLibraryMembershipSelect = onLibraryMembershipSelect,
                onMemberListSelect = onMemberListSelect,
                onShowSelect = onShowSelect,
                onUnratedOnlyChange = onUnratedOnlyChange,
                onAnimeOnlyChange = onAnimeOnlyChange,
                modifier = Modifier.padding(padding),
            )
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(text = stringResource(R.string.library_editor_discard_title)) },
            text = { Text(text = stringResource(R.string.library_editor_discard_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onBack()
                    },
                ) {
                    Text(text = stringResource(R.string.library_editor_discard_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(text = stringResource(R.string.library_editor_keep_editing))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartEditorTopBar(isNewList: Boolean, onBack: () -> Unit) {
    val titleRes = if (isNewList) {
        R.string.library_smart_new_title
    } else {
        R.string.library_smart_edit_title
    }
    TopAppBar(
        title = { Text(text = stringResource(titleRes)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.library_editor_back),
                )
            }
        },
    )
}

/** The save action is the screen's only completion, so it owns the bottom bar. */
@Composable
private fun SmartEditorSaveBar(
    onSave: () -> Unit,
    enabled: Boolean,
    failed: Boolean,
    matchCount: Int?,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        Column {
            if (failed) {
                Text(
                    text = stringResource(R.string.library_smart_save_failed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(
                        start = TvSpacing.md,
                        end = TvSpacing.md,
                        top = TvSpacing.xs,
                    ),
                )
            }
            // The count lives with the save action so it stays visible while any rule is edited.
            if (matchCount != null) {
                Text(
                    text = if (matchCount == 0) {
                        stringResource(R.string.library_smart_preview_count_zero)
                    } else {
                        stringResource(R.string.library_smart_preview_count, itemsCount(matchCount))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = TvSpacing.md,
                        end = TvSpacing.md,
                        top = TvSpacing.xs,
                    ),
                )
            }
            Button(
                onClick = onSave,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs)
                    .heightIn(min = MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.library_smart_save))
            }
        }
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun SmartEditorForm(
    state: SmartListEditorUiState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onScopeSelect: (SmartListScope) -> Unit,
    onTemplateSelect: (SmartListTemplate) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onWatchStateSelect: (SmartListWatchState) -> Unit,
    onWatchlistSelect: (Boolean?) -> Unit,
    onLikedSelect: (Boolean?) -> Unit,
    onReviewSelect: (Boolean?) -> Unit,
    onSortSelect: (SmartListSort) -> Unit,
    onGenreSelect: (Int?) -> Unit,
    onLibraryMembershipSelect: (Boolean?) -> Unit,
    onMemberListSelect: (Long?) -> Unit,
    onShowSelect: (Long?) -> Unit,
    onUnratedOnlyChange: () -> Unit,
    onAnimeOnlyChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Open/closed overrides for this visit; null (never toggled) means "open iff active or error".
    val overrides = remember(state.listId, state.loaded) {
        mutableStateMapOf<SmartEditorSection, Boolean>()
    }
    val fieldsWithErrors = state.fieldErrors.keys
    val yearSummary = yearSummary(state)
    val genreSummary = genreSummary(state)
    val ratingsSummary = ratingsSummary(state)
    val statusSummary = statusSummary(state)
    val librarySummary = librarySummary(state)
    val historySummary = historySummary(state)
    val showSummary = showSummary(state)
    val orderingSummary = orderingSummary(state)
    val errors = SmartEditorErrors(
        years = SmartListField.YEAR_FROM in fieldsWithErrors ||
            SmartListField.YEAR_TO in fieldsWithErrors,
        genre = SmartListField.GENRE in fieldsWithErrors,
        anime = SmartListField.ANIME in fieldsWithErrors,
        ratings = SmartListField.MIN_IMDB in fieldsWithErrors ||
            SmartListField.MAX_IMDB in fieldsWithErrors ||
            SmartListField.MIN_MY_RATING in fieldsWithErrors ||
            SmartListField.MAX_MY_RATING in fieldsWithErrors,
        status = SmartListField.WATCH_STATE in fieldsWithErrors ||
            SmartListField.WATCHLIST in fieldsWithErrors ||
            SmartListField.LIKED in fieldsWithErrors,
        library = SmartListField.LIBRARY_MEMBERSHIP in fieldsWithErrors ||
            SmartListField.MEMBER_OF_LIST in fieldsWithErrors,
        history = SmartListField.WATCHED_WITHIN in fieldsWithErrors ||
            SmartListField.ADDED_WITHIN in fieldsWithErrors ||
            SmartListField.RATED_WITHIN in fieldsWithErrors,
        ordering = SmartListField.LIMIT in fieldsWithErrors,
        show = SmartListField.SHOW in fieldsWithErrors ||
            SmartListField.SEASON in fieldsWithErrors,
    )

    fun isOpen(section: SmartEditorSection, active: Boolean, error: Boolean): Boolean =
        overrides[section] ?: (active || error)

    fun toggle(section: SmartEditorSection, active: Boolean, error: Boolean) {
        overrides[section] = !isOpen(section, active, error)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        if (state.needsRepair) {
            SmartErrorText(text = stringResource(R.string.library_smart_repair_warning))
        }
        SmartIdentityFields(state, onNameChange, onDescriptionChange)
        SmartKindSelector(state, onScopeSelect)
        if (state.showTemplates) {
            SmartTemplates(onTemplateSelect)
        }

        if (state.scope.supportsYear) {
            SmartSectionGroup(
                title = stringResource(R.string.library_smart_section_years),
                summary = yearSummary,
                expanded = isOpen(SmartEditorSection.YEARS, yearSummary != null, errors.years),
                onToggle = {
                    toggle(SmartEditorSection.YEARS, yearSummary != null, errors.years)
                },
            ) {
                SmartYearFields(state, onNumberChange)
            }
        }

        if (state.genreAvailable) {
            SmartSectionGroup(
                title = stringResource(R.string.library_smart_section_genre),
                summary = genreSummary,
                expanded = isOpen(SmartEditorSection.GENRE, genreSummary != null, errors.genre),
                onToggle = {
                    toggle(SmartEditorSection.GENRE, genreSummary != null, errors.genre)
                },
            ) {
                GenreChips(
                    genres = state.genres,
                    selected = state.genreIds,
                    onSelect = onGenreSelect,
                )
                state.fieldErrors[SmartListField.GENRE]?.let { messageRes ->
                    SmartErrorText(text = stringResource(messageRes))
                }
            }
        }

        if (state.scope.animeSupported) {
            val animeSummary = if (state.animeOnly) {
                stringResource(R.string.library_smart_anime_only)
            } else {
                null
            }
            SmartSectionGroup(
                title = stringResource(R.string.library_smart_section_anime),
                summary = animeSummary,
                expanded = isOpen(SmartEditorSection.ANIME, animeSummary != null, errors.anime),
                onToggle = {
                    toggle(SmartEditorSection.ANIME, animeSummary != null, errors.anime)
                },
            ) {
                SmartOption(
                    label = stringResource(R.string.library_smart_anime_only),
                    selected = state.animeOnly,
                    onSelect = onAnimeOnlyChange,
                )
                state.fieldErrors[SmartListField.ANIME]?.let { messageRes ->
                    SmartErrorText(text = stringResource(messageRes))
                }
            }
        }

        SmartSectionGroup(
            title = stringResource(R.string.library_smart_section_ratings),
            summary = ratingsSummary,
            expanded = isOpen(SmartEditorSection.RATINGS, ratingsSummary != null, errors.ratings),
            onToggle = {
                toggle(SmartEditorSection.RATINGS, ratingsSummary != null, errors.ratings)
            },
        ) {
            SmartRatingsRules(
                state = state,
                onNumberChange = onNumberChange,
                onUnratedOnlyChange = onUnratedOnlyChange,
                onReviewSelect = onReviewSelect,
            )
        }

        SmartSectionGroup(
            title = stringResource(R.string.library_smart_section_status),
            summary = statusSummary,
            expanded = isOpen(SmartEditorSection.STATUS, statusSummary != null, errors.status),
            onToggle = {
                toggle(SmartEditorSection.STATUS, statusSummary != null, errors.status)
            },
        ) {
            SmartStatusRules(
                state = state,
                onWatchStateSelect = onWatchStateSelect,
                onWatchlistSelect = onWatchlistSelect,
                onLikedSelect = onLikedSelect,
            )
        }

        if (state.scope.supportsLibrary || state.lists.isNotEmpty()) {
            SmartSectionGroup(
                title = stringResource(R.string.library_smart_section_library),
                summary = librarySummary,
                expanded = isOpen(SmartEditorSection.LIBRARY, librarySummary != null, errors.library),
                onToggle = {
                    toggle(SmartEditorSection.LIBRARY, librarySummary != null, errors.library)
                },
            ) {
                SmartMembershipRules(
                    state = state,
                    onLibraryMembershipSelect = onLibraryMembershipSelect,
                    onMemberListSelect = onMemberListSelect,
                )
            }
        }

        SmartSectionGroup(
            title = stringResource(R.string.library_smart_section_history),
            summary = historySummary,
            expanded = isOpen(SmartEditorSection.HISTORY, historySummary != null, errors.history),
            onToggle = {
                toggle(SmartEditorSection.HISTORY, historySummary != null, errors.history)
            },
        ) {
            SmartHistoryRules(state, onNumberChange)
        }

        SmartSectionGroup(
            title = stringResource(R.string.library_smart_section_ordering),
            summary = orderingSummary,
            expanded = isOpen(SmartEditorSection.ORDERING, orderingSummary != null, errors.ordering),
            onToggle = {
                toggle(SmartEditorSection.ORDERING, orderingSummary != null, errors.ordering)
            },
        ) {
            SmartOrderingRules(
                state = state,
                onSortSelect = onSortSelect,
                onNumberChange = onNumberChange,
            )
        }

        if (state.scope == SmartListScope.EPISODES) {
            SmartSectionGroup(
                title = stringResource(R.string.library_smart_section_show_season),
                summary = showSummary,
                expanded = isOpen(SmartEditorSection.SHOW, showSummary != null, errors.show),
                onToggle = {
                    toggle(SmartEditorSection.SHOW, showSummary != null, errors.show)
                },
            ) {
                SmartShowRule(
                    state = state,
                    onShowSelect = onShowSelect,
                    onNumberChange = onNumberChange,
                )
            }
        }

        SmartEditorNotes(state)
    }
}

/** Which groups have a blocking error, so an error can never hide inside a collapsed row. */
private data class SmartEditorErrors(
    val years: Boolean,
    val genre: Boolean,
    val anime: Boolean,
    val ratings: Boolean,
    val status: Boolean,
    val library: Boolean,
    val history: Boolean,
    val ordering: Boolean,
    val show: Boolean,
)

/**
 * One collapsible rule group.
 *
 * The header is a 48dp row (title, active summary while collapsed, chevron); its content is only
 * composed while open, which keeps the initial form short without hiding any capability.
 */
@Suppress("LongMethod")
@Composable
private fun SmartSectionGroup(
    title: String,
    summary: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTarget)
                .clickable(onClick = onToggle)
                .padding(vertical = TvSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (!expanded && summary != null) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = TvSpacing.xxs, bottom = TvSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                content = content,
            )
        }
    }
}

/** The two text inputs: the name the tile shows and the description under it. */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartIdentityFields(
    state: SmartListEditorUiState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = state.name,
        onValueChange = onNameChange,
        label = { Text(text = stringResource(R.string.library_smart_name_label)) },
        supportingText = when {
            state.nameError -> {
                { SmartErrorText(text = stringResource(R.string.library_editor_name_required)) }
            }
            !state.nameEdited && state.listId == null -> {
                { Text(text = stringResource(R.string.library_smart_name_hint)) }
            }
            else -> null
        },
        isError = state.nameError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = state.description,
        onValueChange = onDescriptionChange,
        label = { Text(text = stringResource(R.string.library_smart_desc_label)) },
        minLines = SMART_DESCRIPTION_MIN_LINES,
        maxLines = SMART_DESCRIPTION_MAX_LINES,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The kind of work: four chips, the first rule and always visible. */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("MultipleEmitters")
@Composable
private fun SmartKindSelector(
    state: SmartListEditorUiState,
    onScopeSelect: (SmartListScope) -> Unit,
) {
    Text(
        text = stringResource(R.string.library_smart_section_type),
        style = MaterialTheme.typography.titleSmall,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartOption(
            label = stringResource(R.string.library_smart_type_all),
            selected = state.scope == SmartListScope.WORKS,
            onSelect = { onScopeSelect(SmartListScope.WORKS) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_type_movie),
            selected = state.scope == SmartListScope.MOVIES,
            onSelect = { onScopeSelect(SmartListScope.MOVIES) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_type_tv),
            selected = state.scope == SmartListScope.SERIES,
            onSelect = { onScopeSelect(SmartListScope.SERIES) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_type_anime),
            selected = state.scope == SmartListScope.ANIME,
            onSelect = { onScopeSelect(SmartListScope.ANIME) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_type_episode),
            selected = state.scope == SmartListScope.EPISODES,
            onSelect = { onScopeSelect(SmartListScope.EPISODES) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_type_characters),
            selected = state.scope == SmartListScope.CHARACTERS,
            onSelect = { onScopeSelect(SmartListScope.CHARACTERS) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_type_persons),
            selected = state.scope == SmartListScope.PERSONS,
            onSelect = { onScopeSelect(SmartListScope.PERSONS) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_type_seasons),
            selected = state.scope == SmartListScope.SEASONS,
            onSelect = { onScopeSelect(SmartListScope.SEASONS) },
        )
    }
}

/** Ready-made starts: one horizontally scrollable chip row, shown only on an untouched new list. */
@Suppress("MultipleEmitters")
@Composable
private fun SmartTemplates(onTemplateSelect: (SmartListTemplate) -> Unit) {
    Text(
        text = stringResource(R.string.library_smart_section_templates),
        style = MaterialTheme.typography.titleSmall,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        SmartListTemplate.entries.forEach { template ->
            AssistChip(
                onClick = { onTemplateSelect(template) },
                label = { Text(text = stringResource(template.labelRes)) },
                modifier = Modifier.heightIn(min = MinTouchTarget),
            )
        }
    }
}

@Composable
private fun SmartYearFields(
    state: SmartListEditorUiState,
    onNumberChange: (SmartRuleField, String) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SmartNumberField(
            value = state.yearFrom,
            onValueChange = { onNumberChange(SmartRuleField.YEAR_FROM, it) },
            label = R.string.library_smart_year_from,
            isError = SmartListField.YEAR_FROM in state.fieldErrors,
            modifier = Modifier.weight(1f),
            errorRes = state.fieldErrors[SmartListField.YEAR_FROM],
        )
        SmartNumberField(
            value = state.yearTo,
            onValueChange = { onNumberChange(SmartRuleField.YEAR_TO, it) },
            label = R.string.library_smart_year_to,
            isError = SmartListField.YEAR_TO in state.fieldErrors,
            modifier = Modifier.weight(1f),
            errorRes = state.fieldErrors[SmartListField.YEAR_TO],
        )
    }
}

/** The two score bounds, «غير مقيّم» and the review state. */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartRatingsRules(
    state: SmartListEditorUiState,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onUnratedOnlyChange: () -> Unit,
    onReviewSelect: (Boolean?) -> Unit,
) {
    if (state.scope.supportsImdb) {
        SmartImdbRow(state, onNumberChange)
    }
    SmartMyRatingRow(state, onNumberChange)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartOption(
            label = stringResource(R.string.library_smart_unrated),
            selected = state.unrated,
            onSelect = onUnratedOnlyChange,
        )
    }
    SmartRuleLabel(text = stringResource(R.string.library_smart_review_section))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartOption(
            label = stringResource(R.string.library_smart_any_membership),
            selected = state.reviewed == null,
            onSelect = { onReviewSelect(null) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_reviewed),
            selected = state.reviewed == true,
            onSelect = { onReviewSelect(true) },
        )
        SmartOption(
            label = stringResource(R.string.library_smart_unreviewed),
            selected = state.reviewed == false,
            onSelect = { onReviewSelect(false) },
        )
    }
}

/** The watch state and the two personal shelves — independent, so any pair can combine. */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("MultipleEmitters", "LongMethod") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartStatusRules(
    state: SmartListEditorUiState,
    onWatchStateSelect: (SmartListWatchState) -> Unit,
    onWatchlistSelect: (Boolean?) -> Unit,
    onLikedSelect: (Boolean?) -> Unit,
) {
    if (state.scope.supportsWatchState) {
        SmartRuleLabel(text = stringResource(R.string.library_smart_watch_state))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        ) {
            SmartOption(
                label = stringResource(R.string.library_smart_any_membership),
                selected = state.watchState == SmartListWatchState.ANY,
                onSelect = { onWatchStateSelect(SmartListWatchState.ANY) },
            )
            SmartOption(
                label = stringResource(R.string.library_smart_status_unwatched),
                selected = state.watchState == SmartListWatchState.UNWATCHED,
                onSelect = { onWatchStateSelect(SmartListWatchState.UNWATCHED) },
            )
            SmartOption(
                label = stringResource(R.string.library_smart_status_watched),
                selected = state.watchState == SmartListWatchState.WATCHED,
                onSelect = { onWatchStateSelect(SmartListWatchState.WATCHED) },
            )
            if (state.scope.inProgressSupported) {
                SmartOption(
                    label = stringResource(R.string.library_smart_status_in_progress),
                    selected = state.watchState == SmartListWatchState.IN_PROGRESS,
                    onSelect = { onWatchStateSelect(SmartListWatchState.IN_PROGRESS) },
                )
            }
        }
        state.fieldErrors[SmartListField.WATCH_STATE]?.let { messageRes ->
            SmartErrorText(text = stringResource(messageRes))
        }
    }

    if (state.scope.supportsWatchlist) {
        SmartRuleLabel(text = stringResource(R.string.library_smart_watchlist_section))
        SmartTriStateRule(
            selected = state.inWatchlist,
            anyLabel = R.string.library_smart_any_membership,
            yesLabel = R.string.library_smart_in_watchlist,
            noLabel = R.string.library_smart_not_in_watchlist,
            onSelect = onWatchlistSelect,
        )
        state.fieldErrors[SmartListField.WATCHLIST]?.let { messageRes ->
            SmartErrorText(text = stringResource(messageRes))
        }
    }

    SmartRuleLabel(text = stringResource(R.string.library_smart_liked_section))
    SmartTriStateRule(
        selected = state.liked,
        anyLabel = R.string.library_smart_any_membership,
        yesLabel = R.string.library_smart_liked_section,
        noLabel = R.string.library_smart_not_liked,
        onSelect = onLikedSelect,
    )
    state.fieldErrors[SmartListField.LIKED]?.let { messageRes ->
        SmartErrorText(text = stringResource(messageRes))
    }
}

/** A three-way rule (any / yes / no), used by watchlist, likes and reviews. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartTriStateRule(
    selected: Boolean?,
    anyLabel: Int,
    yesLabel: Int,
    noLabel: Int,
    onSelect: (Boolean?) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartOption(
            label = stringResource(anyLabel),
            selected = selected == null,
            onSelect = { onSelect(null) },
        )
        SmartOption(
            label = stringResource(yesLabel),
            selected = selected == true,
            onSelect = { onSelect(true) },
        )
        SmartOption(
            label = stringResource(noLabel),
            selected = selected == false,
            onSelect = { onSelect(false) },
        )
    }
}

@Composable
private fun SmartRuleLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** «في مكتبتي» / «من قائمة» — the two rules about where a row already lives. */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartMembershipRules(
    state: SmartListEditorUiState,
    onLibraryMembershipSelect: (Boolean?) -> Unit,
    onMemberListSelect: (Long?) -> Unit,
) {
    if (state.scope.supportsLibrary) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        ) {
            SmartOption(
                label = stringResource(R.string.library_smart_any_membership),
                selected = state.inLibrary == null,
                onSelect = { onLibraryMembershipSelect(null) },
            )
            SmartOption(
                label = stringResource(R.string.library_smart_in_library),
                selected = state.inLibrary == true,
                onSelect = { onLibraryMembershipSelect(true) },
            )
            SmartOption(
                label = stringResource(R.string.library_smart_not_in_library),
                selected = state.inLibrary == false,
                onSelect = { onLibraryMembershipSelect(false) },
            )
        }
        state.fieldErrors[SmartListField.LIBRARY_MEMBERSHIP]?.let {
            SmartErrorText(text = stringResource(it))
        }
    }

    if (state.lists.isNotEmpty()) {
        SmartRuleLabel(text = stringResource(R.string.library_smart_section_member_of))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        ) {
            SmartOption(
                label = stringResource(R.string.library_smart_member_of_any),
                selected = state.memberOfListId == null,
                onSelect = { onMemberListSelect(null) },
            )
            state.lists.forEach { list ->
                SmartOption(
                    label = list.name,
                    selected = state.memberOfListId == list.id,
                    onSelect = { onMemberListSelect(list.id) },
                )
            }
        }
        if (state.memberOfListMissing) {
            SmartErrorText(text = stringResource(R.string.library_smart_member_missing))
        }
        state.fieldErrors[SmartListField.MEMBER_OF_LIST]?.let {
            SmartErrorText(text = stringResource(it))
        }
    }
}

/**
 * «حلقات مسلسل بعينه» and its season: the shows the library already holds are chips, never ids.
 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartShowRule(
    state: SmartListEditorUiState,
    onShowSelect: (Long?) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartOption(
            label = stringResource(R.string.library_smart_show_any),
            selected = state.showId == null,
            onSelect = { onShowSelect(null) },
        )
        state.shows.forEach { show ->
            SmartOption(
                label = show.title,
                selected = state.showId == show.id,
                onSelect = { onShowSelect(show.id) },
            )
        }
    }
    // A show of a list saved elsewhere is not in this user's follow list: the rule stays, and the
    // screen says why it no longer paints anything.
    if (state.showMissing) SmartErrorText(text = stringResource(R.string.library_smart_show_missing))
    state.fieldErrors[SmartListField.SHOW]?.let { SmartErrorText(text = stringResource(it)) }

    SmartNumberField(
        value = state.seasonNumber,
        onValueChange = { onNumberChange(SmartRuleField.SEASON, it) },
        label = R.string.library_smart_season,
        isError = SmartListField.SEASON in state.fieldErrors,
        modifier = Modifier.fillMaxWidth(),
        errorRes = state.fieldErrors[SmartListField.SEASON],
    )
}

/** The public score range (floor and ceiling), inclusive; hidden on manual-item scopes. */
@Composable
private fun SmartImdbRow(
    state: SmartListEditorUiState,
    onNumberChange: (SmartRuleField, String) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SmartNumberField(
            value = state.minImdb,
            onValueChange = { onNumberChange(SmartRuleField.MIN_IMDB, it) },
            label = R.string.library_smart_min_imdb,
            isError = SmartListField.MIN_IMDB in state.fieldErrors,
            modifier = Modifier.weight(1f),
            errorRes = state.fieldErrors[SmartListField.MIN_IMDB],
        )
        SmartNumberField(
            value = state.maxImdb,
            onValueChange = { onNumberChange(SmartRuleField.MAX_IMDB, it) },
            label = R.string.library_smart_max_imdb,
            isError = SmartListField.MAX_IMDB in state.fieldErrors,
            modifier = Modifier.weight(1f),
            errorRes = state.fieldErrors[SmartListField.MAX_IMDB],
        )
    }
}

/** My score: the floor and the ceiling in one row, each with its own message. */
@Composable
private fun SmartMyRatingRow(
    state: SmartListEditorUiState,
    onNumberChange: (SmartRuleField, String) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SmartNumberField(
            value = state.minMyRating,
            onValueChange = { onNumberChange(SmartRuleField.MIN_MY_RATING, it) },
            label = R.string.library_smart_min_mine,
            isError = SmartListField.MIN_MY_RATING in state.fieldErrors,
            modifier = Modifier.weight(1f),
            errorRes = state.fieldErrors[SmartListField.MIN_MY_RATING],
        )
        SmartNumberField(
            value = state.maxMyRating,
            onValueChange = { onNumberChange(SmartRuleField.MAX_MY_RATING, it) },
            label = R.string.library_smart_max_mine,
            isError = SmartListField.MAX_MY_RATING in state.fieldErrors,
            modifier = Modifier.weight(1f),
            errorRes = state.fieldErrors[SmartListField.MAX_MY_RATING],
        )
    }
}

/**
 * The «خلال … يوم» windows.
 *
 * «أُضيفت خلال» is not offered for episodes: an episode row exists because it was watched or
 * scored, so it carries no «added» date to measure.
 */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartHistoryRules(
    state: SmartListEditorUiState,
    onNumberChange: (SmartRuleField, String) -> Unit,
) {
    if (state.scope.supportsWatchedWithin || state.scope.supportsAddedWithin) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.scope.supportsWatchedWithin) {
                SmartNumberField(
                    value = state.watchedWithin,
                    onValueChange = { onNumberChange(SmartRuleField.WATCHED_WITHIN, it) },
                    label = R.string.library_smart_watched_within,
                    isError = SmartListField.WATCHED_WITHIN in state.fieldErrors,
                    modifier = Modifier.weight(1f),
                    errorRes = state.fieldErrors[SmartListField.WATCHED_WITHIN],
                )
            }
            if (state.scope.supportsAddedWithin) {
                SmartNumberField(
                    value = state.addedWithin,
                    onValueChange = { onNumberChange(SmartRuleField.ADDED_WITHIN, it) },
                    label = R.string.library_smart_added_within,
                    isError = SmartListField.ADDED_WITHIN in state.fieldErrors,
                    modifier = Modifier.weight(1f),
                    errorRes = state.fieldErrors[SmartListField.ADDED_WITHIN],
                )
            }
        }
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        SmartNumberField(
            value = state.ratedWithin,
            onValueChange = { onNumberChange(SmartRuleField.RATED_WITHIN, it) },
            label = R.string.library_smart_rated_within,
            isError = SmartListField.RATED_WITHIN in state.fieldErrors,
            modifier = Modifier.weight(1f),
            errorRes = state.fieldErrors[SmartListField.RATED_WITHIN],
        )
    }
}

/** The order and the Top-N cap: a «أفضل 5» list is an order plus a limit. */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartOrderingRules(
    state: SmartListEditorUiState,
    onSortSelect: (SmartListSort) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
) {
    SmartRuleLabel(text = stringResource(R.string.library_smart_sort))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartListSort.entries
            .filter { it != SmartListSort.YEAR || state.scope.supportsYear }
            .filter { it != SmartListSort.PUBLIC_RATING || state.scope.supportsImdb }
            .forEach { sort ->
                SmartOption(
                    label = stringResource(sort.labelRes()),
                    selected = state.sort == sort,
                    onSelect = { onSortSelect(sort) },
                )
            }
    }
    SmartNumberField(
        value = state.limit,
        onValueChange = { onNumberChange(SmartRuleField.LIMIT, it) },
        label = R.string.library_smart_limit,
        isError = SmartListField.LIMIT in state.fieldErrors,
        modifier = Modifier.fillMaxWidth(),
        errorRes = state.fieldErrors[SmartListField.LIMIT],
    )
}

private fun SmartListSort.labelRes(): Int = when (this) {
    SmartListSort.RELEVANCE -> R.string.library_list_sort_relevance
    SmartListSort.NAME -> R.string.library_list_sort_name
    SmartListSort.ADDED -> R.string.library_list_sort_added
    SmartListSort.RATING -> R.string.library_list_sort_rating
    SmartListSort.PUBLIC_RATING -> R.string.library_list_sort_public_rating
    SmartListSort.YEAR -> R.string.library_list_sort_year
}

/** The closing notes: how the list refreshes and where the rest of its works come from. */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartEditorNotes(state: SmartListEditorUiState) {
    Text(
        text = stringResource(
            if (state.scope == SmartListScope.EPISODES) {
                R.string.library_smart_episode_note
            } else {
                R.string.library_smart_note
            },
        ),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = TvSpacing.xs),
    )
    // The count above is the device's; this line says so, and says where the rest comes from.
    if (state.catalogSupported) {
        Text(
            text = stringResource(R.string.library_smart_catalog_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = TvSpacing.lg),
        )
    }
}

/**
 * The genre chips, «الكل» first.
 *
 * The names come from the catalogue in the active language, so a chip is never a translation the
 * app invented. A flow, not a scroll row: a series can have twenty genres and the row must wrap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenreChips(
    genres: List<SmartListGenre>,
    selected: Set<Int>,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartOption(
            label = stringResource(R.string.library_smart_genre_any),
            selected = selected.isEmpty(),
            onSelect = { onSelect(null) },
        )
        genres.forEach { genre ->
            SmartOption(
                label = genre.name,
                selected = genre.id in selected,
                onSelect = { onSelect(genre.id) },
            )
        }
    }
}

/** One selectable rule value; a chip reads as a switch and stays remote-friendly at 48dp. */
@Composable
private fun SmartOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onSelect,
        label = { Text(text = label) },
        modifier = Modifier.heightIn(min = MinTouchTarget),
    )
}

@Composable
private fun SmartNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: Int,
    isError: Boolean,
    modifier: Modifier = Modifier,
    /** The box's own message; null when only another field of the same rule is wrong. */
    errorRes: Int? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = stringResource(label)) },
        supportingText = errorRes?.let { res ->
            { SmartErrorText(text = stringResource(res)) }
        },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
        ),
        modifier = modifier,
    )
}

@Composable
private fun SmartErrorText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.error,
    )
}

// ---- collapsed-row summaries: read from the same form values, never a second rule source ------

@Composable
private fun yearSummary(state: SmartListEditorUiState): String? {
    val from = state.yearFrom.trim()
    val to = state.yearTo.trim()
    return when {
        from.isNotEmpty() && to.isNotEmpty() && from == to ->
            stringResource(R.string.smart_list_name_year, from)
        from.isNotEmpty() && to.isNotEmpty() ->
            stringResource(R.string.smart_list_name_year_range, from, to)
        from.isNotEmpty() -> stringResource(R.string.smart_list_name_year_from, from)
        to.isNotEmpty() -> stringResource(R.string.smart_list_name_year_until, to)
        else -> null
    }
}

@Composable
private fun genreSummary(state: SmartListEditorUiState): String? {
    if (state.genreIds.isEmpty()) return null
    val joiner = stringResource(R.string.smart_list_name_genre_joiner)
    return state.genreIds.sorted().map { id ->
        state.genreLabels[id] ?: stringResource(R.string.smart_list_name_genre)
    }.joinToString(" $joiner ")
}

@Composable
private fun ratingsSummary(state: SmartListEditorUiState): String? {
    val parts = buildList {
        if (state.scope.supportsImdb) {
            state.minImdb.trim().takeIf { it.isNotEmpty() }?.let {
                add(stringResource(R.string.smart_list_name_imdb, it))
            }
            state.maxImdb.trim().takeIf { it.isNotEmpty() }?.let {
                add(stringResource(R.string.smart_list_name_imdb_max, it))
            }
        }
        state.minMyRating.trim().takeIf { it.isNotEmpty() }?.let {
            add(stringResource(R.string.smart_list_name_my_rating, it))
        }
        state.maxMyRating.trim().takeIf { it.isNotEmpty() }?.let {
            add(stringResource(R.string.smart_list_name_my_rating_max, it))
        }
        if (state.unrated) add(stringResource(R.string.smart_list_name_unrated))
        when (state.reviewed) {
            true -> add(stringResource(R.string.smart_list_name_reviewed))
            false -> add(stringResource(R.string.smart_list_name_unreviewed))
            null -> Unit
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(SMART_LIST_NAME_SEPARATOR)
}

@Composable
private fun statusSummary(state: SmartListEditorUiState): String? {
    val parts = buildList {
        if (state.scope.supportsWatchState) {
            when (state.watchState) {
                SmartListWatchState.UNWATCHED -> add(stringResource(R.string.smart_list_name_unwatched))
                SmartListWatchState.WATCHED -> add(stringResource(R.string.smart_list_name_watched))
                SmartListWatchState.IN_PROGRESS -> add(stringResource(R.string.smart_list_name_in_progress))
                SmartListWatchState.ANY -> Unit
            }
        }
        if (state.scope.supportsWatchlist) {
            when (state.inWatchlist) {
                true -> add(stringResource(R.string.smart_list_name_watchlist))
                false -> add(stringResource(R.string.smart_list_name_not_watchlist))
                null -> Unit
            }
        }
        when (state.liked) {
            true -> add(stringResource(R.string.smart_list_name_liked))
            false -> add(stringResource(R.string.smart_list_name_not_liked))
            null -> Unit
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(SMART_LIST_NAME_SEPARATOR)
}

@Composable
private fun librarySummary(state: SmartListEditorUiState): String? {
    val parts = buildList {
        if (state.scope.supportsLibrary) {
            when (state.inLibrary) {
                true -> add(stringResource(R.string.smart_list_name_in_library))
                false -> add(stringResource(R.string.smart_list_name_not_in_library))
                null -> Unit
            }
        }
        state.memberOfListId?.let { id ->
            val name = state.lists.firstOrNull { it.id == id }?.name
            add(
                if (name != null) {
                    stringResource(R.string.smart_list_name_member_of, name)
                } else {
                    stringResource(R.string.smart_list_name_member_of_unknown)
                },
            )
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(SMART_LIST_NAME_SEPARATOR)
}

@Composable
private fun historySummary(state: SmartListEditorUiState): String? {
    val parts = buildList {
        if (state.scope.supportsWatchedWithin) {
            state.watchedWithin.trim().takeIf { it.isNotEmpty() }?.let {
                add(stringResource(R.string.smart_list_name_watched_within, it))
            }
        }
        if (state.scope.supportsAddedWithin) {
            state.addedWithin.trim().takeIf { it.isNotEmpty() }?.let {
                add(stringResource(R.string.smart_list_name_added_within, it))
            }
        }
        state.ratedWithin.trim().takeIf { it.isNotEmpty() }?.let {
            add(stringResource(R.string.smart_list_name_rated_within, it))
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(SMART_LIST_NAME_SEPARATOR)
}

@Composable
private fun orderingSummary(state: SmartListEditorUiState): String? {
    val parts = buildList {
        if (state.sort != SmartListSort.RELEVANCE) {
            add(stringResource(state.sort.labelRes()))
        }
        state.limit.trim().takeIf { it.isNotEmpty() }?.let { count ->
            add(
                stringResource(
                    if (state.sort == SmartListSort.RATING ||
                        state.sort == SmartListSort.PUBLIC_RATING ||
                        state.sort == SmartListSort.RELEVANCE
                    ) {
                        R.string.smart_list_name_top
                    } else {
                        R.string.smart_list_name_first
                    },
                    count,
                ),
            )
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(SMART_LIST_NAME_SEPARATOR)
}

@Composable
private fun showSummary(state: SmartListEditorUiState): String? {
    val parts = buildList {
        state.showId?.let { id ->
            val title = state.shows.firstOrNull { it.id == id }?.title
            add(
                if (title != null) {
                    stringResource(R.string.smart_list_name_one_show, title)
                } else {
                    stringResource(R.string.smart_list_name_one_show_unknown)
                },
            )
        }
        state.seasonNumber.trim().takeIf { it.isNotEmpty() }?.let {
            add(stringResource(R.string.smart_list_name_season, it))
        }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(SMART_LIST_NAME_SEPARATOR)
}

/** A short description keeps the field from collapsing into one that looks empty. */
private const val SMART_DESCRIPTION_MIN_LINES = 1
private const val SMART_DESCRIPTION_MAX_LINES = 4
