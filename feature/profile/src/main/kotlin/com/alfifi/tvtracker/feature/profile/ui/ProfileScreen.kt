package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.WatchLogEntry
import com.alfifi.tvtracker.core.domain.model.libraryKey
import com.alfifi.tvtracker.core.ui.component.ArtBackdrop
import com.alfifi.tvtracker.core.ui.component.WideImageWithFallback
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.share.RatingShare
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.core.ui.theme.isDarkPalette
import com.alfifi.tvtracker.feature.profile.ProfileLibrarySection
import com.alfifi.tvtracker.feature.profile.ProfileSections
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R
import com.alfifi.tvtracker.feature.profile.toProfileRatingShare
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
    onBadges: () -> Unit,
    onShare: () -> Unit,
    onShareRating: (RatingShare) -> Unit,
    onOpenLibrary: (ProfileLibrarySection) -> Unit,
    onOpenLibraryRoot: () -> Unit,
    onOpenWatchLog: () -> Unit,
    onOpenCloud: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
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
        onShareRating,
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
            onShareRating = onShareRating,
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
        if (state.failed && !state.hasLoadedData) {
            ProfileFailedState(
                onRetry = onRetry,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
        } else {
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
    val onBadges: () -> Unit,
    val onShare: () -> Unit,
    val onShareRating: (RatingShare) -> Unit,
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
    item(key = "activity") {
        ActivitySection(
            sections = sections,
            coverLogos = coverLogos,
            onMediaClick = actions.onMediaClick,
            onShareRating = actions.onShareRating,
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
            anime = if (month) null else state.dashboard.animeCount,
            // The month page is one heavy Room aggregation; before it answers the card
            // drew zeroes, which read as wrong numbers rather than as «جارٍ الحساب».
            pending = month && !state.dashboardLoaded,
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
    onShareRating: (RatingShare) -> Unit,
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
            onShareRating = onShareRating,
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
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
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
    onShareRating: (RatingShare) -> Unit,
) {
    when (filter) {
        ACTIVITY_FILMS -> TitlesRail(
            entries = sections.ratings.filter { !it.isSeries },
            coverLogos = coverLogos,
            onMediaClick = onMediaClick,
            onShareRating = onShareRating,
        )

        ACTIVITY_SERIES -> TitlesRail(
            entries = sections.ratings.filter { it.isSeries },
            coverLogos = coverLogos,
            onMediaClick = onMediaClick,
            onShareRating = onShareRating,
        )

        ACTIVITY_EPISODES -> EpisodeRatingsRail(
            sections,
            coverLogos,
            onMediaClick,
            onShareRating,
        )

        else -> ReviewsRail(sections, coverLogos, onMediaClick, onShareRating)
    }
}

@Composable
private fun TitlesRail(
    entries: List<LibraryEntry>,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
    onShareRating: (RatingShare) -> Unit,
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
        val share = entry.toProfileRatingShare()
        ProfileMediaCard(
            media = entry.toSummary(),
            rating = entry.userRating,
            logoPath = coverLogos.logoOf(entry),
            onShare = share?.let { { onShareRating(it) } },
            onClick = { onMediaClick(entry.toSummary()) },
        )
    }
}

@Composable
private fun EpisodeRatingsRail(
    sections: ProfileSections,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
    onShareRating: (RatingShare) -> Unit,
) {
    val fallbackShow = stringResource(R.string.profile_episode_fallback)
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
        val share = episode.toProfileRatingShare(fallbackShow)
        RatedEpisodeCard(
            episode = episode,
            logoPath = coverLogos.logoOf(episode.mediaType, episode.showId),
            onMediaClick = onMediaClick,
            onShare = share?.let { { onShareRating(it) } },
        )
    }
}

@Composable
private fun ReviewsRail(
    sections: ProfileSections,
    coverLogos: Map<String, String>,
    onMediaClick: (MediaSummary) -> Unit,
    onShareRating: (RatingShare) -> Unit,
) {
    val rows = rememberReviewRows(sections, coverLogos)

    if (rows.isEmpty()) {
        EmptySection(
            icon = Icons.AutoMirrored.Filled.Comment,
            text = stringResource(R.string.profile_empty_reviews),
        )
        return
    }
    ProfileRail(
        items = rows.take(MAX_RAIL_ITEMS),
        key = { it.key },
    ) { row ->
        ReviewCard(
            row = row,
            onClick = { onMediaClick(row.media) },
            onShare = row.share?.let { share -> { onShareRating(share) } },
        )
    }
}

/** The labels the merged rail needs, read once per configuration. */
private class ReviewLabels(
    val series: String,
    val movie: String,
    val episodeFallback: String,
    val episodeCode: (Int, Int) -> String,
) {
    fun type(isSeries: Boolean): String = if (isSeries) series else movie
}

/**
 * The rail's rows: titles and episodes share it, because a review is a review wherever it was
 * written and the episode half used to be invisible here (it lives in the `episodes` table).
 *
 * Merging and sorting two lists on every recomposition of the rail is work for an answer that only
 * changes with the payload, so the result is remembered on its sources. The labels come from the
 * same resources `stringResource` reads, and the current configuration is part of the key, so a
 * language change still rebuilds them.
 */
@Composable
private fun rememberReviewRows(
    sections: ProfileSections,
    coverLogos: Map<String, String>,
): List<ReviewRow> {
    val configuration = LocalConfiguration.current
    val seriesLabel = stringResource(R.string.profile_type_series)
    val movieLabel = stringResource(R.string.profile_type_movie)
    val episodeFallbackLabel = stringResource(R.string.profile_episode_fallback)
    val episodeCodeFormat = stringResource(R.string.profile_episode_code)
    val locale = configuration.locales.let { list ->
        if (list.size() > 0) list.get(0) else java.util.Locale.getDefault()
    }
    return remember(sections, coverLogos, seriesLabel, movieLabel, episodeFallbackLabel, episodeCodeFormat, locale) {
        val labels = ReviewLabels(
            series = seriesLabel,
            movie = movieLabel,
            episodeFallback = episodeFallbackLabel,
            episodeCode = { season, episode ->
                episodeCodeFormat.replace("%1\$d", season.toString()).replace("%2\$d", episode.toString())
            },
        )
        buildList {
            sections.reviews.forEach { entry ->
                add(entry.toReviewRow(labels, coverLogos.logoOf(entry)))
            }
            sections.reviewEpisodes.forEach { episode ->
                add(
                    episode.toReviewRow(
                        labels,
                        coverLogos.logoOf(episode.mediaType, episode.showId),
                    ),
                )
            }
        }.sortedByDescending { it.date ?: 0L }
    }
}

private fun LibraryEntry.toReviewRow(labels: ReviewLabels, logoPath: String?): ReviewRow = ReviewRow(
    key = key,
    title = title,
    badge = labels.type(isSeries),
    review = review.orEmpty(),
    rating = userRating,
    date = ratedAt ?: updatedAt,
    backdropPath = backdropPath,
    posterPath = posterPath,
    mediaType = mediaType,
    mediaId = mediaId,
    logoPath = logoPath,
    media = toSummary(),
    share = if (userRating != null || !review.isNullOrBlank()) {
        RatingShare.Work(
            title = title,
            isSeries = isSeries,
            myRating = userRating,
            imdbRating = imdbRating?.takeIf { it > 0.0 },
            review = review,
        )
    } else {
        null
    },
)

private fun RatedEpisode.toReviewRow(labels: ReviewLabels, logoPath: String?): ReviewRow = ReviewRow(
    key = "episode-review:$key",
    title = showTitle.ifBlank { labels.episodeFallback },
    badge = labels.episodeCode(season, episode),
    review = review.orEmpty(),
    rating = rating,
    date = date,
    backdropPath = stillPath,
    posterPath = posterPath,
    mediaType = mediaType,
    mediaId = showId,
    logoPath = logoPath,
    media = toSummary(),
    share = if (rating != null || !review.isNullOrBlank()) {
        RatingShare.Episode(
            showTitle = showTitle.ifBlank { labels.episodeFallback },
            season = season,
            episode = episode,
            episodeTitle = episodeTitle?.takeIf { it.isNotBlank() },
            myRating = rating,
            review = review,
        )
    } else {
        null
    },
)

/**
 * One review in the activity rail, already flattened from its source row.
 *
 * A title review and an episode review draw the same card: the work's art behind a scrim, the
 * name, the score when there is one, and the text. The badge says which episode it belongs to.
 */
private data class ReviewRow(
    val key: String,
    val title: String,
    val badge: String?,
    val review: String,
    val rating: Double?,
    val date: Long?,
    val backdropPath: String?,
    val posterPath: String?,
    val mediaType: String,
    val mediaId: Long,
    val logoPath: String?,
    val media: MediaSummary,
    val share: RatingShare?,
)

@Composable
private fun ReviewCard(
    row: ReviewRow,
    onClick: () -> Unit,
    onShare: (() -> Unit)? = null,
) {
    val reviewStateKey = "review-expanded:${row.key}"
    var expanded by rememberSaveable(reviewStateKey) { mutableStateOf(false) }
    Surface(
        modifier = Modifier
            .width(320.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Box {
            // A review card carries the work's own art behind it, veiled by the app's scrim.
            ArtBackdrop(
                path = row.backdropPath ?: row.posterPath,
                url = TmdbImages::backdrop,
            )
            Row(
                modifier = Modifier.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            ) {
                Box(
                    modifier = Modifier
                        .width(124.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    WideImageWithFallback(
                        title = row.title,
                        backdropPath = row.backdropPath,
                        posterPath = row.posterPath,
                        logoPath = row.logoPath,
                        mediaType = row.mediaType,
                        mediaId = row.mediaId,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                ReviewDetails(
                    row = row,
                    expanded = expanded,
                    onToggleExpand = { expanded = !expanded },
                    onShare = onShare,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** The name, the badge, the score and the text — the card's readable half. */
@Composable
private fun ReviewDetails(
    row: ReviewRow,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier,
    onShare: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.padding(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Text(
            text = row.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        row.badge?.takeIf { it.isNotBlank() }?.let { badge ->
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        row.rating?.let { rating -> ReviewRating(rating) }
        // Expanded, a very long review scrolls inside a bounded box: growing the card to the height
        // of a novel pushed the work's own art off screen and made the rail unusable.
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
                text = row.review,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else REVIEW_COLLAPSED_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Reading a long review used to be impossible: the card truncated it and the only tap
        // left the screen. The toggle keeps the card as the way into the work and gives the text
        // its own control.
        if (row.review.length > REVIEW_EXPAND_THRESHOLD) {
            ReviewExpandToggle(expanded = expanded, onToggleExpand = onToggleExpand)
        }
        if (onShare != null) {
            ReviewShareButton(onShare = onShare)
        }
    }
}

@Composable
private fun ReviewExpandToggle(expanded: Boolean, onToggleExpand: () -> Unit) {
    TextButton(
        onClick = onToggleExpand,
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Text(
            text = stringResource(
                if (expanded) R.string.profile_review_collapse else R.string.profile_review_expand,
            ),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun ReviewShareButton(onShare: () -> Unit) {
    IconButton(onClick = onShare) {
        Icon(
            imageVector = Icons.Filled.Share,
            contentDescription = stringResource(
                com.alfifi.tvtracker.core.ui.R.string.card_share_rating,
            ),
        )
    }
}

@Composable
private fun ReviewRating(rating: Double) {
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
            text = RatingFormat.profileDecimal(rating),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** One scored episode: its own still, the S/E pair on the art and the score under it. */
@Composable
private fun RatedEpisodeCard(
    episode: RatedEpisode,
    logoPath: String?,
    onMediaClick: (MediaSummary) -> Unit,
    onShare: (() -> Unit)? = null,
) {
    val media = episode.toSummary()
    ProfileMediaCard(
        media = media,
        caption = episode.episodeTitle?.takeIf { it.isNotBlank() },
        rating = episode.rating,
        liked = episode.isLiked,
        bottomBadge = stringResource(
            R.string.profile_episode_code,
            episode.season,
            episode.episode,
        ),
        stillPath = episode.stillPath,
        logoPath = logoPath,
        onShare = onShare,
        onClick = { onMediaClick(media) },
    )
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
        subtitle = pluralStringResource(R.plurals.profile_badges_progress, badgeTotal, unlockedCount, badgeTotal),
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
private const val STATS_PAGE_COUNT = 2

/** A review card shows four lines before it offers «المزيد». */
private const val REVIEW_COLLAPSED_LINES = 4

/** Ceiling for an expanded review; longer text scrolls instead of stretching the card. */
private val REVIEW_MAX_HEIGHT = 240.dp

/** Roughly the character count that overflows those four lines on a 320dp card. */
private const val REVIEW_EXPAND_THRESHOLD = 140
private const val ACTIVITY_FILMS = 0
private const val ACTIVITY_SERIES = 1
private const val ACTIVITY_EPISODES = 2
private const val ACTIVITY_REVIEWS = 3

/** The cached wordmark of a tracked title, keyed the same way the library keys its rows. */
private fun Map<String, String>.logoOf(mediaType: String, mediaId: Long): String? =
    this[libraryKey(mediaType, mediaId)]

private fun Map<String, String>.logoOf(entry: LibraryEntry): String? =
    logoOf(entry.mediaType, entry.mediaId)
