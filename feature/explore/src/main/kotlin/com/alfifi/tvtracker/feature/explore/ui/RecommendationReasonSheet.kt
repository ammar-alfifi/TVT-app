package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.recommendation.Recommendation
import com.alfifi.tvtracker.core.domain.recommendation.RecommendationReason
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.explore.R

/**
 * «لماذا اقترحنا هذا؟» — the visible half of the published policy.
 *
 * Every pick arrives with the evidence that produced it ([RecommendationReason]); the sheet turns
 * that evidence into one sentence and offers the two honest next steps: stop seeing this title
 * («أخفِ هذا الاقتراح»), or close. Trakt ships the same shape as a «Why this?» drawer; the wording
 * here names the actual anchor («مشابه لـ …») instead of a generic «because you watched».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecommendationReasonSheet(
    recommendation: Recommendation,
    onDismiss: () -> Unit,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md)
                .padding(bottom = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Text(
                text = stringResource(R.string.recommendation_reason_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = recommendation.media.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = recommendationReasonText(recommendation.reason),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.recommendation_policy_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onHide,
                    modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET),
                ) {
                    Text(
                        text = stringResource(R.string.recommendation_hide),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = MIN_TOUCH_TARGET),
                ) {
                    Text(text = stringResource(R.string.recommendation_close))
                }
            }
        }
    }
}

/**
 * The evidence as one sentence.
 *
 * The genre fallback is a real sentence, not an empty label: an unknown genre id must still say
 * something true rather than print «لأنك تحب: » with nothing after the colon.
 */
@Composable
internal fun recommendationReasonText(reason: RecommendationReason): String = when (reason) {
    is RecommendationReason.SimilarTo -> stringResource(
        if (reason.liked) {
            R.string.recommendation_reason_similar_liked
        } else {
            R.string.recommendation_reason_similar
        },
        reason.title,
    )

    is RecommendationReason.FavoriteGenre -> stringResource(
        R.string.recommendation_reason_genre,
        genreLabel(reason.genreId, stringResource(R.string.recommendation_reason_genre_unknown)),
    )

    RecommendationReason.Trending -> stringResource(R.string.recommendation_reason_trending)
    RecommendationReason.Discovery -> stringResource(R.string.recommendation_reason_discovery)
}

/** Material's minimum: a text button inside a sheet is still a touch target. */
private val MIN_TOUCH_TARGET = 48.dp
