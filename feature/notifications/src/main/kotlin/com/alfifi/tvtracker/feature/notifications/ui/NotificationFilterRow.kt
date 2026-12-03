package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.NotificationFilter
import com.alfifi.tvtracker.feature.notifications.NotificationsUiState

/**
 * A single scrollable chip row. The counts come from the repository's unread-counts API, so they
 * stay correct even when a chip's rows are not inside the loaded page.
 *
 * The row scrolls, so the last chip is always half off the edge; a short fade on that edge is what
 * tells the reader it continues. Without it a cut-off «أشخاص» chip reads as a chip the app could
 * not draw.
 */
@Composable
internal fun NotificationFilterRow(
    state: NotificationsUiState,
    onFilterSelect: (NotificationFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val edgeColor = MaterialTheme.colorScheme.surface
    Box(modifier = modifier.fillMaxWidth()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                start = TvSpacing.sm,
                top = TvSpacing.xxs,
                end = TvSpacing.lg,
                bottom = TvSpacing.xxs,
            ),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            items(NotificationFilter.entries, key = { filter -> filter.name }) { filter ->
                val count = state.unreadOf(filter)
                FilterChip(
                    selected = state.filter == filter,
                    onClick = { onFilterSelect(filter) },
                    label = {
                        Text(
                            text = if (count > 0) {
                                "${filter.label()} ($count)"
                            } else {
                                filter.label()
                            },
                        )
                    },
                )
            }
        }
        Box(modifier = Modifier.matchParentSize().scrollCue(edgeColor))
    }
}

/**
 * A fade on the row's end edge: the row scrolls, so the last chip is always half off the edge, and
 * a cut-off «أشخاص» chip read as one the app could not draw.
 */
private fun Modifier.scrollCue(edgeColor: Color): Modifier = drawWithContent {
    drawContent()
    val fade = SCROLL_CUE_WIDTH.toPx()
    val fromStart = layoutDirection == LayoutDirection.Rtl
    val brush = Brush.horizontalGradient(
        colors = listOf(edgeColor, Color.Transparent),
        startX = if (fromStart) 0f else size.width - fade,
        endX = if (fromStart) fade else size.width,
    )
    drawRect(
        brush = brush,
        topLeft = Offset(if (fromStart) 0f else size.width - fade, 0f),
        size = Size(fade, size.height),
    )
}

private val SCROLL_CUE_WIDTH = 32.dp
