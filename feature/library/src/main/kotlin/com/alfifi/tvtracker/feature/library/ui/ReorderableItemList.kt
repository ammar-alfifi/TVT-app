@file:Suppress("TooManyFunctions")

package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.android.awaitFrame
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * The drag's own state: the row that moves and how far it has travelled.
 *
 * It travels as one holder so the mutable state stays out of the composable signatures, and so the
 * helpers that need the offset read the same value the list draws.
 */
private class DragState {
    val key = mutableStateOf<Any?>(null)
    var offset by mutableFloatStateOf(0f)
}

/**
 * Drag-to-reorder rows across all item kinds.
 *
 * Rows grow with their content, so the drop index is read from the *measured* positions of the
 * visible rows instead of dividing the drag offset by one row height — that old approach drifted as
 * soon as two rows differed in height. Dragging near the top or bottom edge scrolls the list, which
 * is what makes reordering a 100-item list possible at all.
 *
 * Dragging is never the only way to move an item: the same row offers «نقل لأعلى/لأسفل» in its
 * overflow and as accessibility actions on the handle.
 *
 * The handle only exists while the list is in the user's own order — a drag under another sort
 * would write an order the sort throws away again.
 */
@Composable
internal fun ReorderableItemList(
    items: List<ListItem>,
    modes: ListModes,
    callbacks: ItemCallbacks,
    onMove: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    header: (@Composable () -> Unit)? = null,
) {
    val drag = remember { DragState() }
    val haptics = LocalHapticFeedback.current
    val dropIndex = dropTargetOf(listState, items, drag)
    // The drop is resolved from the key that sits under the finger, not from the lazy index of the
    // row: the list carries a full-width header as its first item, so a raw index is off by one for
    // every row below it, and the last row is never reachable.
    val finishDrag: () -> Unit = {
        val key = drag.key.value
        val source = items.indexOfDropKey(key)
        val target = items.indexOfDropKey(dropTargetKey(listState, key, drag.offset))
        if (source >= 0 && target >= 0 && target != source) onMove(source, target)
        drag.key.value = null
        drag.offset = 0f
    }

    AutoScrollWhileDragging(drag = drag, listState = listState)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(
            start = LibrarySpacing.Screen,
            end = LibrarySpacing.Screen,
            top = LibrarySpacing.Item,
            bottom = LibrarySpacing.FabSpace,
        ),
        verticalArrangement = Arrangement.spacedBy(LibrarySpacing.Item),
    ) {
        // The header is the first row of the list, so it scrolls away with it while the compact
        // app bar stays on screen.
        if (header != null) {
            item(key = HEADER_KEY) { header() }
        }
        itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
            DraggableRow(
                index = index,
                lastIndex = items.lastIndex,
                item = item,
                modes = modes,
                callbacks = callbacks,
                drag = drag,
                isDropTarget = drag.key.value != item.key && dropIndex == index,
                onMove = onMove,
                onDragStart = {
                    drag.key.value = item.key
                    drag.offset = 0f
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDragStop = finishDrag,
            )
        }
    }
}

/** One row of the list, with the move neighbours and the drag state around it. */
@Composable
private fun DraggableRow(
    index: Int,
    lastIndex: Int,
    item: ListItem,
    modes: ListModes,
    callbacks: ItemCallbacks,
    drag: DragState,
    isDropTarget: Boolean,
    onMove: (Int, Int) -> Unit,
    onDragStart: () -> Unit,
    onDragStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Reordering is off while the selection mode holds the taps.
    val canMove = modes.reorderEnabled && !modes.selectionMode
    ListItemRow(
        item = item,
        modes = modes,
        actions = itemActions(item = item, modes = modes, callbacks = callbacks),
        isDragging = drag.key.value == item.key,
        isDropTarget = isDropTarget,
        offsetY = if (drag.key.value == item.key) drag.offset else 0f,
        onMoveUp = if (canMove && index > 0) {
            { onMove(index, index - 1) }
        } else {
            null
        },
        onMoveDown = if (canMove && index < lastIndex) {
            { onMove(index, index + 1) }
        } else {
            null
        },
        dragState = rememberDraggableState { delta -> drag.offset += delta },
        onDragStart = onDragStart,
        onDragStop = onDragStop,
        modifier = modifier,
    )
}

/**
 * Auto-scroll while the dragged row sits near an edge; the drag offset follows the scroll so the
 * row stays under the finger.
 */
@Composable
private fun AutoScrollWhileDragging(
    drag: DragState,
    listState: LazyListState,
) {
    LaunchedEffect(drag.key.value) {
        val key = drag.key.value ?: return@LaunchedEffect
        while (true) {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: break
            val center = item.offset + item.size / 2f + drag.offset
            val topEdge = info.viewportStartOffset + AUTOSCROLL_EDGE_PX
            val bottomEdge = info.viewportEndOffset - AUTOSCROLL_EDGE_PX
            val delta = when {
                center < topEdge -> -AUTOSCROLL_STEP_PX
                center > bottomEdge -> AUTOSCROLL_STEP_PX
                else -> 0f
            }
            if (delta != 0f) {
                listState.scrollBy(delta)
                drag.offset += delta
            }
            awaitFrame()
        }
    }
}

/**
 * The row under the dragged centre.
 *
 * It is derived, not keyed on the live offset: recomposing the whole list on every pixel of a drag
 * is what makes 100 rows stutter. Only a change of the target row invalidates the item content.
 *
 * The answer is an index into [items] — not into the lazy list, which also holds the header — so a
 * row is drawn as the target exactly when the finger is over it.
 */
@Composable
private fun dropTargetOf(
    listState: LazyListState,
    items: List<ListItem>,
    drag: DragState,
): Int? {
    val state = remember(listState, items) {
        derivedStateOf {
            val key = drag.key.value
            if (items.none { item -> item.key == key }) {
                null
            } else {
                items.indexOfDropKey(dropTargetKey(listState, key, drag.offset)).takeIf { it >= 0 }
            }
        }
    }
    return state.value
}

/**
 * The position in [items] of the row a drop names.
 *
 * The header is not an item of the list, but it is the row above the first one: dropping on it
 * means "put it first", which is exactly what a user dragging a row to the top expects.
 */
private fun List<ListItem>.indexOfDropKey(key: Any?): Int = when (key) {
    null -> -1
    HEADER_KEY -> 0
    else -> indexOfFirst { item -> item.key == key }
}

/**
 * The key of the row under the dragged centre, in the same coordinate space as the list's layout
 * info. Returns null when no other row covers the centre (e.g. the drag is past the end of the
 * list).
 *
 * The key — not the index — is what travels back: a lazy index counts the header as its first item,
 * so it is one more than the item's own position for every row of this screen.
 */
private fun dropTargetKey(
    listState: LazyListState,
    draggingKey: Any?,
    offset: Float,
): Any? {
    val dragged = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggingKey }
    val center = dragged?.let { it.offset + it.size / 2f + offset }
    return center?.let { point ->
        listState.layoutInfo.visibleItemsInfo.firstOrNull { row ->
            row.key != draggingKey &&
                point >= row.offset.toFloat() &&
                point < (row.offset + row.size).toFloat()
        }
    }?.key
}

/**
 * One row: a backdrop, the poster, one line of identity and the user's own line.
 *
 * A selected row is framed rather than dimmed, and the pick box sits above the poster in the start
 * corner so it never covers the title.
 */
@Composable
private fun ListItemRow(
    item: ListItem,
    modes: ListModes,
    actions: ItemActions,
    isDragging: Boolean,
    isDropTarget: Boolean,
    offsetY: Float,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    dragState: DraggableState,
    onDragStart: () -> Unit,
    onDragStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        border = rowBorder(isSelected = item.key in modes.selectedKeys, isDropTarget = isDropTarget),
        tonalElevation = if (isDragging) ELEVATION else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer { translationY = offsetY },
    ) {
        Box {
            RowBackdrop(item = item, modifier = Modifier.matchParentSize())
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    // The content fixes the row height; every poster then fills that exact height.
                    .heightIn(min = ROW_MIN_HEIGHT)
                    .height(IntrinsicSize.Min)
                    .semantics {
                        if (modes.selectionMode) selected = item.key in modes.selectedKeys
                    }
                    .combinedClickable(
                        onClick = actions.onClick,
                        onLongClick = actions.onLongClick,
                        role = if (modes.selectionMode) Role.Checkbox else Role.Button,
                    ),
            ) {
                RowPoster(
                    item = item,
                    modes = modes,
                    onToggleSelection = actions.onToggleSelection,
                    modifier = Modifier
                        .width(ROW_POSTER_WIDTH + POSTER_MARGIN)
                        .height(POSTER_HEIGHT),
                )
                RowInfo(
                    item = item,
                    modes = modes,
                    actions = actions,
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                    dragState = dragState,
                    onDragStart = onDragStart,
                    onDragStop = onDragStop,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * The wide still behind a row. Only landscape art belongs here: a title without one keeps the
 * row's own surface, because the poster would be the wrong shape and a blurred copy of it reads as
 * a mistake rather than as art.
 */
@Composable
private fun RowBackdrop(item: ListItem, modifier: Modifier = Modifier) {
    val still = item.meta?.stillPath?.takeIf { it.isNotBlank() } ?: return
    val url = if (isDirectImage(still)) still else TmdbImages.backdrop(still)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(modifier) {
        TvRemoteImage(
            url = url,
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
        )
        Box(modifier = Modifier.matchParentSize().background(artScrim(rtl)))
    }
}

/**
 * The poster at the row's start (right, in Arabic), flush with the row edges and as tall as the
 * content: the primary image on top (60%) and, when the item has a second image, the secondary
 * below it (40%). No side margin — the image is the edge; the row shape clips its outer corners.
 */
@Composable
private fun RowPoster(
    item: ListItem,
    modes: ListModes,
    onToggleSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val split = item.showsSecondaryPoster
    Column(
        verticalArrangement = Arrangement.spacedBy(POSTER_GAP),
        modifier = modifier.padding(
            start = POSTER_MARGIN,
            top = POSTER_MARGIN,
            bottom = POSTER_MARGIN,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (split) PRIMARY_SHARE else 1f)
                .clip(MaterialTheme.shapes.medium),
        ) {
            ListItemImage(
                path = item.effectiveImagePath,
                contentDescription = item.title,
                modifier = Modifier.fillMaxSize(),
            )
            if (modes.selectionMode) {
                SelectionCheckbox(
                    checked = item.key in modes.selectedKeys,
                    onCheckedChange = onToggleSelection,
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }
        }
        if (split) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(SECONDARY_SHARE)
                    .clip(MaterialTheme.shapes.medium),
            ) {
                ListItemImage(
                    path = item.secondaryImagePath,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * The row's content: identity, genre, the metadata line and the user's own ratings/review.
 *
 * Everything the list can show is on this strip; there is no second expansion. The three switches
 * only drop the optional pieces, while the review stays because it is the user's own note.
 */
@Composable
private fun RowInfo(
    item: ListItem,
    modes: ListModes,
    actions: ItemActions,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    dragState: DraggableState,
    onDragStart: () -> Unit,
    onDragStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trailing: @Composable () -> Unit = {
        when {
            modes.selectionMode -> Unit
            // A computed row carries no edits of its own; hiding it from the list is the one
            // exception, and only when the screen can actually hide.
            modes.readOnly -> actions.onHide?.let { hide ->
                SmartItemMenuButton(item = item, onHide = hide)
            }
            modes.reorderMode -> DragHandle(
                dragState = dragState,
                onDragStart = onDragStart,
                onDragStop = onDragStop,
                onMoveUp = onMoveUp,
                onMoveDown = onMoveDown,
            )
            else -> ItemMenuButton(
                item = item,
                onRate = actions.onRate,
                onLike = actions.onLike,
                onEditImages = actions.onEditImages,
                onRemove = actions.onRemove,
                onMoveUp = onMoveUp,
                onMoveDown = onMoveDown,
                onToggleCover = actions.onToggleCover,
                isCover = actions.isCover,
            )
        }
    }
    RowSummary(
        item = item,
        modes = modes,
        trailing = trailing,
        modifier = modifier.padding(
            start = LibrarySpacing.Section,
            end = LibrarySpacing.Tight,
            top = LibrarySpacing.Tight,
            bottom = LibrarySpacing.Item,
        ),
    )
}

/** The strip: title, genre, the age/length/year line, the public score and the user's review. */
@Composable
private fun RowSummary(
    item: ListItem,
    modes: ListModes,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailing()
        }
        RowSubtitle(item = item)
        RowMeta(item = item)
        PersonalRatingLine(
            item = item,
            publicRating = item.meta?.rating,
            modifier = Modifier.padding(top = LibrarySpacing.Tight),
        )
        modes.dateLabelRes?.let { labelRes -> RowDate(item = item, labelRes = labelRes) }
    }
}

/**
 * The one date the list is about, under the score stack: when it was added, watched or rated.
 *
 * The mapping never guesses — a pinned row carries exactly one of the three stamps (see
 * `LibraryEntry.toRow`), so the label the screen passed always matches the date it reads.
 */
@Composable
private fun RowDate(item: ListItem, labelRes: Int, modifier: Modifier = Modifier) {
    val stamp = item.watchedDate ?: item.ratedAt ?: item.addedAt.takeIf { it > 0 } ?: return
    Text(
        text = stringResource(labelRes, formatListDate(stamp)),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(top = LibrarySpacing.Tight),
    )
}

/** The platform's medium date in the user's order, with Latin digits like every other number. */
internal fun formatListDate(timestamp: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault().withWesternDigits())
        .format(Date(timestamp))

/**
 * The line under the title. A season, episode or character leads with the work it belongs to —
 * that is what identifies it — and keeps the genre beside it; a title leads with its genre, and a
 * person with the department TMDB reports.
 */
@Composable
private fun RowSubtitle(item: ListItem, modifier: Modifier = Modifier) {
    val work = item.workTitle?.takeIf { it.isNotBlank() }
    val genre = item.meta?.genres?.firstOrNull()
        ?.takeIf { it.isNotBlank() }
        ?.let { genreLabel(it) }
    val network = item.meta?.network?.takeIf { it.isNotBlank() }
    val subtitle = item.subtitle?.takeIf { it.isNotBlank() }
    val text = when {
        work != null && genre != null -> "$work · $genre"
        work != null -> work
        genre != null -> genre
        network != null -> network
        subtitle != null -> subtitle
        else -> return
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(top = 1.dp),
    )
}

/** Age rating, episode/film length and year — one quiet metadata line under the identity. */
@Composable
private fun RowMeta(item: ListItem, modifier: Modifier = Modifier) {
    val meta = item.meta
    val pieces = buildList {
        meta?.ageRating?.takeIf { it.isNotBlank() }?.let(::add)
        meta?.runtimeMinutes?.takeIf { it > 0 }?.let {
            add(stringResource(R.string.library_row_minutes, it.toString()))
        }
        meta?.year?.let { add(it.toString()) }
    }
    if (pieces.isEmpty()) return
    Text(
        text = pieces.joinToString(ROW_META_SEPARATOR),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth().padding(top = 2.dp),
    )
}

/** A veil that keeps the text readable while the backdrop still reads as a photograph. */
@Composable
private fun artScrim(rtl: Boolean): Brush {
    // The dense edge sits behind the score/menu rail, which is the *end* of the row.
    val veil = MaterialTheme.colorScheme.surface
    val stops = if (rtl) {
        arrayOf(0f to 0.95f, 0.55f to 0.86f, 1f to 0.55f)
    } else {
        arrayOf(0f to 0.55f, 0.45f to 0.86f, 1f to 0.95f)
    }
    return Brush.horizontalGradient(*stops.map { (at, alpha) -> at to veil.copy(alpha = alpha) }.toTypedArray())
}

/** A picked row keeps the primary frame; a drop target only changes the surface tone. */
@Composable
private fun rowBorder(isSelected: Boolean, isDropTarget: Boolean): BorderStroke? = when {
    isSelected || isDropTarget -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    else -> null
}

/**
 * The handle is a full 48dp target, and it exposes the same two moves as accessibility actions so the
 * reorder is reachable without a drag gesture. It only exists inside the reorder mode.
 */
@Composable
private fun DragHandle(
    dragState: DraggableState,
    onDragStart: () -> Unit,
    onDragStop: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val upLabel = stringResource(R.string.library_move_up)
    val downLabel = stringResource(R.string.library_move_down)
    val actions = buildList {
        if (onMoveUp != null) {
            add(
                CustomAccessibilityAction(upLabel) {
                    onMoveUp()
                    true
                },
            )
        }
        if (onMoveDown != null) {
            add(
                CustomAccessibilityAction(downLabel) {
                    onMoveDown()
                    true
                },
            )
        }
    }
    Box(
        modifier = modifier
            .size(MinTouchTarget)
            .semantics { customActions = actions }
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

private val ROW_MIN_HEIGHT = 144.dp
private val ROW_POSTER_WIDTH = 100.dp
private val POSTER_MARGIN = 4.dp
private val POSTER_GAP = 2.dp
private val POSTER_HEIGHT = ROW_POSTER_WIDTH / ROW_POSTER_RATIO + POSTER_MARGIN * 2 + POSTER_GAP
private const val PRIMARY_SHARE = 0.6f
private const val SECONDARY_SHARE = 0.4f
private val ELEVATION = 4.dp

/** `.list-item .series-poster-wrapper { aspect-ratio: 2/3 }`. */
private const val ROW_POSTER_RATIO = 2f / 3f

/** The metadata values the strip joins with a middle dot, exactly like the reference row. */
private const val ROW_META_SEPARATOR = " · "

/** Edge band, in pixels, that starts auto-scrolling, and the per-frame step. */
private const val AUTOSCROLL_EDGE_PX = 96f

private const val AUTOSCROLL_STEP_PX = 12f
