@file:Suppress("LongMethod")

package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvLibraryCardSkeleton
import com.alfifi.tvtracker.core.ui.component.TvWideMediaRowSkeleton
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * Loading faces shaped like the library surfaces they replace: the hub header, shelves, toolbar and
 * tile grid; wide list rows; poster grids; the ratings hub; episode rows; and picker rows. One
 * shared sweep per surface keeps the whole screen glinting as one wave.
 */
@Composable
internal fun LibraryHomeSkeleton(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
    val smallLine = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    val sectionTitleLine = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    ShimmerSweepProvider {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = TILE_MIN_WIDTH),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = TvSpacing.md,
                end = TvSpacing.md,
                top = TvSpacing.xs,
                bottom = TvSpacing.lg,
            ),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.padding(bottom = TvSpacing.xxs)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = TvSpacing.md, end = TvSpacing.xxs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                        ) {
                            SkeletonLine(fraction = 0.38f, height = titleLine)
                            SkeletonLine(fraction = 0.52f, height = smallLine)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = TvSpacing.md),
                        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                    ) {
                        repeat(SHELF_SKELETON_COUNT) {
                            ShimmerBox(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(SHELF_SKELETON_HEIGHT)
                                    .clip(MaterialTheme.shapes.large),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = TvSpacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                        ) {
                            SkeletonLine(fraction = 0.30f, height = sectionTitleLine)
                            SkeletonLine(fraction = 0.24f, height = smallLine)
                        }
                        Box(
                            modifier = Modifier.size(MinTouchTarget),
                            contentAlignment = Alignment.Center,
                        ) {
                            ShimmerBox(modifier = Modifier.size(24.dp).clip(CircleShape))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = TvSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                    ) {
                        ShimmerBox(
                            modifier = Modifier
                                .weight(1f)
                                .height(FieldHeight)
                                .clip(MaterialTheme.shapes.small),
                        )
                        ShimmerBox(
                            modifier = Modifier
                                .width(SORT_CHIP_WIDTH)
                                .height(FieldHeight)
                                .clip(MaterialTheme.shapes.extraLarge),
                        )
                    }
                }
            }
            items(count = TILE_SKELETON_COUNT) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(TILE_SKELETON_ASPECT)
                        .clip(MaterialTheme.shapes.large),
                ) {
                    ShimmerBox(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
internal fun LibraryRowsSkeleton(
    modifier: Modifier = Modifier,
    count: Int = ROW_SKELETON_COUNT,
) {
    ShimmerSweepProvider {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = TvSpacing.md,
                end = TvSpacing.md,
                top = TvSpacing.xs,
                bottom = TvSpacing.FabClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            items(count = count) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TvWideMediaRowSkeleton()
                }
            }
        }
    }
}

@Composable
internal fun LibraryGridSkeleton(
    modifier: Modifier = Modifier,
    count: Int = GRID_SKELETON_COUNT,
) {
    ShimmerSweepProvider {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = GRID_SKELETON_MIN_WIDTH),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = TvSpacing.md,
                end = TvSpacing.md,
                top = TvSpacing.xs,
                bottom = TvSpacing.lg,
            ),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            items(count = count) { TvLibraryCardSkeleton() }
        }
    }
}

@Composable
internal fun RatedHubSkeleton(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val smallLine = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    val titleLine = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    ShimmerSweepProvider {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            SkeletonLine(
                fraction = 0.62f,
                height = smallLine,
                modifier = Modifier.padding(top = TvSpacing.xs, bottom = TvSpacing.xxs),
            )
            repeat(RATED_HUB_SKELETON_COUNT) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = TvSpacing.sm,
                            vertical = TvSpacing.xs,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                    ) {
                        ShimmerBox(modifier = Modifier.size(22.dp).clip(CircleShape))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                        ) {
                            SkeletonLine(fraction = 0.38f, height = titleLine)
                            SkeletonLine(fraction = 0.28f, height = smallLine)
                        }
                        ShimmerBox(modifier = Modifier.size(20.dp).clip(CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
internal fun RatedEpisodesSkeleton(
    modifier: Modifier = Modifier,
    count: Int = RATED_EPISODE_SKELETON_COUNT,
) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleSmall.lineHeight.toDp() }
    val smallLine = with(density) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    ShimmerSweepProvider {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = TvSpacing.md,
                end = TvSpacing.md,
                top = TvSpacing.xs,
                bottom = TvSpacing.lg,
            ),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            items(count = count) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(TvSpacing.xs),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                    ) {
                        ShimmerBox(
                            modifier = Modifier
                                .width(EPISODE_SKELETON_THUMB_WIDTH)
                                .aspectRatio(EPISODE_SKELETON_THUMB_RATIO)
                                .clip(MaterialTheme.shapes.medium),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                        ) {
                            SkeletonLine(fraction = 0.72f, height = titleLine)
                            SkeletonLine(fraction = 0.52f, height = smallLine)
                            SkeletonLine(fraction = 0.40f, height = smallLine)
                        }
                        Box(
                            modifier = Modifier.size(MinTouchTarget),
                            contentAlignment = Alignment.Center,
                        ) {
                            ShimmerBox(modifier = Modifier.size(20.dp).clip(CircleShape))
                        }
                    }
                }
            }
        }
    }
}

/** Rows for the add sheets' pickers: a leading thumbnail, two lines and a trailing control. */
@Composable
internal fun PickerListSkeleton(
    modifier: Modifier = Modifier,
    count: Int = PICKER_SKELETON_COUNT,
) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() }
    val smallLine = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    ShimmerSweepProvider {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            repeat(count) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                ) {
                    ShimmerBox(
                        modifier = Modifier
                            .size(width = 48.dp, height = 64.dp)
                            .clip(MaterialTheme.shapes.small),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                    ) {
                        SkeletonLine(fraction = 0.68f, height = titleLine)
                        SkeletonLine(fraction = 0.42f, height = smallLine)
                    }
                    ShimmerBox(modifier = Modifier.size(24.dp).clip(CircleShape))
                }
            }
        }
    }
}

@Composable
internal fun LibraryFormSkeleton(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val labelLine = with(density) { MaterialTheme.typography.labelLarge.lineHeight.toDp() }
    ShimmerSweepProvider {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.md),
        ) {
            SkeletonLine(fraction = 0.34f, height = labelLine)
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FieldHeight)
                    .clip(MaterialTheme.shapes.small),
            )
            SkeletonLine(fraction = 0.28f, height = labelLine)
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FORM_AREA_HEIGHT)
                    .clip(MaterialTheme.shapes.small),
            )
            SkeletonLine(fraction = 0.30f, height = labelLine)
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FieldHeight)
                    .clip(MaterialTheme.shapes.small),
            )
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FORM_ROW_HEIGHT)
                    .clip(MaterialTheme.shapes.large),
            )
        }
    }
}

@Composable
private fun SkeletonLine(
    fraction: Float,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    ShimmerBox(
        modifier = modifier
            .fillMaxWidth(fraction)
            .height(height)
            .clip(MaterialTheme.shapes.small),
    )
}

private val GRID_SKELETON_MIN_WIDTH = 104.dp
private val SHELF_SKELETON_HEIGHT = 96.dp
private val SORT_CHIP_WIDTH = 96.dp
private val FORM_AREA_HEIGHT = 96.dp
private val FORM_ROW_HEIGHT = 72.dp
private val EPISODE_SKELETON_THUMB_WIDTH = 112.dp
private const val EPISODE_SKELETON_THUMB_RATIO = 16f / 9f
private const val SHELF_SKELETON_COUNT = 3
private const val TILE_SKELETON_COUNT = 4
private const val TILE_SKELETON_ASPECT = 0.72f
private const val ROW_SKELETON_COUNT = 5
private const val GRID_SKELETON_COUNT = 8
private const val RATED_HUB_SKELETON_COUNT = 4
private const val RATED_EPISODE_SKELETON_COUNT = 5
private const val PICKER_SKELETON_COUNT = 4
