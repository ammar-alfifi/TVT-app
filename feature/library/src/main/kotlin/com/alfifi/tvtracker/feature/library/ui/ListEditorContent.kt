@file:Suppress("TooManyFunctions") // one screen: its details, cover and save bar.

package com.alfifi.tvtracker.feature.library.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.feature.library.ListEditorUiState
import com.alfifi.tvtracker.feature.library.R

/**
 * Create/edit form for a custom list (name is required, description and cover are optional).
 *
 * The save action is a labelled button rather than a lone check mark, leaving with unsaved changes
 * asks first. The row is not configurable here: every list shows the same strip, so creating one is
 * only a name, a description and an optional cover.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListEditorContent(
    state: ListEditorUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onCoverChange: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDiscard by remember { mutableStateOf(false) }
    val requestBack = {
        if (state.dirty) confirmDiscard = true else onBack()
    }
    BackHandler(enabled = state.dirty) { confirmDiscard = true }

    Scaffold(
        modifier = modifier,
        topBar = {
            EditorTopBar(isNewList = state.listId == null, onBack = requestBack)
        },
        bottomBar = {
            if (state.loaded) {
                EditorSaveBar(onSave = onSave, enabled = !state.coverError)
            }
        },
    ) { padding ->
        if (!state.loaded) {
            LibraryLoadingState(
                label = stringResource(R.string.library_editor_loading),
                modifier = Modifier.padding(padding),
            )
        } else {
            ListEditorFields(
                state = state,
                onNameChange = onNameChange,
                onDescriptionChange = onDescriptionChange,
                onCoverChange = onCoverChange,
                onSave = onSave,
                modifier = Modifier.padding(padding),
            )
        }
    }

    if (confirmDiscard) {
        DiscardChangesDialog(
            onDiscard = {
                confirmDiscard = false
                onBack()
            },
            onKeepEditing = { confirmDiscard = false },
        )
    }
}

/** The app bar states whether this is a new list or an edit of one that already exists. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorTopBar(isNewList: Boolean, onBack: () -> Unit) {
    val titleRes = if (isNewList) {
        R.string.library_editor_new_title
    } else {
        R.string.library_editor_edit_title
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

/**
 * Saving is the only completion action of this screen, so it gets a full-width button within thumb
 * reach instead of one more word in the app bar.
 */
@Composable
private fun EditorSaveBar(
    onSave: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = modifier,
    ) {
        Button(
            onClick = onSave,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(
                    horizontal = LibrarySpacing.Screen,
                    vertical = LibrarySpacing.Item,
                )
                .heightIn(min = MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.library_editor_save_list))
        }
    }
}

/** Leaving with unsaved changes asks first — the form is long enough to lose work in. */
@Composable
private fun DiscardChangesDialog(
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(text = stringResource(R.string.library_editor_discard_title)) },
        text = { Text(text = stringResource(R.string.library_editor_discard_text)) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(text = stringResource(R.string.library_editor_discard_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(text = stringResource(R.string.library_editor_keep_editing))
            }
        },
    )
}

@Composable
private fun ListEditorFields(
    state: ListEditorUiState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onCoverChange: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Item),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
    ) {
        SectionTitle(text = stringResource(R.string.library_editor_section_details))
        ListEditorDetails(
            state = state,
            onNameChange = onNameChange,
            onDescriptionChange = onDescriptionChange,
            onCoverChange = onCoverChange,
            onSave = onSave,
        )
    }
}

/** The three inputs of the list: its name beside the cover, then the description and the cover link. */
@Composable
private fun ListEditorDetails(
    state: ListEditorUiState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onCoverChange: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            CoverPreview(url = state.coverUrl)
            OutlinedTextField(
                value = state.name,
                onValueChange = onNameChange,
                label = { Text(text = stringResource(R.string.library_editor_name)) },
                placeholder = { Text(text = stringResource(R.string.library_editor_name_hint)) },
                isError = state.nameError,
                singleLine = true,
                supportingText = if (state.nameError) {
                    { Text(text = stringResource(R.string.library_editor_name_required)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave() }),
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            value = state.description,
            onValueChange = onDescriptionChange,
            label = { Text(text = stringResource(R.string.library_editor_description)) },
            placeholder = { Text(text = stringResource(R.string.library_editor_description_hint)) },
            minLines = DESCRIPTION_MIN_LINES,
            modifier = Modifier.fillMaxWidth(),
        )
        EditorCoverField(
            url = state.coverUrl,
            isError = state.coverError,
            onUrlChange = onCoverChange,
        )
    }
}

/** The cover link: a URL, with the preview of what it will look like inside the field itself. */
@Composable
private fun EditorCoverField(
    url: String,
    isError: Boolean,
    onUrlChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = url,
        onValueChange = onUrlChange,
        label = { Text(text = stringResource(R.string.library_editor_cover)) },
        placeholder = { Text(text = stringResource(R.string.library_editor_cover_hint)) },
        singleLine = true,
        isError = isError,
        supportingText = if (isError) {
            { Text(text = stringResource(R.string.library_editor_cover_invalid)) }
        } else {
            null
        },
        trailingIcon = if (url.isNotEmpty()) {
            {
                IconButton(onClick = { onUrlChange("") }) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.library_editor_cover_clear),
                    )
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** The cover of the list as it will appear: a link loads, an empty field shows the empty frame. */
@Composable
private fun CoverPreview(url: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(COVER_PREVIEW_SIZE)
            .clip(MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isBlank()) {
            Icon(
                imageVector = Icons.Filled.Image,
                contentDescription = stringResource(R.string.library_editor_cover_preview),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TvRemoteImage(
                url = url,
                contentDescription = stringResource(R.string.library_editor_cover_preview),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private val COVER_PREVIEW_SIZE = 72.dp

private const val DESCRIPTION_MIN_LINES = 3
