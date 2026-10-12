package com.alfifi.tvtracker.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.R
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCard

/**
 * Stage 1 bootstrap screen: trending grid over the proxy, offline-first via Room.
 * Replaced by the real Browse feature (TMDB filters + Paging + RemoteMediator) in Stage 2.
 */
@Composable
fun TvHomeRoute(
    modifier: Modifier = Modifier,
    viewModel: TvHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    when (val value = state) {
        HomeUiState.Loading -> LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().statusBarsPadding(),
        )

        is HomeUiState.Error -> TvErrorSection(
            message = value.message,
            onRetry = viewModel::load,
            modifier = modifier.fillMaxSize(),
        )

        is HomeUiState.Success -> TvHomeContent(
            trendingMovies = value.trendingMovies,
            modifier = modifier,
        )
    }
}

@Composable
private fun TvHomeContent(
    trendingMovies: List<com.alfifi.tvtracker.core.domain.model.MediaSummary>,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.home_trending_movies),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier
                .padding(16.dp)
                .statusBarsPadding()
                .semantics { heading() },
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 110.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(trendingMovies) { media ->
                TvMediaPosterCard(
                    media = media,
                    onClick = { /* stage 2: navigation to details */ },
                )
            }
        }
    }
}
