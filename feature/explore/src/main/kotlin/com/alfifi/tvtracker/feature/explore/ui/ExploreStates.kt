package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.explore.R

/**
 * Height of the hero header, shared by the real backdrop and its placeholder.
 *
 * 220dp is the portrait phone value. A landscape phone has ~410dp in total, and a fixed 220dp hero
 * plus the top bar, the kind switch and the navigation bar pushed the row below it off screen — the
 * hero kept a third of the height there instead, so the feed still starts on the first screen.
 */
@Composable
internal fun exploreHeroHeight(): Dp {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    return minOf(HERO_MAX_HEIGHT, screenHeight * HERO_HEIGHT_FRACTION)
}

private val HERO_MAX_HEIGHT = 220.dp
private const val HERO_HEIGHT_FRACTION = 0.34f

/**
 * The hero placeholder: the same box, scrim and text block as [ExploreHero], painted with one
 * shimmer instead of a backdrop — so the first frame of the screen already has the final layout
 * and nothing moves when the image and the title arrive.
 */
@Composable
internal fun ExploreHeroSkeleton(sweep: State<Float>, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(exploreHeroHeight()),
    ) {
        ShimmerBox(progress = sweep, modifier = Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(exploreHeroScrim(MaterialTheme.colorScheme.background)),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = TvSpacing.md, vertical = TvSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            SkeletonBar(modifier = Modifier.width(120.dp).height(12.dp))
            SkeletonBar(modifier = Modifier.fillMaxWidth(0.6f).height(24.dp))
        }
    }
}

/** The scrim the hero paints over its backdrop — the placeholder keeps the same gradient. */
@Composable
internal fun exploreHeroScrim(background: Color): Brush = remember(background) {
    Brush.verticalGradient(
        0f to Color.Transparent,
        0.4f to background.copy(alpha = 0.45f),
        0.72f to background.copy(alpha = 0.88f),
        1f to background,
    )
}

/**
 * A text line placeholder. It is a flat tint rather than a shimmer: it sits over the shimmering
 * hero, and two gradients on top of each other cancel out and disappear.
 */
@Composable
private fun SkeletonBar(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            shape = RoundedCornerShape(4.dp),
        ),
    )
}

/** The failure state of the whole feed. */
@Composable
internal fun ExploreErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        TvErrorSection(
            message = stringResource(R.string.explore_error),
            onRetry = onRetry,
        )
    }
}
