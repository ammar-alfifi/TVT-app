package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.feature.library.AddItemOption
import com.alfifi.tvtracker.feature.library.AddItemsMode
import com.alfifi.tvtracker.feature.library.AddItemsUiState
import com.alfifi.tvtracker.feature.library.AddItemsViewModel
import com.alfifi.tvtracker.feature.library.R

/**
 * Unified "add items" sheet: free search, a paste box and the explicit expansion flow. Selected
 * items are inserted after the source item, without duplicates (MODIFICATIONS §2.4).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddItemsSheet(
    listId: Long,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddItemsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(listId) { viewModel.bind(listId) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            AddItemsHeader(state = state)

            if (state.mode == AddItemsMode.SEARCH) {
                AddItemsSearchFields(
                    query = state.query,
                    paste = state.paste,
                    error = state.error,
                    onQueryChange = viewModel::onQueryChange,
                    onPasteChange = viewModel::onPasteChange,
                    onPasteSubmit = viewModel::onPasteSubmit,
                )
            }

            AddItemsOptionList(
                loading = state.loading,
                options = state.options,
                selected = state.selected,
                onSelectAll = viewModel::onSelectAll,
                onToggle = viewModel::onToggle,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            AddItemsConfirmRow(canConfirm = state.canConfirm, onConfirm = viewModel::onConfirm)
        }
    }
}

@Composable
private fun AddItemsHeader(state: AddItemsUiState) {
    Text(
        text = state.expandTitle
            ?.takeIf { state.mode == AddItemsMode.EXPAND }
            ?.let { stringResource(R.string.library_add_items_expand_title, it) }
            ?: stringResource(R.string.library_add_items_title),
        style = MaterialTheme.typography.titleMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun AddItemsSearchFields(
    query: String,
    paste: String,
    error: Boolean,
    onQueryChange: (String) -> Unit,
    onPasteChange: (String) -> Unit,
    onPasteSubmit: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text(text = stringResource(R.string.library_add_items_search)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = paste,
                onValueChange = onPasteChange,
                placeholder = { Text(text = stringResource(R.string.library_add_items_paste)) },
                isError = error,
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onPasteSubmit) {
                Text(text = stringResource(R.string.library_add_items_paste_add))
            }
        }
        if (error) {
            Text(
                text = stringResource(R.string.library_add_items_error),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun AddItemsOptionList(
    loading: Boolean,
    options: List<AddItemOption>,
    selected: Set<String>,
    onSelectAll: () -> Unit,
    onToggle: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        } else if (options.isEmpty()) {
            Text(
                text = stringResource(R.string.library_add_items_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onSelectAll) {
                    Text(text = stringResource(R.string.library_add_items_select_all))
                }
                Text(
                    text = stringResource(
                        R.string.library_add_items_selected,
                        selected.size.toString(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            LazyColumn(modifier = Modifier.heightIn(max = OPTIONS_MAX_HEIGHT)) {
                items(options, key = { it.ref.itemKey }) { option ->
                    OptionRow(
                        option = option,
                        selected = option.ref.itemKey in selected,
                        onToggle = { onToggle(option.ref.itemKey) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AddItemsConfirmRow(canConfirm: Boolean, onConfirm: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        TextButton(
            onClick = onConfirm,
            enabled = canConfirm,
        ) {
            Text(text = stringResource(R.string.library_add_items_confirm))
        }
    }
}

@Composable
private fun OptionRow(
    option: AddItemOption,
    selected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        headlineContent = {
            Text(text = option.snapshot.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = option.snapshot.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
            { Text(text = subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        },
        leadingContent = {
            Checkbox(
                checked = option.alreadyAdded || selected,
                onCheckedChange = { if (!option.alreadyAdded) onToggle() },
                enabled = !option.alreadyAdded,
            )
        },
        trailingContent = if (option.alreadyAdded) {
            { Text(text = stringResource(R.string.library_add_items_added)) }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = modifier.clickable(enabled = !option.alreadyAdded, onClick = onToggle),
    )
}

private val OPTIONS_MAX_HEIGHT = 320.dp
