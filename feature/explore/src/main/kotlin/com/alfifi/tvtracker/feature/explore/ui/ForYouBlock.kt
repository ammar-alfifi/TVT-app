package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationReason
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.component.rememberShimmerSweep
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.explore.R
import com.alfifi.tvtracker.feature.explore.RecommendationUiState

/** The personalized row: a clear label, a visible reason per card, and its own retry state. */
@Composable
internal fun ForYouBlock(
    state: RecommendationUiState,
    onRetry: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.recommendations_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(
                    if (state.personalized) {
                        R.string.recommendations_personalized_subtitle
                    } else {
                        R.string.recommendations_starter_subtitle
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when {
            state.loading -> ExploreSectionSkeleton(sweep = rememberShimmerSweep())
            state.failed -> RecommendationFailed(onRetry)
            state.items.isEmpty() -> Text(
                text = stringResource(R.string.recommendations_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
            )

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
                        metaLabel = recommendation.reasonLabel(),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecommendationFailed(onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.recommendations_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(text = stringResource(R.string.explore_retry))
        }
    }
}

@Composable
private fun Recommendation.reasonLabel(): String = when (val reason = reason) {
    is RecommendationReason.SimilarTo -> stringResource(
        if (reason.liked) R.string.recommendations_reason_liked else R.string.recommendations_reason_rated,
        reason.title,
    )

    is RecommendationReason.FavoriteGenre -> stringResource(
        R.string.recommendations_reason_genre,
        genreLabel(reason.genreId, fallback = ""),
    )

    RecommendationReason.Trending -> stringResource(R.string.recommendations_reason_trending)
    RecommendationReason.Discovery -> stringResource(R.string.recommendations_reason_discovery)
}
