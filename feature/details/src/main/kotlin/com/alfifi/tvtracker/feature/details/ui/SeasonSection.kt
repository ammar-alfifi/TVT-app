@file:Suppress("TooManyFunctions")

package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.NextUp
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SeasonProgress
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.util.Locale

/** The three season views; mirrors Trakt's Episodes / Info / Ratings split. */
private enum class SeasonTab { Episodes, Ratings, Info }

/** Selected season's episodes, its ratings matrix, or its overview — all three remain reachable. */
@Suppress("LongMethod")
@Composable
fun SeasonSection(
    seasons: List<SeasonSummary>,
    selectedSeason: Int?,
    season: SeasonDetails?,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    loading: Boolean,
    onSelectSeason: (Int) -> Unit,
    onToggleWatch: (EpisodeItem) -> Unit,
    onWatchUntil: (EpisodeItem) -> Unit,
    onEpisodeWatchDate: (EpisodeItem, Long) -> Unit,
    onMarkSeason: (Int, Long) -> Unit,
    onMarkSeasonToday: (Int) -> Unit,
    onMarkNext: () -> Unit,
    onUnmarkSeason: (Int) -> Unit,
    onEditRating: (EpisodeItem) -> Unit,
    modifier: Modifier = Modifier,
    nextUp: NextUp? = null,
    onOpenNext: () -> Unit = {},
    ratings: Map<Int, Map<Int, RatingValue>> = emptyMap(),
) {
    val selectedIndex = seasons.indexOfFirst { it.seasonNumber == selectedSeason }.coerceAtLeast(0)
    var tab by rememberSaveable { mutableStateOf(SeasonTab.Episodes) }

    /** Ratings opens on the whole-series overview; picking a season zooms that season's curve. */
    var ratingsAll by rememberSaveable { mutableStateOf(true) }

    /** Episode the matrix dived into — the list scrolls to it and flashes it once composed. */
    var focusEpisode by rememberSaveable { mutableStateOf<Int?>(null) }

    val episodes = season?.episodes.orEmpty()
    val summary = seasons.firstOrNull { it.seasonNumber == selectedSeason }

    // Your own scores, season → episode → value: the ratings views colour by IMDb, and this is
    // what marks the cells that are also yours.
    val myRatings = remember(episodeStates) {
        episodeStates.mapValues { (_, states) -> states.mapValues { entry -> entry.value.userRating } }
    }

    /** A specific-season choice applies everywhere; "All seasons" only narrows the ratings view. */
    val selectSeason: (Int) -> Unit = { seasonNumber ->
        ratingsAll = false
        onSelectSeason(seasonNumber)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // The everyday question ("what's next?") answered before the season tabs, not after them.
        nextUp?.let { next ->
            NextUpCard(
                nextUp = next,
                onMark = onMarkNext,
                onOpenSeason = onOpenNext,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        SectionTitle(
            text = stringResource(R.string.details_seasons),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        SeasonViewTabs(tab = tab, onTab = { tab = it })
        SeasonTabs(
            seasons = seasons,
            selectedIndex = selectedIndex,
            includeAll = tab == SeasonTab.Ratings,
            allSelected = ratingsAll,
            onSelectAll = { ratingsAll = true },
            onSelectSeason = selectSeason,
        )
        if (loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        when (tab) {
            SeasonTab.Ratings -> if (!ratingsAll && selectedSeason != null && summary != null) {
                SeasonRatingsStrip(
                    season = summary,
                    ratings = ratings[selectedSeason].orEmpty(),
                    onOpenEpisode = { episodeNumber ->
                        tab = SeasonTab.Episodes
                        focusEpisode = episodeNumber
                    },
                    myRatings = myRatings[selectedSeason].orEmpty(),
                )
            } else {
                RatingsMatrixBlock(
                    seasons = seasons,
                    ratings = ratings,
                    myRatings = myRatings,
                    onSeasonClick = selectSeason,
                    onEpisodeClick = { seasonNumber, episodeNumber ->
                        selectSeason(seasonNumber)
                        tab = SeasonTab.Episodes
                        focusEpisode = episodeNumber
                    },
                )
            }

            SeasonTab.Episodes -> {
                if (selectedSeason != null && episodes.isNotEmpty()) {
                    SeasonProgressCard(
                        seasonNumber = selectedSeason,
                        progress = DetailsInsights.seasonProgress(
                            episodes = episodes,
                            states = episodeStates,
                            seasonNumber = selectedSeason,
                        ),
                        onMarkToday = { onMarkSeasonToday(selectedSeason) },
                        onPickDate = { date -> onMarkSeason(selectedSeason, date) },
                        onUnmarkSeason = { onUnmarkSeason(selectedSeason) },
                    )
                }
                SeasonEpisodeList(
                    episodes = episodes,
                    ratings = selectedSeason?.let { ratings[it] }.orEmpty(),
                    episodeStates = episodeStates,
                    focusEpisode = focusEpisode,
                    onClearFocus = { focusEpisode = null },
                    onToggleWatch = onToggleWatch,
                    onWatchUntil = onWatchUntil,
                    onEpisodeWatchDate = onEpisodeWatchDate,
                    onEditRating = onEditRating,
                )
            }

            SeasonTab.Info -> SeasonInfo(
                summary = summary,
                season = season,
                ratings = selectedSeason?.let { ratings[it] }.orEmpty(),
                myRatings = selectedSeason?.let { myRatings[it] }.orEmpty(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeasonViewTabs(tab: SeasonTab, onTab: (SeasonTab) -> Unit, modifier: Modifier = Modifier) {
    val tabs = listOf(
        SeasonTab.Episodes to R.string.details_season_tab_episodes,
        SeasonTab.Ratings to R.string.details_season_tab_ratings,
        SeasonTab.Info to R.string.details_season_tab_info,
    )
    SingleChoiceSegmentedButtonRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        tabs.forEachIndexed { index, (value, labelRes) ->
            SegmentedButton(
                selected = tab == value,
                onClick = { onTab(value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
                label = { Text(text = stringResource(labelRes)) },
            )
        }
    }
}

/** The season's full ratings matrix, colour-coded per episode. */
@Composable
private fun RatingsMatrixBlock(
    seasons: List<SeasonSummary>,
    ratings: Map<Int, Map<Int, RatingValue>>,
    myRatings: Map<Int, Map<Int, Double?>>,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RatingsMatrix(
            seasons = seasons,
            ratings = ratings,
            myRatings = myRatings,
            onSeasonClick = onSeasonClick,
            onEpisodeClick = onEpisodeClick,
        )
    }
}

@Composable
private fun SeasonTabs(
    seasons: List<SeasonSummary>,
    selectedIndex: Int,
    includeAll: Boolean,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (seasons.isEmpty() && !includeAll) return
    val allTabCount = if (includeAll) 1 else 0
    val selectedTab = when {
        includeAll && allSelected -> 0
        includeAll -> selectedIndex + 1
        else -> selectedIndex
    }.coerceIn(0, (seasons.size + allTabCount - 1).coerceAtLeast(0))
    ScrollableTabRow(
        selectedTabIndex = selectedTab,
        edgePadding = 16.dp,
        containerColor = Color.Transparent,
        modifier = modifier,
        // Material3's default indicator reads `tabPositions[selectedTabIndex]` without a bounds
        // check. Switching to «التقييمات» adds the «كل المواسم» tab and moves the index in the
        // same frame the row still holds the previous positions — two seasons, index 2 — and the
        // screen died with IndexOutOfBoundsException before the indicator could re-measure.
        indicator = { positions ->
            positions.getOrNull(selectedTab)?.let { position ->
                TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(position))
            }
        },
    ) {
        if (includeAll) {
            Tab(
                selected = allSelected,
                onClick = onSelectAll,
                text = {
                    Text(
                        text = stringResource(R.string.details_all_seasons),
                        maxLines = 1,
                    )
                },
            )
        }
        seasons.forEachIndexed { index, summary ->
            Tab(
                selected = !(includeAll && allSelected) && index == selectedIndex,
                onClick = { onSelectSeason(summary.seasonNumber) },
                text = {
                    Text(
                        text = summary.name?.takeIf { it.isNotBlank() }
                            ?: stringResource(
                                R.string.details_season_label,
                                summary.seasonNumber.toString(),
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

/** Watched count, progress bar and remaining runtime — Trakt's season progress card. */
@Composable
private fun SeasonProgressCard(
    seasonNumber: Int,
    progress: SeasonProgress,
    onMarkToday: () -> Unit,
    onPickDate: (Long) -> Unit,
    onUnmarkSeason: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dateOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier.fillMaxWidth()) {
        SeasonProgressBody(
            seasonNumber = seasonNumber,
            progress = progress,
            onMarkToday = onMarkToday,
            onPickDate = { dateOpen = true },
            onUnmarkSeason = onUnmarkSeason,
        )
        if (dateOpen) {
            WatchDateDialog(
                title = stringResource(R.string.details_season_date_title),
                description = stringResource(R.string.details_season_date_desc),
                confirmLabel = stringResource(R.string.details_season_date_confirm),
                onDismiss = { dateOpen = false },
                onConfirm = { date ->
                    dateOpen = false
                    onPickDate(date)
                },
            )
        }
    }
}

@Composable
private fun SeasonProgressBody(
    seasonNumber: Int,
    progress: SeasonProgress,
    onMarkToday: () -> Unit,
    onPickDate: () -> Unit,
    onUnmarkSeason: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.details_season_progress, seasonNumber.toString()),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (progress.total == 0) {
                    stringResource(R.string.details_season_not_started)
                } else {
                    stringResource(
                        R.string.details_season_progress_count,
                        progress.watched.toString(),
                        progress.total.toString(),
                    )
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { progress.fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50)),
            )
            SeasonProgressFooter(progress = progress)
            if (progress.total > 0) {
                SeasonCompletionRow(
                    progress = progress,
                    onMarkToday = onMarkToday,
                    onPickDate = onPickDate,
                    onUnmarkSeason = onUnmarkSeason,
                )
            }
        }
    }
}

@Composable
private fun SeasonProgressFooter(progress: SeasonProgress) {
    if (progress.minutesLeft > 0) {
        Text(
            text = stringResource(
                if (progress.partial) {
                    R.string.details_season_progress_left_approx
                } else {
                    R.string.details_season_progress_left
                },
                formatDuration(progress.minutesLeft),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else if (progress.total > 0 && progress.watched == progress.total) {
        Text(
            text = stringResource(R.string.details_season_complete),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * The season action, with the date as a side door: marking is the everyday move and happens in one
 * tap, while backfilling an old viewing is a separate, deliberate choice.
 */
@Composable
private fun SeasonCompletionRow(
    progress: SeasonProgress,
    onMarkToday: () -> Unit,
    onPickDate: () -> Unit,
    onUnmarkSeason: () -> Unit,
) {
    val complete = progress.watched == progress.total
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = if (complete) onUnmarkSeason else onMarkToday) {
            Text(
                text = stringResource(
                    if (complete) R.string.details_season_unmark_all else R.string.details_season_mark_all,
                ),
            )
        }
        if (!complete) {
            // Labelled, not an icon: a bare calendar glyph never said "record a past viewing".
            TextButton(onClick = onPickDate) {
                Text(text = stringResource(R.string.details_season_backfill))
            }
        }
    }
}

/**
 * "Continue watching" for one show: the next episode and a way to mark it without hunting for the
 * season tab. Tapping the card opens that season; the button marks just that episode.
 */
@Composable
private fun NextUpCard(
    nextUp: NextUp,
    onMark: () -> Unit,
    onOpenSeason: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onOpenSeason,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.details_next_up),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(
                        R.string.details_next_up_position,
                        nextUp.seasonNumber,
                        nextUp.episodeNumber,
                    ) + nextUp.episodeName?.let { " · $it" }.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(onClick = onMark) {
                Text(text = stringResource(R.string.details_next_up_mark))
            }
        }
    }
}

@Composable
private fun SeasonInfo(
    summary: SeasonSummary?,
    season: SeasonDetails?,
    ratings: Map<Int, RatingValue?>,
    modifier: Modifier = Modifier,
    myRatings: Map<Int, Double?> = emptyMap(),
) {
    val overview = season?.overview ?: summary?.overview
    val average = ratings.values.mapNotNull { it?.value }.takeIf { it.isNotEmpty() }?.average()
    val myAverage = myRatings.values.filterNotNull().takeIf { it.isNotEmpty() }?.average()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.details_season_overview),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        ExpandableText(
            text = overview ?: stringResource(R.string.details_no_overview),
            style = MaterialTheme.typography.bodyMedium,
            collapsedLines = SEASON_OVERVIEW_LINES,
            modifier = Modifier.fillMaxWidth(),
        )
        summary?.airDate?.takeIf { it.isNotBlank() }?.let { date ->
            Text(
                text = stringResource(R.string.details_season_air_date, rememberIsoDate(date) ?: date),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        summary?.episodeCount?.takeIf { it > 0 }?.let { count ->
            Text(
                text = stringResource(R.string.details_season_episodes_count, count.toString()),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        average?.let { value ->
            Text(
                text = stringResource(
                    R.string.details_season_avg_rating,
                    DetailsInsights.formatSeasonAverage(value),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        myAverage?.let { value ->
            Text(
                text = stringResource(
                    R.string.details_season_my_average,
                    DetailsInsights.formatSeasonAverage(value),
                ),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SeasonEpisodeList(
    episodes: List<EpisodeItem>,
    ratings: Map<Int, RatingValue>,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    focusEpisode: Int?,
    onClearFocus: () -> Unit,
    onToggleWatch: (EpisodeItem) -> Unit,
    onWatchUntil: (EpisodeItem) -> Unit,
    onEpisodeWatchDate: (EpisodeItem, Long) -> Unit,
    onEditRating: (EpisodeItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val requesters = remember(episodes) {
        episodes.associate { episode -> episode.episodeNumber to BringIntoViewRequester() }
    }
    val currentOnClearFocus by rememberUpdatedState(onClearFocus)
    val density = LocalDensity.current
    LaunchedEffect(focusEpisode, episodes) {
        val target = focusEpisode ?: return@LaunchedEffect
        val requester = requesters[target] ?: return@LaunchedEffect
        // Ask for room below the row too, so the dived-into episode lands around the middle of
        // the screen instead of hugging its bottom edge.
        val below = with(density) { DIVE_BELOW_PADDING.toPx() }
        requester.bringIntoView(rect = Rect(0f, 0f, 1f, below))
        delay(FOCUS_HIGHLIGHT_MS)
        currentOnClearFocus()
    }
    Column(modifier = modifier.fillMaxWidth()) {
        episodes.forEach { episode ->
            val state = episodeStates[episode.seasonNumber]?.get(episode.episodeNumber)
            // A season swap can recompose this list before `remember(episodes)` has rebuilt the
            // requesters; `getValue` threw for the new episode numbers. A row without a requester
            // still draws — it just does not scroll itself into view.
            val requester = requesters[episode.episodeNumber]
            EpisodeRow(
                episode = episode,
                watched = state?.isWatched == true,
                watchedAt = state?.watchedAt,
                rating = state?.userRating,
                communityRating = ratings[episode.episodeNumber],
                highlighted = episode.episodeNumber == focusEpisode,
                onToggleWatch = { onToggleWatch(episode) },
                onWatchUntil = { onWatchUntil(episode) },
                onWatchDate = { date -> onEpisodeWatchDate(episode, date) },
                onEditRating = { onEditRating(episode) },
                modifier = if (requester != null) {
                    Modifier.bringIntoViewRequester(requester)
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: EpisodeItem,
    watched: Boolean,
    watchedAt: Long?,
    rating: Double?,
    communityRating: RatingValue?,
    highlighted: Boolean,
    onToggleWatch: () -> Unit,
    onWatchUntil: () -> Unit,
    onWatchDate: (Long) -> Unit,
    onEditRating: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dateOpen by remember { mutableStateOf(false) }
    if (dateOpen) {
        WatchDateDialog(
            title = stringResource(R.string.details_episode_date_title),
            description = stringResource(R.string.details_episode_date_desc),
            confirmLabel = stringResource(R.string.details_season_date_confirm),
            onDismiss = { dateOpen = false },
            onConfirm = { date ->
                dateOpen = false
                onWatchDate(date)
            },
            initialMillis = watchedAt,
        )
    }
    val highlight by animateColorAsState(
        targetValue = if (highlighted) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            Color.Transparent
        },
        label = "episodeHighlight",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(highlight)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EpisodeHeader(
            episode = episode,
            watched = watched,
            watchedAt = watchedAt,
            rating = rating,
            communityRating = communityRating,
            onToggleWatch = onToggleWatch,
            onWatchUntil = onWatchUntil,
            onWatchDate = onWatchDate,
            onEditRating = onEditRating,
        )
        episode.overview?.let { overview ->
            ExpandableText(
                text = overview,
                style = MaterialTheme.typography.bodySmall,
                collapsedLines = EPISODE_OVERVIEW_LINES,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                toggleStyle = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            )
        }
    }
}

@Suppress("LongMethod")
@Composable
private fun EpisodeHeader(
    episode: EpisodeItem,
    watched: Boolean,
    watchedAt: Long?,
    rating: Double?,
    communityRating: RatingValue?,
    onWatchDate: (Long) -> Unit,
    onToggleWatch: () -> Unit,
    onWatchUntil: () -> Unit,
    onEditRating: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var dateOpen by remember { mutableStateOf(false) }
    if (dateOpen) {
        WatchDateDialog(
            title = stringResource(R.string.details_episode_date_title),
            description = stringResource(R.string.details_episode_date_desc),
            confirmLabel = stringResource(R.string.details_season_date_confirm),
            onDismiss = { dateOpen = false },
            onConfirm = { date ->
                dateOpen = false
                onWatchDate(date)
            },
            initialMillis = watchedAt,
        )
    }
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .width(STILL_WIDTH)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            TvRemoteImage(
                url = TmdbImages.still(episode.stillPath),
                contentDescription = episode.name,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        EpisodeInfo(
            episode = episode,
            rating = rating,
            communityRating = communityRating,
            onEditRating = onEditRating,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onToggleWatch) {
            Icon(
                imageVector = if (watched) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                contentDescription = stringResource(
                    if (watched) R.string.details_mark_unwatched else R.string.details_mark_watched,
                ),
                tint = if (watched) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                },
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.details_episode_actions),
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(
                                if (watched) {
                                    R.string.details_mark_unwatched
                                } else {
                                    R.string.details_mark_watched
                                },
                            ),
                        )
                    },
                    onClick = {
                        menuOpen = false
                        onToggleWatch()
                    },
                )
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.details_watch_until_here)) },
                    onClick = {
                        menuOpen = false
                        onWatchUntil()
                    },
                )
                if (watched) {
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.details_episode_date_action)) },
                        onClick = {
                            menuOpen = false
                            dateOpen = true
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.details_episode_rating)) },
                    onClick = {
                        menuOpen = false
                        onEditRating()
                    },
                )
            }
        }
    }
}

@Composable
private fun EpisodeInfo(
    episode: EpisodeItem,
    rating: Double?,
    communityRating: RatingValue?,
    onEditRating: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // An aired-date in the future is the one fact that changes what the row means.
    val today = remember { LocalDate.now().toString() }
    val upcoming = episode.airDate?.let { it > today } == true
    Column(modifier = modifier) {
        Text(
            text = stringResource(
                R.string.details_episode_label,
                episode.episodeNumber.toString(),
            ) +
                episode.name?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = episode.metaLine(communityRating, rememberIsoDate(episode.airDate))
        val metaLine = if (!upcoming) {
            meta
        } else {
            buildList {
                add(stringResource(R.string.details_episode_upcoming))
                if (meta.isNotBlank()) add(meta)
            }.joinToString(SEPARATOR)
        }
        Text(
            text = metaLine,
            style = MaterialTheme.typography.labelSmall,
            color = if (upcoming) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        EpisodeRatingLine(rating = rating, onEditRating = onEditRating)
    }
}

/**
 * The row's own rating entry, always present: the sheet was reachable only from the overflow menu,
 * so nothing on screen told anyone that an episode can be rated.
 */
@Composable
private fun EpisodeRatingLine(
    rating: Double?,
    onEditRating: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (rating != null) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .heightIn(min = RATING_LINE_MIN_HEIGHT)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onEditRating),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = if (rating != null) Icons.Filled.Star else Icons.Outlined.StarOutline,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(RATING_ICON_SIZE),
        )
        Text(
            text = if (rating != null) {
                stringResource(
                    R.string.details_episode_rating_value,
                    String.format(Locale.US, "%.1f", rating),
                )
            } else {
                stringResource(R.string.details_episode_rate)
            },
            style = MaterialTheme.typography.labelSmall,
            color = tint,
        )
    }
}

/** Air date, runtime and the IMDb episode score when the ratings matrix knows it (MODIFICATIONS §1). */
@Composable
private fun EpisodeItem.metaLine(community: RatingValue?, formattedDate: String?): String = buildList {
    formattedDate?.let { add(it) }
    runtime?.takeIf { it > 0 }?.let { add(formatDuration(it)) }
    community?.let { add("IMDb " + String.format(Locale.US, "%.1f", it.value)) }
}.joinToString(" · ")

private const val SEPARATOR = " · "

private val STILL_WIDTH = 104.dp
private const val MINUTES_PER_HOUR = 60

/** Dense list: 40dp keeps the target usable without turning every row into a card. */
private val RATING_LINE_MIN_HEIGHT = 40.dp

private val RATING_ICON_SIZE = 14.dp

/** Lines of episode summary shown before the "show more" toggle appears. */
private const val EPISODE_OVERVIEW_LINES = 3
private const val SEASON_OVERVIEW_LINES = 6

/** How long the dived-into episode keeps its highlight before the list settles back. */
private const val FOCUS_HIGHLIGHT_MS = 2_000L

/** Extra room the dive asks below the target row, so it lands mid-screen. */
private val DIVE_BELOW_PADDING = 320.dp
