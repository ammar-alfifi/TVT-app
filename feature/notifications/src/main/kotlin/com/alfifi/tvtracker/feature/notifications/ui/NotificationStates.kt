package com.alfifi.tvtracker.feature.notifications.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.notifications.NotificationsEmptyKind
import com.alfifi.tvtracker.feature.notifications.R

internal const val SKELETON_ROW_COUNT = 5

private val SkeletonShape = RoundedCornerShape(8.dp)
private const val SKELETON_ALPHA = 0.55f

/** Five placeholder rows; the feed never shows a bare spinner on first load. */
@Composable
internal fun NotificationSkeletonRow(modifier: Modifier = Modifier) {
    val block = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = SKELETON_ALPHA)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = TvSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 84.dp)
                .background(block, RoundedCornerShape(10.dp)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Box(modifier = Modifier.fillMaxWidth(0.72f).height(16.dp).background(block, SkeletonShape))
            Box(modifier = Modifier.fillMaxWidth().height(12.dp).background(block, SkeletonShape))
            Box(modifier = Modifier.fillMaxWidth(0.46f).height(12.dp).background(block, SkeletonShape))
        }
    }
}

@Composable
internal fun NotificationsErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = TvSpacing.lg, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Icon(
            imageVector = Icons.Filled.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = stringResource(R.string.notifications_inbox_failed),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry) {
            Text(text = stringResource(R.string.notifications_inbox_retry))
        }
    }
}

/**
 * Three different empty stories: a feed that never had anything, a filter/search with no hit, and
 * a read inbox that is genuinely at ease.
 */
@Composable
internal fun NotificationsEmptyState(
    kind: NotificationsEmptyKind,
    onOpenExplore: () -> Unit,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = TvSpacing.lg, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Icon(
            imageVector = when (kind) {
                NotificationsEmptyKind.NOTHING -> Icons.Filled.NotificationsNone
                NotificationsEmptyKind.FILTERED -> Icons.Filled.SearchOff
                else -> Icons.Filled.CheckCircle
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = stringResource(
                when (kind) {
                    NotificationsEmptyKind.NOTHING -> R.string.notifications_empty_all
                    NotificationsEmptyKind.FILTERED -> R.string.notifications_empty_filter
                    else -> R.string.notifications_empty_caught_up
                },
            ),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        val description = when (kind) {
            NotificationsEmptyKind.NOTHING -> stringResource(R.string.notifications_empty_desc)
            NotificationsEmptyKind.FILTERED -> stringResource(R.string.notifications_empty_filter_desc)
            else -> stringResource(R.string.notifications_empty_caught_up_desc)
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        when (kind) {
            NotificationsEmptyKind.NOTHING -> Button(onClick = onOpenExplore) {
                Text(text = stringResource(R.string.notifications_empty_explore))
            }
            NotificationsEmptyKind.FILTERED -> TextButton(onClick = onShowAll) {
                Text(text = stringResource(R.string.notifications_empty_show_all))
            }
            else -> Unit
        }
    }
}

@Composable
internal fun NotificationDayHeader(group: NotificationDayGroup, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = group.label(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = TvSpacing.xxs, top = TvSpacing.xs, bottom = TvSpacing.xxs),
        )
    }
}

@Composable
internal fun NotificationsExpandingFooter(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = TvSpacing.md),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = stringResource(R.string.notifications_expanding),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = TvSpacing.xs),
        )
    }
}
