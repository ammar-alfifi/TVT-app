package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.format.formatShortDate
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.ui.badge.color
import com.alfifi.tvtracker.core.ui.badge.vector
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.WideImageWithFallback
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/**
 * Collapsible account section: a Trakt-style header with an optional "see all" action and a
 * discrete expand/collapse control. The content is a rail or an empty state; it is never nested in
 * another card, which is what keeps the page from turning into a dashboard of equal-weight boxes.
 */
@Composable
internal fun ProfileSection(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = TvSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        enabled = onAction != null,
                        onClickLabel = actionLabel,
                    ) { onAction?.invoke() },
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) {
                    Text(text = actionLabel)
                }
            }
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(
                        if (expanded) R.string.profile_collapse else R.string.profile_expand,
                    ),
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                Spacer(modifier = Modifier.height(10.dp))
                content()
            }
        }
    }
}

/** One horizontal rail with the page's standard start/end padding and keyed items. */
@Composable
internal fun <T> ProfileRail(
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp),
    itemContent: @Composable (T) -> Unit,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items = items, key = key) { item ->
            itemContent(item)
        }
    }
}

/**
 * The account rail card: a landscape still first, then a two-line title and an optional caption.
 *
 * The artwork is the work's wide cover (backdrop) on a 16:9 box, because episode stills are 16:9 —
 * a poster would have to be cropped to fit here, and a still would break a 2:3 card. The rating
 * pill, the like pill and the bottom code pill are overlays so a row of cards stays visually quiet.
 */
@Composable
internal fun ProfileMediaCard(
    media: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    rating: Double? = null,
    liked: Boolean = false,
    bottomBadge: String? = null,
    stillPath: String? = null,
    logoPath: String? = null,
    onShare: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .width(CARD_WIDTH)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CARD_ART_RATIO)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            WideImageWithFallback(
                title = media.title,
                stillPath = stillPath,
                backdropPath = media.backdropPath,
                posterPath = media.posterPath,
                logoPath = logoPath,
                mediaType = media.mediaType,
                mediaId = media.mediaId,
                modifier = Modifier.fillMaxSize(),
            )
            CardArtPills(liked = liked, rating = rating, bottomBadge = bottomBadge)
            if (onShare != null) {
                ProfileShareButton(onShare = onShare)
            }
        }
        Text(
            text = media.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (caption != null) {
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The marks a card's artwork can carry: the liked episode's heart at the start corner, the score's
 * star pill at the end corner, and the S/E code at the bottom. The heart is the rating pill's twin
 * — same 50dp-corner shape and same 6dp inset — on the opposite corner so both marks can coexist.
 */
@Composable
private fun BoxScope.CardArtPills(liked: Boolean, rating: Double?, bottomBadge: String?) {
    if (liked) {
        Surface(
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp).size(11.dp),
            )
        }
    }
    if (rating != null) {
        Surface(
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(11.dp),
                )
                Text(
                    text = RatingFormat.profileDecimal(rating),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
    if (bottomBadge != null) {
        Surface(
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = bottomBadge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** A single screen-time tile; the first tile is tonal, the rest stay quiet. */
@Composable
internal fun ProfileStatCard(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    val container = if (emphasized) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val content = if (emphasized) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = modifier
            .width(132.dp)
            .height(124.dp),
        shape = RoundedCornerShape(22.dp),
        color = container,
        contentColor = content,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(17.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Empty rail state that still offers the one action worth taking. */
@Composable
internal fun EmptySection(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) {
                    Text(text = actionLabel)
                }
            }
        }
    }
}

/** Four card silhouettes while the combined Room flow has not emitted yet. */
@Composable
internal fun SkeletonRail(
    modifier: Modifier = Modifier,
    count: Int = 4,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
    ) {
        items(count = count) {
            Column(
                modifier = Modifier.width(CARD_WIDTH),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(CARD_ART_RATIO)
                        .clip(RoundedCornerShape(14.dp)),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.8f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(50)),
                )
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                )
            }
        }
    }
}

/** Three stat-card silhouettes while the dashboard aggregate is still computing. */
@Composable
internal fun SkeletonStatRail(
    modifier: Modifier = Modifier,
    count: Int = 4,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
    ) {
        items(count = count) {
            ShimmerBox(
                modifier = Modifier
                    .width(132.dp)
                    .height(124.dp)
                    .clip(RoundedCornerShape(22.dp)),
            )
        }
    }
}

/** Compact badge tile used by the achievements rail. */
@Composable
internal fun BadgeRailTile(
    unlocked: UnlockedBadge,
    modifier: Modifier = Modifier,
) {
    val badge = BadgesCatalog.byId(unlocked.badgeId) ?: return
    val accent = badge.tier.color()
    Surface(
        modifier = modifier.width(154.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(accent.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = badge.icon.vector(),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(badge.titleRes),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.profile_badge_points,
                        badge.points,
                        badge.points,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Short date for history metadata: one app-wide shape, Western digits, LTR-isolated. */
internal fun formatWatchDate(epochMillis: Long): String =
    formatShortDate(epochMillis).orEmpty()

/** The small share affordance on a rating card: 32dp visual inside the 48dp touch target. */
@Composable
internal fun BoxScope.ProfileShareButton(onShare: () -> Unit) {
    IconButton(
        onClick = onShare,
        modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = stringResource(CoreUiR.string.card_share_rating),
                modifier = Modifier.padding(TvSpacing.xxs).size(TvSpacing.md),
            )
        }
    }
}

/**
 * Rail card width and the 16:9 art box, so a backdrop or an episode still fills the card exactly
 * and never has to be cropped into a poster's portrait shape.
 */
private const val CARD_ART_RATIO = 16f / 9f
private val CARD_WIDTH = 196.dp
