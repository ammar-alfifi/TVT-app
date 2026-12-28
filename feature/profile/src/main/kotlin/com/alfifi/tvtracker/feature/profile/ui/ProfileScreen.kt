package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.isAnime
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.core.ui.theme.isDarkPalette
import com.alfifi.tvtracker.feature.profile.ProfileLibrarySection
import com.alfifi.tvtracker.feature.profile.ProfileSections
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.toActivityFeed
import kotlinx.coroutines.launch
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
@Suppress("LongMethod") // the screen's wiring: identity, stats and six rails with their callbacks.
@Composable
internal fun ProfileScreen(
    state: ProfileUiState,
    sections: ProfileSections,
    snackbarHostState: SnackbarHostState,
    onMediaClick: (MediaSummary) -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onOpenLibrary: (ProfileLibrarySection) -> Unit,
    onOpenLibraryRoot: () -> Unit,
    onOpenWatchLog: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenCloud: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = remember(
        onMediaClick,
        onEdit,
        onShare,
        onOpenLibrary,
        onOpenLibraryRoot,
        onOpenWatchLog,
        onOpenActivity,
        onOpenCloud,
        onOpenSettings,
    ) {
        ProfileActions(
            onMediaClick = onMediaClick,
            onEdit = onEdit,
            onShare = onShare,
            onOpenLibrary = onOpenLibrary,
            onOpenLibraryRoot = onOpenLibraryRoot,
            onOpenWatchLog = onOpenWatchLog,
            onOpenActivity = onOpenActivity,
            onOpenCloud = onOpenCloud,
            onOpenSettings = onOpenSettings,
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (state.failed && !state.hasLoadedData) {
            ProfileFailedState(
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        } else {
            val content: @Composable () -> Unit = {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(top = TvSpacing.xs, bottom = TvSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(26.dp),
                ) {
                    if (state.failed) {
                        item(key = "partial-failure") {
                            ProfilePartialFailureBanner(onRetry = onRetry)
                        }
                    }
                    identityItems(
                        state = state,
                        sections = sections,
                        actions = actions,
                    )
                    collectionItems(
                        state = state,
                        sections = sections,
                        actions = actions,
                    )
                }
            }
            // One sweep for every skeleton on the tab while any stream is still arriving; once
            // all have answered the provider leaves, so no shimmer clock runs on loaded content.
            val loading = !state.profileLoaded || !state.statsLoaded ||
                !state.cloudLoaded || !state.dashboardLoaded || !sections.loaded
            if (loading) ShimmerSweepProvider(content = content) else content()
        }
    }
}

/**
 * Non-destructive failure surface for a stream that died after data loaded: the loaded tab stays
 * on screen behind this row, and retry re-subscribes every stream.
 */
@Composable
private fun ProfilePartialFailureBanner(onRetry: () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.profile_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) {
            Text(text = stringResource(R.string.profile_retry))
        }
    }
}

/** Same shape as the inbox failure: say why, then offer one way out instead of a floating skeleton. */
@Composable
private fun ProfileFailedState(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = TvSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.profile_failed),
            style = MaterialTheme.typography.titleMedium,
        )
        Button(onClick = onRetry) {
            Text(text = stringResource(R.string.profile_retry))
        }
    }
}

/** The callbacks the profile sections share; bundling them keeps every helper short. */
private class ProfileActions(
    val onMediaClick: (MediaSummary) -> Unit,
    val onEdit: () -> Unit,
    val onShare: () -> Unit,
    val onOpenLibrary: (ProfileLibrarySection) -> Unit,
    val onOpenLibraryRoot: () -> Unit,
    val onOpenWatchLog: () -> Unit,
    val onOpenActivity: () -> Unit,
    val onOpenCloud: () -> Unit,
    val onOpenSettings: () -> Unit,
)

private fun LazyListScope.identityItems(
    state: ProfileUiState,
    sections: ProfileSections,
    actions: ProfileActions,
) {
    item(key = "identity") {
        if (!state.profileLoaded) {
            ProfileTopBarSkeleton()
        } else {
            ProfileTopBar(
                profile = state.profile,
                displayName = state.displayName,
                onEdit = actions.onEdit,
                onShare = actions.onShare,
                onSettings = actions.onOpenSettings,
            )
        }
    }
    item(key = "stats") {
        ProfileStatsCard(state = state, modifier = Modifier.padding(horizontal = 20.dp))
    }
    item(key = "cloud") {
        CloudAccountCard(
            linked = state.cloudLinked,
            accountLabel = state.cloudAccountLabel,
            onClick = actions.onOpenCloud,
            modifier = Modifier.padding(horizontal = 20.dp),
            loading = !state.cloudLoaded,
        )
    }
    if (sections.failed) {
        item(key = "rails-failed") {
            Text(
                text = stringResource(R.string.profile_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = TvSpacing.xs),
            )
        }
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
    item(key = "activity") {
        ActivitySection(
            sections = sections,
            coverLogos = coverLogos,
            onMediaClick = actions.onMediaClick,
            onOpenActivity = actions.onOpenActivity,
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
}

@Composable
private fun StatsPager(
    state: ProfileUiState,
    pagerState: androidx.compose.foundation.pager.PagerState,
) {
    HorizontalPager(state = pagerState) { current ->
        val month = current == 0
        StatsPage(
            episodes = if (month) state.dashboard.monthEpisodes else state.stats.episodes,
            series = if (month) state.dashboard.monthSeries else state.stats.series,
            movies = if (month) state.dashboard.monthMovies else state.stats.movies,
            watched = if (month) state.dashboard.monthWatched else state.stats.watched,
            rated = if (month) state.dashboard.monthRated else state.stats.rated,
            episodeRatings = if (month) {
                state.dashboard.monthEpisodeRatings
            } else {
                state.stats.ratedEpisodes
            },
            anime = if (month) {
                state.dashboard.monthAnime.takeIf { state.dashboardLoaded }
            } else {
                state.stats.anime
            },
            // Each page waits for its own aggregate: the month is a heavy Room roll-up and the
            // all-time counters come from a different stream. Before they answer the card shows
            // placeholders instead of zeroes, which read as wrong numbers.
            pending = if (month) !state.dashboardLoaded else !state.statsLoaded,
        )
    }
}

/** The tappable card title: tapping the header flips between this month and all time. */
@Composable
private fun StatsCardHeader(page: Int, onTogglePage: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onTogglePage() },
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
}

/** The card's foot row: the period caption and the page dots that jump straight to a page. */
@Composable
private fun StatsCardFooter(
    page: Int,
    monthName: String,
    year: String,
    onSelectPage: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (page == 0) {
                stringResource(R.string.profile_stats_month_year, monthName, year)
            } else {
                stringResource(R.string.profile_stats_since_start)
            },
            style = MaterialTheme.typography.labelSmall,
            color = LocalContentColor.current.copy(alpha = 0.75f),
            modifier = Modifier.weight(1f),
        )
        PagerDots(
            page = page,
            pageCount = STATS_PAGE_COUNT,
            onSelect = onSelectPage,
        )
    }
}

/** Trakt's two-page "this month / all time" card, recoloured with the M3 primary container. */
@Composable
private fun ProfileStatsCard(
    state: ProfileUiState,
    modifier: Modifier = Modifier,
) {
    // Two pages the user can swipe between: a card that only answers a tap on its own header read
    // as a static block, so «كل الوقت» was never discovered.
    val pagerState = rememberPagerState(pageCount = { STATS_PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val page = pagerState.currentPage
    val now = remember { LocalDate.now() }
    val year = now.year.toString()
    val monthName = remember(now) {
        DateTimeFormatter.ofPattern("MMMM", Locale.getDefault().withWesternDigits()).format(now)
    }

    // In a dark palette `primaryContainer` resolves to a light lilac: a whole 28dp-radius block
    // of it glowed next to every other dark surface and pulled the eye off the numbers. Dark mode
    // keeps the accent in the numbers and lifts the surface instead.
    val darkPalette = isDarkPalette()
    val containerColor = if (darkPalette) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (darkPalette) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StatsCardHeader(
                page = page,
                onTogglePage = {
                    scope.launch {
                        pagerState.animateScrollToPage(
                            if (pagerState.currentPage == 0) 1 else 0,
                        )
                    }
                },
            )

            StatsPager(state = state, pagerState = pagerState)

            StatsCardFooter(
                page = page,
                monthName = monthName,
                year = year,
                onSelectPage = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
            )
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
                    caption = typeLabel(entry.isSeries, entry.isAnime()),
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
            value = RatingFormat.profileDecimal(dashboard.watchHours),
            // A fixed unit, not a plural of the rounded hour: «١.٥» beside «ساعتان» was the tile
            // contradicting its own number.
            label = stringResource(R.string.profile_screen_time_hours_unit),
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

@Composable
private fun ActivitySection(
    sections: ProfileSections,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenActivity: () -> Unit,
) {
    val feed = remember(sections) { sections.toActivityFeed() }
    ProfileSection(
        title = stringResource(R.string.profile_activity_title),
        actionLabel = stringResource(R.string.profile_see_all),
        onAction = onOpenActivity,
    ) {
        when {
            !sections.loaded -> SkeletonRail()
            feed.all.isEmpty() -> EmptySection(
                icon = Icons.Filled.Star,
                text = stringResource(R.string.profile_activity_empty_section),
            )

            else -> ProfileRail(
                items = feed.all.take(MAX_RAIL_ITEMS),
                key = { it.key },
            ) { item ->
                ActivityCard(
                    item = item,
                    coverLogos = coverLogos,
                    onMediaClick = onMediaClick,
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
        caption = pluralStringResource(
            R.plurals.profile_progress_count,
            show.watchedEpisodes,
            show.watchedEpisodes,
        ),
        bottomBadge = stringResource(
            R.string.profile_episode_next,
            show.nextSeason,
            show.nextEpisode,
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
        subtitleLoading = !state.statsLoaded,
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

private data class ScreenMetric(
    val icon: ImageVector,
    val value: String,
    val label: String,
    val emphasized: Boolean = false,
)

private const val MAX_RAIL_ITEMS = 12
private const val STATS_PAGE_COUNT = 2
