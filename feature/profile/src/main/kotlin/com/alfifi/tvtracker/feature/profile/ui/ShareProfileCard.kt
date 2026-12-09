package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.ui.badge.color
import com.alfifi.tvtracker.core.ui.badge.vector
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R

/**
 * The shareable card. It is drawn with icons and text only (no remote images) so the capture is
 * deterministic and instant — a Coil load would not have finished when the bitmap is taken.
 */
@Composable
internal fun ShareProfileCard(state: ProfileUiState, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.width(CARD_WIDTH),
    ) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(AVATAR_SIZE)
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(AVATAR_ICON),
                )
            }
            Text(
                text = profileName(state.displayName),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(
                    R.string.profile_level_points,
                    levelLabel(state.level),
                    state.points,
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(
                    R.string.share_stats_line,
                    state.stats.watched,
                    state.stats.rated,
                    state.stats.badges,
                ),
                style = MaterialTheme.typography.labelMedium,
            )
            BadgeStrip(state = state)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BadgeStrip(state: ProfileUiState, modifier: Modifier = Modifier) {
    // Filtering and sorting the whole catalogue on every recomposition of the card was pure work
    // for an answer that only changes when the unlocked set does.
    val unlockedIds = state.unlockedIds
    val highlights = remember(unlockedIds) {
        BadgesCatalog.all
            .filter { it.id in unlockedIds }
            .sortedByDescending { it.points }
            .take(HIGHLIGHT_COUNT)
    }

    // Each badge says its own name: a row of coloured glyphs was a legend the reader had to know
    // already, and this card exists to be read by somebody else.
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        highlights.forEach { badge ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = badge.icon.vector(),
                    contentDescription = null,
                    tint = badge.tier.color(),
                    modifier = Modifier.size(BADGE_ICON),
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = stringResource(badge.titleRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val CARD_WIDTH = 300.dp
private val AVATAR_SIZE = 64.dp
private val AVATAR_ICON = 34.dp
private val BADGE_ICON = 14.dp
private const val HIGHLIGHT_COUNT = 3
