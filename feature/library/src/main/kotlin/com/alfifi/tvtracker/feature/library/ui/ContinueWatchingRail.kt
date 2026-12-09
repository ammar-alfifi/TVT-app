package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R

/**
 * Whether the resume point is a hole the user left under their latest viewing — the one case
 * where «التالي» names an episode that certainly exists to watch. A sequential next (or the
 * next season's premiere) may not have aired yet, so the badge states where the user stopped.
 */
internal fun nextIsConfirmedHole(show: ContinueWatchingShow): Boolean =
    show.nextSeason < show.lastSeason ||
        (show.nextSeason == show.lastSeason && show.nextEpisode < show.lastEpisode)

/**
 * In-progress series as a rail of wide cards.
 *
 * The card follows the app's own media card (`ProfileMediaCard`): the work's 16:9 still with a
 * 14dp radius, the title and its caption *under* the art, and any state pill tinted with the theme
 * surface instead of a black scrim. The library therefore reads as one app instead of a screen
 * with its own visual language.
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
    onMarkNext: (ContinueWatchingShow) -> Unit = {},
    spoilerProtectedIds: Set<Long> = emptySet(),
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ContinueWatchingHeader(
            count = shows.size,
            collapsed = collapsed,
            onToggle = onToggle,
        )
        AnimatedVisibility(
            visible = !collapsed,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = TvSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                modifier = Modifier.padding(top = TvSpacing.xs),
            ) {
                items(items = shows, key = { it.mediaId }) { show ->
                    ContinueCard(
                        show = show,
                        onClick = { onMediaClick(show.toSummary()) },
                        onDismiss = { onDismissShow(show) },
                        onMarkNext = { onMarkNext(show) },
                        spoilerProtected = show.mediaId in spoilerProtectedIds,
                    )
                }
            }
        }
    }
}

/**
 * The section header, matching every collapsible section of the app: a bold title, a quiet count
 * under it and one chevron on the end.
 */
@Composable
private fun ContinueWatchingHeader(
    count: Int,
    collapsed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val toggleLabel = stringResource(
        if (collapsed) R.string.library_continue_expand else R.string.library_continue_collapse,
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = TvSpacing.md, end = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onToggle, onClickLabel = toggleLabel),
        ) {
            Text(
                text = stringResource(R.string.library_continue_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onToggle) {
            Icon(
                imageVector = if (collapsed) {
                    Icons.Filled.KeyboardArrowDown
                } else {
                    Icons.Filled.KeyboardArrowUp
                },
                contentDescription = toggleLabel,
            )
        }
    }
}

/**
 * One wide card: the episode still, then the show and the two facts the user needs to resume —
 * the resume badge and how far they are.
 */
@Composable
private fun ContinueCard(
    show: ContinueWatchingShow,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    onMarkNext: () -> Unit,
    spoilerProtected: Boolean,
    modifier: Modifier = Modifier,
) {
    val title = show.title.ifBlank { stringResource(R.string.library_continue_untitled) }
    val watched = pluralStringResource(
        R.plurals.library_continue_episodes,
        show.watchedEpisodes,
        show.watchedEpisodes,
    )
    Column(
        modifier = modifier
            .width(CARD_WIDTH)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        ContinueArt(show = show, title = title, onDismiss = onDismiss, spoilerProtected = spoilerProtected)
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Text(
            text = watched,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        // Quick-log the next episode from the rail itself: recording is the everyday action and
        // must not require opening the details screen first. The card tap still opens details.
        FilledTonalButton(
            onClick = onMarkNext,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = TvSpacing.xxs),
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.library_continue_mark_next),
                modifier = Modifier.padding(start = TvSpacing.xxs),
            )
        }
    }
}

/** The card's art with its two facts: the resume badge and the dismiss control. */
@Composable
private fun ContinueArt(
    show: ContinueWatchingShow,
    title: String,
    onDismiss: () -> Unit,
    spoilerProtected: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(CARD_ART_RATIO)
            .clip(CARD_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        ContinueArtwork(show = show, spoilerProtected = spoilerProtected, modifier = Modifier.fillMaxSize())
        OverlayPill(
            shape = RoundedCornerShape(6.dp),
            contentPadding = 6.dp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(TvSpacing.xs),
        ) {
            Text(
                text = if (nextIsConfirmedHole(show)) {
                    stringResource(R.string.library_continue_next, show.nextSeason, show.nextEpisode)
                } else {
                    // A sequential next may not have aired yet: state the stop, promise nothing.
                    stringResource(R.string.library_continue_last, show.lastSeason, show.lastEpisode)
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(TvSpacing.xxs),
        ) {
            OverlayPill(shape = CircleShape, contentPadding = 5.dp) {
                Icon(
                    // «إخفاء» is reversible and is not a delete: an ✕ on artwork reads as
                    // "remove this show", which is the one thing this button never does.
                    imageVector = Icons.Filled.VisibilityOff,
                    contentDescription = stringResource(R.string.library_continue_dismiss, title),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * The state pill the app draws over artwork: a themed surface at 92% instead of a black scrim, so
 * it stays legible in both themes and never looks pasted on.
 */
@Composable
private fun OverlayPill(
    shape: Shape,
    contentPadding: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = PILL_ALPHA),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Box(modifier = Modifier.padding(contentPadding), contentAlignment = Alignment.Center) {
            content()
        }
    }
}

/**
 * The card's art: the still of the episode the user stopped at, then the show's backdrop, then its
 * poster. All three are TMDB paths, so they share one wide bucket — a still rendered as a poster
 * would be cropped to a portrait strip.
 */
@Composable
private fun ContinueArtwork(
    show: ContinueWatchingShow,
    spoilerProtected: Boolean,
    modifier: Modifier = Modifier,
) {
    // Protected shows never fall back to the show's own backdrop or poster: those may come from a
    // season the user has not reached. The last watched still (or nothing) is the whole chain;
    // the rail model carries no season poster to substitute.
    val url = if (spoilerProtected) {
        TmdbImages.backdrop(show.lastEpisodeStillPath)
    } else {
        TmdbImages.backdrop(show.lastEpisodeStillPath)
            ?: TmdbImages.backdrop(show.backdropPath)
            ?: TmdbImages.poster(show.posterPath, TmdbImages.BACKDROP_SIZE)
    }
    TvRemoteImage(url = url, contentDescription = null, modifier = modifier)
}

/** Wide enough for a two-line caption under a 16:9 still; the next card always peeks in. */
private val CARD_WIDTH = 250.dp
private val CARD_SHAPE = RoundedCornerShape(14.dp)

/** A still is 16:9; the card keeps that ratio so the art is never cropped into a strip. */
private const val CARD_ART_RATIO = 16f / 9f
private const val PILL_ALPHA = 0.92f
