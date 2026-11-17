package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.feature.library.R

/**
 * The shape every picker inside the add sheet shares: a back header, section labels, empty/error
 * states, the select-all row, the transient banner and the pinned confirm bar.
 *
 * Seasons/episodes and characters drill down differently but must not look different — one file for
 * these pieces keeps the two flows honest and stops each section from growing its own copy.
 */
@Composable
internal fun PickerSelectAllRow(
    checked: Boolean,
    label: String,
    selectedCount: Int,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Tight)
            .heightIn(min = MinTouchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onToggle),
        )
        Text(
            text = stringResource(R.string.library_add_items_selected, selectedCount.toString()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun PickerHeader(
    backLabel: String,
    title: String,
    subtitle: String,
    posterPath: String?,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        TextButton(
            onClick = onBack,
            modifier = Modifier
                .padding(start = LibrarySpacing.Tight)
                .heightIn(min = MinTouchTarget),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(LibrarySpacing.Tight))
            Text(text = backLabel)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Tight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
        ) {
            ListItemImage(
                path = posterPath,
                contentDescription = null,
                modifier = Modifier
                    .width(HEADER_POSTER_WIDTH)
                    .height(HEADER_POSTER_HEIGHT)
                    .clip(RoundedCornerShape(POSTER_CORNER)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = LibrarySpacing.Screen,
            end = LibrarySpacing.Screen,
            top = LibrarySpacing.Item,
            bottom = LibrarySpacing.Tight,
        ),
    )
}

@Composable
internal fun HintText(title: String, description: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Section),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SearchFailedRow(title: String, description: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Section),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) { Text(text = stringResource(R.string.library_retry)) }
    }
}

@Composable
internal fun LoadingBox() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(LibrarySpacing.Section * 2),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
internal fun ErrorRow(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Section),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
    ) {
        Text(
            text = stringResource(R.string.library_episodes_load_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = MinTouchTarget),
        ) { Text(text = stringResource(R.string.library_episodes_retry)) }
    }
}

@Composable
internal fun MessageBanner(text: String, failed: Boolean = false) {
    // The same banner reports both outcomes, so the icon and the container follow the message:
    // a failed add used to print a green tick next to an error sentence.
    val container = if (failed) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val content = if (failed) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        color = container,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = LibrarySpacing.Tight),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LibrarySpacing.Item, vertical = LibrarySpacing.Tight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Tight),
        ) {
            Icon(
                imageVector = if (failed) Icons.Filled.Warning else Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = content,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = content,
            )
        }
    }
}

/**
 * The bottom bar for a selection step. It lives outside the scrolling list so the primary action is
 * always reachable no matter how many rows the step has.
 */
@Composable
internal fun PickerConfirmBar(
    selected: Int,
    canConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(modifier = Modifier.padding(vertical = LibrarySpacing.Item))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LibrarySpacing.Screen),
            horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) { Text(text = stringResource(R.string.library_add_items_close)) }
            Box(modifier = Modifier.weight(1f))
            Button(
                onClick = onConfirm,
                enabled = canConfirm,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(
                    text = if (selected > 0) {
                        stringResource(R.string.library_episodes_confirm, selected.toString())
                    } else {
                        stringResource(R.string.library_add_items_confirm)
                    },
                )
            }
        }
    }
}

private val HEADER_POSTER_WIDTH = 40.dp
private val HEADER_POSTER_HEIGHT = 60.dp
private val POSTER_CORNER = 6.dp
