@file:Suppress("TooManyFunctions") // one screen: its sections, its two number rows and its save bar.

package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.SmartListField
import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.SmartListEditorUiState
import com.alfifi.tvtracker.feature.library.SmartListGenre
import com.alfifi.tvtracker.feature.library.SmartRuleField

/**
 * The rule editor of a smart list: a name, an optional description and the five conditions the
 * list is computed from.
 *
 * Every rule is optional and "empty" means off, so the screen opens as the widest possible list and
 * the user narrows it. The name follows the rules until they type one — a name the user chose must
 * never be rewritten by a later edit of the rules.
 *
 * One screen: its top bar, its form, its save bar and the discard dialog, each a named piece.
 */
@Suppress("LongMethod")
@Composable
internal fun SmartListEditorContent(
    state: SmartListEditorUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onScopeSelect: (SmartListScope) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onStatusSelect: (SmartListPersonalStatus) -> Unit,
    onGenreSelect: (Int?) -> Unit,
    onLibraryMembershipSelect: (Boolean?) -> Unit,
    onMemberListSelect: (Long?) -> Unit,
    onShowSelect: (Long?) -> Unit,
    onUnratedOnlyChange: () -> Unit,
    onReviewedOnlyChange: () -> Unit,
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
            LibraryLoadingState(
                label = stringResource(R.string.library_editor_loading),
                modifier = Modifier.padding(padding),
            )
        } else if (state.loadError) {
            LibraryErrorState(onRetry = onRetry, modifier = Modifier.padding(padding))
        } else {
            SmartEditorForm(
                state = state,
                onNameChange = onNameChange,
                onDescriptionChange = onDescriptionChange,
                onScopeSelect = onScopeSelect,
                onNumberChange = onNumberChange,
                onStatusSelect = onStatusSelect,
                onGenreSelect = onGenreSelect,
                onLibraryMembershipSelect = onLibraryMembershipSelect,
                onMemberListSelect = onMemberListSelect,
                onShowSelect = onShowSelect,
                onUnratedOnlyChange = onUnratedOnlyChange,
                onReviewedOnlyChange = onReviewedOnlyChange,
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

@Composable
private fun SmartEditorForm(
    state: SmartListEditorUiState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onScopeSelect: (SmartListScope) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onStatusSelect: (SmartListPersonalStatus) -> Unit,
    onGenreSelect: (Int?) -> Unit,
    onLibraryMembershipSelect: (Boolean?) -> Unit,
    onMemberListSelect: (Long?) -> Unit,
    onShowSelect: (Long?) -> Unit,
    onUnratedOnlyChange: () -> Unit,
    onReviewedOnlyChange: () -> Unit,
    onAnimeOnlyChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
        SmartKindAndYears(state, onScopeSelect, onNumberChange, onGenreSelect, onAnimeOnlyChange)
        SmartShowRule(state, onShowSelect)
        SmartMembershipRules(state, onLibraryMembershipSelect, onMemberListSelect)
        SmartScoresAndStatus(
            state = state,
            onNumberChange = onNumberChange,
            onStatusSelect = onStatusSelect,
            onUnratedOnlyChange = onUnratedOnlyChange,
            onReviewedOnlyChange = onReviewedOnlyChange,
        )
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
        supportingText = {
            Text(
                text = stringResource(
                    if (state.nameError) {
                        R.string.library_editor_name_required
                    } else {
                        R.string.library_smart_name_hint
                    },
                ),
            )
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
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** «أنمي فقط» spans both work kinds (unlike the genre rule); an episode scope can never hold it. */
@Composable
private fun SmartAnimeRule(
    state: SmartListEditorUiState,
    onAnimeOnlyChange: () -> Unit,
) {
    if (state.scope.animeSupported) {
        SmartSection(title = stringResource(R.string.library_smart_section_anime))
        SmartOption(
            label = stringResource(R.string.library_smart_anime_only),
            selected = state.animeOnly,
            onSelect = onAnimeOnlyChange,
        )
        Text(
            text = stringResource(R.string.library_smart_anime_only_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.fieldErrors[SmartListField.ANIME]?.let { messageRes ->
            SmartErrorText(text = stringResource(messageRes))
        }
    }
}

/** The kind of work and the release window, the two rules that read the catalog's own fields. */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("MultipleEmitters", "LongMethod") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartKindAndYears(
    state: SmartListEditorUiState,
    onScopeSelect: (SmartListScope) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onGenreSelect: (Int?) -> Unit,
    onAnimeOnlyChange: () -> Unit,
) {
    SmartSection(title = stringResource(R.string.library_smart_section_type))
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
            label = stringResource(R.string.library_smart_type_episode),
            selected = state.scope == SmartListScope.EPISODES,
            onSelect = { onScopeSelect(SmartListScope.EPISODES) },
        )
    }

    // Genre ids are per kind, so the chips appear exactly where a genre rule can be honoured.
    if (state.genreAvailable) {
        SmartSection(title = stringResource(R.string.library_smart_section_genre))
        GenreChips(
            genres = state.genres,
            selected = state.genreIds,
            onSelect = onGenreSelect,
        )
        state.fieldErrors[SmartListField.GENRE]?.let { messageRes ->
            SmartErrorText(text = stringResource(messageRes))
        }
    }

    SmartAnimeRule(state = state, onAnimeOnlyChange = onAnimeOnlyChange)

    SmartSection(title = stringResource(R.string.library_smart_section_years))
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

/** The two score bounds and the one watch-state rule. */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartScoresAndStatus(
    state: SmartListEditorUiState,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onStatusSelect: (SmartListPersonalStatus) -> Unit,
    onUnratedOnlyChange: () -> Unit,
    onReviewedOnlyChange: () -> Unit,
) {
    SmartSection(title = stringResource(R.string.library_smart_section_ratings))
    val episodes = state.scope == SmartListScope.EPISODES
    if (!episodes) SmartImdbField(state, onNumberChange)
    // «تقييمي» is one row — from and to — with its «غير مقيّم» chip directly under it (ش4).
    SmartMyRatingRow(state, onNumberChange)
    SmartRatingChips(
        unrated = state.unrated,
        reviewed = state.reviewed,
        onUnratedOnlyChange = onUnratedOnlyChange,
        onReviewedOnlyChange = onReviewedOnlyChange,
    )

    SmartHistoryRules(state = state, onNumberChange = onNumberChange)

    SmartStatusRules(
        state = state,
        episodes = episodes,
        onStatusSelect = onStatusSelect,
    )

    Text(
        text = stringResource(
            if (episodes) {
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

@Composable
private fun SmartSection(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = TvSpacing.xs),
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

/**
 * «حلقات مسلسل بعينه»: the shows the user is watching, offered only for an episode scope.
 *
 * The ids are never typed: the chips carry the titles the library already holds.
 */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartShowRule(state: SmartListEditorUiState, onShowSelect: (Long?) -> Unit) {
    if (state.scope != SmartListScope.EPISODES) return
    SmartSection(title = stringResource(R.string.library_smart_section_show))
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
}

/**
 * «في مكتبتي» / «من قائمة» — the two rules about where a row already lives.
 *
 * «من قائمة» offers the user's manual lists only: a smart list stores no rows, so naming one would
 * be a rule that can never match. A list deleted after the rule was saved is marked, not dropped.
 */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartMembershipRules(
    state: SmartListEditorUiState,
    onLibraryMembershipSelect: (Boolean?) -> Unit,
    onMemberListSelect: (Long?) -> Unit,
) {
    SmartSection(title = stringResource(R.string.library_smart_section_library))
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

    if (state.lists.isNotEmpty()) {
        SmartSection(title = stringResource(R.string.library_smart_section_member_of))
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

/** The watch-state chips; an episode has no watchlist row, so that choice is not offered. */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartStatusRules(
    state: SmartListEditorUiState,
    episodes: Boolean,
    onStatusSelect: (SmartListPersonalStatus) -> Unit,
) {
    SmartSection(title = stringResource(R.string.library_smart_section_status))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartListPersonalStatus.entries
            .filterNot { episodes && it == SmartListPersonalStatus.WATCHLIST }
            // «أتابعها الآن» says a show is being followed; a film scope has no such state.
            .filterNot {
                it == SmartListPersonalStatus.IN_PROGRESS && !state.scope.inProgressSupported
            }
            .forEach { status ->
                SmartOption(
                    label = stringResource(status.labelRes()),
                    selected = state.status == status,
                    onSelect = { onStatusSelect(status) },
                )
            }
    }
    if (state.statusConflict) {
        SmartErrorText(text = stringResource(R.string.library_smart_status_conflict))
    }
    state.fieldErrors[SmartListField.PERSONAL_STATUS]?.let {
        SmartErrorText(text = stringResource(it))
    }
}

/** The public score floor; it has its own row so «تقييمي» can be the two bounds alone. */
@Composable
private fun SmartImdbField(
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
 * The two one-chip states, directly under «تقييمي».
 *
 * A chip row cannot carry a supporting text, so the contradiction it may hold is said here.
 */
@Composable
private fun SmartRatingChips(
    unrated: Boolean,
    reviewed: Boolean,
    onUnratedOnlyChange: () -> Unit,
    onReviewedOnlyChange: () -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        SmartOption(
            label = stringResource(R.string.library_smart_unrated),
            selected = unrated,
            onSelect = onUnratedOnlyChange,
        )
        SmartOption(
            label = stringResource(R.string.library_smart_reviewed),
            selected = reviewed,
            onSelect = onReviewedOnlyChange,
        )
    }
}

/**
 * The two «خلال … يوم» windows, under their own heading.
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
    SmartSection(title = stringResource(R.string.library_smart_section_history))
    Row(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SmartNumberField(
            value = state.watchedWithin,
            onValueChange = { onNumberChange(SmartRuleField.WATCHED_WITHIN, it) },
            label = R.string.library_smart_watched_within,
            isError = SmartListField.WATCHED_WITHIN in state.fieldErrors,
            modifier = Modifier.weight(1f),
            errorRes = state.fieldErrors[SmartListField.WATCHED_WITHIN],
        )
        if (state.scope != SmartListScope.EPISODES) {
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

/** Keeps a one-line description from collapsing into a field that looks empty. */
private const val SMART_DESCRIPTION_MIN_LINES = 3

/** The Arabic label of each watch-state rule, from the strings file. */
private fun SmartListPersonalStatus.labelRes(): Int = when (this) {
    SmartListPersonalStatus.ANY -> R.string.library_smart_status_any
    SmartListPersonalStatus.UNWATCHED -> R.string.library_smart_status_unwatched
    SmartListPersonalStatus.WATCHED -> R.string.library_smart_status_watched
    SmartListPersonalStatus.IN_PROGRESS -> R.string.library_smart_status_in_progress
    SmartListPersonalStatus.WATCHLIST -> R.string.library_smart_status_watchlist
    SmartListPersonalStatus.LIKED -> R.string.library_smart_status_liked
}
