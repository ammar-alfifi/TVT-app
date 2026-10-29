package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.ui.component.PosterWithFallback
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.feature.profile.ProfileLibrarySection
import com.alfifi.tvtracker.feature.profile.ProfileSections
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The account tab, rebuilt to Trakt's shape: one identity row, a this-month/all-time stats card,
 * then collapsible horizontal rails for favourites, screen time, history, activity, progress and
 * the library. The old vertical card dashboard is gone; sections breathe and the media itself is
 * the visual identity.
 *
 * Structure follows the official Trakt Android profile (GPLv3) as a behavioural reference only;
 * this is an original Material 3 implementation with no copied code or assets.
 */
@Composable
internal fun ProfileScreen(
    state: ProfileUiState,
    sections: ProfileSections,
    snackbarHostState: SnackbarHostState,
    onMediaClick: (MediaSummary) -> Unit,
    onEdit: () -> Unit,
    onBadges: () -> Unit,
    onShare: () -> Unit,
    onOpenLibrary: (ProfileLibrarySection) -> Unit,
    onOpenWatchLog: () -> Unit,
    onOpenCloud: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val level = remember(state.badges) { state.level }
    val points = remember(state.badges) { state.points }
    val unlockedCount = remember(state.badges) { state.unlockedCount }
    val badgeTotal = remember(state.badges) { state.badgeTotal }
    val actions = remember(
        onMediaClick,
        onEdit,
        onBadges,
        onShare,
        onOpenLibrary,
        onOpenWatchLog,
        onOpenCloud,
        onOpenSettings,
    ) {
        ProfileActions(
            onMediaClick = onMediaClick,
            onEdit = onEdit,
            onBadges = onBadges,
            onShare = onShare,
            onOpenLibrary = onOpenLibrary,
            onOpenWatchLog = onOpenWatchLog,
            onOpenCloud = onOpenCloud,
            onOpenSettings = onOpenSettings,
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            identityItems(
                state = state,
                sections = sections,
                level = level,
                points = points,
                actions = actions,
            )
            collectionItems(
                state = state,
                sections = sections,
                unlockedCount = unlockedCount,
                badgeTotal = badgeTotal,
                actions = actions,
            )
        }
    }
}

/** The callbacks the profile sections share; bundling them keeps every helper short. */
private class ProfileActions(
    val onMediaClick: (MediaSummary) -> Unit,
    val onEdit: () -> Unit,
    val onBadges: () -> Unit,
    val onShare: () -> Unit,
    val onOpenLibrary: (ProfileLibrarySection) -> Unit,
    val onOpenWatchLog: () -> Unit,
    val onOpenCloud: () -> Unit,
    val onOpenSettings: () -> Unit,
)

private fun LazyListScope.identityItems(
    state: ProfileUiState,
    sections: ProfileSections,
    level: ProfileLevel,
    points: Int,
    actions: ProfileActions,
) {
    item(key = "identity") {
        ProfileTopBar(
            profile = state.profile,
            displayName = state.displayName,
            level = level,
            points = points,
            onEdit = actions.onEdit,
            onShare = actions.onShare,
            onSettings = actions.onOpenSettings,
        )
    }
    item(key = "stats") {
        ProfileStatsCard(state = state, modifier = Modifier.padding(horizontal = 20.dp))
    }
    item(key = "cloud") {
        CloudAccountCard(
            username = state.cloudUsername,
            onClick = actions.onOpenCloud,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
    item(key = "favorites") {
        FavoritesSection(
            sections = sections,
            onMediaClick = actions.onMediaClick,
            onOpenLibrary = { actions.onOpenLibrary(ProfileLibrarySection.WATCHED) },
        )
    }
    item(key = "screen-time") {
        ScreenTimeSection(state = state)
    }
}

private fun LazyListScope.collectionItems(
    state: ProfileUiState,
    sections: ProfileSections,
    unlockedCount: Int,
    badgeTotal: Int,
    actions: ProfileActions,
) {
    item(key = "history") {
        HistorySection(
            sections = sections,
            onMediaClick = actions.onMediaClick,
            onOpenWatchLog = actions.onOpenWatchLog,
        )
    }
    item(key = "activity") {
        ActivitySection(
            sections = sections,
            onMediaClick = actions.onMediaClick,
            onOpenLibrary = { actions.onOpenLibrary(ProfileLibrarySection.RATED) },
        )
    }
    item(key = "progress") {
        ProgressSection(
            sections = sections,
            onMediaClick = actions.onMediaClick,
            onOpenLibrary = { actions.onOpenLibrary(ProfileLibrarySection.WATCHED) },
        )
    }
    item(key = "episode-ratings") {
        EpisodeRatingsSection(state = state, onMediaClick = actions.onMediaClick)
    }
    item(key = "library") {
        LibrarySection(
            state = state,
            sections = sections,
            onMediaClick = actions.onMediaClick,
            onOpenLibrary = { actions.onOpenLibrary(ProfileLibrarySection.WATCHLIST) },
        )
    }
    item(key = "achievements") {
        AchievementsSection(
            state = state,
            unlockedCount = unlockedCount,
            badgeTotal = badgeTotal,
            onBadges = actions.onBadges,
        )
    }
}

/**
 * The single entry point to the cloud account. It states whether an account is linked, because a
 * user who never opened the screen otherwise has no way to know their lists only live on the phone.
 */
@Composable
private fun CloudAccountCard(
    username: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (username == null) Icons.Filled.CloudOff else Icons.Filled.CloudDone,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.profile_cloud_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = username?.let { name -> stringResource(R.string.profile_cloud_linked, name) }
                        ?: stringResource(R.string.profile_cloud_unlinked),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileTopBar(
    profile: UserProfile,
    displayName: String,
    level: ProfileLevel,
    points: Int,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProfileAvatar(profile = profile, displayName = displayName, onEdit = onEdit)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profileName(displayName),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.profile_level_points, levelLabel(level), points),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onSettings) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = stringResource(R.string.profile_settings),
            )
        }
        IconButton(onClick = onShare) {
            Icon(
                imageVector = Icons.Filled.Share,
                contentDescription = stringResource(R.string.profile_share),
            )
        }
    }
}

@Composable
private fun ProfileAvatar(
    profile: UserProfile,
    displayName: String,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = profile.imageUrl
    Box(
        modifier = modifier
            .size(54.dp)
            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
            .padding(2.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(
                onClickLabel = stringResource(R.string.profile_edit),
                onClick = onEdit,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (!image.isNullOrBlank()) {
            TvRemoteImage(
                url = image,
                contentDescription = stringResource(R.string.profile_avatar),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = profileName(displayName).take(1),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** Trakt's two-page "this month / all time" card, recoloured with the M3 primary container. */
@Composable
private fun ProfileStatsCard(
    state: ProfileUiState,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val now = remember { LocalDate.now() }
    val year = now.year.toString()
    val monthName = remember(now) {
        DateTimeFormatter.ofPattern("MMMM", Locale.getDefault().withWesternDigits()).format(now)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { page = if (page == 0) 1 else 0 },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (page == 0) {
                        Icons.Filled.CalendarMonth
                    } else {
                        Icons.Filled.History
                    },
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(
                        if (page == 0) {
                            R.string.profile_stats_this_month
                        } else {
                            R.string.profile_stats_all_time
                        },
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = year,
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            Crossfade(
                targetState = page,
                animationSpec = tween(durationMillis = 180),
                label = "profile-stats-page",
            ) { current ->
                val month = current == 0
                StatsPage(
                    episodes = if (month) state.dashboard.monthEpisodes else state.stats.episodes,
                    series = if (month) state.dashboard.monthSeries else state.stats.series,
                    movies = if (month) state.dashboard.monthMovies else state.stats.movies,
                    watched = if (month) state.dashboard.monthWatched else state.stats.watched,
                    rated = if (month) state.dashboard.monthRated else state.stats.rated,
                    // Episode ratings carry no date of their own, so the month page cannot split
                    // them: the counter is all-time and the month page leaves it out.
                    ratedEpisodes = if (month) null else state.dashboard.ratedEpisodes,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (page == 0) {
                        monthName
                    } else {
                        stringResource(R.string.profile_stats_since_start)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                    modifier = Modifier.weight(1f),
                )
                PagerDots(
                    page = page,
                    pageCount = 2,
                    onSelect = { page = it },
                )
            }
        }
    }
}

@Composable
private fun StatsPage(
    episodes: Int,
    series: Int,
    movies: Int,
    watched: Int,
    rated: Int,
    ratedEpisodes: Int?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatsChip(
                icon = Icons.Filled.PlayCircle,
                count = episodes,
                unit = stringResource(R.string.profile_unit_episodes),
                modifier = Modifier.weight(1f),
            )
            StatsChip(
                icon = Icons.Filled.Tv,
                count = series,
                unit = stringResource(R.string.profile_unit_series),
                modifier = Modifier.weight(1f),
            )
            StatsChip(
                icon = Icons.Filled.Movie,
                count = movies,
                unit = stringResource(R.string.profile_unit_movies),
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = stringResource(R.string.profile_stats_summary, watched, rated),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
        )
        if (ratedEpisodes != null && ratedEpisodes > 0) {
            Text(
                text = stringResource(R.string.profile_stats_episode_ratings, ratedEpisodes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
private fun StatsChip(
    icon: ImageVector,
    count: Int,
    unit: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.09f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PagerDots(
    page: Int,
    pageCount: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clickable(
                        onClickLabel = stringResource(
                            if (index == 0) {
                                R.string.profile_stats_this_month
                            } else {
                                R.string.profile_stats_all_time
                            },
                        ),
                    ) { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(
                                alpha = if (page == index) 1f else 0.3f,
                            ),
                        ),
                )
            }
        }
    }
}

@Composable
private fun FavoritesSection(
    sections: ProfileSections,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenLibrary: () -> Unit,
) {
    ProfileSection(
        title = stringResource(R.string.profile_favorites_title),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = onOpenLibrary,
    ) {
        when {
            !sections.loaded -> SkeletonRail()
            sections.favorites.isEmpty() -> EmptySection(
                icon = Icons.Filled.FavoriteBorder,
                text = stringResource(R.string.profile_empty_favorites),
                actionLabel = stringResource(R.string.profile_open_library),
                onAction = onOpenLibrary,
            )

            else -> ProfileRail(
                items = sections.favorites.take(MAX_RAIL_ITEMS),
                key = { it.key },
            ) { entry ->
                ProfilePosterCard(
                    media = entry.toSummary(),
                    caption = typeLabel(entry.isSeries),
                    rating = entry.userRating,
                    onClick = { onMediaClick(entry.toSummary()) },
                )
            }
        }
    }
}

@Composable
private fun ScreenTimeSection(state: ProfileUiState) {
    val dashboard = state.dashboard
    val metrics = listOf(
        ScreenMetric(
            icon = Icons.Filled.Schedule,
            value = String.format(Locale.getDefault().withWesternDigits(), "%.1f", dashboard.watchHours),
            label = stringResource(R.string.profile_screen_time_hours),
            emphasized = true,
        ),
        ScreenMetric(
            icon = Icons.Filled.LocalFireDepartment,
            value = dashboard.currentStreak.toString(),
            label = stringResource(R.string.profile_screen_time_streak),
        ),
        ScreenMetric(
            icon = Icons.Filled.EmojiEvents,
            value = dashboard.longestStreak.toString(),
            label = stringResource(R.string.profile_screen_time_longest),
        ),
        ScreenMetric(
            icon = Icons.Filled.CalendarMonth,
            value = dashboard.monthWatched.toString(),
            label = stringResource(R.string.profile_screen_time_month),
        ),
    )

    ProfileSection(
        title = stringResource(R.string.profile_screen_time_title),
        subtitle = stringResource(R.string.profile_screen_time_subtitle),
    ) {
        if (!state.dashboardLoaded) {
            SkeletonStatRail()
        } else {
            ProfileRail(items = metrics, key = { it.label }) { metric ->
                ProfileStatCard(
                    icon = metric.icon,
                    value = metric.value,
                    label = metric.label,
                    emphasized = metric.emphasized,
                )
            }
        }
    }
}

@Composable
private fun HistorySection(
    sections: ProfileSections,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenWatchLog: () -> Unit,
) {
    ProfileSection(
        title = stringResource(R.string.profile_history_title),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = onOpenWatchLog,
    ) {
        when {
            !sections.loaded -> SkeletonRail()
            sections.history.isEmpty() -> EmptySection(
                icon = Icons.Filled.History,
                text = stringResource(R.string.profile_empty_history),
                actionLabel = stringResource(R.string.profile_open_history),
                onAction = onOpenWatchLog,
            )

            else -> ProfileRail(
                items = sections.history.take(MAX_RAIL_ITEMS),
                key = { it.key },
            ) { entry ->
                HistoryCard(entry = entry, onMediaClick = onMediaClick)
            }
        }
    }
}

@Composable
private fun HistoryCard(
    entry: WatchLogEntry,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val season = entry.season
    val episode = entry.episode
    ProfilePosterCard(
        media = entry.toSummary(),
        caption = formatWatchDate(entry.watchedAt),
        rating = entry.userRating,
        bottomBadge = if (season != null && episode != null) {
            stringResource(R.string.profile_episode_code, season, episode)
        } else {
            null
        },
        onClick = { onMediaClick(entry.toSummary()) },
    )
}

@Composable
private fun ActivitySection(
    sections: ProfileSections,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenLibrary: () -> Unit,
) {
    var filter by rememberSaveable { mutableIntStateOf(ACTIVITY_RATINGS) }

    ProfileSection(
        title = stringResource(R.string.profile_activity_title),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = onOpenLibrary,
    ) {
        if (!sections.loaded) {
            SkeletonRail()
            return@ProfileSection
        }
        Row(
            modifier = Modifier.padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = filter == ACTIVITY_RATINGS,
                onClick = { filter = ACTIVITY_RATINGS },
                label = { Text(stringResource(R.string.profile_activity_ratings)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                },
            )
            FilterChip(
                selected = filter == ACTIVITY_REVIEWS,
                onClick = { filter = ACTIVITY_REVIEWS },
                label = { Text(stringResource(R.string.profile_activity_reviews)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Comment,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                },
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        when (filter) {
            ACTIVITY_RATINGS -> if (sections.ratings.isEmpty()) {
                EmptySection(
                    icon = Icons.Filled.Star,
                    text = stringResource(R.string.profile_empty_ratings),
                )
            } else {
                ProfileRail(
                    items = sections.ratings.take(MAX_RAIL_ITEMS),
                    key = { it.key },
                ) { entry ->
                    ProfilePosterCard(
                        media = entry.toSummary(),
                        caption = typeLabel(entry.isSeries),
                        rating = entry.userRating,
                        onClick = { onMediaClick(entry.toSummary()) },
                    )
                }
            }

            else -> if (sections.reviews.isEmpty()) {
                EmptySection(
                    icon = Icons.AutoMirrored.Filled.Comment,
                    text = stringResource(R.string.profile_empty_reviews),
                )
            } else {
                ProfileRail(
                    items = sections.reviews.take(MAX_RAIL_ITEMS),
                    key = { it.key },
                ) { entry ->
                    ReviewCard(entry = entry, onClick = { onMediaClick(entry.toSummary()) })
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(
    entry: LibraryEntry,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .width(292.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(82.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                PosterWithFallback(
                    title = entry.title,
                    posterPath = entry.posterPath,
                    backdropPath = entry.backdropPath,
                    mediaType = entry.mediaType,
                    mediaId = entry.mediaId,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.userRating?.let { rating ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = formatRating(rating),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Text(
                    text = entry.review.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProgressSection(
    sections: ProfileSections,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenLibrary: () -> Unit,
) {
    ProfileSection(
        title = stringResource(R.string.profile_progress_title),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = onOpenLibrary,
    ) {
        when {
            !sections.loaded -> SkeletonRail()
            sections.continueWatching.isEmpty() -> EmptySection(
                icon = Icons.Filled.PlayCircle,
                text = stringResource(R.string.profile_empty_progress),
                actionLabel = stringResource(R.string.profile_open_library),
                onAction = onOpenLibrary,
            )

            else -> ProfileRail(
                items = sections.continueWatching.take(MAX_RAIL_ITEMS),
                key = { "tv-${it.mediaId}" },
            ) { show ->
                ProgressCard(show = show, onMediaClick = onMediaClick)
            }
        }
    }
}

@Composable
private fun ProgressCard(
    show: ContinueWatchingShow,
    onMediaClick: (MediaSummary) -> Unit,
) {
    ProfilePosterCard(
        media = show.toSummary(),
        caption = stringResource(R.string.profile_progress_count, show.watchedEpisodes),
        bottomBadge = stringResource(
            R.string.profile_episode_code,
            show.lastSeason,
            show.lastEpisode,
        ),
        onClick = { onMediaClick(show.toSummary()) },
    )
}

@Composable
private fun LibrarySection(
    state: ProfileUiState,
    sections: ProfileSections,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenLibrary: () -> Unit,
) {
    ProfileSection(
        title = stringResource(R.string.profile_library_title),
        subtitle = stringResource(
            R.string.profile_library_subtitle,
            state.stats.watchlist,
            state.stats.watched,
        ),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = onOpenLibrary,
    ) {
        when {
            !sections.loaded -> SkeletonRail()
            sections.watchlist.isEmpty() -> EmptySection(
                icon = Icons.Filled.Favorite,
                text = stringResource(R.string.profile_empty_watchlist),
                actionLabel = stringResource(R.string.profile_open_library),
                onAction = onOpenLibrary,
            )

            else -> ProfileRail(
                items = sections.watchlist.take(MAX_RAIL_ITEMS),
                key = { it.key },
            ) { entry ->
                ProfilePosterCard(
                    media = entry.toSummary(),
                    caption = stringResource(R.string.profile_caption_watchlist),
                    rating = entry.userRating,
                    onClick = { onMediaClick(entry.toSummary()) },
                )
            }
        }
    }
}

@Composable
private fun AchievementsSection(
    state: ProfileUiState,
    unlockedCount: Int,
    badgeTotal: Int,
    onBadges: () -> Unit,
) {
    ProfileSection(
        title = stringResource(R.string.profile_achievements_title),
        subtitle = stringResource(R.string.profile_badges_progress, unlockedCount, badgeTotal),
        actionLabel = stringResource(R.string.profile_achievements_open),
        onAction = onBadges,
    ) {
        val progress = if (badgeTotal == 0) 0f else unlockedCount.toFloat() / badgeTotal
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
        )
        Spacer(modifier = Modifier.height(10.dp))
        if (state.recentBadges.isEmpty()) {
            EmptySection(
                icon = Icons.Filled.EmojiEvents,
                text = stringResource(R.string.profile_no_badges),
                actionLabel = stringResource(R.string.profile_achievements_open),
                onAction = onBadges,
            )
        } else {
            ProfileRail(
                items = state.recentBadges,
                key = { it.badgeId },
            ) { unlocked ->
                BadgeRailTile(unlocked = unlocked)
            }
        }
    }
}

@Composable
private fun typeLabel(isSeries: Boolean): String = stringResource(
    if (isSeries) R.string.profile_type_series else R.string.profile_type_movie,
)

private data class ScreenMetric(
    val icon: ImageVector,
    val value: String,
    val label: String,
    val emphasized: Boolean = false,
)

private const val MAX_RAIL_ITEMS = 12
private const val ACTIVITY_RATINGS = 0
private const val ACTIVITY_REVIEWS = 1
