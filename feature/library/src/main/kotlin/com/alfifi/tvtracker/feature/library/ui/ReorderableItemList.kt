package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.feature.library.R
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Drag-to-reorder list across all six item kinds. Rows keep a fixed height so the drop index is
 * `offset / rowHeight`; the new order is handed to [onMove], which persists it (Room is the source
 * of truth, so the arrangement survives rotation and process death).
 */
@Composable
internal fun ReorderableItemList(
    items: List<ListItem>,
    fields: Set<ListField>,
    onMove: (Int, Int) -> Unit,
    onRemove: (ListItem) -> Unit,
    onItemClick: (ListItem) -> Unit,
    onSetItemRating: (ListItem, Double?) -> Unit,
    onExpand: (ListItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowHeightPx = with(LocalDensity.current) { ROW_HEIGHT.toPx() }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    val dragOffset = remember { mutableFloatStateOf(0f) }
    var ratingTarget by remember { mutableStateOf<ListItem?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
            val isDragging = draggingKey == item.key
            ListItemRow(
                item = item,
                fields = fields,
                isDragging = isDragging,
                offsetY = if (isDragging) dragOffset.floatValue else 0f,
                onClick = { onItemClick(item) },
                onRate = { ratingTarget = item },
                onRemove = { onRemove(item) },
                onExpand = { onExpand(item) },
                dragState = rememberDraggableState { delta -> dragOffset.floatValue += delta },
                onDragStart = {
                    draggingKey = item.key
                    dragOffset.floatValue = 0f
                },
                onDragStop = {
                    val moved = (dragOffset.floatValue / rowHeightPx).roundToInt()
                    if (moved != 0) onMove(index, index + moved)
                    draggingKey = null
                    dragOffset.floatValue = 0f
                },
            )
        }
    }

    ratingTarget?.let { target ->
        RatingDialog(
            item = target,
            onDismiss = { ratingTarget = null },
            onConfirm = { rating ->
                onSetItemRating(target, rating)
                ratingTarget = null
            },
        )
    }
}

@Composable
private fun ListItemRow(
    item: ListItem,
    fields: Set<ListField>,
    isDragging: Boolean,
    offsetY: Float,
    onClick: () -> Unit,
    onRate: () -> Unit,
    onRemove: () -> Unit,
    onExpand: () -> Unit,
    dragState: DraggableState,
    onDragStart: () -> Unit,
    onDragStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        color = if (isDragging) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surface
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = if (isDragging) ELEVATION else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer { translationY = offsetY },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (ListField.IMAGE in fields) {
                ItemImage(item = item)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (ListField.SUBTITLE in fields) {
                    item.subtitle?.takeIf { it.isNotBlank() }?.let { subtitle ->
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (ListField.WORK_TITLE in fields) {
                    item.workTitle?.takeIf { it.isNotBlank() }?.let { work ->
                        Text(
                            text = stringResource(R.string.library_item_in_work, work),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (ListField.RATING in fields) {
                item.personalRating?.takeIf { it > 0.0 }?.let { rating ->
                    RatingChip(rating = rating)
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.library_item_more),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.library_item_rate)) },
                        onClick = {
                            menuOpen = false
                            onRate()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.library_item_expand)) },
                        onClick = {
                            menuOpen = false
                            onExpand()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.library_remove_item)) },
                        onClick = {
                            menuOpen = false
                            onRemove()
                        },
                    )
                }
            }
            DragHandle(dragState = dragState, onDragStart = onDragStart, onDragStop = onDragStop)
        }
    }
}

@Composable
private fun RatingChip(rating: Double, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(50),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = String.format(Locale.US, "%.1f", rating),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ItemImage(item: ListItem, modifier: Modifier = Modifier) {
    val image = item.effectiveImagePath
    Box(
        modifier = modifier
            .width(imageWidth(item.imageKind))
            .aspectRatio(aspectRatio(item.imageKind))
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            CoilAsyncPoster(
                path = image,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = item.title.firstOrNull()?.toString() ?: "?",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DragHandle(
    dragState: DraggableState,
    onDragStart: () -> Unit,
    onDragStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(DRAG_HANDLE_SIZE)
            .draggable(
                orientation = Orientation.Vertical,
                state = dragState,
                onDragStarted = { onDragStart() },
                onDragStopped = { onDragStop() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.DragHandle,
            contentDescription = stringResource(R.string.library_drag_handle),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Half-star rating dialog for a single list item. */
@Composable
private fun RatingDialog(
    item: ListItem,
    onDismiss: () -> Unit,
    onConfirm: (Double?) -> Unit,
) {
    var rating by remember { mutableFloatStateOf(item.personalRating?.toFloat() ?: 0f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (index in 1..MAX_STARS) {
                        IconButton(
                            onClick = {
                                val value = index.toFloat()
                                rating = if (rating == value) 0f else value
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = if (rating >= index - 0.5f) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(rating.takeIf { it > 0f }?.toDouble()) }) {
                Text(text = stringResource(R.string.library_rating_save))
            }
        },
        dismissButton = {
            TextButton(onClick = { onConfirm(null) }) {
                Text(text = stringResource(R.string.library_rating_clear))
            }
        },
    )
}

private fun imageWidth(kind: ListImageKind) = when (kind) {
    ListImageKind.PROFILE -> 40.dp
    else -> 56.dp
}

private fun aspectRatio(kind: ListImageKind): Float = when (kind) {
    ListImageKind.POSTER -> 2f / 3f
    ListImageKind.STILL, ListImageKind.BACKDROP -> 16f / 9f
    ListImageKind.PROFILE -> 1f
}

private const val MAX_STARS = 5
private val ROW_HEIGHT = 84.dp
private val ELEVATION = 4.dp
private val DRAG_HANDLE_SIZE = 44.dp
