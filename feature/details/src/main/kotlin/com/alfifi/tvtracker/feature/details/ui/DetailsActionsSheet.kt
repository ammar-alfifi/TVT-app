package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.TvSwitch
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.R

/**
 * Overflow for the personal actions that do not need a permanent slot in the hero: add-to-list,
 * trailer and changing the title's artwork. The share entry moved out of this sheet; the top bar
 * keeps its own share action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod")
fun DetailsActionsSheet(
    hasTrailer: Boolean,
    onDismiss: () -> Unit,
    onAddToList: () -> Unit,
    onPlayTrailer: () -> Unit,
    onChangePoster: () -> Unit,
    modifier: Modifier = Modifier,
    isSeries: Boolean = true,
    spoilerProtection: Boolean = false,
    hasSpoilerOverride: Boolean = false,
    onSpoilerProtectionChange: (Boolean) -> Unit = {},
    onClearSpoilerOverride: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(R.string.details_more_actions),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        )
        ActionItem(
            icon = Icons.Filled.PlaylistAdd,
            label = stringResource(R.string.details_add_to_list),
            onClick = onAddToList,
        )
        if (hasTrailer) {
            ActionItem(
                icon = Icons.Filled.PlayArrow,
                label = stringResource(R.string.details_trailer),
                onClick = onPlayTrailer,
            )
        }
        ActionItem(
            icon = Icons.Filled.Image,
            label = stringResource(R.string.details_change_poster),
            supporting = stringResource(R.string.details_change_poster_hint),
            onClick = onChangePoster,
        )
        // Spoiler protection is a series-only contract: a film shows no «هذا المسلسل» row at all.
        if (isSeries) {
            ListItem(
                headlineContent = { Text(text = stringResource(R.string.details_spoiler_this_series)) },
                supportingContent = if (hasSpoilerOverride) {
                    { Text(text = stringResource(R.string.details_spoiler_override_hint)) }
                } else {
                    null
                },
                leadingContent = {
                    Icon(imageVector = Icons.Filled.VisibilityOff, contentDescription = null)
                },
                trailingContent = {
                    TvSwitch(
                        checked = spoilerProtection,
                        onCheckedChange = onSpoilerProtectionChange,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSpoilerProtectionChange(!spoilerProtection) }
                    .padding(vertical = 2.dp),
            )
            if (hasSpoilerOverride) {
                ActionItem(
                    icon = Icons.Filled.Refresh,
                    label = stringResource(R.string.details_spoiler_use_default),
                    onClick = onClearSpoilerOverride,
                )
            }
        }
    }
}

@Composable
private fun ActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    supporting: String? = null,
) {
    ListItem(
        headlineContent = { Text(text = label) },
        supportingContent = supporting?.let { text -> { Text(text = text) } },
        leadingContent = {
            Icon(imageVector = icon, contentDescription = null)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
    )
}
