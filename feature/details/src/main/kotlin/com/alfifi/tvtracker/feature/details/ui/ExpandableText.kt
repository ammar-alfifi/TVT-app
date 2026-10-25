package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.feature.details.R

/**
 * Text clamped to [collapsedLines] lines that offers an explicit "show more / show less" toggle
 * whenever it is actually clipped — so a long synopsis (title story or episode summary) never hides
 * its remainder silently, and a short one shows no toggle at all.
 */
@Composable
internal fun ExpandableText(
    text: String,
    style: TextStyle,
    collapsedLines: Int,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    toggleStyle: TextStyle = MaterialTheme.typography.labelLarge,
) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    // Refreshed only while collapsed, so the toggle survives the expanded (unclamped) pass.
    var clamped by remember(text) { mutableStateOf(false) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            onTextLayout = { layout -> if (!expanded) clamped = layout.hasVisualOverflow },
        )
        if (clamped) {
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = stringResource(
                        if (expanded) R.string.details_show_less else R.string.details_show_more,
                    ),
                    style = toggleStyle,
                )
            }
        }
    }
}
