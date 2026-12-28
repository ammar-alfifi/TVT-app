package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation
import com.alfifi.tvtracker.core.ui.component.rememberActiveShimmerSweep
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.explore.R
import com.alfifi.tvtracker.feature.explore.RecommendationUiState

/** The personalized row: a title like every other section, and its own retry state. */
@Composable
internal fun ForYouBlock(
    state: RecommendationUiState,
    onRetry: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    onShowReason: (Recommendation) -> Unit,
    modifier: Modifier = Modifier,
    sweep: State<Float>? = null,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.recommendations_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = TvSpacing.md),
        )
        when {
            state.loading -> ExploreSectionSkeleton(sweep = sweep ?: rememberActiveShimmerSweep())
            state.failed -> ExploreFailedRow(
                messageRes = R.string.recommendations_failed,
                onRetry = onRetry,
                contentPadding = PaddingValues(horizontal = TvSpacing.md),
            )
            state.items.isEmpty() -> ExploreSectionEmpty(messageRes = R.string.recommendations_empty)

            else -> LazyRow(
                contentPadding = PaddingValues(horizontal = TvSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(
                    items = state.items,
                    key = { "${it.media.mediaType}-${it.media.mediaId}" },
                ) { recommendation ->
                    ExplorePosterCard(
                        media = recommendation.media,
                        onClick = { onMediaClick(recommendation.media) },
                        onLongClick = { onMediaLongClick(recommendation.media) },
                        onReasonClick = { onShowReason(recommendation) },
                    )
                }
            }
        }
    }
}
