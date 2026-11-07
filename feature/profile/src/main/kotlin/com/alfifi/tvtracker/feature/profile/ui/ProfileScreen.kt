package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.libraryKey
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.WideImageWithFallback
import com.alfifi.tvtracker.feature.profile.ProfileLibrarySection
import com.alfifi.tvtracker.feature.profile.ProfileSections
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The account tab, rebuilt to Trakt's shape: one identity row, a this-month/all-time stats card,
 * then collapsible horizontal rails for favourites, screen time, history, activity, progress and
 * the library. The old vertical card dashboard is gone; sections breathe and the media itself is
 * the visual identity.
 *
 * Structure follows the official Trakt Android profile (GPLv3) as a behavioural reference only;
 * this is an original Material 3 implementation with no copied code or assets.
 */
@Suppress("LongMethod") // the screen's wiring: identity, stats and six rails with their callbacks.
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
    onOpenLibraryRoot: () -> Unit,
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
        onOpenLibraryRoot,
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
            onOpenLibraryRoot = onOpenLibraryRoot,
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
    val onOpenLibraryRoot: () -> Unit,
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
            coverLogos = state.dashboard.coverLogos,
            onMediaClick = actions.onMediaClick,
            onOpenFavorites = { actions.onOpenLibrary(ProfileLibrarySection.LIKED) },
            onOpenLibraryRoot = actions.onOpenLibraryRoot,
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
    val coverLogos = state.dashboard.coverLogos
    item(key = "history") {
        HistorySection(
            sections = sections,
            coverLogos = coverLogos,
            onMediaClick = actions.onMediaClick,
            onOpenWatchLog = actions.onOpenWatchLog,
        )
    }
    // Episodes are their own rail: a completed series is one log entry, so without this the
    // account tab could never show an episode's still.
    if (sections.episodes.isNotEmpty()) {
        item(key = "episodes") {
            EpisodesSection(
                sections = sections,
                coverLogos = coverLogos,
                onMediaClick = actions.onMediaClick,
                onOpenWatchLog = actions.onOpenWatchLog,
            )
        }
    }
    item(key = "activity") {
        ActivitySection(
            sections = sections,
            coverLogos = coverLogos,
            onMediaClick = actions.onMediaClick,
            onOpenLibrary = actions.onOpenLibrary,
        )
    }
    item(key = "progress") {
        ProgressSection(
            sections = sections,
            coverLogos = coverLogos,
            onMediaClick = actions.onMediaClick,
            onOpenLibrary = actions.onOpenLibraryRoot,
        )
    }
    item(key = "library") {
        LibrarySection(
            state = state,
            sections = sections,
            coverLogos = coverLogos,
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
                    // Episode scores carry no month bucket in the dashboard, so the month page
                    // leaves the counter out instead of showing an all-time number under it.
                    episodeRatings = if (month) null else state.stats.ratedEpisodes,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (page == 0) {
                        stringResource(R.string.profile_stats_month_year, monthName, year)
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
    episodeRatings: Int?,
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
        if (episodeRatings != null && episodeRatings > 0) {
            Text(
                text = stringResource(R.string.profile_stats_episode_ratings, episodeRatings),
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
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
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
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenLibraryRoot: () -> Unit,
) {
    ProfileSection(
        title = stringResource(R.string.profile_favorites_title),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = onOpenFavorites,
    ) {
        when {
            !sections.loaded -> SkeletonRail()
            sections.favorites.isEmpty() -> EmptySection(
                icon = Icons.Filled.FavoriteBorder,
                text = stringResource(R.string.profile_empty_favorites),
                actionLabel = stringResource(R.string.profile_open_library),
                onAction = onOpenLibraryRoot,
            )

            else -> ProfileRail(
                items = sections.favorites.take(MAX_RAIL_ITEMS),
                key = { it.key },
            ) { entry ->
                ProfileMediaCard(
                    media = entry.toSummary(),
                    caption = typeLabel(entry.isSeries),
                    rating = entry.userRating,
                    logoPath = coverLogos.logoOf(entry),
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
            label = pluralStringResource(
                R.plurals.profile_screen_time_hours,
                dashboard.watchHours.roundToInt(),
            ),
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
    coverLogos: Map<String, String>,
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
                HistoryCard(
                    entry = entry,
                    logoPath = coverLogos.logoOf(entry.mediaType, entry.mediaId),
                    onMediaClick = onMediaClick,
                )
            }
        }
    }
}

@Composable
private fun HistoryCard(
    entry: WatchLogEntry,
    logoPath: String?,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val season = entry.season
    val episode = entry.episode
    ProfileMediaCard(
        media = entry.toSummary(),
        caption = formatWatchDate(entry.watchedAt),
        bottomBadge = if (season != null && episode != null) {
            stringResource(R.string.profile_episode_code, season, episode)
        } else {
            null
        },
        stillPath = entry.stillPath,
        logoPath = logoPath,
        onClick = { onMediaClick(entry.toSummary()) },
    )
}

/**
 * The episode rail: still first, show title below, season/episode code on the art. It is the only
 * place the account tab can show an episode, because a completed series collapses into one log row.
 */
@Composable
private fun EpisodesSection(
    sections: ProfileSections,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenWatchLog: () -> Unit,
) {
    ProfileSection(
        title = stringResource(R.string.profile_episodes_title),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = onOpenWatchLog,
    ) {
        ProfileRail(
            items = sections.episodes.take(MAX_RAIL_ITEMS),
            key = { it.key },
        ) { episode ->
            ProfileMediaCard(
                media = episode.toSummary(),
                caption = episode.episodeTitle,
                rating = episode.userRating,
                bottomBadge = stringResource(
                    R.string.profile_episode_code,
                    episode.season,
                    episode.episode,
                ),
                stillPath = episode.stillPath,
                logoPath = coverLogos.logoOf(episode.mediaType, episode.showId),
                onClick = { onMediaClick(episode.toSummary()) },
            )
        }
    }
}

@Composable
private fun ActivitySection(
    sections: ProfileSections,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenLibrary: (ProfileLibrarySection) -> Unit,
) {
    var filter by rememberSaveable { mutableIntStateOf(ACTIVITY_FILMS) }
    val destination = when (filter) {
        ACTIVITY_FILMS -> ProfileLibrarySection.RATED_FILMS
        ACTIVITY_SERIES -> ProfileLibrarySection.RATED_SERIES
        ACTIVITY_EPISODES -> ProfileLibrarySection.RATED_EPISODES
        else -> ProfileLibrarySection.RATED
    }

    ProfileSection(
        title = stringResource(R.string.profile_activity_title),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = { onOpenLibrary(destination) },
    ) {
        if (!sections.loaded) {
            SkeletonRail()
            return@ProfileSection
        }
        ActivityFilters(selected = filter, onSelect = { filter = it })
        Spacer(modifier = Modifier.height(10.dp))
        ActivityRail(
            filter = filter,
            sections = sections,
            coverLogos = coverLogos,
            onMediaClick = onMediaClick,
        )
    }
}

/**
 * The four halves of the rail: films, series, episodes and reviews. Four chips no longer fit a
 * phone at the default size, so the row scrolls instead of squeezing a label to an ellipsis.
 */
@Composable
private fun ActivityFilters(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selected == ACTIVITY_FILMS,
            onClick = { onSelect(ACTIVITY_FILMS) },
            label = { Text(stringResource(R.string.profile_activity_films)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Movie,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            },
        )
        FilterChip(
            selected = selected == ACTIVITY_SERIES,
            onClick = { onSelect(ACTIVITY_SERIES) },
            label = { Text(stringResource(R.string.profile_activity_series)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.Tv,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            },
        )
        FilterChip(
            selected = selected == ACTIVITY_EPISODES,
            onClick = { onSelect(ACTIVITY_EPISODES) },
            label = { Text(stringResource(R.string.profile_activity_episodes)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.PlayCircle,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            },
        )
        FilterChip(
            selected = selected == ACTIVITY_REVIEWS,
            onClick = { onSelect(ACTIVITY_REVIEWS) },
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
}

@Composable
private fun ActivityRail(
    filter: Int,
    sections: ProfileSections,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
) {
    when (filter) {
        ACTIVITY_FILMS -> TitlesRail(
            entries = sections.ratings.filter { !it.isSeries },
            coverLogos = coverLogos,
            onMediaClick = onMediaClick,
        )

        ACTIVITY_SERIES -> TitlesRail(
            entries = sections.ratings.filter { it.isSeries },
            coverLogos = coverLogos,
            onMediaClick = onMediaClick,
        )

        ACTIVITY_EPISODES -> EpisodeRatingsRail(sections, coverLogos, onMediaClick)
        else -> ReviewsRail(sections, coverLogos, onMediaClick)
    }
}

@Composable
private fun TitlesRail(
    entries: List<LibraryEntry>,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
) {
    if (entries.isEmpty()) {
        EmptySection(
            icon = Icons.Filled.Star,
            text = stringResource(R.string.profile_empty_ratings),
        )
        return
    }
    ProfileRail(
        items = entries.take(MAX_RAIL_ITEMS),
        key = { it.key },
    ) { entry ->
        ProfileMediaCard(
            media = entry.toSummary(),
            rating = entry.userRating,
            logoPath = coverLogos.logoOf(entry),
            onClick = { onMediaClick(entry.toSummary()) },
        )
    }
}

@Composable
private fun EpisodeRatingsRail(
    sections: ProfileSections,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
) {
    if (sections.ratedEpisodes.isEmpty()) {
        EmptySection(
            icon = Icons.Filled.PlayCircle,
            text = stringResource(R.string.profile_empty_episode_ratings),
        )
        return
    }
    ProfileRail(
        items = sections.ratedEpisodes.take(MAX_RAIL_ITEMS),
        key = { it.key },
    ) { episode ->
        RatedEpisodeCard(
            episode = episode,
            logoPath = coverLogos.logoOf(episode.mediaType, episode.showId),
            onMediaClick = onMediaClick,
        )
    }
}

@Composable
private fun ReviewsRail(
    sections: ProfileSections,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
) {
    if (sections.reviews.isEmpty()) {
        EmptySection(
            icon = Icons.AutoMirrored.Filled.Comment,
            text = stringResource(R.string.profile_empty_reviews),
        )
        return
    }
    ProfileRail(
        items = sections.reviews.take(MAX_RAIL_ITEMS),
        key = { it.key },
    ) { entry ->
        ReviewCard(
            entry = entry,
            logoPath = coverLogos.logoOf(entry),
            onClick = { onMediaClick(entry.toSummary()) },
        )
    }
}

/**
 * One scored episode: its own still, the S/E pair on the art and the score under it. The card
 * opens the show, exactly like the history and episodes rails do.
 */
@Composable
private fun RatedEpisodeCard(
    episode: RatedEpisode,
    logoPath: String?,
    onMediaClick: (MediaSummary) -> Unit,
) {
    val media = episode.toSummary()
    ProfileMediaCard(
        media = media,
        caption = episode.episodeTitle?.takeIf { it.isNotBlank() },
        rating = episode.rating,
        bottomBadge = stringResource(
            R.string.profile_episode_code,
            episode.season,
            episode.episode,
        ),
        stillPath = episode.stillPath,
        logoPath = logoPath,
        onClick = { onMediaClick(media) },
    )
}

@Composable
private fun ReviewCard(
    entry: LibraryEntry,
    logoPath: String?,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .width(320.dp)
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
                    .width(124.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                WideImageWithFallback(
                    title = entry.title,
                    backdropPath = entry.backdropPath,
                    posterPath = entry.posterPath,
                    logoPath = logoPath,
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
    coverLogos: Map<String, String>,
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
                ProgressCard(
                    show = show,
                    logoPath = coverLogos.logoOf("tv", show.mediaId),
                    onMediaClick = onMediaClick,
                )
            }
        }
    }
}

@Composable
private fun ProgressCard(
    show: ContinueWatchingShow,
    logoPath: String?,
    onMediaClick: (MediaSummary) -> Unit,
) {
    ProfileMediaCard(
        media = show.toSummary(),
        caption = stringResource(R.string.profile_progress_count, show.watchedEpisodes),
        bottomBadge = stringResource(
            R.string.profile_episode_code,
            show.lastSeason,
            show.lastEpisode,
        ),
        stillPath = show.lastEpisodeStillPath,
        logoPath = logoPath,
        onClick = { onMediaClick(show.toSummary()) },
    )
}

@Composable
private fun LibrarySection(
    state: ProfileUiState,
    sections: ProfileSections,
    coverLogos: Map<String, String>,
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
                ProfileMediaCard(
                    media = entry.toSummary(),
                    caption = stringResource(R.string.profile_caption_watchlist),
                    rating = entry.userRating,
                    logoPath = coverLogos.logoOf(entry),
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
private const val ACTIVITY_FILMS = 0
private const val ACTIVITY_SERIES = 1
private const val ACTIVITY_EPISODES = 2
private const val ACTIVITY_REVIEWS = 3

/** The cached wordmark of a tracked title, keyed the same way the library keys its rows. */
private fun Map<String, String>.logoOf(mediaType: String, mediaId: Long): String? =
    this[libraryKey(mediaType, mediaId)]

private fun Map<String, String>.logoOf(entry: LibraryEntry): String? =
    logoOf(entry.mediaType, entry.mediaId)
