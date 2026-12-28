@file:Suppress("LongMethod")

package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/**
 * The details screen while the first fetch is in flight: the hero, overview, season rows and
 * cast rail are drawn as skeletons in the same boxes the loaded screen uses, so the page does not
 * jump when the data arrives. No title-specific data is drawn here — the loading face is safe even
 * for a protected series.
 */
@Composable
internal fun DetailsLoadingSkeleton(
    mediaType: String,
    modifier: Modifier = Modifier,
) {
    val loadingDescription = stringResource(CoreUiR.string.content_description_loading)
    val compact = LocalConfiguration.current.screenHeightDp < COMPACT_SCREEN_HEIGHT
    ShimmerSweepProvider {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .semantics { contentDescription = loadingDescription },
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item(key = "skeleton-hero") { DetailsHeroSkeleton(compact = compact) }
            item(key = "skeleton-overview") { DetailsOverviewSkeleton() }
            if (mediaType == MEDIA_TYPE_SERIES) {
                item(key = "skeleton-season") { DetailsSeasonSkeleton() }
            }
            item(key = "skeleton-cast") { DetailsCastSkeleton() }
        }
    }
}

@Composable
private fun DetailsHeroSkeleton(compact: Boolean) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.headlineSmall.lineHeight.toDp() }
    val labelLine = with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    val bodyLine = with(density) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    val smallLine = with(density) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        ShimmerBox(modifier = Modifier.matchParentSize())
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to MaterialTheme.colorScheme.scrim.copy(alpha = TOP_SCRIM_ALPHA),
                        0.35f to Color.Transparent,
                        0.86f to MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                        1f to MaterialTheme.colorScheme.surface,
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (compact) COMPACT_ITEM_SPACING else TvSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(if (compact) COMPACT_TOP_INSET else TOP_INSET))
            if (compact) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md),
                    verticalAlignment = Alignment.Top,
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .width(COMPACT_POSTER_WIDTH)
                            .aspectRatio(HERO_POSTER_ASPECT)
                            .clip(POSTER_SHAPE),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = TvSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                    ) {
                        SkeletonLine(fraction = 0.86f, lineHeight = titleLine)
                        SkeletonLine(fraction = 0.56f, lineHeight = labelLine)
                        SkeletonLine(fraction = 0.72f, lineHeight = bodyLine)
                        SkeletonLine(fraction = 0.90f, lineHeight = bodyLine)
                        SkeletonPill(width = 80.dp, height = 24.dp)
                        SkeletonPill(width = 132.dp, height = 36.dp)
                    }
                }
            } else {
                ShimmerBox(
                    modifier = Modifier
                        .width(POSTER_WIDTH)
                        .aspectRatio(HERO_POSTER_ASPECT)
                        .clip(POSTER_SHAPE),
                )
                Spacer(modifier = Modifier.height(TvSpacing.md))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                ) {
                    SkeletonLine(fraction = 0.62f, lineHeight = titleLine)
                    SkeletonLine(fraction = 0.42f, lineHeight = labelLine)
                    SkeletonLine(fraction = 0.55f, lineHeight = bodyLine)
                    SkeletonLine(fraction = 0.84f, lineHeight = bodyLine)
                    SkeletonPill(width = 80.dp, height = 24.dp)
                    SkeletonPill(width = 132.dp, height = 36.dp)
                }
            }
            HeroActionsSkeleton(
                labelLine = smallLine,
                modifier = Modifier.padding(top = if (compact) COMPACT_ITEM_SPACING else TvSpacing.md),
            )
            SkeletonPill(
                width = 156.dp,
                height = 48.dp,
                modifier = Modifier.padding(top = if (compact) COMPACT_ITEM_SPACING else 10.dp),
            )
        }
    }
}

@Composable
private fun HeroActionsSkeleton(
    labelLine: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalAlignment = Alignment.Top,
    ) {
        repeat(HERO_ACTION_COUNT) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ShimmerBox(modifier = Modifier.size(40.dp).clip(CircleShape))
                }
                ShimmerBox(
                    modifier = Modifier
                        .width(52.dp)
                        .height(labelLine)
                        .clip(MaterialTheme.shapes.small),
                )
            }
        }
    }
}

@Composable
private fun DetailsOverviewSkeleton() {
    val density = LocalDensity.current
    val bodyLine = with(density) { MaterialTheme.typography.bodyMedium.lineHeight.toDp() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Text(
            text = stringResource(R.string.details_overview),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        SkeletonLine(fraction = 1f, lineHeight = bodyLine)
        SkeletonLine(fraction = 0.94f, lineHeight = bodyLine)
        SkeletonLine(fraction = 0.78f, lineHeight = bodyLine)
    }
}

@Composable
private fun DetailsSeasonSkeleton() {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    val labelLine = with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.details_seasons),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            repeat(SEASON_TAB_SKELETONS) {
                ShimmerBox(
                    modifier = Modifier
                        .weight(1f)
                        .height(titleLine + TvSpacing.md)
                        .clip(MaterialTheme.shapes.extraLarge),
                )
            }
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = TvSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            userScrollEnabled = false,
        ) {
            items(count = SEASON_TAB_SKELETONS) {
                ShimmerBox(
                    modifier = Modifier
                        .width(72.dp)
                        .height(labelLine + TvSpacing.md)
                        .clip(MaterialTheme.shapes.extraLarge),
                )
            }
        }
        EpisodeRowsSkeleton(
            modifier = Modifier.padding(top = TvSpacing.xs),
        )
    }
}

/** Episode-row skeletons used by the details first load and by a season switch. */
@Composable
internal fun EpisodeRowsSkeleton(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    val smallLine = with(density) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    Column(modifier = modifier.fillMaxWidth()) {
        repeat(EPISODE_SKELETON_COUNT) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvSpacing.md, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                verticalAlignment = Alignment.Top,
            ) {
                ShimmerBox(
                    modifier = Modifier
                        .width(STILL_WIDTH)
                        .aspectRatio(16f / 9f)
                        .clip(MaterialTheme.shapes.small),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(titleLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.56f)
                            .height(smallLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.38f)
                            .height(smallLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailsCastSkeleton() {
    val density = LocalDensity.current
    val labelLine = with(density) { MaterialTheme.typography.labelLarge.lineHeight.toDp() }
    val smallLine = with(density) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.details_cast),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = TvSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            userScrollEnabled = false,
        ) {
            items(count = CAST_SKELETON_COUNT) {
                Column(
                    modifier = Modifier.width(CAST_ITEM_WIDTH),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .size(CAST_AVATAR_SIZE)
                            .clip(CircleShape),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(labelLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(smallLine)
                            .clip(MaterialTheme.shapes.small),
                    )
                }
            }
        }
    }
}

@Composable
private fun SkeletonLine(
    fraction: Float,
    lineHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    ShimmerBox(
        modifier = modifier
            .fillMaxWidth(fraction)
            .height(lineHeight)
            .clip(MaterialTheme.shapes.small),
    )
}

@Composable
private fun SkeletonPill(
    width: androidx.compose.ui.unit.Dp,
    height: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    ShimmerBox(
        modifier = modifier
            .size(width = width, height = height)
            .clip(CircleShape),
    )
}

private const val MEDIA_TYPE_SERIES = "tv"
private const val HERO_ACTION_COUNT = 3
private const val SEASON_TAB_SKELETONS = 3
private const val EPISODE_SKELETON_COUNT = 5
private const val CAST_SKELETON_COUNT = 5
