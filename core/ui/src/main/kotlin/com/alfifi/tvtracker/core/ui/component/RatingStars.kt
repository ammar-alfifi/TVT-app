package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.AccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * Five stars for the app's 0–10 personal rating, at the scale's 0.1-step precision.
 *
 * The run reads **right-to-left** like the rest of the Arabic screen: the first star sits at the
 * right and the rating grows leftwards. A partially filled star fills from the **reading-edge
 * start** — the right side — so its filled part stays adjacent to the stars before it and the
 * empty part sits on the outer edge. The glyph itself is never mirrored.
 *
 * [onSelect] receives the value on the app's 0.1 grid (or `null` when the active value is tapped
 * again). [contentDescription] and [clearContentDescription] come from the caller so each screen
 * keeps its own wording and scale label. The parameters are the one control's whole surface: the
 * rating, its callback, its sizing and the caller's wording.
 */
@Composable
fun RatingStars(
    rating: Double?,
    onSelect: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = STAR_BUTTON_SIZE,
    enabled: Boolean = true,
    showClear: Boolean = true,
    contentDescription: String? = null,
    // An icon-only button with no name is announced as just «زر»: the default is the label, so a
    // caller that has nothing more specific to say still reads correctly.
    clearContentDescription: String? = stringResource(R.string.rating_clear),
) {
    val scale = RatingScale.WEB_SCALE
    val current by rememberUpdatedState(RatingScale.normalizeTo(rating, scale))
    val select by rememberUpdatedState(onSelect)
    var rowWidth by remember { mutableIntStateOf(0) }

    // The star run is pinned to RTL, so the first star is the rightmost one; the pointer maths
    // therefore reads the distance from the right edge whatever the surrounding locale is.
    // Both gestures read the same continuous strip: the exact finger position, snapped to the
    // scale's 0.1 grid. A tap that rounded to whole/half stars (the old convention) could never
    // land on 8.3 — with tenths the tap position itself is the value, and the caller's stepper
    // and slider are the fine adjustment around it.
    val valueAt: (Float) -> Double = { x -> stripValue(x, rowWidth, current) }

    // Screen-reader adjustment: TalkBack steps this node with ACTION_SET_PROGRESS, which lands
    // here as `SetProgress` with an absolute value — snapped onto the same 0.1 grid the finger
    // uses. It never produces the tap-again `null` clear: clearing stays with the clear button
    // (and, in the sheet, its own confirmed exit). (The resolved Compose BOM has no
    // `Modifier.adjustable`/`SemanticsActions.Increase`; `progressBarRangeInfo` + `SetProgress`
    // is the successor mechanism the accessibility delegate maps TalkBack increments onto.)
    Row(
        modifier = modifier.ratingAdjustableSemantics(
            currentValue = (current ?: 0.0).toFloat(),
            contentDescription = contentDescription,
            enabled = enabled,
            onValueChange = { value -> RatingScale.normalize(value.toDouble())?.let(select) },
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(STAR_GAP),
    ) {
        StarGlyphs(
            rating = current ?: 0.0,
            starSize = starSize,
            modifier = Modifier
                .onSizeChanged { rowWidth = it.width }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val value = valueAt(offset.x)
                        select(if (value == current) null else value)
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        select(valueAt(change.position.x))
                    }
                },
        )
        if (showClear && current != null) {
            IconButton(
                onClick = { select(null) },
                // The button node (not just its glyph) is floored at 48dp: a caller passing a
                // smaller starSize would otherwise shrink the touch target below 48dp, and
                // minimumInteractiveComponentSize alone measured 24dp in tests when combined
                // with size(starSize). The glyph itself keeps the caller's starSize.
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(starSize.coerceAtLeast(TvSpacing.touchTarget)),
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = clearContentDescription,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(starSize * ICON_RATIO),
                )
            }
        }
    }
}

/**
 * The adjustable semantics for [RatingStars]: range info on the 0..10 tenth-step grid plus the
 * `SetProgress` action TalkBack steps with (absolute values, normalized by the caller). When
 * disabled the node carries `disabled()` and no set-progress action.
 */
private fun Modifier.ratingAdjustableSemantics(
    currentValue: Float,
    contentDescription: String?,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
): Modifier = semantics {
    if (contentDescription != null) this.contentDescription = contentDescription
    progressBarRangeInfo = ProgressBarRangeInfo(
        current = currentValue,
        range = 0f..RatingScale.MAX.toFloat(),
        steps = ADJUSTABLE_STEPS,
    )
    if (enabled) {
        set(
            SemanticsActions.SetProgress,
            AccessibilityAction(label = null) { value: Float ->
                onValueChange(value)
                true
            },
        )
    } else {
        disabled()
    }
}

/**
 * Read-only five-star run for rows and cards: the same glyphs as [RatingStars], without gestures
 * or a clear action. The caller owns the semantics (a row describes the rating in its own words).
 */
@Composable
fun StarRatingDisplay(
    rating: Double?,
    starSize: Dp,
    modifier: Modifier = Modifier,
) {
    StarGlyphs(rating = RatingScale.normalize(rating) ?: 0.0, starSize = starSize, modifier = modifier)
}

/** The five glyphs of [rating] (0–10), laid out as one right-to-left run. */
@Composable
private fun StarGlyphs(rating: Double, starSize: Dp, modifier: Modifier = Modifier) {
    val stars = rating.coerceIn(0.0, RatingScale.MAX) / RatingScale.MAX * STAR_COUNT
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(STAR_GAP),
        ) {
            for (index in 1..STAR_COUNT) {
                val fraction = (stars - (index - 1)).coerceIn(0.0, 1.0).toFloat()
                StarGlyph(fraction = fraction, size = starSize)
            }
        }
    }
}

/**
 * One star drawn as a hollow glyph with the filled glyph clipped to [fraction] at the start edge.
 *
 * Both layers are the same star geometry (hollow + filled), so a partial fill never shows a seam;
 * the empty part reads as a thin outline, and the fill alone carries the amount.
 */
@Composable
private fun StarGlyph(fraction: Float, size: Dp) {
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(R.drawable.ic_star_outline),
            contentDescription = null,
            colorFilter = ColorFilter.tint(
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = EMPTY_STAR_ALPHA),
            ),
            modifier = Modifier.size(size * ICON_RATIO),
        )
        if (fraction > 0f) {
            Image(
                painter = painterResource(R.drawable.ic_star_filled),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .size(size * ICON_RATIO)
                    .drawWithContent {
                        val filled = this.size.width * starFillWidth(fraction)
                        clipRect(left = this.size.width - filled, right = this.size.width) {
                            this@drawWithContent.drawContent()
                        }
                    },
            )
        }
    }
}

/**
 * Optical width of a partial star.
 *
 * A five-point star's tips are thin, so the left quarter of its **width** holds much less than a
 * quarter of the visible body; the right quarter is likewise almost all point. Pulling the fill
 * toward the middle by [FILL_COMPRESSION] lets the quarter and three-quarter steps read as the
 * amounts they represent instead of as a sliver and an almost-full star. Empty, half and full
 * stars are untouched.
 */
internal fun starFillWidth(fraction: Float): Float = when {
    fraction <= 0f -> 0f
    fraction >= 1f -> 1f
    else -> HALF + (fraction - HALF) * FILL_COMPRESSION
}

/** 0..10 at 0.1 steps: 100 intervals, so one TalkBack increase/decrease is one tenth. */
private const val ADJUSTABLE_STEPS = 100
private const val STAR_COUNT = 5
private const val HALF = 0.5f
private const val ICON_RATIO = 0.82f
private const val FILL_COMPRESSION = 0.6f
private const val EMPTY_STAR_ALPHA = 0.70f

/** The value under a finger, in the scale's 0.1 steps: the tap and drag share this one reading. */
private fun stripValue(x: Float, width: Int, current: Double?): Double {
    if (width <= 0) return current ?: 0.0
    val fromStart = (width - x) / width
    return RatingScale.normalizeTo(
        fromStart.coerceIn(0f, 1f).toDouble() * RatingScale.MAX,
        RatingScale.WEB_SCALE,
    ) ?: 0.0
}

// The clear button is a touch target by default, not an afterthought of the caller's starSize.
private val STAR_BUTTON_SIZE = 48.dp
private val STAR_GAP = 4.dp
