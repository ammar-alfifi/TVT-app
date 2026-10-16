package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.feature.library.CustomListDetailUiState
import com.alfifi.tvtracker.feature.library.R

/** One custom list: its ordered items (drag to reorder), export and edit entry points. */
@Suppress("LongParameterList")
@Composable
internal fun CustomListDetailContent(
    state: CustomListDetailUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (ListItem) -> Unit,
    onItemClick: (ListItem) -> Unit,
    onSetItemRating: (ListItem, Double?) -> Unit,
    onExpand: (ListItem) -> Unit,
    onAddItems: () -> Unit,
    onExport: () -> Unit,
    onEdit: () -> Unit,
    onExportDismiss: () -> Unit,
    onCopySuccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                CustomListTopBar(
                    title = state.list?.name.orEmpty(),
                    onBack = onBack,
                    onAddItems = onAddItems,
                    onExport = onExport,
                    onEdit = onEdit,
                )
            },
        ) { padding ->
            ListItems(
                items = state.items,
                fields = state.list?.fields ?: ListField.DEFAULT,
                onMove = onMove,
                onRemove = onRemove,
                onItemClick = onItemClick,
                onSetItemRating = onSetItemRating,
                onExpand = onExpand,
                modifier = Modifier.padding(padding),
            )
        }

        val export = state.export
        if (export != null) {
            ExportListDialog(
                export = export,
                onDismiss = onExportDismiss,
                onCopySuccess = onCopySuccess,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomListTopBar(
    title: String,
    onBack: () -> Unit,
    onAddItems: () -> Unit,
    onExport: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        modifier = modifier,
        title = { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.library_editor_back),
                )
            }
        },
        actions = {
            IconButton(onClick = onAddItems) {
                Icon(
                    imageVector = Icons.Filled.PlaylistAdd,
                    contentDescription = stringResource(R.string.library_add_items_title),
                )
            }
            IconButton(onClick = onExport) {
                Icon(
                    imageVector = Icons.Filled.IosShare,
                    contentDescription = stringResource(R.string.library_export),
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = stringResource(R.string.library_list_rename),
                )
            }
        },
    )
}

@Composable
private fun ListItems(
    items: List<ListItem>,
    fields: Set<ListField>,
    onMove: (Int, Int) -> Unit,
    onRemove: (ListItem) -> Unit,
    onItemClick: (ListItem) -> Unit,
    onSetItemRating: (ListItem, Double?) -> Unit,
    onExpand: (ListItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        if (items.isEmpty()) {
            TvStateSection(
                title = stringResource(R.string.library_list_empty_title),
                description = stringResource(R.string.library_list_empty_desc),
            )
        } else {
            Text(
                text = stringResource(R.string.library_reorder_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            ReorderableItemList(
                items = items,
                fields = fields,
                onMove = onMove,
                onRemove = onRemove,
                onItemClick = onItemClick,
                onSetItemRating = onSetItemRating,
                onExpand = onExpand,
            )
        }
    }
}
