package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * The app's card, and the only way a screen draws one.
 *
 * `docs/DESIGN_SYSTEM.md` §2 fixes the surface as `surfaceContainerHigh` with one `outlineVariant`
 * step at 1dp *whenever the fill is closer than 1.5:1 to the page*. The palette puts that pair at
 * 1.22:1, so the edge is not optional: without it a card is a rectangle the eye cannot find. Both
 * halves live here so no caller can take one and leave the other — a bare Material `Card` measures
 * the same fill with no edge, which is how the library shelves ended up edgeless while the profile
 * tiles carried one. `DesignTokensTest` fails the build if a shipped screen composes `Card` itself.
 *
 * [contentPadding] is zero by default: the tile components that use this card own their own inset
 * (the stat tile centres a glyph, a shelf tile distributes three rows), and a second inset would
 * silently double the first.
 */
@Composable
fun TvCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.large,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val color = MaterialTheme.colorScheme.surfaceContainerHigh
    val contentColor = MaterialTheme.colorScheme.onSurface
    val border = BorderStroke(CARD_OUTLINE, MaterialTheme.colorScheme.outlineVariant)
    if (onClick == null) {
        Surface(
            color = color,
            contentColor = contentColor,
            shape = shape,
            border = border,
            modifier = modifier,
        ) {
            Body(contentPadding = contentPadding, content = content)
        }
    } else {
        Surface(
            onClick = onClick,
            color = color,
            contentColor = contentColor,
            shape = shape,
            border = border,
            modifier = modifier,
        ) {
            Body(contentPadding = contentPadding, content = content)
        }
    }
}

@Composable
private fun Body(
    contentPadding: PaddingValues,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.padding(contentPadding), content = content)
}

/** One device pixel at 420dpi is 0.38dp; 1dp is the thinnest edge the eye reads as a boundary. */
private val CARD_OUTLINE = 1.dp
