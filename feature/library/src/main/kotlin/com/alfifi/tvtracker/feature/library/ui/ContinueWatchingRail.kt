package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.CoilAsyncPoster
import com.alfifi.tvtracker.feature.library.R

/**
 * In-progress series above the library tabs: the answer to "what am I in the middle of?" that a
 * binary watched grid cannot give. It disappears entirely when nothing is being followed, so it
 * costs no vertical space in a finished library.
 *
 * The header folds the rail into one line (the choice survives relaunches), and every card carries
 * its own dismiss button: a show the user will never continue should not sit in the rail forever.
 * A dismissed show returns on its own once another episode is watched.
 */
@Composable
internal fun ContinueWatchingRail(
    shows: List<ContinueWatchingShow>,
    collapsed: Boolean,
    onToggle: () -> Unit,
    onDismissShow: (ContinueWatchingShow) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ContinueWatchingHeader(
            count = shows.size,
            collapsed = collapsed,
            onToggle = onToggle,
        )
        if (!collapsed) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = LibrarySpacing.Screen),
                horizontalArrangement = Arrangement.spacedBy(LibrarySpacing.Section),
            ) {
                items(items = shows, key = { it.mediaId }) { show ->
                    ContinueCard(
                        show = show,
                        onClick = { onMediaClick(show.toSummary()) },
                        onDismiss = { onDismissShow(show) },
                    )
                }
            }
        }
    }
}

/** The fold control: title and count stay visible while folded, so the rail is never lost. */
@Composable
private fun ContinueWatchingHeader(
    count: Int,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    val toggleLabel = stringResource(
        if (collapsed) R.string.library_continue_expand else R.string.library_continue_collapse,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LibrarySpacing.Screen, vertical = 2.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onToggle, onClickLabel = toggleLabel, role = Role.Button)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.PlayCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = stringResource(R.string.library_continue_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            imageVector = if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun ContinueCard(
    show: ContinueWatchingShow,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = show.title.ifBlank { stringResource(R.string.library_continue_untitled) }
    Column(
        modifier = Modifier
            .width(CARD_WIDTH)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box {
            ContinuePoster(show = show, title = title)
            DismissBadge(title = title, onDismiss = onDismiss, modifier = Modifier.align(Alignment.TopEnd))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(
                R.string.library_continue_last,
                show.lastSeason,
                show.lastEpisode,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The corner dismiss badge. The touch target is a 40dp button, but the visible dot is aligned to
 * the button's top-end corner rather than its centre — otherwise the badge reads as floating in the
 * middle of the poster instead of sitting on its edge.
 */
@Composable
private fun DismissBadge(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(
        onClick = onDismiss,
        modifier = modifier
            .padding(DISMISS_INSET)
            .size(DISMISS_TOUCH_SIZE),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                modifier = Modifier
                    .size(DISMISS_SIZE)
                    .background(
                        color = MaterialTheme.colorScheme.scrim.copy(alpha = DISMISS_SCRIM_ALPHA),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.library_continue_dismiss, title),
                    // The scrim is dark in both themes, so the glyph must not follow the theme.
                    tint = Color.White,
                    modifier = Modifier.size(DISMISS_ICON_SIZE),
                )
            }
        }
    }
}

@Composable
private fun ContinuePoster(show: ContinueWatchingShow, title: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        CoilAsyncPoster(
            path = show.posterPath,
            contentDescription = title,
            mediaType = "tv",
            mediaId = show.mediaId,
            modifier = Modifier.fillMaxWidth(),
        )
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp),
        ) {
            Text(
                text = pluralStringResource(
                    R.plurals.library_continue_episodes,
                    show.watchedEpisodes,
                    show.watchedEpisodes,
                ),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }
    }
}

private val CARD_WIDTH = 112.dp
private val DISMISS_SIZE = 22.dp
private val DISMISS_TOUCH_SIZE = 40.dp
private val DISMISS_ICON_SIZE = 12.dp
private val DISMISS_INSET = 2.dp
private const val DISMISS_SCRIM_ALPHA = 0.35f
