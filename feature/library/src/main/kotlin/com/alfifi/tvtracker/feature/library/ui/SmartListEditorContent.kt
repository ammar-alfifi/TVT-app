@file:Suppress("TooManyFunctions") // one screen: its sections, its two number rows and its save bar.

package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.alfifi.tvtracker.core.domain.model.SmartListStatus
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.SmartListEditorUiState
import com.alfifi.tvtracker.feature.library.SmartRuleField

/**
 * The rule editor of a smart list: a name, an optional description and the five conditions the
 * list is computed from.
 *
 * Every rule is optional and "empty" means off, so the screen opens as the widest possible list and
 * the user narrows it. The name follows the rules until they type one — a name the user chose must
 * never be rewritten by a later edit of the rules.
 */
@Composable
internal fun SmartListEditorContent(
    state: SmartListEditorUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onMediaTypeSelect: (String?) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onStatusSelect: (SmartListStatus) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by remember { mutableStateOf(false) }
    val requestBack = { if (state.dirty) confirmDiscard = true else onBack() }
    BackHandler(enabled = state.dirty) { confirmDiscard = true }

    Scaffold(
        modifier = modifier,
        topBar = { SmartEditorTopBar(isNewList = state.listId == null, onBack = requestBack) },
        bottomBar = {
            if (state.loaded) {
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
        } else {
            SmartEditorForm(
                state = state,
                onNameChange = onNameChange,
                onDescriptionChange = onDescriptionChange,
                onMediaTypeSelect = onMediaTypeSelect,
                onNumberChange = onNumberChange,
                onStatusSelect = onStatusSelect,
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
                        start = LibrarySpacing.Screen,
                        end = LibrarySpacing.Screen,
                        top = LibrarySpacing.Item,
                    ),
                )
            }
            // The count lives with the save action so it stays visible while any rule is edited.
            if (matchCount != null) {
                Text(
                    text = stringResource(R.string.library_smart_preview_count, itemsCount(matchCount)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = LibrarySpacing.Screen,
                        end = LibrarySpacing.Screen,
                        top = LibrarySpacing.Item,
                    ),
                )
            }
            Button(
                onClick = onSave,
                enabled = enabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Item)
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
    onMediaTypeSelect: (String?) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onStatusSelect: (SmartListStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Item),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
    ) {
        SmartIdentityFields(state, onNameChange, onDescriptionChange)
        SmartKindAndYears(state, onMediaTypeSelect, onNumberChange)
        SmartScoresAndStatus(state, onNumberChange, onStatusSelect)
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

/** The kind of work and the release window, the two rules that read the catalog's own fields. */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartKindAndYears(
    state: SmartListEditorUiState,
    onMediaTypeSelect: (String?) -> Unit,
    onNumberChange: (SmartRuleField, String) -> Unit,
) {
    SmartSection(title = stringResource(R.string.library_smart_section_type))
    SmartOption(
        label = stringResource(R.string.library_smart_type_all),
        selected = state.mediaType == null,
        onSelect = { onMediaTypeSelect(null) },
    )
    SmartOption(
        label = stringResource(R.string.library_smart_type_movie),
        selected = state.mediaType == SmartListRules.MEDIA_TYPE_MOVIE,
        onSelect = { onMediaTypeSelect(SmartListRules.MEDIA_TYPE_MOVIE) },
    )
    SmartOption(
        label = stringResource(R.string.library_smart_type_tv),
        selected = state.mediaType == SmartListRules.MEDIA_TYPE_TV,
        onSelect = { onMediaTypeSelect(SmartListRules.MEDIA_TYPE_TV) },
    )
    SmartOption(
        label = stringResource(R.string.library_smart_type_episode),
        selected = state.mediaType == SmartListRules.MEDIA_TYPE_EPISODE,
        onSelect = { onMediaTypeSelect(SmartListRules.MEDIA_TYPE_EPISODE) },
    )

    SmartSection(title = stringResource(R.string.library_smart_section_years))
    Row(
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        modifier = Modifier.fillMaxWidth(),
    ) {
        SmartNumberField(
            value = state.yearFrom,
            onValueChange = { onNumberChange(SmartRuleField.YEAR_FROM, it) },
            label = R.string.library_smart_year_from,
            isError = state.yearError,
            modifier = Modifier.weight(1f),
        )
        SmartNumberField(
            value = state.yearTo,
            onValueChange = { onNumberChange(SmartRuleField.YEAR_TO, it) },
            label = R.string.library_smart_year_to,
            isError = state.yearError,
            modifier = Modifier.weight(1f),
        )
    }
    if (state.yearError) {
        SmartErrorText(text = stringResource(R.string.library_smart_year_error))
    }
}

/** The two score floors and the one watch-state rule. */
@Suppress("MultipleEmitters") // one fragment of the form: it emits its parent Column's rows.
@Composable
private fun SmartScoresAndStatus(
    state: SmartListEditorUiState,
    onNumberChange: (SmartRuleField, String) -> Unit,
    onStatusSelect: (SmartListStatus) -> Unit,
) {
    SmartSection(title = stringResource(R.string.library_smart_section_ratings))
    val episodes = state.mediaType == SmartListRules.MEDIA_TYPE_EPISODE
    Row(
        horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (!episodes) {
            SmartNumberField(
                value = state.minImdb,
                onValueChange = { onNumberChange(SmartRuleField.MIN_IMDB, it) },
                label = R.string.library_smart_min_imdb,
                isError = state.ratingError,
                modifier = Modifier.weight(1f),
            )
        }
        SmartNumberField(
            value = state.minUserRating,
            onValueChange = { onNumberChange(SmartRuleField.MIN_USER_RATING, it) },
            label = R.string.library_smart_min_mine,
            isError = state.ratingError,
            modifier = Modifier.weight(1f),
        )
    }
    if (state.ratingError) {
        SmartErrorText(text = stringResource(R.string.library_smart_rating_error))
    }

    SmartSection(title = stringResource(R.string.library_smart_section_status))
    SmartListStatus.entries
        // An episode has no watchlist row; offering it would promise a list that stays empty.
        .filterNot { episodes && it == SmartListStatus.WATCHLIST }
        .forEach { status ->
            SmartOption(
                label = stringResource(status.labelRes()),
                selected = state.status == status,
                onSelect = { onStatusSelect(status) },
            )
        }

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
        modifier = Modifier.padding(bottom = LibrarySpacing.FabInset),
    )
}

@Composable
private fun SmartSection(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = LibrarySpacing.Item),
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
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = stringResource(label)) },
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
private fun SmartListStatus.labelRes(): Int = when (this) {
    SmartListStatus.ANY -> R.string.library_smart_status_any
    SmartListStatus.UNWATCHED -> R.string.library_smart_status_unwatched
    SmartListStatus.WATCHED -> R.string.library_smart_status_watched
    SmartListStatus.WATCHLIST -> R.string.library_smart_status_watchlist
    SmartListStatus.LIKED -> R.string.library_smart_status_liked
}
