package com.alfifi.tvtracker.core.ui.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The app's one switch.
 *
 * Material's defaults paint the *off* state as two shades of the same container: in the dark theme
 * the thumb (#909094-ish) sat on a track a step lighter than the card behind it, so an off switch
 * read as a disabled control — the one thing a switch must never look like. Here the off track is
 * the outline tone and the thumb is `onSurfaceVariant`, so "off" is visibly a state, not an absence.
 */
@Composable
fun TvSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
            uncheckedTrackColor = MaterialTheme.colorScheme.outlineVariant,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline,
        ),
        modifier = modifier,
    )
}
