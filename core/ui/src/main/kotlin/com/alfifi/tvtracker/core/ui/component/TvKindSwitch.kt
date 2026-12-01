package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * The movies / series switch.
 *
 * It is shared by the explore feed and the browse grid so the two surfaces answer the same
 * question the same way, and it is always on screen — the kind is the one choice a user makes
 * most often, so it never belongs behind a menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvKindSwitch(
    kind: MediaKind,
    onKindSelect: (MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    ) {
        SegmentedButton(
            selected = kind == MediaKind.MOVIE,
            onClick = { onKindSelect(MediaKind.MOVIE) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = KIND_COUNT),
            icon = { Icon(imageVector = Icons.Filled.Movie, contentDescription = null) },
            label = { Text(text = stringResource(R.string.kind_movies)) },
        )
        SegmentedButton(
            selected = kind == MediaKind.SERIES,
            onClick = { onKindSelect(MediaKind.SERIES) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = KIND_COUNT),
            icon = { Icon(imageVector = Icons.Filled.Tv, contentDescription = null) },
            label = { Text(text = stringResource(R.string.kind_series)) },
        )
    }
}

private const val KIND_COUNT = 2
