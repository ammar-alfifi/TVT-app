@file:Suppress("CompositionLocalAllowlist") // deliberate: one shared loading clock per screen subtree

package com.alfifi.tvtracker.core.ui.component

import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext

/**
 * One shimmer clock shared by every placeholder inside a loading subtree.
 *
 * A screen with a dozen skeletons must glint as one wave: [ShimmerSweepProvider] hoists one
 * sweep so the boxes do not each start their own clock and shimmer out of phase.
 */
val LocalShimmerSweep = compositionLocalOf<State<Float>?> { null }

/**
 * Provides one sweep to every [ShimmerBox] and image shimmer below it. Wrap the loading branch
 * of a screen — never a loaded screen — so the animation stops when the content lands.
 */
@Composable
fun ShimmerSweepProvider(content: @Composable () -> Unit) {
    val sweep = rememberShimmerSweepState()
    ShimmerSweepProvider(sweep = sweep, content = content)
}

/** The same provider with a sweep the caller already hoisted. */
@Composable
fun ShimmerSweepProvider(
    sweep: State<Float>,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalShimmerSweep provides sweep, content = content)
}

/**
 * A skeleton placeholder for content that is still loading: a horizontal gradient sweep across
 * the box. Colors come from [MaterialTheme] so the shimmer adapts to the active theme. Render it
 * behind an image while Coil loads — the image paints over it once it arrives.
 */
@Composable
fun ShimmerBox(modifier: Modifier = Modifier) {
    ShimmerBox(progress = rememberActiveShimmerSweep(), modifier = modifier)
}

/** The enclosing provider's sweep, or this subtree's own when no provider is present. */
@Composable
fun rememberActiveShimmerSweep(): State<Float> {
    val provided = LocalShimmerSweep.current
    return if (provided != null) provided else rememberShimmerSweepState()
}

/**
 * The same placeholder, driven by a sweep obtained from [rememberShimmerSweepState] (or the
 * enclosing [ShimmerSweepProvider]).
 *
 * The sweep is read inside `drawBehind`: each frame invalidates only the draw node, not the
 * parent composable, so a shimmering grid no longer recomposes its whole screen 60 times a second.
 */
@Composable
fun ShimmerBox(
    progress: State<Float>,
    modifier: Modifier = Modifier,
) {
    val base = MaterialTheme.colorScheme.surfaceVariant
    val highlight = MaterialTheme.colorScheme.surface
    Box(
        modifier = modifier.drawBehind {
            val value = progress.value
            if (value <= 0f) {
                drawRect(base)
                return@drawBehind
            }
            val band = maxOf(size.width * SHIMMER_BAND_FRACTION, SHIMMER_MIN_BAND)
            val center = -band / 2f + value * (size.width + band)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(base, highlight, base),
                    start = Offset(x = center - band / 2f, y = 0f),
                    end = Offset(x = center + band / 2f, y = 0f),
                ),
            )
        },
    )
}

/**
 * One looping sweep that several [ShimmerBox] placeholders can share, so the whole screen lights
 * up in a single pass. Hoist it in the composable that owns the loading layout, or wrap that
 * layout in [ShimmerSweepProvider].
 *
 * The sweep runs on the frame clock directly instead of `rememberInfiniteTransition`, unchanged
 * for every non-zero motion scale (including partial scales): the frame clock is not scaled, so
 * the pace is the same everywhere.
 *
 * Reduced motion is respected when the system asks for it: at a motion duration scale of exactly
 * `0f` the sweep does not advance and stays parked at `0f`, where the draw collapses to the plain
 * base colour — a static placeholder instead of a looping one.
 *
 * The scale is read from the composition's `MotionDurationScale` coroutine-context element (the
 * successor of the removed `LocalMotionDurationScale` composition local in this Compose version);
 * the window recomposer installs the system-backed implementation there, and when no such element
 * is present the system animator duration scale setting it is backed by is read instead.
 */
@Composable
fun rememberShimmerSweepState(): State<Float> {
    val resolver = LocalContext.current.contentResolver
    val sweep = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(resolver) {
        var startMillis = -1L
        while (true) {
            withFrameMillis { frameMillis ->
                // Prefer the composition context's MotionDurationScale element; fall back to the
                // system animator duration scale it is backed by. At exactly 0 the sweep parks
                // at 0 (plain base colour) and the clock does not advance it.
                val scale = coroutineContext[MotionDurationScale.Key]?.scaleFactor
                    ?: Settings.Global.getFloat(
                        resolver,
                        Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    )
                if (scale == 0f) {
                    startMillis = -1L
                    sweep.floatValue = 0f
                } else {
                    if (startMillis < 0L) startMillis = frameMillis
                    val elapsed = (frameMillis - startMillis) % SHIMMER_DURATION_MILLIS
                    sweep.floatValue = elapsed.toFloat() / SHIMMER_DURATION_MILLIS
                }
            }
        }
    }
    return sweep
}

private const val SHIMMER_DURATION_MILLIS = 1_200L
private const val SHIMMER_BAND_FRACTION = 0.65f
private const val SHIMMER_MIN_BAND = 64f
