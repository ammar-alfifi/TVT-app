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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.RatingScale
import com.alfifi.tvtracker.core.ui.R

/**
 * Five stars for the app's 0–10 personal rating, at the scale's 0.5-step precision.
 *
 * The run reads **right-to-left** like the rest of the Arabic screen: the first star sits at the
 * right and the rating grows leftwards. A partially filled star fills from the **reading-edge
 * start** — the right side — so its filled part stays adjacent to the stars before it and the
 * empty part sits on the outer edge. The glyph itself is never mirrored.
 *
 * [onSelect] receives the value on the app's 0.5 grid (or `null` when the active value is tapped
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
    val valueAt: (Float) -> Double = { x -> stripValue(x, rowWidth, current) }

    // A tap lands on one star, not on a continuous strip: the strip maths gave a tap on the middle
    // of the fourth star 7.0 (an artifact of 0.5-step rounding), while every user reads "I tapped
    // the fourth star" as 8 of 10. A tap therefore selects that star whole, and the first half of
    // a star selects the half point — the convention every star rating follows.
    val valueForTap: (Float) -> Double = { x -> tappedStarValue(x, rowWidth, current) }

    Row(
        modifier = modifier.then(
            if (contentDescription != null) {
                Modifier.semantics { this.contentDescription = contentDescription }
            } else {
                Modifier
            },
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
                        val value = valueForTap(offset.x)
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
            IconButton(onClick = { select(null) }, modifier = Modifier.size(starSize)) {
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

private const val STAR_COUNT = 5
private const val HALF = 0.5f
private const val ICON_RATIO = 0.82f
private const val FILL_COMPRESSION = 0.6f
private const val EMPTY_STAR_ALPHA = 0.70f

/** The share of a star's width that a tap reads as its half point (its trailing quarter). */
private const val TAP_HALF_ZONE = 0.25f

/** The value under a finger that is dragging across the whole run, in 0.5 steps. */
private fun stripValue(x: Float, width: Int, current: Double?): Double {
    if (width <= 0) return current ?: 0.0
    val fromStart = (width - x) / width
    return RatingScale.normalizeTo(
        fromStart.coerceIn(0f, 1f).toDouble() * RatingScale.MAX,
        RatingScale.WEB_SCALE,
    ) ?: 0.0
}

/**
 * The value a tap asks for: the star it lands on, or that star's half when it lands on the star's
 * own trailing quarter.
 *
 * The split is not at the star's centre. A finger lands on a 48dp glyph as "this one", so the
 * centre — where a user aims — must be the whole star; halving from the middle left the centre a
 * coin flip between «5.0» and «6.0» for the third star. The trailing quarter still reaches the
 * half point, which is what the half exists for.
 */
private fun tappedStarValue(x: Float, width: Int, current: Double?): Double {
    if (width <= 0) return current ?: 0.0
    val starWidth = width.toFloat() / STAR_COUNT
    val fromStart = (width - x).coerceIn(0f, width - 1f)
    val starIndex = (fromStart / starWidth).toInt().coerceIn(0, STAR_COUNT - 1)
    val withinStar = (fromStart - starIndex * starWidth) / starWidth
    val pointsPerStar = RatingScale.MAX / STAR_COUNT
    val whole = if (withinStar >= TAP_HALF_ZONE) pointsPerStar else pointsPerStar / 2
    return RatingScale.normalizeTo(starIndex * pointsPerStar + whole, RatingScale.WEB_SCALE) ?: 0.0
}

// The clear button is a touch target by default, not an afterthought of the caller's starSize.
private val STAR_BUTTON_SIZE = 48.dp
private val STAR_GAP = 4.dp
