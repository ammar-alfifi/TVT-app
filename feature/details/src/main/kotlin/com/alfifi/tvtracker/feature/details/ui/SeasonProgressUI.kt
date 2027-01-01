package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.NextUp
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SeasonProgress

/** Watched count, progress bar and remaining runtime — Trakt's season progress card. */
@Composable
internal fun SeasonProgressCard(
    seasonNumber: Int,
    progress: SeasonProgress,
    onMarkToday: () -> Unit,
    onPickDate: (Long) -> Unit,
    onUnmarkSeason: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dateOpen by remember { mutableStateOf(false) }
    var markConfirmOpen by remember { mutableStateOf(false) }
    var unmarkConfirmOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier.fillMaxWidth()) {
        SeasonProgressBody(
            seasonNumber = seasonNumber,
            progress = progress,
            onMarkToday = { markConfirmOpen = true },
            onPickDate = { dateOpen = true },
            onUnmarkSeason = { unmarkConfirmOpen = true },
        )
        if (markConfirmOpen) {
            SeasonConfirmDialog(
                title = stringResource(R.string.details_season_mark_confirm_title),
                description = stringResource(R.string.details_season_mark_confirm_desc),
                confirmLabel = stringResource(R.string.details_season_mark_confirm_action),
                destructive = false,
                onDismiss = { markConfirmOpen = false },
                onConfirm = {
                    markConfirmOpen = false
                    onMarkToday()
                },
            )
        }
        if (unmarkConfirmOpen) {
            SeasonConfirmDialog(
                title = stringResource(R.string.details_season_unmark_confirm_title),
                description = stringResource(R.string.details_season_unmark_confirm_desc),
                confirmLabel = stringResource(R.string.details_season_unmark_all),
                destructive = true,
                onDismiss = { unmarkConfirmOpen = false },
                onConfirm = {
                    unmarkConfirmOpen = false
                    onUnmarkSeason()
                },
            )
        }
        if (dateOpen) {
            WatchDateDialog(
                title = stringResource(R.string.details_season_date_title),
                description = stringResource(R.string.details_season_date_desc),
                confirmLabel = stringResource(R.string.details_season_date_confirm),
                onDismiss = { dateOpen = false },
                onConfirm = { date ->
                    dateOpen = false
                    onPickDate(date)
                },
            )
        }
    }
}

@Composable
private fun SeasonConfirmDialog(
    title: String,
    description: String,
    confirmLabel: String,
    destructive: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = description) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        LocalContentColor.current
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.details_series_cancel))
            }
        },
    )
}

@Composable
internal fun SeasonProgressBody(
    seasonNumber: Int,
    progress: SeasonProgress,
    onMarkToday: () -> Unit,
    onPickDate: () -> Unit,
    onUnmarkSeason: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.details_season_progress, seasonNumber.toString()),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (progress.total == 0) {
                    stringResource(R.string.details_season_not_started)
                } else {
                    stringResource(
                        R.string.details_season_progress_count,
                        progress.watched.toString(),
                        progress.total.toString(),
                    )
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { progress.fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50)),
            )
            SeasonProgressFooter(progress = progress)
            if (progress.total > 0) {
                SeasonCompletionRow(
                    progress = progress,
                    onMarkToday = onMarkToday,
                    onPickDate = onPickDate,
                    onUnmarkSeason = onUnmarkSeason,
                )
            }
        }
    }
}

@Composable
internal fun SeasonProgressFooter(progress: SeasonProgress) {
    if (progress.minutesLeft > 0) {
        Text(
            text = stringResource(
                if (progress.partial) {
                    R.string.details_season_progress_left_approx
                } else {
                    R.string.details_season_progress_left
                },
                formatDuration(progress.minutesLeft),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (progress.total > 0 && progress.watched == progress.total) {
        Text(
            text = stringResource(R.string.details_season_complete),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * The season action, with the date as a side door: marking is the everyday move and happens in one
 * tap, while backfilling an old viewing is a separate, deliberate choice.
 */
@Composable
internal fun SeasonCompletionRow(
    progress: SeasonProgress,
    onMarkToday: () -> Unit,
    onPickDate: () -> Unit,
    onUnmarkSeason: () -> Unit,
) {
    val complete = progress.watched == progress.total
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = if (complete) onUnmarkSeason else onMarkToday) {
            Text(
                text = stringResource(
                    if (complete) R.string.details_season_unmark_all else R.string.details_season_mark_all,
                ),
            )
        }
        if (!complete) {
            // Labelled, not an icon: a bare calendar glyph never said "record a past viewing".
            TextButton(onClick = onPickDate) {
                Text(text = stringResource(R.string.details_season_backfill))
            }
        }
    }
}

/**
 * "Continue watching" for one show: the next episode and a way to mark it without hunting for the
 * season tab. Tapping the card opens that season; the button marks just that episode.
 */
@Composable
internal fun NextUpCard(
    nextUp: NextUp,
    onMark: () -> Unit,
    onOpenSeason: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onOpenSeason,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = TvSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.details_next_up),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(
                        R.string.details_next_up_position,
                        nextUp.seasonNumber,
                        nextUp.episodeNumber,
                    ) + nextUp.episodeName?.let { " · $it" }.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(onClick = onMark) {
                Text(text = stringResource(R.string.details_next_up_mark))
            }
        }
    }
}
