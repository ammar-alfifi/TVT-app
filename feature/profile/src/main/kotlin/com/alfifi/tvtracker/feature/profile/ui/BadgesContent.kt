@file:Suppress("TooManyFunctions") // one cohesive screen: hero, category row and grid.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.BadgeCategory
import com.alfifi.tvtracker.core.ui.component.TvBadgeCard
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.BadgesUiState
import com.alfifi.tvtracker.feature.profile.R

/** The achievements screen: points/level hero, category tabs and the locked/unlocked grid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BadgesContent(
    state: BadgesUiState,
    onBack: () -> Unit,
    onCategorySelect: (BadgeCategory?) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.badges_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.badges_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            BadgesHero(state = state)
            if (state.failed) {
                Text(
                    text = stringResource(R.string.badges_failed),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = TvSpacing.md),
                )
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.padding(horizontal = TvSpacing.md),
                ) {
                    Text(text = stringResource(R.string.profile_retry))
                }
            }
            BadgesCategoryRow(current = state.category, onCategorySelect = onCategorySelect)
            BadgesGrid(state = state)
        }
    }
}

@Composable
private fun BadgesHero(state: BadgesUiState, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    ) {
        Row(
            modifier = Modifier.padding(TvSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = state.points.toString(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = pluralStringResource(R.plurals.badges_points_label, state.points),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            LevelRing(state = state)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(
                        R.string.badges_progress_count,
                        state.unlockedCount,
                        state.totalCount,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.badges_unlocked_label),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun LevelRing(state: BadgesUiState, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(RING_SIZE),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { state.level.progress / 100f },
            strokeWidth = RING_STROKE,
            trackColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize(),
        )
        Text(
            text = levelLabel(state.level),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun BadgesCategoryRow(
    current: BadgeCategory?,
    onCategorySelect: (BadgeCategory?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options: List<BadgeCategory?> = listOf(null) + BadgeCategory.entries.toList()

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        items(options, key = { it?.raw ?: ALL_KEY }) { category ->
            FilterChip(
                selected = current == category,
                onClick = { onCategorySelect(category) },
                label = { Text(text = category.label()) },
            )
        }
    }
}

@Composable
private fun BadgeCategory?.label(): String = when (this) {
    null -> stringResource(R.string.badges_category_all)
    BadgeCategory.WATCHING -> stringResource(R.string.badges_category_watching)
    BadgeCategory.RATING -> stringResource(R.string.badges_category_rating)
    BadgeCategory.LIKING -> stringResource(R.string.badges_category_liking)
    BadgeCategory.LISTS -> stringResource(R.string.badges_category_lists)
    BadgeCategory.SPECIAL -> stringResource(R.string.badges_category_special)
}

@Composable
private fun BadgesGrid(state: BadgesUiState, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columnsFor(maxWidth)),
            contentPadding = PaddingValues(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(state.visible, key = { badge -> badge.id }) { badge ->
                TvBadgeCard(badge = badge, unlockedAt = state.unlockedAt(badge.id))
            }
        }
    }
}

private fun columnsFor(width: Dp): Int = when {
    width < MEDIUM_WIDTH -> BADGE_COLUMNS_COMPACT
    width < EXPANDED_WIDTH -> BADGE_COLUMNS_MEDIUM
    else -> BADGE_COLUMNS_EXPANDED
}

private val RING_SIZE = 84.dp
private val RING_STROKE = 5.dp
private val MEDIUM_WIDTH = 600.dp
private val EXPANDED_WIDTH = 840.dp
private const val BADGE_COLUMNS_COMPACT = 2
private const val BADGE_COLUMNS_MEDIUM = 3
private const val BADGE_COLUMNS_EXPANDED = 4
private const val ALL_KEY = "all"
