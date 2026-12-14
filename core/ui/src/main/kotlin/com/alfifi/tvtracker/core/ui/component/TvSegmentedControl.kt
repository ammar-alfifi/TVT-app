package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The app's one segmented control: a single-choice row of equal segments.
 *
 * The selection is the fill (`secondaryContainer`); a selected segment draws **no** checkmark, so
 * the option's own icon, when it has one, is what names it. Material's default checkmark on the
 * selected segment is what made this control look like three different ones across the app
 * (a checkmark in settings, genre icons in explore, a bare label elsewhere).
 *
 * [icons] is positional and may be shorter than [labels]; an option without an icon is drawn with
 * its label alone, never with a placeholder glyph.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("UnusedParameter") // minTouchTarget retained for call-site compatibility; height is always floored at 48dp.
@Composable
fun TvSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<ImageVector?> = emptyList(),
    minTouchTarget: Boolean = false,
    enabled: Boolean = true,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        labels.forEachIndexed { index, label ->
            val icon = icons.getOrNull(index)
            SegmentedButton(
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index = index, count = labels.size),
                // An explicit empty icon slot: this is what keeps Material from drawing its own
                // checkmark inside the selected segment.
                icon = { if (icon != null) Icon(imageVector = icon, contentDescription = null) },
                // minimumInteractiveComponentSize alone does not enlarge this button's measured
                // bounds (verified in tests: the semantics node stayed at M3's ~40dp), so the
                // 48dp floor is applied as heightIn as well; the segment is therefore 48dp tall
                // visually whether or not minTouchTarget is set (the parameter is retained for
                // call-site compatibility).
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = MIN_TOUCH_TARGET),
                label = {
                    Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
            )
        }
    }
}

private val MIN_TOUCH_TARGET = 48.dp
