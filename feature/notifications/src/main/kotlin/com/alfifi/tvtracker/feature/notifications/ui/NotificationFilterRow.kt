package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.feature.notifications.NotificationFilter
import com.alfifi.tvtracker.feature.notifications.NotificationsUiState

/**
 * A single scrollable chip row. The counts come from the repository's unread-counts API, so they
 * stay correct even when a chip's rows are not inside the loaded page. The trailing content padding
 * is larger than the leading one so the last chip scrolls clear of the screen edge instead of being
 * clipped by it.
 */
@Composable
internal fun NotificationFilterRow(
    state: NotificationsUiState,
    onFilterSelect: (NotificationFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 24.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
}
