package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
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
 *
 * The sweep runs on the frame clock directly instead of `rememberInfiniteTransition`: a tween's
 * duration is multiplied by the system animator scale, so with animations turned off (developer
 * options, the emulator harness) the infinite tween collapses to zero duration and the gradient
 * freezes at one position — a skeleton that reads as a hung screen. The frame clock is not
 * scaled, so the loading sweep keeps moving at the same pace everywhere; this is loading
 * feedback, not decoration, and it must stay perceptible.
 */
@Composable
fun rememberShimmerSweep(): Float {
    var sweep by remember { mutableFloatStateOf(-SHIMMER_SPAN) }
    LaunchedEffect(Unit) {
        var startMillis = -1L
        while (true) {
            withFrameMillis { frameMillis ->
                if (startMillis < 0L) startMillis = frameMillis
                val elapsed = (frameMillis - startMillis) % SHIMMER_DURATION_MILLIS
                sweep = -SHIMMER_SPAN + (2 * SHIMMER_SPAN) * (elapsed.toFloat() / SHIMMER_DURATION_MILLIS)
            }
        }
    }
    return sweep
}

private const val SHIMMER_DURATION_MILLIS = 1_200L
private const val SHIMMER_SPAN = 600f
