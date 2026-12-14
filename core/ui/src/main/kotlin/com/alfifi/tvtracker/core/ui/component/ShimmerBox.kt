package com.alfifi.tvtracker.core.ui.component

import android.provider.Settings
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
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext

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
 * The sweep runs on the frame clock directly instead of `rememberInfiniteTransition`, unchanged
 * for every non-zero motion scale (including partial scales): the frame clock is not scaled, so
 * the pace is the same everywhere.
 *
 * Reduced motion is respected when the system asks for it: at a motion duration scale of exactly
 * `0f` the sweep does not advance and stays parked at `-SHIMMER_SPAN`, where the gradient clamps
 * to the plain base colour — a static placeholder instead of a looping one.
 *
 * The scale is read from the composition's `MotionDurationScale` coroutine-context element (the
 * successor of the removed `LocalMotionDurationScale` composition local in this Compose version);
 * the window recomposer installs the system-backed implementation there, and when no such element
 * is present the system animator duration scale setting it is backed by is read instead.
 */
@Composable
fun rememberShimmerSweep(): Float {
    val resolver = LocalContext.current.contentResolver
    var sweep by remember { mutableFloatStateOf(-SHIMMER_SPAN) }
    LaunchedEffect(resolver) {
        var startMillis = -1L
        while (true) {
            withFrameMillis { frameMillis ->
                // Prefer the composition context's MotionDurationScale element; fall back to the
                // system animator duration scale it is backed by. At exactly 0 the sweep parks
                // at -SHIMMER_SPAN (plain base colour) and the clock does not advance it.
                val scale = coroutineContext[MotionDurationScale.Key]?.scaleFactor
                    ?: Settings.Global.getFloat(
                        resolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    )
                if (scale == 0f) {
                    startMillis = -1L
                    sweep = -SHIMMER_SPAN
                } else {
                    if (startMillis < 0L) startMillis = frameMillis
                    val elapsed = (frameMillis - startMillis) % SHIMMER_DURATION_MILLIS
                    sweep = -SHIMMER_SPAN +
                        (2 * SHIMMER_SPAN) * (elapsed.toFloat() / SHIMMER_DURATION_MILLIS)
                }
            }
        }
    }
    return sweep
}

private const val SHIMMER_DURATION_MILLIS = 1_200L
private const val SHIMMER_SPAN = 600f
