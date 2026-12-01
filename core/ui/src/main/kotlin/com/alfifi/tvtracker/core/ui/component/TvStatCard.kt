package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * Compact counter tile used by the library and profile headers (number + caption + icon).
 * Lives in the design system so both features render identical stats rows.
 *
 * [width] null lets the tile size itself from its caption (used by the scroll-away library strip,
 * where a longer Arabic caption must not be truncated). [onClick] turns the tile into a shortcut to
 * the matching section, so a counter doubles as navigation.
 */
@Composable
fun TvStatCard(
    icon: ImageVector,
    value: Int,
    label: String,
    modifier: Modifier = Modifier,
    width: Dp? = STAT_CARD_WIDTH,
    onClick: (() -> Unit)? = null,
) {
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .heightIn(min = STAT_CARD_MIN_HEIGHT)
                .padding(horizontal = TvSpacing.sm, vertical = TvSpacing.xs + 2.dp),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val sized = if (width != null) modifier.width(width) else modifier
    if (onClick != null) {
        Surface(
            onClick = onClick,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = MaterialTheme.shapes.large,
            border = statBorder(),
            modifier = sized,
        ) {
            content()
        }
    } else {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = MaterialTheme.shapes.large,
            border = statBorder(),
            modifier = sized,
        ) {
            content()
        }
    }
}

/**
 * The tile's edge. `surfaceContainerHigh` on the page background measures 1.22:1 — a boundary the eye
 * cannot find — so the tile carries one outline step as well.
 */
@Composable
private fun statBorder(): BorderStroke = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

private val STAT_CARD_WIDTH = 108.dp
private val STAT_CARD_MIN_HEIGHT = 88.dp

@Preview(showBackground = true)
@Composable
private fun TvStatCardPreview() {
    BaseTheme(darkTheme = false) {
        TvStatCard(
            icon = Icons.Filled.Star,
            value = 42,
            label = "تقييماتي",
        )
    }
}
