package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.feature.library.AddToListFeedback
import com.alfifi.tvtracker.feature.library.AddToListViewModel
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.delay

/**
 * Quick "add to list" sheet, hosted by the app graph and opened from the browse grid (long press)
 * and the details screen.
 *
 * A title's membership is a checkbox in meaning, not just in looks: each row is a `toggleable` with
 * the right role, every change is confirmed inline, and the create action is disabled until the
 * name is usable instead of failing silently on tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToListSheet(
    media: MediaSummary,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddToListViewModel = hiltViewModel(),
) {
    LaunchedEffect(media.mediaId, media.mediaType) { viewModel.load(media) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Opens expanded: the inline «إنشاء وإضافة» row sits at the bottom of the sheet, and a
    // half-height sheet put it below the fold where only dragging the sheet reaches it.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val feedback = state.feedback
    LaunchedEffect(feedback) {
        if (feedback == null) return@LaunchedEffect
        delay(FEEDBACK_DURATION_MS)
        viewModel.onFeedbackShown()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = LibrarySpacing.Screen)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = LibrarySpacing.Screen, end = LibrarySpacing.Tight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.library_add_to_list_title, media.title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.library_add_to_list_close),
                    )
                }
            }

            when {
                state.loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(LibrarySpacing.Section * 2),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        androidx.compose.material3.CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.library_add_to_list_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = LibrarySpacing.Item),
                        )
                    }
                }

                state.lists.isEmpty() -> Text(
                    text = stringResource(R.string.library_add_to_list_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = LibrarySpacing.Screen,
                        vertical = LibrarySpacing.Item,
                    ),
                )

                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = LISTS_MAX_HEIGHT),
                ) {
                    items(state.lists, key = { list -> list.id }) { list ->
                        ListToggleRow(
                            list = list,
                            isMember = list.id in state.memberListIds,
                            onClick = { viewModel.onToggleMembership(list.id) },
                        )
                    }
                }
            }

            feedback?.let { message ->
                Text(
                    text = when (message) {
                        is AddToListFeedback.Added ->
                            stringResource(R.string.library_add_to_list_added_named, message.listName)
                        is AddToListFeedback.Removed ->
                            stringResource(R.string.library_add_to_list_removed_named, message.listName)
                        is AddToListFeedback.WriteFailed ->
                            stringResource(R.string.library_pinned_write_failed)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    // A failure is not a confirmation: the module tints its error rows with the
                    // theme's error role already (ListItems, RatedEpisodes), so this one matches.
                    color = if (message is AddToListFeedback.WriteFailed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Tight),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = LibrarySpacing.Item))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LibrarySpacing.Screen),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
            ) {
                OutlinedTextField(
                    value = state.newListName,
                    onValueChange = viewModel::onNewListNameChange,
                    label = { Text(text = stringResource(R.string.library_add_to_list_new)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = viewModel::onCreateAndAdd,
                    enabled = state.canCreate,
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_add_to_list_create)) }
            }
        }
    }
}

@Composable
private fun ListToggleRow(
    list: CustomList,
    isMember: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        headlineContent = {
            Text(text = list.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(text = itemsCount(list.itemCount))
        },
        leadingContent = {
            Icon(imageVector = Icons.Filled.PlaylistAdd, contentDescription = null)
        },
        trailingContent = if (isMember) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.library_add_to_list_member),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        } else {
            null
        },
        colors = if (isMember) {
            ListItemDefaults.colors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                headlineColor = MaterialTheme.colorScheme.onPrimaryContainer,
                leadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            ListItemDefaults.colors()
        },
        modifier = modifier.toggleable(
            value = isMember,
            role = Role.Checkbox,
            onValueChange = { onClick() },
        ),
    )
}

private val LISTS_MAX_HEIGHT = 360.dp
private const val FEEDBACK_DURATION_MS = 2_500L
