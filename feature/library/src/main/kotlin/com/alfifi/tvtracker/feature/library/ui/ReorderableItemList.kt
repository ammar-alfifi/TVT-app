package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.alfifi.tvtracker.core.domain.model.LibraryItem
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.feature.library.R
import kotlin.math.roundToInt

/**
 * Drag-to-reorder list. Rows keep a fixed height so the drop index is `offset / rowHeight`; the new
 * order is handed to [onMove], which persists it, so the arrangement survives rotation and process
 * death by construction (Room is the source of truth, not the composition).
 */
@Composable
internal fun ReorderableItemList(
    items: List<LibraryItem>,
    onMove: (Int, Int) -> Unit,
    onRemove: (LibraryItem) -> Unit,
    onItemClick: (LibraryItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowHeightPx = with(LocalDensity.current) { ROW_HEIGHT.toPx() }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    val dragOffset = remember { mutableFloatStateOf(0f) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
            val isDragging = draggingKey == item.key
            ListItemRow(
                item = item,
                isDragging = isDragging,
                offsetY = if (isDragging) dragOffset.floatValue else 0f,
                onClick = { onItemClick(item) },
                onRemove = { onRemove(item) },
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
}

@Composable
private fun ListItemRow(
    item: LibraryItem,
    isDragging: Boolean,
    offsetY: Float,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    dragState: DraggableState,
    onDragStart: () -> Unit,
    onDragStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            ItemPoster(item = item)
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.library_remove_item),
                )
            }
            DragHandle(dragState = dragState, onDragStart = onDragStart, onDragStop = onDragStop)
        }
    }
}

@Composable
private fun ItemPoster(item: LibraryItem, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(POSTER_HEIGHT)
            .aspectRatio(POSTER_ASPECT_RATIO)
            .clip(RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val poster = item.posterPath
        if (poster != null) {
            CoilAsyncPoster(
                path = poster,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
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

private val ROW_HEIGHT = 72.dp
private val POSTER_HEIGHT = 56.dp
private val ELEVATION = 4.dp
private val DRAG_HANDLE_SIZE = 48.dp
private const val POSTER_ASPECT_RATIO = 2f / 3f
