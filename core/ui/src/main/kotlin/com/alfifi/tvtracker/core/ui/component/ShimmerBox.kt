package com.alfifi.tvtracker.core.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush

/**
 * A skeleton placeholder for content that is still loading: a horizontal gradient sweep that loops
 * forever. Colors come from [MaterialTheme] so the shimmer adapts to the active theme. Render it
 * behind an image while Coil loads — the image paints over it once it arrives.
 */
@Composable
fun ShimmerBox(modifier: Modifier = Modifier) {
    ShimmerBox(progress = null, modifier = modifier)
}

/**
 * The same placeholder, driven by a sweep obtained from [rememberShimmerSweep] instead of an
 * animation of its own.
 *
 * A screen with a dozen skeletons should glint as one wave: give the whole screen a single sweep
 * and pass it down, otherwise every box starts its own clock and the placeholders shimmer out of
 * phase, which reads as noise rather than as «loading».
 */
@Composable
fun ShimmerBox(progress: Float?, modifier: Modifier = Modifier) {
    val sweep = progress ?: rememberShimmerSweep()
    val base = MaterialTheme.colorScheme.surfaceVariant
    val highlight = MaterialTheme.colorScheme.surface
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(base, highlight, base),
                start = Offset(x = sweep - SHIMMER_SPAN, y = 0f),
                end = Offset(x = sweep, y = 0f),
            ),
        ),
    )
}

/**
 * One looping sweep that several [ShimmerBox] placeholders can share, so the whole screen lights
 * up in a single pass. Hoist it in the composable that owns the loading layout.
 */
@Composable
fun rememberShimmerSweep(): Float {
    val transition = rememberInfiniteTransition(label = SHIMMER_LABEL)
    val sweep by transition.animateFloat(
        initialValue = -SHIMMER_SPAN,
        targetValue = SHIMMER_SPAN,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SHIMMER_DURATION_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = SHIMMER_PROGRESS_LABEL,
    )
    return sweep
}

private const val SHIMMER_DURATION_MILLIS = 1_200
private const val SHIMMER_SPAN = 600f
private const val SHIMMER_LABEL = "shimmer"
private const val SHIMMER_PROGRESS_LABEL = "shimmerSweep"
