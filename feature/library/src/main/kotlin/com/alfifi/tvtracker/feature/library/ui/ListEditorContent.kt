package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.feature.library.ListEditorUiState
import com.alfifi.tvtracker.feature.library.R

/** Create/edit form for a custom list (name is required, description and cover are optional). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListEditorContent(
    state: ListEditorUiState,
    onBack: () -> Unit,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onCoverChange: (String) -> Unit,
    onToggleField: (ListField) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (state.listId == null) {
                                R.string.library_editor_new_title
                            } else {
                                R.string.library_editor_edit_title
                            },
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.library_editor_back),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onSave) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = stringResource(R.string.library_editor_save),
                        )
                    }
                },
            )
        },
    ) { padding ->
        ListEditorFields(
            state = state,
            onNameChange = onNameChange,
            onDescriptionChange = onDescriptionChange,
            onCoverChange = onCoverChange,
            onToggleField = onToggleField,
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
private fun ListEditorFields(
    state: ListEditorUiState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onCoverChange: (String) -> Unit,
    onToggleField: (ListField) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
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
        OutlinedTextField(
            value = state.coverUrl,
            onValueChange = onCoverChange,
            label = { Text(text = stringResource(R.string.library_editor_cover)) },
            placeholder = { Text(text = stringResource(R.string.library_editor_cover_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FieldSelector(fields = state.fields, onToggleField = onToggleField)
    }
}

/** Per-list visible fields (MODIFICATIONS §2.3): the same choice applies to every row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldSelector(
    fields: Set<ListField>,
    onToggleField: (ListField) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.library_editor_fields),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ListField.entries.forEach { field ->
                FilterChip(
                    selected = field in fields,
                    onClick = { onToggleField(field) },
                    label = { Text(text = field.label()) },
                )
            }
        }
    }
}

@Composable
private fun ListField.label(): String = when (this) {
    ListField.IMAGE -> stringResource(R.string.library_field_image)
    ListField.SUBTITLE -> stringResource(R.string.library_field_subtitle)
    ListField.WORK_TITLE -> stringResource(R.string.library_field_work)
    ListField.RATING -> stringResource(R.string.library_field_rating)
}

@Composable
private fun CoverPreview(url: String, modifier: Modifier = Modifier) {
    TvRemoteImage(
        url = url.takeIf { it.isNotBlank() },
        contentDescription = null,
        modifier = modifier
            .size(COVER_PREVIEW_SIZE)
            .clip(RoundedCornerShape(12.dp)),
    )
}

private val COVER_PREVIEW_SIZE = 72.dp
private const val DESCRIPTION_MIN_LINES = 3
