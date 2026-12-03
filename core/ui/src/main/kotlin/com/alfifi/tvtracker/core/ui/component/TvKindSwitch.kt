package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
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
 * most often, so it never belongs behind a menu. The control itself is [TvSegmentedControl]: this
 * composable only names the two options and the icons that go with them.
 */
@Composable
fun TvKindSwitch(
    kind: MediaKind,
    onKindSelect: (MediaKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    TvSegmentedControl(
        labels = listOf(
            stringResource(R.string.kind_movies),
            stringResource(R.string.kind_series),
        ),
        icons = listOf(Icons.Filled.Movie, Icons.Filled.Tv),
        selectedIndex = if (kind == MediaKind.MOVIE) 0 else 1,
        onSelect = { index -> onKindSelect(if (index == 0) MediaKind.MOVIE else MediaKind.SERIES) },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    )
}
