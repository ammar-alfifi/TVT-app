@file:Suppress("TooManyFunctions", "UnusedPrivateMember") // cohesive screen; tab helpers kept for reuse.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.GenreTaste
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonTaste
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileLevel
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.ui.component.TvLibraryCard
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCard
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvStatCard
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.feature.profile.ProfileSort
import com.alfifi.tvtracker.feature.profile.ProfileTab
import com.alfifi.tvtracker.feature.profile.ProfileUiState
import com.alfifi.tvtracker.feature.profile.R
import java.util.Locale

/**
 * The account screen: hero header, live counters, the web's tab set and their grids.
 *
 * `onTabSelect`/`onSortSelect`/`onListClick` belong to the tabbed contract kept for reuse
 * ([ProfileTabRow]/[ProfileTabContent]); the identity-first layout renders the dashboard only, so
 * they stay part of the screen's signature (and its callers) even though this body does not use them.
 */
@Suppress("LongParameterList", "UnusedParameter")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileContent(
    state: ProfileUiState,
    snackbarHostState: SnackbarHostState,
    onTabSelect: (ProfileTab) -> Unit,
    onSortSelect: (ProfileSort) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    onEdit: () -> Unit,
    onBadges: () -> Unit,
    onShare: () -> Unit,
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // These getters map/allocate over the badge list; compute them once per badge change.
    val unlockedIds = remember(state.badges) { state.unlockedIds }
    val points = remember(state.badges) { state.points }
    val level = remember(state.badges) { state.level }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.profile_title)) },
                actions = {
                    IconButton(onClick = onShare) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.profile_share),
                        )
                    }
                    IconButton(onClick = onBadges) {
                        Icon(
                            imageVector = Icons.Filled.MilitaryTech,
                            contentDescription = stringResource(R.string.profile_badges),
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.profile_edit),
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
            ProfileHeader(
                profile = state.profile,
                level = level,
                points = points,
                badgesUnlocked = unlockedIds.size,
                onEdit = onEdit,
            )
            ProfileStatsRow(stats = state.stats)
            ProfileDashboardBody(
                state = state,
                unlockedCount = unlockedIds.size,
                onMediaClick = onMediaClick,
                onOpenLibrary = onOpenLibrary,
                onBadges = onBadges,
            )
        }
    }
}

/** Identity-first body: taste, depth, achievements, highlights and quick links (MODIFICATIONS §6). */
@Composable
private fun ProfileDashboardBody(
    state: ProfileUiState,
    unlockedCount: Int,
    onMediaClick: (MediaSummary) -> Unit,
    onOpenLibrary: () -> Unit,
    onBadges: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { TasteCard(dashboard = state.dashboard) }
        item { DepthCard(dashboard = state.dashboard) }
        item { AchievementsCard(unlockedCount = unlockedCount, onBadges = onBadges) }
        if (state.dashboard.topRated.isNotEmpty()) {
            item {
                HighlightRow(
                    titleRes = R.string.profile_highlights_top_rated,
                    media = state.dashboard.topRated,
                    onMediaClick = onMediaClick,
                )
            }
        }
        if (state.dashboard.recentlyWatched.isNotEmpty()) {
            item {
                HighlightRow(
                    titleRes = R.string.profile_highlights_recent,
                    media = state.dashboard.recentlyWatched,
                    onMediaClick = onMediaClick,
                )
            }
        }
        item { QuickLinksCard(onOpenLibrary = onOpenLibrary) }
    }
}

@Composable
private fun ProfileCard(
    titleRes: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

@Composable
private fun TasteCard(dashboard: ProfileDashboard, modifier: Modifier = Modifier) {
    ProfileCard(titleRes = R.string.profile_taste_title, modifier = modifier) {
        val dominant = dashboard.dominantGenre
        if (dominant == null) {
            Text(
                text = stringResource(R.string.profile_dashboard_empty),
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            Text(
                text = stringResource(R.string.profile_taste_dominant, dominant.name),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val max = dashboard.genres.maxOf { it.count }.coerceAtLeast(1)
            dashboard.genres.forEach { genre -> GenreBar(genre = genre, max = max) }
        }
    }
}

@Composable
private fun GenreBar(genre: GenreTaste, max: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text = genre.name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(text = genre.count.toString(), style = MaterialTheme.typography.labelSmall)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(genre.count.toFloat() / max)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun DepthCard(dashboard: ProfileDashboard, modifier: Modifier = Modifier) {
    ProfileCard(titleRes = R.string.profile_depth_title, modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Metric(value = String.format(Locale.US, "%.1f", dashboard.watchHours), labelRes = R.string.profile_hours)
            Metric(value = dashboard.currentStreak.toString(), labelRes = R.string.profile_streak)
            Metric(value = dashboard.longestStreak.toString(), labelRes = R.string.profile_longest_streak)
        }
        Text(
            text = stringResource(
                R.string.profile_month_summary,
                dashboard.monthWatched.toString(),
                dashboard.monthRated.toString(),
            ),
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = stringResource(
                R.string.profile_year_summary,
                dashboard.yearWatched.toString(),
                dashboard.yearRated.toString(),
            ),
            style = MaterialTheme.typography.labelMedium,
        )
        if (dashboard.topDirectors.isNotEmpty()) {
            PeopleLine(titleRes = R.string.profile_top_directors, people = dashboard.topDirectors)
        }
        if (dashboard.topActors.isNotEmpty()) {
            PeopleLine(titleRes = R.string.profile_top_actors, people = dashboard.topActors)
        }
    }
}

@Composable
private fun Metric(value: String, @StringRes labelRes: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
private fun PeopleLine(titleRes: Int, people: List<PersonTaste>, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = people.joinToString(" · ") { "${it.name} (${it.count})" },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AchievementsCard(
    unlockedCount: Int,
    onBadges: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ProfileCard(titleRes = R.string.profile_achievements_title, modifier = modifier) {
        Text(
            text = stringResource(
                R.string.profile_badges_progress,
                unlockedCount.toString(),
                BadgesCatalog.all.size.toString(),
            ),
            style = MaterialTheme.typography.labelMedium,
        )
        Surface(
            onClick = onBadges,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(50),
        ) {
            Text(
                text = stringResource(R.string.profile_achievements_open),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun HighlightRow(
    @StringRes titleRes: Int,
    media: List<MediaSummary>,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(media, key = { "${it.mediaType}-${it.mediaId}" }) { item ->
                TvMediaPosterCard(
                    media = item,
                    onClick = { onMediaClick(item) },
                    modifier = Modifier.width(HIGHLIGHT_WIDTH),
                )
            }
        }
    }
}

@Composable
private fun QuickLinksCard(onOpenLibrary: () -> Unit, modifier: Modifier = Modifier) {
    ProfileCard(titleRes = R.string.profile_quick_links, modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickLink(labelRes = R.string.profile_quick_rated, onClick = onOpenLibrary, modifier = Modifier.weight(1f))
            QuickLink(
                labelRes = R.string.profile_quick_watchlist,
                onClick = onOpenLibrary,
                modifier = Modifier.weight(1f),
            )
            QuickLink(labelRes = R.string.profile_quick_lists, onClick = onOpenLibrary, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun QuickLink(@StringRes labelRes: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun ProfileHeader(
    profile: UserProfile,
    level: ProfileLevel,
    points: Int,
    badgesUnlocked: Int,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HEADER_HEIGHT)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val cover = profile.coverUrl
        if (!cover.isNullOrBlank()) {
            TvRemoteImage(
                url = cover,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        COVER_FADE to MaterialTheme.colorScheme.surface,
                    ),
                ),
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Avatar(profile = profile, onEdit = onEdit)
            ProfileIdentity(
                profile = profile,
                level = level,
                points = points,
                badgesUnlocked = badgesUnlocked,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ProfileIdentity(
    profile: UserProfile,
    level: ProfileLevel,
    points: Int,
    badgesUnlocked: Int,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = profile.name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.profile_level_points, level.name, points),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(
                R.string.profile_badges_progress,
                badgesUnlocked.toString(),
                BadgesCatalog.all.size.toString(),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Avatar(profile: UserProfile, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onEdit,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = CircleShape,
        modifier = modifier.size(AVATAR_SIZE),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val image = profile.imageUrl
            if (!image.isNullOrBlank()) {
                TvRemoteImage(
                    url = image,
                    contentDescription = stringResource(R.string.profile_avatar),
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = stringResource(R.string.profile_avatar),
                    modifier = Modifier.size(AVATAR_ICON),
                )
            }
        }
    }
}

@Composable
private fun ProfileStatsRow(stats: ProfileStats, modifier: Modifier = Modifier) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            TvStatCard(
                icon = Icons.Filled.Person,
                value = stats.watched,
                label = stringResource(R.string.profile_stat_watched),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.Star,
                value = stats.rated,
                label = stringResource(R.string.profile_stat_rated),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.Bookmark,
                value = stats.watchlist,
                label = stringResource(R.string.profile_stat_watchlist),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.Favorite,
                value = stats.liked,
                label = stringResource(R.string.profile_stat_liked),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.FormatListBulleted,
                value = stats.lists,
                label = stringResource(R.string.profile_stat_lists),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.PlayCircle,
                value = stats.episodes,
                label = stringResource(R.string.profile_stat_episodes),
            )
        }
        item {
            TvStatCard(
                icon = Icons.Filled.MilitaryTech,
                value = stats.badges,
                label = stringResource(R.string.profile_stat_badges),
            )
        }
    }
}

@Composable
private fun ProfileTabRow(
    tabs: List<ProfileTab>,
    selected: ProfileTab,
    onTabSelect: (ProfileTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = tabs.indexOfFirst { it.key == selected.key }.coerceAtLeast(0)
    ScrollableTabRow(
        selectedTabIndex = selectedIndex,
        modifier = modifier.fillMaxWidth(),
        edgePadding = 12.dp,
    ) {
        tabs.forEach { tab ->
            Tab(
                selected = tab.key == selected.key,
                onClick = { onTabSelect(tab) },
                text = {
                    Text(
                        text = tab.label(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

@Composable
private fun ProfileTab.label(): String = when (this) {
    ProfileTab.Rated -> stringResource(R.string.profile_tab_rated)
    ProfileTab.Watchlist -> stringResource(R.string.profile_tab_watchlist)
    ProfileTab.Lists -> stringResource(R.string.profile_tab_lists)
    is ProfileTab.CustomList -> name
}

@Composable
private fun ProfileTabContent(
    state: ProfileUiState,
    onSortSelect: (ProfileSort) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onListClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        when (val tab = state.selectedTab) {
            ProfileTab.Rated -> {
                ProfileSortRow(current = state.sort, onSortSelect = onSortSelect)
                EntryGrid(
                    entries = state.visibleRated,
                    emptyTitleRes = R.string.profile_empty_rated_title,
                    emptyDescRes = R.string.profile_empty_rated_desc,
                    onMediaClick = onMediaClick,
                )
            }

            ProfileTab.Watchlist -> {
                ProfileSortRow(current = state.sort, onSortSelect = onSortSelect)
                EntryGrid(
                    entries = state.visibleWatchlist,
                    emptyTitleRes = R.string.profile_empty_watchlist_title,
                    emptyDescRes = R.string.profile_empty_watchlist_desc,
                    onMediaClick = onMediaClick,
                )
            }

            ProfileTab.Lists -> ListsTab(lists = state.lists, onListClick = onListClick)

            is ProfileTab.CustomList -> EntryGrid(
                entries = state.listItems.map { it.toEntry() },
                emptyTitleRes = R.string.profile_empty_list_title,
                emptyDescRes = R.string.profile_empty_list_desc,
                onMediaClick = onMediaClick,
            )
        }
    }
}

@Composable
private fun ProfileSortRow(
    current: ProfileSort,
    onSortSelect: (ProfileSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(ProfileSort.entries.toList(), key = { it.name }) { sort ->
            FilterChip(
                selected = current == sort,
                onClick = { onSortSelect(sort) },
                label = { Text(text = sort.label()) },
            )
        }
    }
}

@Composable
private fun ProfileSort.label(): String = when (this) {
    ProfileSort.RECENT -> stringResource(R.string.profile_sort_date)
    ProfileSort.RATING -> stringResource(R.string.profile_sort_rating)
    ProfileSort.TITLE -> stringResource(R.string.profile_sort_title)
}

@Composable
private fun EntryGrid(
    entries: List<LibraryEntry>,
    emptyTitleRes: Int,
    emptyDescRes: Int,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) {
        TvStateSection(
            title = stringResource(emptyTitleRes),
            description = stringResource(emptyDescRes),
            modifier = modifier,
        )
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columnsFor(maxWidth)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(entries, key = { entry -> entry.key }) { entry ->
                    TvLibraryCard(entry = entry, onClick = { onMediaClick(entry.toSummary()) })
                }
            }
        }
    }
}

@Composable
private fun ListsTab(
    lists: List<CustomList>,
    onListClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (lists.isEmpty()) {
        TvStateSection(
            title = stringResource(R.string.profile_empty_lists_title),
            description = stringResource(R.string.profile_empty_lists_desc),
            modifier = modifier,
        )
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(lists, key = { list -> list.id }) { list ->
                ProfileListRow(list = list, onClick = { onListClick(list.id) })
            }
        }
    }
}

@Composable
private fun ProfileListRow(list: CustomList, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = list.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.profile_stat_lists) + ": " + list.itemCount,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

/** A custom-list item has no personal state, so it renders through the same card as a plain entry. */
private fun ListItem.toEntry(): LibraryEntry {
    val summary = toSummary()
    return LibraryEntry(
        mediaId = summary?.mediaId ?: 0L,
        mediaType = summary?.mediaType ?: itemType.raw,
        title = title,
        posterPath = effectiveImagePath,
        backdropPath = null,
        userRating = personalRating,
        review = null,
        isLiked = false,
        isInWatchlist = false,
        isWatched = false,
        watchedAt = null,
        updatedAt = 0L,
    )
}

private fun columnsFor(width: Dp): Int = when {
    width < MEDIUM_WIDTH -> COLUMNS_COMPACT
    width < EXPANDED_WIDTH -> COLUMNS_MEDIUM
    else -> COLUMNS_EXPANDED
}

private val HEADER_HEIGHT = 132.dp
private val HIGHLIGHT_WIDTH = 116.dp
private val AVATAR_SIZE = 72.dp
private val AVATAR_ICON = 36.dp
private const val COVER_FADE = 0.55f
private val MEDIUM_WIDTH = 600.dp
private val EXPANDED_WIDTH = 840.dp
private const val COLUMNS_COMPACT = 3
private const val COLUMNS_MEDIUM = 5
private const val COLUMNS_EXPANDED = 7
