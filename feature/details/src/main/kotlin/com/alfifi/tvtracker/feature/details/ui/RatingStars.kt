package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 5-star rating control at **quarter-star** precision (MODIFICATIONS §4.3). Supports both tap and
 * horizontal drag across the row; tapping the active value clears the rating (kept behaviour).
 *
 * The scale itself always reads left-to-right (`1★` leftmost) in every locale, so display and input
 * never disagree in the Arabic RTL layout.
 */
@Composable
fun RatingStars(
    rating: Double?,
    onSelect: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = STAR_BUTTON_SIZE,
    enabled: Boolean = true,
) {
    val current by rememberUpdatedState(rating ?: 0.0)
    val select by rememberUpdatedState(onSelect)
    var rowWidth by remember { mutableIntStateOf(0) }

    val valueAt: (Float) -> Double = { x ->
        if (rowWidth <= 0) {
            current
        } else {
            val raw = (x / rowWidth) * STAR_COUNT
            ((raw * STEPS_PER_STAR).roundToInt() / STEPS_PER_STAR.toDouble())
                .coerceIn(0.0, STAR_COUNT.toDouble())
        }
    }

    val description = rating?.let {
        stringResource(R.string.details_rating_value, String.format(Locale.US, "%.2f", it))
    } ?: stringResource(R.string.details_rating_none)

    Row(
        modifier = modifier.semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(STAR_GAP),
    ) {
        // A star scale is a numeric axis, so it always reads left-to-right — exactly like the
        // ratings matrix. Forcing LTR here keeps the glyphs, the drag/tap maths and the partial
        // fill in one coordinate space even inside the Arabic (RTL) screen; the clear button stays
        // outside so it keeps its trailing position in the surrounding layout direction.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            StarGlyphs(
                current = current,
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
        }
        if (rating != null) {
            RatingClearButton(size = starSize, onClick = { select(null) })
        }
    }
}

/** The five glyphs of [current] stars, laid out as one left-to-right run. */
@Composable
private fun StarGlyphs(current: Double, starSize: Dp, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(STAR_GAP),
    ) {
        for (index in 1..STAR_COUNT) {
            StarGlyph(
                fraction = (current - (index - 1)).coerceIn(0.0, 1.0).toFloat(),
                size = starSize,
            )
        }
    }
}

/** Trailing action that drops the rating; only rendered while a rating exists. */
@Composable
private fun RatingClearButton(size: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(size)) {
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = stringResource(R.string.details_rating_clear),
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(size * ICON_RATIO),
        )
    }
}

/** One star drawn as an empty glyph with the filled glyph clipped to [fraction]. */
@Composable
private fun StarGlyph(fraction: Float, size: Dp, modifier: Modifier = Modifier) {
    val outline = MaterialTheme.colorScheme.outline
    val primary = MaterialTheme.colorScheme.primary
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Filled.Star,
            contentDescription = null,
            tint = outline,
            modifier = Modifier.size(size * ICON_RATIO),
        )
        if (fraction > 0f) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                tint = primary,
                modifier = Modifier
                    .size(size * ICON_RATIO)
                    .drawWithContent {
                        clipRect(right = this.size.width * fraction) {
                            this@drawWithContent.drawContent()
                        }
                    },
            )
        }
    }
}

private const val STAR_COUNT = 5
private const val STEPS_PER_STAR = 4 // quarter-star precision
private const val ICON_RATIO = 0.82f
private val STAR_BUTTON_SIZE = 38.dp
private val STAR_GAP = 2.dp
