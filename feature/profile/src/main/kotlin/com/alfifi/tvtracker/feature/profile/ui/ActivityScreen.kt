@file:Suppress("TooManyFunctions") // one surface: filters, rows and states.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.TvWideMediaRow
import com.alfifi.tvtracker.core.ui.component.TvWideMediaRowData
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.ActivityEntry
import com.alfifi.tvtracker.feature.profile.ActivityFeed
import com.alfifi.tvtracker.feature.profile.ActivityFilter
import com.alfifi.tvtracker.feature.profile.ProfileSections
import com.alfifi.tvtracker.feature.profile.ProfileSectionsViewModel
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.toActivityFeed
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/** Public entry point of the full activity screen opened from the account section's «عرض الكل». */
@Composable
fun ActivityRoute(
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileSectionsViewModel = hiltViewModel(),
) {
    val sections by viewModel.uiState.collectAsStateWithLifecycle()
    ActivityScreen(
        sections = sections,
        onBack = onBack,
        onMediaClick = onMediaClick,
        modifier = modifier,
    )
}

/**
 * «النشاط»: every rating and review, newest first, with the category filters and their counts.
 *
 * The profile tab keeps only a single glance rail; the filters and the complete list live here
 * so the tab stays aligned with the rest of the account sections. Reads the same
 * [ProfileSections] projection as the rails, so there is no second data path.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod") // one screen: app bar, filter row, list and empty/loading states.
internal fun ActivityScreen(
    sections: ProfileSections,
    onBack: () -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by rememberSaveable { mutableStateOf(ActivityFilter.ALL) }
    val feed = remember(sections) { sections.toActivityFeed() }
    val items = remember(feed, filter) { feed.entries(filter) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.profile_activity_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.profile_activity_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                !sections.loaded -> ActivityLoadingState()
                items.isEmpty() -> ActivityEmptyState(
                    feed = feed,
                    filter = filter,
                    onFilterSelect = { filter = it },
                )

                else -> ActivityList(
                    feed = feed,
                    items = items,
                    filter = filter,
                    onFilterSelect = { filter = it },
                    onMediaClick = onMediaClick,
                )
            }
        }
    }
}

/**
 * One rail card shared by the account section's single activity rail.
 *
 * Every activity entry uses the same [ProfileMediaCard] as the other account rails, in one fixed
 * height. A review keeps the same card and puts its excerpt in the reserved caption slot; the full
 * text lives on the activity screen, so scrolled cards never change the rail's height.
 */
@Composable
internal fun ActivityCard(
    item: ActivityEntry,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val cardHeight = activityRailCardHeight()
    val dateText = item.date?.takeIf { it > 0L }?.let(::formatWatchDate)
    val type = typeLabel(item.isSeries)
    val caption = when {
        item.hasReview -> item.review
        item.isEpisode -> item.episodeTitle.orEmpty()
        else -> ""
    }
    val meta = if (item.isEpisode) {
        dateText.orEmpty()
    } else {
        listOfNotNull(type, dateText).joinToString(" · ")
    }
    ProfileMediaCard(
        media = item.media,
        modifier = Modifier.height(cardHeight),
        caption = caption,
        meta = meta,
        titleMinLines = 2,
        captionMinLines = 2,
        metaMinLines = 1,
        rating = item.rating,
        liked = item.liked,
        bottomBadge = item.episodeBadge(),
        stillPath = item.stillPath,
        logoPath = coverLogos.logoOf(item.mediaType, item.mediaId),
        onClick = { onMediaClick(item.media) },
    )
}

/** The one height of every card in the activity rail, derived from the active font scale. */
@Composable
private fun activityRailCardHeight(): Dp {
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    return remember(density, typography) {
        with(density) {
            val bodyLine = typography.bodySmall.lineHeight.toDp()
            val labelLine = typography.labelSmall.lineHeight.toDp()
            PROFILE_CARD_WIDTH / PROFILE_CARD_ART_RATIO +
                TvSpacing.xxs * 3 +
                bodyLine * 2 +
                labelLine * 3
        }
    }
}

@Composable
private fun ActivityEntry.episodeBadge(): String? {
    val season = season
    val episode = episode
    return if (season != null && episode != null) {
        stringResource(R.string.profile_episode_code, season, episode)
    } else {
        null
    }
}

@Composable
private fun ActivityLoadingState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ActivityEmptyState(
    feed: ActivityFeed,
    filter: ActivityFilter,
    onFilterSelect: (ActivityFilter) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (filter != ActivityFilter.ALL) {
            ActivityFilterRow(
                feed = feed,
                selected = filter,
                onSelect = onFilterSelect,
                modifier = Modifier.padding(horizontal = ActivitySpacing.Screen),
            )
            ActivityMessage(
                title = stringResource(R.string.profile_activity_filter_empty_title),
                description = stringResource(R.string.profile_activity_filter_empty_desc),
                actionLabel = stringResource(R.string.profile_see_all),
                onAction = { onFilterSelect(ActivityFilter.ALL) },
            )
        } else {
            ActivityMessage(
                title = stringResource(R.string.profile_activity_empty_title),
                description = stringResource(R.string.profile_activity_empty_desc),
            )
        }
    }
}

@Composable
private fun ActivityMessage(
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(ActivitySpacing.Screen),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Star,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.size(ActivitySpacing.Item))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.size(ActivitySpacing.Tight))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.size(ActivitySpacing.Item))
            TextButton(onClick = onAction) { Text(text = actionLabel) }
        }
    }
}

@Composable
private fun ActivityFilterRow(
    feed: ActivityFeed,
    selected: ActivityFilter,
    onSelect: (ActivityFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        contentPadding = PaddingValues(vertical = TvSpacing.xs),
    ) {
        items(ActivityFilter.entries, key = { it }) { filter ->
            val count = feed.count(filter)
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                    ) {
                        Text(text = stringResource(filter.labelRes()))
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalContentColor.current.copy(alpha = 0.75f),
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun ActivityList(
    feed: ActivityFeed,
    items: List<ActivityEntry>,
    filter: ActivityFilter,
    onFilterSelect: (ActivityFilter) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = ActivitySpacing.Screen,
            end = ActivitySpacing.Screen,
            bottom = ActivitySpacing.Bottom,
        ),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        // The chips scroll with the list as its first row, matching the watch-log screen.
        item(key = "activity-filters") {
            ActivityFilterRow(
                feed = feed,
                selected = filter,
                onSelect = onFilterSelect,
            )
        }
        items(items = items, key = { it.key }) { item ->
            ActivityWideRow(item = item, onMediaClick = onMediaClick)
        }
    }
}

/**
 * One list row, drawn by the canonical wide row the lists and public profile already share.
 * Wrapping surface, radius and spacing match that row 1:1 so reviews and ratings use one design.
 */
@Composable
private fun ActivityWideRow(
    item: ActivityEntry,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val title = activityTitle(item)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        TvWideMediaRow(
            data = TvWideMediaRowData(
                title = title,
                subtitle = activityWideSubtitle(item, title),
                dateText = item.date?.takeIf { it > 0L }?.let(::formatWatchDate),
                review = item.review.takeIf { it.isNotBlank() },
                posterPath = item.media.posterPath,
                backdropPath = item.stillPath ?: item.media.backdropPath,
                personalRating = item.rating,
                isLiked = item.liked,
            ),
            onClick = { onMediaClick(item.media) },
            likedDescription = if (item.liked) {
                stringResource(CoreUiR.string.rating_sheet_liked)
            } else {
                null
            },
            ratingDescription = item.rating?.let { rating ->
                stringResource(
                    CoreUiR.string.card_rating_desc,
                    RatingFormat.oneDecimal(rating),
                ).withWesternDigits()
            },
        )
    }
}

@Composable
private fun activityTitle(item: ActivityEntry): String {
    val fallback = if (item.isEpisode) {
        stringResource(R.string.profile_episode_fallback)
    } else {
        typeLabel(item.isSeries)
    }
    return item.title.ifBlank { fallback }
}

@Composable
private fun activityWideSubtitle(item: ActivityEntry, title: String): String {
    if (!item.isEpisode) return typeLabel(item.isSeries)
    val season = item.season
    val episode = item.episode
    val position = if (season != null && episode != null) {
        stringResource(R.string.profile_episode_code, season, episode)
    } else {
        null
    }
    val episodeName = item.episodeTitle?.takeIf { it.isNotBlank() && it != title }
    return listOfNotNull(position, episodeName).joinToString(" · ")
        .ifEmpty { stringResource(R.string.profile_episode_fallback) }
}

@Composable
private fun ActivityFilter.labelRes(): Int = when (this) {
    ActivityFilter.ALL -> R.string.profile_activity_filter_all
    ActivityFilter.FILMS -> R.string.profile_activity_films
    ActivityFilter.SERIES -> R.string.profile_activity_series
    ActivityFilter.EPISODES -> R.string.profile_activity_episodes
    ActivityFilter.REVIEWS -> R.string.profile_activity_reviews
}

private object ActivitySpacing {
    val Screen = 20.dp
    val Item = TvSpacing.xs
    val Tight = TvSpacing.xxs
    val Bottom = 96.dp
}
