package com.alfifi.tvtracker.feature.explore.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.rememberActiveShimmerSweep
import com.alfifi.tvtracker.core.ui.component.title
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.explore.ExploreSectionState
import com.alfifi.tvtracker.feature.explore.R

/**
 * One explore section: a collapsible header plus a horizontal row of posters.
 *
 * The header mirrors Trakt's discover rows — the title opens the full list of the section and a
 * chevron on the far side folds the row away so only the header stays visible.
 */
@Composable
internal fun ExploreSectionBlock(
    section: ExploreSectionState,
    onToggleCollapse: (ExploreSectionType) -> Unit,
    onSeeAll: (ExploreSectionType) -> Unit,
    onRetry: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        ExploreSectionHeader(
            title = section.type.title(),
            collapsed = section.collapsed,
            onSeeAll = { onSeeAll(section.type) },
            onToggleCollapse = { onToggleCollapse(section.type) },
        )
        if (section.collapsed) return@Column

        when {
            section.loading -> ExploreSectionSkeleton(sweep = rememberActiveShimmerSweep())
            section.failed -> ExploreFailedRow(
                messageRes = R.string.explore_section_failed,
                onRetry = onRetry,
                contentPadding = PaddingValues(
                    start = TvSpacing.md,
                    end = TvSpacing.xs,
                    top = TvSpacing.xxs,
                    bottom = TvSpacing.xxs,
                ),
            )
            section.items.isEmpty() -> ExploreSectionEmpty(messageRes = R.string.explore_section_empty)
            else -> LazyRow(
                contentPadding = PaddingValues(horizontal = TvSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(items = section.items, key = { "${it.mediaType}-${it.mediaId}" }) { media ->
                    ExplorePosterCard(
                        media = media,
                        onClick = { onMediaClick(media) },
                        onLongClick = { onMediaLongClick(media) },
                    )
                }
            }
        }
    }
}

/** The section header: title + \"open the full list\" chevron on the start side, fold toggle on the end. */
@Composable
internal fun ExploreSectionHeader(
    title: String,
    collapsed: Boolean,
    onSeeAll: () -> Unit,
    onToggleCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = TvSpacing.md, end = TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clickable(
                    onClick = onSeeAll,
                    onClickLabel = stringResource(R.string.explore_see_all),
                ),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.explore_see_all),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        IconButton(onClick = onToggleCollapse) {
            Icon(
                imageVector = if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                contentDescription = stringResource(
                    if (collapsed) R.string.explore_expand_section else R.string.explore_collapse_section,
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The placeholder row: poster, title and meta line, in the exact box the real card occupies.
 *
 * The geometry is copied from [ExplorePosterCard] rather than approximated, because a placeholder
 * that is only the poster makes every row shrink by the height of its text once the data lands —
 * the jump the skeleton exists to prevent. The section shares one sweep, so its six cards glint
 * together instead of each starting its own animation.
 */
@Composable
internal fun ExploreSectionSkeleton(sweep: State<Float>, modifier: Modifier = Modifier) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(count = SKELETON_COUNT) {
            Column(
                modifier = Modifier.width(POSTER_WIDTH),
                verticalArrangement = Arrangement.spacedBy(CARD_GAP),
            ) {
                ShimmerBox(
                    progress = sweep,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(POSTER_RATIO)
                        .clip(MaterialTheme.shapes.medium),
                )
                ShimmerBox(
                    progress = sweep,
                    modifier = Modifier.fillMaxWidth().height(TEXT_LINE_HEIGHT),
                )
                ShimmerBox(
                    progress = sweep,
                    modifier = Modifier.fillMaxWidth(TITLE_SECOND_LINE).height(TEXT_LINE_HEIGHT),
                )
                ShimmerBox(
                    progress = sweep,
                    modifier = Modifier.width(META_WIDTH).height(META_HEIGHT),
                )
            }
        }
    }
}

/** A row that could not be loaded: the header stays, the body offers a retry. Shared by every explore row. */
@Composable
internal fun ExploreFailedRow(
    @StringRes messageRes: Int,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(messageRes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(text = stringResource(R.string.explore_retry))
        }
    }
}

@Composable
internal fun ExploreSectionEmpty(
    @StringRes messageRes: Int,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(messageRes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    )
}

private const val SKELETON_COUNT = 6

// Poster width, ratio and card gap come from ExplorePosterCard — the skeleton mirrors the real card.
private val TEXT_LINE_HEIGHT = 12.dp
private const val TITLE_SECOND_LINE = 0.72f
private val META_WIDTH = 40.dp
private val META_HEIGHT = 10.dp

@Preview(showBackground = true)
@Composable
private fun ExploreSectionHeaderPreview() {
    BaseTheme(darkTheme = true) {
        ExploreSectionHeader(
            title = "رائج الآن",
            collapsed = false,
            onSeeAll = {},
            onToggleCollapse = {},
        )
    }
}
