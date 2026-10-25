package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.feature.explore.R

/** The skeleton of the whole feed, shown during the very first load. */
@Composable
internal fun ExploreLoadingState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(HERO_HEIGHT),
        )
        repeat(LOADING_SECTION_COUNT) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShimmerBox(
                    modifier = Modifier
                        .fillMaxWidth(TITLE_FRACTION)
                        .height(22.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(LOADING_POSTER_COUNT) {
                        Box(
                            modifier = Modifier.size(width = POSTER_WIDTH, height = POSTER_HEIGHT),
                        ) {
                            ShimmerBox(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }
}

/** The failure state of the whole feed. */
@Composable
internal fun ExploreErrorState(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        TvErrorSection(
            message = stringResource(R.string.explore_error),
            onRetry = onRetry,
        )
    }
}

private val HERO_HEIGHT = 220.dp
private const val LOADING_SECTION_COUNT = 2
private const val LOADING_POSTER_COUNT = 4
private const val TITLE_FRACTION = 0.45f
private val POSTER_WIDTH = 124.dp
private val POSTER_HEIGHT = 186.dp
