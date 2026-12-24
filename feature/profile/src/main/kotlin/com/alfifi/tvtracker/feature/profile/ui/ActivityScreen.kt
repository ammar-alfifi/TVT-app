@file:Suppress("TooManyFunctions") // one surface: filters, rows, review expansion and states.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.WideImageWithFallback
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
 * The profile tab keeps only a single glance rail; the filters, full review text and complete
 * list live here so the tab stays aligned with the rest of the account sections. Reads the same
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

/** One rail card shared by the account section's single activity rail. */
@Composable
internal fun ActivityCard(
    item: ActivityEntry,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val dateText = item.date?.takeIf { it > 0L }?.let(::formatWatchDate)
    val type = typeLabel(item.isSeries)
    val caption = when {
        item.hasReview -> item.review
        item.isEpisode -> item.episodeTitle
        else -> null
    }
    val meta = if (item.isEpisode) {
        dateText
    } else {
        listOfNotNull(type, dateText).joinToString(" · ").ifEmpty { null }
    }
    val season = item.season
    val episode = item.episode
    val episodeBadge = if (season != null && episode != null) {
        stringResource(R.string.profile_episode_code, season, episode)
    } else {
        null
    }
    ProfileMediaCard(
        media = item.media,
        caption = caption,
        meta = meta,
        rating = item.rating,
        liked = item.liked,
        bottomBadge = episodeBadge,
        stillPath = item.stillPath,
        logoPath = coverLogos.logoOf(item.mediaType, item.mediaId),
        onClick = { onMediaClick(item.media) },
    )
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
            ActivityRow(item = item, onMediaClick = onMediaClick)
        }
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
private fun activitySubtitle(item: ActivityEntry, title: String): String {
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
private fun ActivityRow(
    item: ActivityEntry,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val title = activityTitle(item)
    val subtitle = activitySubtitle(item, title)
    val dateText = item.date?.takeIf { it > 0L }?.let(::formatWatchDate)
    val reviewKey = "activity-review:${item.key}"
    var expanded by rememberSaveable(reviewKey) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onMediaClick(item.media) }
                .padding(vertical = TvSpacing.xs),
            verticalAlignment = Alignment.Top,
        ) {
            ActivityThumb(item = item, title = title)
            Spacer(modifier = Modifier.width(TvSpacing.sm))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ActivityMarks(item = item, dateText = dateText)
                if (item.hasReview) {
                    ReviewBody(
                        review = item.review,
                        expanded = expanded,
                        onToggleExpand = { expanded = !expanded },
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

/** The row's date and own marks: dated first, then the heart and the numeric score. */
@Composable
private fun ActivityMarks(
    item: ActivityEntry,
    dateText: String?,
) {
    val ratingText = item.rating?.let { RatingFormat.profileDecimal(it) }
    val ratingDescription = if (ratingText != null) {
        stringResource(CoreUiR.string.card_rating_desc, ratingText).withWesternDigits()
    } else {
        null
    }
    if (dateText == null && !item.liked && ratingText == null) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        if (dateText != null) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        if (item.liked) {
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = stringResource(CoreUiR.string.rating_sheet_liked),
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(13.dp),
            )
        }
        if (ratingText != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                modifier = Modifier.clearAndSetSemantics {
                    this.contentDescription = ratingDescription ?: ratingText
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = ratingText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ReviewBody(
    review: String,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
) {
    var collapsedOverflow by remember(review) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        // Expanded, a very long review scrolls inside a bounded box instead of stretching the row
        // past every other entry.
        Box(
            modifier = if (expanded) {
                Modifier
                    .heightIn(max = REVIEW_MAX_HEIGHT)
                    .verticalScroll(rememberScrollState())
            } else {
                Modifier
            },
        ) {
            Text(
                text = review,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else REVIEW_COLLAPSED_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { layout ->
                    if (!expanded) collapsedOverflow = layout.hasVisualOverflow
                },
            )
        }
        if (collapsedOverflow || expanded) {
            TextButton(
                onClick = onToggleExpand,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(
                        if (expanded) {
                            R.string.profile_review_collapse
                        } else {
                            R.string.profile_review_expand
                        },
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun ActivityThumb(item: ActivityEntry, title: String) {
    val hasArt = item.stillPath != null ||
        item.media.backdropPath != null ||
        item.media.posterPath != null
    Box(
        modifier = Modifier
            .width(ACTIVITY_THUMB_WIDTH)
            .aspectRatio(ACTIVITY_THUMB_RATIO)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (!hasArt) {
            Icon(
                imageVector = item.fallbackIcon(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        } else {
            WideImageWithFallback(
                title = title,
                stillPath = item.stillPath,
                backdropPath = item.media.backdropPath,
                posterPath = item.media.posterPath,
                logoPath = null,
                mediaType = item.mediaType,
                mediaId = item.mediaId,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun ActivityEntry.fallbackIcon(): ImageVector = when {
    isEpisode -> Icons.Filled.PlayCircle
    isSeries -> Icons.Filled.Tv
    else -> Icons.Filled.Movie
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

private val ACTIVITY_THUMB_WIDTH = 96.dp
private const val ACTIVITY_THUMB_RATIO = 16f / 9f

/** A review shows four lines before it offers «اقرأ المراجعة كاملة». */
private const val REVIEW_COLLAPSED_LINES = 4

/** Ceiling for an expanded review; longer text scrolls instead of stretching the row. */
private val REVIEW_MAX_HEIGHT = 240.dp
