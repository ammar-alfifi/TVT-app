@file:Suppress("TooManyFunctions")

package com.alfifi.tvtracker.feature.details.ui

import android.content.Context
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.EpisodeWatchState
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.model.absoluteEpisodeNumber
import com.alfifi.tvtracker.core.domain.model.seasonEpisodeForAbsolute
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.NextUp
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SeasonProgress
import com.alfifi.tvtracker.feature.details.SpoilerInsights
import kotlinx.coroutines.delay
import java.time.LocalDate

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
    onShareRating: (EpisodeItem) -> Unit = {},
    onShareRatings: (ShareRatingsSource, Int?) -> Unit = { _, _ -> },
    seasonError: Boolean = false,
    onRetrySeason: () -> Unit = {},
    nextUp: NextUp? = null,
    onOpenNext: () -> Unit = {},
    ratings: Map<Int, Map<Int, RatingValue>> = emptyMap(),
    seasonProgress: SeasonProgress? = null,
    spoilerProtection: Boolean = false,
    spoilerVisualProtection: Boolean = false,
    revealedEpisodes: Set<Pair<Int, Int>> = emptySet(),
    onRevealEpisode: (Int, Int) -> Unit = { _, _ -> },
    onRevealSeason: (Int) -> Unit = {},
) {
    val selectedIndex = seasons.indexOfFirst { it.seasonNumber == selectedSeason }.coerceAtLeast(0)
    var tab by rememberSaveable { mutableStateOf(SeasonTab.Episodes) }

    /** Ratings opens on the whole-series overview; picking a season zooms that season's curve. */
    var ratingsAll by rememberSaveable { mutableStateOf(true) }

    /** Which scores the ratings view draws; PUBLIC until the owner asks for their own. */
    var ratingsSource by rememberSaveable { mutableStateOf(ShareRatingsSource.PUBLIC) }

    /**
     * Episode the user deliberately dived into (next-up card, ratings matrix, jump-by-number):
     * the list scrolls to it and flashes it once composed. Opening the screen never sets this —
     * the page stays where it opens, and only an explicit tap dives.
     */
    var focusEpisode by rememberSaveable { mutableStateOf<Int?>(null) }

    val episodes = season?.episodes.orEmpty()
    val summary = seasons.firstOrNull { it.seasonNumber == selectedSeason }

    // Your own scores, season → episode → value: the ratings views colour by IMDb, and this is
    // what marks the cells that are also yours.
    val myRatings = remember(episodeStates) {
        episodeStates.mapValues { (_, states) -> states.mapValues { entry -> entry.value.userRating } }
    }

    // Every string the grid prints is read from strings.xml once, then both models are built once
    // per data change. A cell is measured hundreds of times; it must not do any of this.
    val context = LocalContext.current
    val labels = remember(context) { ratingsLabels(context) }
    // While protection is on, community scores of unwatched episodes never reach the models:
    // the cells draw unrated, my own marks (built from states above) stay exactly as they were.
    val visibleRatings = rememberVisibleRatings(
        ratings = ratings,
        episodeStates = episodeStates,
        revealedEpisodes = revealedEpisodes,
        spoilerProtection = spoilerProtection,
    )
    val (mineOffered, effectiveRatingsSource) = rememberRatingsScope(
        seasons = seasons,
        visibleRatings = visibleRatings,
        myRatings = myRatings,
        ratingsAll = ratingsAll,
        selectedSeason = selectedSeason,
        summary = summary,
        chosenSource = ratingsSource,
    )
    val matrix = remember(seasons, visibleRatings, myRatings, labels, effectiveRatingsSource) {
        SeasonRatingsModel.buildMatrix(
            seasons,
            visibleRatings,
            myRatings,
            labels,
            source = effectiveRatingsSource,
        )
    }
    val strip = remember(
        selectedSeason,
        summary,
        season,
        visibleRatings,
        myRatings,
        labels,
        effectiveRatingsSource,
    ) {
        if (selectedSeason == null || summary == null) {
            null
        } else {
            SeasonRatingsModel.buildStrip(
                season = summary,
                ratings = visibleRatings[selectedSeason].orEmpty(),
                myRatings = myRatings[selectedSeason].orEmpty(),
                labels = labels,
                loadedNumbers = season?.numbers.orEmpty(),
                source = effectiveRatingsSource,
            )
        }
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
                // Ride the same dive the ratings matrix performs: land on the episodes tab with
                // the row focused; onOpenNext still switches the season via onSelectSeason.
                onOpenSeason = {
                    tab = SeasonTab.Episodes
                    focusEpisode = next.episodeNumber
                    onOpenNext()
                },
                modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
            )
        }
        SectionTitle(
            text = stringResource(R.string.details_seasons),
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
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
        SeasonErrorRow(
            failed = seasonError,
            hasSeason = season != null,
            loading = loading,
            onRetrySeason = onRetrySeason,
        )
        when (tab) {
            SeasonTab.Ratings -> SeasonRatingsView(
                ratingsAll = ratingsAll,
                selectedSeason = selectedSeason,
                summary = summary,
                matrix = matrix,
                strip = strip,
                ratingsUnavailable = season?.ratingsUnavailable == true,
                mineOffered = mineOffered,
                mineSelected = effectiveRatingsSource == ShareRatingsSource.MINE,
                onToggleMine = {
                    ratingsSource = if (ratingsSource == ShareRatingsSource.MINE) {
                        ShareRatingsSource.PUBLIC
                    } else {
                        ShareRatingsSource.MINE
                    }
                },
                onOpenEpisode = { episodeNumber ->
                    tab = SeasonTab.Episodes
                    focusEpisode = episodeNumber
                },
                source = effectiveRatingsSource,
                onShare = onShareRatings,
                onSeasonClick = selectSeason,
                onEpisodeClick = { seasonNumber, episodeNumber ->
                    selectSeason(seasonNumber)
                    tab = SeasonTab.Episodes
                    focusEpisode = episodeNumber
                },
            )

            SeasonTab.Episodes -> SeasonEpisodesTab(
                selectedSeason = selectedSeason,
                seasons = seasons,
                onSelectSeason = selectSeason,
                onJumpToEpisode = { episode ->
                    tab = SeasonTab.Episodes
                    focusEpisode = episode
                },
                episodes = episodes,
                seasonProgress = seasonProgress,
                visibleRatings = visibleRatings,
                episodeStates = episodeStates,
                focusEpisode = focusEpisode,
                onClearFocus = { focusEpisode = null },
                onMarkSeasonToday = onMarkSeasonToday,
                onMarkSeason = onMarkSeason,
                onUnmarkSeason = onUnmarkSeason,
                onToggleWatch = onToggleWatch,
                onWatchUntil = onWatchUntil,
                onEpisodeWatchDate = onEpisodeWatchDate,
                onEditRating = onEditRating,
                onShareRating = onShareRating,
                spoilerProtection = spoilerProtection,
                spoilerVisualProtection = spoilerVisualProtection,
                revealedEpisodes = revealedEpisodes,
                onRevealEpisode = onRevealEpisode,
                onRevealSeason = onRevealSeason,
            )

            SeasonTab.Info -> SeasonInfo(
                summary = summary,
                season = season,
                ratings = selectedSeason?.let { visibleRatings[it] }.orEmpty(),
                myRatings = selectedSeason?.let { myRatings[it] }.orEmpty(),
                spoilerProtection = spoilerProtection,
                episodeStates = episodeStates,
                episodes = episodes,
            )
        }
    }
}

/** The spoiler-safe ratings map: unwatched community scores removed while protection is on. */
@Composable
private fun rememberVisibleRatings(
    ratings: Map<Int, Map<Int, RatingValue>>,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    revealedEpisodes: Set<Pair<Int, Int>>,
    spoilerProtection: Boolean,
): Map<Int, Map<Int, RatingValue>> = remember(
    ratings,
    episodeStates,
    revealedEpisodes,
    spoilerProtection,
) {
    if (spoilerProtection) {
        SpoilerInsights.spoilerSafeRatings(ratings, episodeStates, revealedEpisodes)
    } else {
        ratings
    }
}

/**
 * Whether «my ratings» may be offered in the view on screen, and the source to draw with.
 *
 * The scope is what is drawn: the strip's season, or every main season in the matrix. Where
 * the scope has no own scores, or no visible community scores to replace, the switch is not
 * composed at all — no row, no space spent — and the public view stands, whatever was
 * chosen before.
 */
@Composable
private fun rememberRatingsScope(
    seasons: List<SeasonSummary>,
    visibleRatings: Map<Int, Map<Int, RatingValue>>,
    myRatings: Map<Int, Map<Int, Double?>>,
    ratingsAll: Boolean,
    selectedSeason: Int?,
    summary: SeasonSummary?,
    chosenSource: ShareRatingsSource,
): Pair<Boolean, ShareRatingsSource> {
    val stripShown = !ratingsAll && selectedSeason != null && summary != null
    val mineOffered = remember(seasons, visibleRatings, myRatings, stripShown, selectedSeason) {
        SeasonRatingsModel.mineOfferedInScope(
            seasons = seasons,
            ratings = visibleRatings,
            myRatings = myRatings,
            seasonNumber = if (stripShown) selectedSeason else null,
        )
    }
    val effective = if (mineOffered) chosenSource else ShareRatingsSource.PUBLIC
    return mineOffered to effective
}

/** One deliberate reveal for reviewing a whole season, instead of a tap per row. */
@Composable
private fun SpoilerRevealSeasonButton(onReveal: () -> Unit) {
    TextButton(
        onClick = onReveal,
        modifier = Modifier.padding(horizontal = TvSpacing.md),
    ) {
        Icon(imageVector = Icons.Filled.Visibility, contentDescription = null)
        Text(
            text = stringResource(R.string.details_spoiler_reveal_season),
            modifier = Modifier.padding(start = TvSpacing.xxs),
        )
    }
}

/** The episodes tab: the season progress card (when loaded), the reveal affordance, the list. */
@Composable
private fun SeasonEpisodesTab(
    selectedSeason: Int?,
    seasons: List<SeasonSummary>,
    onSelectSeason: (Int) -> Unit,
    onJumpToEpisode: (Int) -> Unit,
    episodes: List<EpisodeItem>,
    seasonProgress: SeasonProgress?,
    visibleRatings: Map<Int, Map<Int, RatingValue>>,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    focusEpisode: Int?,
    onClearFocus: () -> Unit,
    onMarkSeasonToday: (Int) -> Unit,
    onMarkSeason: (Int, Long) -> Unit,
    onUnmarkSeason: (Int) -> Unit,
    onToggleWatch: (EpisodeItem) -> Unit,
    onWatchUntil: (EpisodeItem) -> Unit,
    onEpisodeWatchDate: (EpisodeItem, Long) -> Unit,
    onEditRating: (EpisodeItem) -> Unit,
    onShareRating: (EpisodeItem) -> Unit,
    spoilerProtection: Boolean,
    spoilerVisualProtection: Boolean,
    revealedEpisodes: Set<Pair<Int, Int>>,
    onRevealEpisode: (Int, Int) -> Unit,
    onRevealSeason: (Int) -> Unit,
) {
    // Computed once by the ViewModel for the season on screen; the composable reads it.
    val progress = seasonProgress
    if (selectedSeason != null && episodes.isNotEmpty() && progress != null) {
        SeasonProgressCard(
            seasonNumber = selectedSeason,
            progress = progress,
            onMarkToday = { onMarkSeasonToday(selectedSeason) },
            onPickDate = { date -> onMarkSeason(selectedSeason, date) },
            onUnmarkSeason = { onUnmarkSeason(selectedSeason) },
        )
    }
    if (spoilerVisualProtection) {
        SpoilerRevealSeasonButton(onReveal = { selectedSeason?.let(onRevealSeason) })
    }
    SeasonEpisodeList(
        seasons = seasons,
        onSelectSeason = onSelectSeason,
        onJumpToEpisode = onJumpToEpisode,
        episodes = episodes,
        ratings = selectedSeason?.let { visibleRatings[it] }.orEmpty(),
        episodeStates = episodeStates,
        focusEpisode = focusEpisode,
        onClearFocus = onClearFocus,
        onToggleWatch = onToggleWatch,
        onWatchUntil = onWatchUntil,
        onEpisodeWatchDate = onEpisodeWatchDate,
        onEditRating = onEditRating,
        onShareRating = onShareRating,
        spoilerProtection = spoilerProtection,
        spoilerVisualProtection = spoilerVisualProtection,
        revealedEpisodes = revealedEpisodes,
        onRevealEpisode = onRevealEpisode,
    )
}

@Composable
private fun SeasonViewTabs(tab: SeasonTab, onTab: (SeasonTab) -> Unit, modifier: Modifier = Modifier) {
    val tabs = listOf(
        SeasonTab.Episodes to R.string.details_season_tab_episodes,
        SeasonTab.Ratings to R.string.details_season_tab_ratings,
        SeasonTab.Info to R.string.details_season_tab_info,
    )
    TvSegmentedControl(
        labels = tabs.map { (_, labelRes) -> stringResource(labelRes) },
        selectedIndex = tabs.indexOfFirst { (value, _) -> value == tab },
        onSelect = { index -> onTab(tabs[index].first) },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
    )
}

/** One season's strip, or the whole-series matrix — both already built by [SeasonRatingsModel]. */
@Composable
private fun SeasonRatingsView(
    ratingsAll: Boolean,
    selectedSeason: Int?,
    summary: SeasonSummary?,
    matrix: MatrixModel?,
    strip: SeasonStripModel?,
    ratingsUnavailable: Boolean,
    mineOffered: Boolean,
    mineSelected: Boolean,
    onToggleMine: () -> Unit,
    source: ShareRatingsSource,
    onShare: (ShareRatingsSource, Int?) -> Unit,
    onOpenEpisode: (Int) -> Unit,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
) {
    if (ratingsUnavailable && !ratingsAll) {
        // The store's numbering and TMDB's disagree here: a score drawn on a row would describe
        // another episode. Say so instead of showing a plausible but wrong number.
        Text(
            text = stringResource(R.string.details_season_ratings_unavailable),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.sm),
        )
        return
    }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs, Alignment.End),
        ) {
            if (mineOffered) {
                MineRatingsChip(selected = mineSelected, onClick = onToggleMine)
            }
            IconButton(
                onClick = {
                    onShare(source, if (ratingsAll) null else selectedSeason)
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.Share,
                    contentDescription = stringResource(R.string.details_share_season_ratings),
                )
            }
        }
        if (!ratingsAll && selectedSeason != null && summary != null) {
            strip?.let { model -> SeasonRatingsStrip(model = model, onOpenEpisode = onOpenEpisode) }
        } else {
            matrix?.let { model ->
                RatingsMatrixBlock(
                    model = model,
                    onSeasonClick = onSeasonClick,
                    onEpisodeClick = onEpisodeClick,
                )
            }
        }
    }
}

/**
 * The one compact switch into «my ratings»: a single chip on the view's end edge, composed
 * only when [SeasonRatingsModel.mineOfferedInScope] says this scope has both kinds of
 * scores. Tapping again returns to the public scores; nothing else on screen changes.
 */
@Composable
private fun MineRatingsChip(selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text = stringResource(R.string.details_season_ratings_mine)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
    )
}

/** The season's full ratings matrix, colour-coded per episode. */
@Composable
private fun RatingsMatrixBlock(
    model: MatrixModel,
    onSeasonClick: (Int) -> Unit,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        RatingsMatrix(
            model = model,
            onSeasonClick = onSeasonClick,
            onEpisodeClick = onEpisodeClick,
        )
    }
}

/**
 * The grid's strings, resolved once. [android.content.Context] is read here — the model and its
 * builder never see it, so `strings.xml` stays the only source and the builder stays JVM-testable.
 */
private fun ratingsLabels(context: Context) = RatingsLabels(
    episodeCode = { context.getString(R.string.details_episode_code, it) },
    seasonCode = { context.getString(R.string.details_season_code, it) },
    seasonLabel = { number, _ ->
        context.getString(R.string.details_season_label, number.toString())
    },
    seasonWithAverage = { label, average ->
        context.getString(R.string.details_season_with_average, label, average)
    },
    unratedShort = context.getString(R.string.details_ratings_unrated_short),
    mineSuffix = context.getString(R.string.details_ratings_cell_separator) +
        context.getString(R.string.details_ratings_cell_yours),
    cellDescription = { season, episode, score, rated ->
        context.getString(
            if (rated) {
                R.string.details_ratings_matrix_cell
            } else {
                R.string.details_ratings_matrix_cell_unrated
            },
            season,
            episode,
            score,
        )
    },
    cellDescriptionMineUnrated = { season, episode ->
        context.getString(
            R.string.details_ratings_matrix_cell_unrated_mine,
            season,
            episode,
        )
    },
    noSeasonRatings = context.getString(R.string.details_no_season_ratings),
)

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
                        // Generated from the season number in the app's language, never the
                        // localized TMDB name: that name can carry Arabic-Indic digits and break
                        // the Western-digits rule (TERMS R5) next to the rest of the screen.
                        text = if (summary.seasonNumber == 0) {
                            stringResource(R.string.details_season_specials)
                        } else {
                            stringResource(
                                R.string.details_season_label,
                                summary.seasonNumber.toString(),
                            )
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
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
    spoilerProtection: Boolean = false,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>> = emptyMap(),
    episodes: List<EpisodeItem> = emptyList(),
) {
    // The season's own summary and community average are spoilers until the season is finished;
    // before that the overview slot shows the last episode actually watched in this season (or a
    // neutral line), and the average stays hidden. My own average is personal data and remains.
    val seasonComplete = summary != null &&
        SpoilerInsights.isSeasonComplete(summary, episodeStates, season?.numbers.orEmpty())
    val protectedOverview = spoilerProtection && !seasonComplete
    val overview = seasonOverviewText(
        summary = summary,
        season = season,
        protectedOverview = protectedOverview,
        episodeStates = episodeStates,
        episodes = episodes,
        neutralOverview = stringResource(R.string.details_spoiler_season_overview_neutral),
    )
    val average = seasonCommunityAverage(ratings, hidden = protectedOverview)
    val myAverage = myRatings.values.filterNotNull().takeIf { it.isNotEmpty() }?.average()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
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
        SeasonInfoFacts(
            summary = summary,
            average = average,
            myAverage = myAverage,
        )
    }
}

/** The season facts under the overview: air date and count always, averages as resolved above. */
@Composable
private fun SeasonInfoFacts(
    summary: SeasonSummary?,
    average: Double?,
    myAverage: Double?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
        summary?.airDate?.takeIf { it.isNotBlank() }?.let { date ->
            Text(
                text = stringResource(R.string.details_season_air_date, rememberIsoDate(date) ?: date),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        summary?.effectiveNumbers?.size?.takeIf { it > 0 }?.let { count ->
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

/**
 * The overview the Info tab may show: the season's own while unprotected or finished, else the
 * last episode watched in this season, else the neutral line resolved by the caller.
 */
private fun seasonOverviewText(
    summary: SeasonSummary?,
    season: SeasonDetails?,
    protectedOverview: Boolean,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    episodes: List<EpisodeItem>,
    neutralOverview: String,
): String? {
    if (!protectedOverview) return season?.overview ?: summary?.overview
    val seasonStates = episodeStates[summary?.seasonNumber].orEmpty()
    return episodes
        .filter { seasonStates[it.episodeNumber]?.isWatched == true }
        .maxByOrNull { it.episodeNumber }
        ?.overview
        ?.takeIf { it.isNotBlank() }
        ?: neutralOverview
}

/** The community season average, or null while spoiler protection hides it. */
private fun seasonCommunityAverage(
    ratings: Map<Int, RatingValue?>,
    hidden: Boolean,
): Double? {
    if (hidden) return null
    return ratings.values.mapNotNull { it?.value }.takeIf { it.isNotEmpty() }?.average()
}

@Composable
private fun SeasonEpisodeList(
    seasons: List<SeasonSummary>,
    onSelectSeason: (Int) -> Unit,
    onJumpToEpisode: (Int) -> Unit,
    episodes: List<EpisodeItem>,
    ratings: Map<Int, RatingValue>,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    focusEpisode: Int?,
    onClearFocus: () -> Unit,
    onToggleWatch: (EpisodeItem) -> Unit,
    onWatchUntil: (EpisodeItem) -> Unit,
    onEpisodeWatchDate: (EpisodeItem, Long) -> Unit,
    onEditRating: (EpisodeItem) -> Unit,
    onShareRating: (EpisodeItem) -> Unit,
    spoilerProtection: Boolean,
    spoilerVisualProtection: Boolean,
    revealedEpisodes: Set<Pair<Int, Int>>,
    onRevealEpisode: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val requesters = remember(episodes) {
        episodes.associate { episode -> episode.episodeNumber to BringIntoViewRequester() }
    }
    // ANIME_SUPPORT Card 6 (authorized fallback window): a 197-episode season composes its
    // rows in windows instead of all at once inside this single lazy item; «show more» and
    // jump-by-number expand the window, and the focus dive expands it to reach its target.
    // Nothing is capped away — every row is reachable, just not composed before it is asked for.
    var visibleCount by remember(episodes) {
        mutableIntStateOf(minOf(episodes.size, EPISODE_WINDOW_SIZE))
    }
    LaunchedEffect(focusEpisode, episodes) {
        val target = focusEpisode ?: return@LaunchedEffect
        val index = episodes.indexOfFirst { it.episodeNumber == target }
        if (index >= visibleCount) visibleCount = index + 1
    }
    val density = LocalDensity.current
    // The eye's promise differs by scope: the full scope also hides the score, the visual-only
    // scope leaves it visible, so its label must not promise a hidden score.
    val revealLabel = stringResource(
        if (spoilerProtection) {
            R.string.details_spoiler_reveal_episode
        } else {
            R.string.details_spoiler_reveal_episode_visual
        },
    )
    EpisodeFocusEffect(
        focusEpisode = focusEpisode,
        episodes = episodes.take(visibleCount),
        requesters = requesters,
        density = density,
        onClearFocus = onClearFocus,
    )
    SeasonEpisodeColumn(
        seasons = seasons,
        episodes = episodes,
        ratings = ratings,
        episodeStates = episodeStates,
        requesters = requesters,
        focusEpisode = focusEpisode,
        revealLabel = revealLabel,
        spoilerProtection = spoilerProtection,
        spoilerVisualProtection = spoilerVisualProtection,
        revealedEpisodes = revealedEpisodes,
        visibleCount = visibleCount,
        onSelectSeason = onSelectSeason,
        onJumpToEpisode = onJumpToEpisode,
        onRevealEpisode = onRevealEpisode,
        onToggleWatch = onToggleWatch,
        onWatchUntil = onWatchUntil,
        onEpisodeWatchDate = onEpisodeWatchDate,
        onEditRating = onEditRating,
        onShareRating = onShareRating,
        onShowMore = {
            visibleCount = minOf(episodes.size, visibleCount + EPISODE_WINDOW_SIZE)
        },
        modifier = modifier,
    )
}

@Composable
private fun SeasonEpisodeColumn(
    seasons: List<SeasonSummary>,
    episodes: List<EpisodeItem>,
    ratings: Map<Int, RatingValue>,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    requesters: Map<Int, BringIntoViewRequester>,
    focusEpisode: Int?,
    revealLabel: String,
    spoilerProtection: Boolean,
    spoilerVisualProtection: Boolean,
    revealedEpisodes: Set<Pair<Int, Int>>,
    visibleCount: Int,
    onSelectSeason: (Int) -> Unit,
    onJumpToEpisode: (Int) -> Unit,
    onRevealEpisode: (Int, Int) -> Unit,
    onToggleWatch: (EpisodeItem) -> Unit,
    onWatchUntil: (EpisodeItem) -> Unit,
    onEpisodeWatchDate: (EpisodeItem, Long) -> Unit,
    onEditRating: (EpisodeItem) -> Unit,
    onShareRating: (EpisodeItem) -> Unit,
    onShowMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (episodes.size > EPISODE_WINDOW_SIZE) {
            EpisodeJumpRow(
                seasons = seasons,
                episodes = episodes,
                onSelectSeason = onSelectSeason,
                onJumpToEpisode = onJumpToEpisode,
            )
        }
        episodes.take(visibleCount).forEachIndexed { index, episode ->
            SeasonEpisodeRowItem(
                episode = episode,
                seasons = seasons,
                ratings = ratings,
                episodeStates = episodeStates,
                requester = requesters[episode.episodeNumber],
                focusEpisode = focusEpisode,
                revealLabel = revealLabel,
                spoilerProtection = spoilerProtection,
                spoilerVisualProtection = spoilerVisualProtection,
                revealedEpisodes = revealedEpisodes,
                showDivider = index > 0,
                onRevealEpisode = onRevealEpisode,
                onToggleWatch = onToggleWatch,
                onWatchUntil = onWatchUntil,
                onEpisodeWatchDate = onEpisodeWatchDate,
                onEditRating = onEditRating,
                onShareRating = onShareRating,
            )
        }
        if (visibleCount < episodes.size) {
            EpisodeShowMoreButton(
                remaining = episodes.size - visibleCount,
                onClick = {
                    onShowMore()
                },
            )
        }
    }
}

@Composable
private fun SeasonEpisodeRowItem(
    episode: EpisodeItem,
    seasons: List<SeasonSummary>,
    ratings: Map<Int, RatingValue>,
    episodeStates: Map<Int, Map<Int, EpisodeWatchState>>,
    requester: BringIntoViewRequester?,
    focusEpisode: Int?,
    revealLabel: String,
    spoilerProtection: Boolean,
    spoilerVisualProtection: Boolean,
    revealedEpisodes: Set<Pair<Int, Int>>,
    showDivider: Boolean,
    onRevealEpisode: (Int, Int) -> Unit,
    onToggleWatch: (EpisodeItem) -> Unit,
    onWatchUntil: (EpisodeItem) -> Unit,
    onEpisodeWatchDate: (EpisodeItem, Long) -> Unit,
    onEditRating: (EpisodeItem) -> Unit,
    onShareRating: (EpisodeItem) -> Unit,
) {
    Column {
        val state = episodeStates[episode.seasonNumber]?.get(episode.episodeNumber)
        // The one rich/restricted decision: watched or deliberately revealed this visit.
        // Two scopes read it: the full scope gates the IMDb score, the visual scope (the
        // only one active while the next episode is unaired) gates the still and overview.
        val episodeRich = SpoilerInsights.isEpisodeRich(
            episode = episode,
            states = episodeStates[episode.seasonNumber].orEmpty(),
            revealed = revealedEpisodes,
        )
        val rich = !spoilerProtection || episodeRich
        val visualRich = !spoilerVisualProtection || episodeRich
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = TvSpacing.md),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
            )
        }
        EpisodeRow(
            episode = episode,
            absoluteNumber = absoluteEpisodeNumber(
                seasons,
                episode.seasonNumber,
                episode.episodeNumber,
            ),
            watched = state?.isWatched == true,
            watchedAt = state?.watchedAt,
            rating = state?.userRating,
            // The row's score obeys the full scope; its still and overview the visual one.
            communityRating = if (rich) ratings[episode.episodeNumber] else null,
            rich = visualRich,
            revealLabel = revealLabel,
            onReveal = { onRevealEpisode(episode.seasonNumber, episode.episodeNumber) },
            highlighted = episode.episodeNumber == focusEpisode,
            onToggleWatch = { onToggleWatch(episode) },
            onWatchUntil = { onWatchUntil(episode) },
            onWatchDate = { date -> onEpisodeWatchDate(episode, date) },
            onEditRating = { onEditRating(episode) },
            onShareRating = { onShareRating(episode) },
            modifier = if (requester != null) {
                Modifier.bringIntoViewRequester(requester)
            } else {
                Modifier
            },
        )
    }
}

@Composable
private fun EpisodeShowMoreButton(
    remaining: Int,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md),
    ) {
        Text(
            text = stringResource(
                R.string.details_episodes_show_more,
                remaining.toString(),
            ),
        )
    }
}

/** The jump-by-number field for long seasons (Card 6): local number first, then absolute. */
@Composable
private fun EpisodeJumpRow(
    seasons: List<SeasonSummary>,
    episodes: List<EpisodeItem>,
    onSelectSeason: (Int) -> Unit,
    onJumpToEpisode: (Int) -> Unit,
) {
    var jumpText by remember(episodes) { mutableStateOf("") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        OutlinedTextField(
            value = jumpText,
            onValueChange = { jumpText = it.filter(Char::isDigit) },
            modifier = Modifier.weight(1f),
            singleLine = true,
            placeholder = { Text(text = stringResource(R.string.details_episode_jump_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        TextButton(
            onClick = {
                val target = jumpText.toIntOrNull()
                jumpText = ""
                if (target != null) {
                    jumpToEpisode(
                        target = target,
                        seasons = seasons,
                        episodes = episodes,
                        onSelectSeason = onSelectSeason,
                        onJumpToEpisode = onJumpToEpisode,
                    )
                }
            },
        ) {
            Text(text = stringResource(R.string.details_episode_jump))
        }
    }
}

/**
 * Jump-by-number (Card 6): a local episode number in the open season wins; otherwise the
 * number is read as absolute and lands on its season (switching to it) and episode.
 */
private fun jumpToEpisode(
    target: Int,
    seasons: List<SeasonSummary>,
    episodes: List<EpisodeItem>,
    onSelectSeason: (Int) -> Unit,
    onJumpToEpisode: (Int) -> Unit,
) {
    if (episodes.any { it.episodeNumber == target }) {
        onJumpToEpisode(target)
        return
    }
    val landed = seasonEpisodeForAbsolute(seasons, target) ?: return
    if (landed.first != episodes.firstOrNull()?.seasonNumber) {
        onSelectSeason(landed.first)
    }
    onJumpToEpisode(landed.second)
}

/** Dives the list to the focused episode once, then clears the focus after the highlight. */
@Composable
private fun EpisodeFocusEffect(
    focusEpisode: Int?,
    episodes: List<EpisodeItem>,
    requesters: Map<Int, BringIntoViewRequester>,
    density: androidx.compose.ui.unit.Density,
    onClearFocus: () -> Unit,
) {
    val cleared by rememberUpdatedState(onClearFocus)
    LaunchedEffect(focusEpisode, episodes) {
        val target = focusEpisode ?: return@LaunchedEffect
        val requester = requesters[target] ?: return@LaunchedEffect
        // Ask for room below the row too, so the dived-into episode lands around the middle of
        // the screen instead of hugging its bottom edge.
        val below = with(density) { DIVE_BELOW_PADDING.toPx() }
        requester.bringIntoView(rect = Rect(0f, 0f, 1f, below))
        delay(FOCUS_HIGHLIGHT_MS)
        cleared()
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
    onShareRating: (() -> Unit)? = null,
    rich: Boolean = true,
    revealLabel: String = "",
    onReveal: () -> Unit = {},
    absoluteNumber: Int? = null,
) {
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
            .padding(horizontal = TvSpacing.md, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        EpisodeHeader(
            episode = episode,
            absoluteNumber = absoluteNumber,
            watched = watched,
            watchedAt = watchedAt,
            rating = rating,
            communityRating = communityRating,
            rich = rich,
            revealLabel = revealLabel,
            onReveal = onReveal,
            onToggleWatch = onToggleWatch,
            onWatchUntil = onWatchUntil,
            onWatchDate = onWatchDate,
            onEditRating = onEditRating,
            onShareRating = onShareRating,
        )
        // Restricted rows do not compose the overview at all — absence, not transparency — so no
        // text, semantics or TalkBack pass can leak a synopsis the user chose not to see.
        if (rich) {
            episode.overview?.let { overview ->
                ExpandableText(
                    text = overview,
                    style = MaterialTheme.typography.bodySmall,
                    collapsedLines = EPISODE_OVERVIEW_LINES,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    toggleStyle = MaterialTheme.typography.labelMedium,
                    // Indented to the row's text column: full-bleed text under the still read as a
                    // paragraph of the next episode instead of this row's own synopsis.
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = STILL_WIDTH + TvSpacing.sm, top = 2.dp),
                )
            }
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
    onShareRating: (() -> Unit)? = null,
    rich: Boolean = true,
    revealLabel: String = "",
    onReveal: () -> Unit = {},
    absoluteNumber: Int? = null,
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
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
        // A restricted row composes no still slot at all: no image request is ever issued for an
        // unwatched still, and the title column takes the freed width instead of reserving an
        // empty box that would cut long episode titles mid-line.
        if (rich) {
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
        }
        EpisodeInfo(
            episode = episode,
            absoluteNumber = absoluteNumber,
            rating = rating,
            communityRating = communityRating,
            onEditRating = onEditRating,
            modifier = Modifier.weight(1f),
        )
        if (!rich) {
            // The deliberate reveal: one tap makes this row rich for the rest of the visit only.
            IconButton(onClick = onReveal) {
                Icon(
                    imageVector = Icons.Filled.Visibility,
                    contentDescription = revealLabel.ifBlank {
                        stringResource(R.string.details_spoiler_reveal_episode)
                    },
                )
            }
        }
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
                if (rating != null && onShareRating != null) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(
                                    R.string.details_share_episode_rating_action,
                                ),
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onShareRating()
                        },
                    )
                }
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
    absoluteNumber: Int? = null,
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
                absoluteNumber
                    ?.takeUnless { it == episode.episodeNumber }
                    ?.let { " · #$it" }
                    .orEmpty() +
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
            // Two lines: «تاريخ · مدة · IMDb 8.9» clipped to «I…» on a single line, and the score
            // was the part that fell off.
            maxLines = 2,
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
            .offset(y = -RATING_LINE_OPTICAL_INSET)
            .heightIn(min = RATING_LINE_MIN_HEIGHT)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onEditRating),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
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
                    RatingFormat.oneDecimal(rating),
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
    community?.let { add("IMDb " + RatingFormat.oneDecimal(it.value)) }
}.joinToString(" · ")

private const val SEPARATOR = " · "

/** A hairline between episode rows: the rows own no other separator. */
private const val DIVIDER_ALPHA = 0.6f

private val STILL_WIDTH = 104.dp

/** Rows composed per window in a long season (Card 6 fallback window). */
private const val EPISODE_WINDOW_SIZE = 80
private const val MINUTES_PER_HOUR = 60

/** 48dp touch target; a 4dp optical inset keeps the dense 40dp row slot unchanged. */
private val RATING_LINE_MIN_HEIGHT = 48.dp
private val RATING_LINE_OPTICAL_INSET = 4.dp

private val RATING_ICON_SIZE = 14.dp

/** Lines of episode summary shown before the "show more" toggle appears. */
private const val EPISODE_OVERVIEW_LINES = 3
private const val SEASON_OVERVIEW_LINES = 6

/** How long the dived-into episode keeps its highlight before the list settles back. */
private const val FOCUS_HIGHLIGHT_MS = 2_000L

/** Extra room the dive asks below the target row, so it lands mid-screen. */
private val DIVE_BELOW_PADDING = 320.dp

/** The failed-season row: says so plainly and offers the retry that asks the store again. */
@Composable
private fun SeasonErrorRow(
    failed: Boolean,
    hasSeason: Boolean,
    loading: Boolean,
    onRetrySeason: () -> Unit,
) {
    if (!failed || hasSeason || loading) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.details_season_load_failed),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = onRetrySeason) {
            Text(text = stringResource(R.string.details_poster_choices_retry))
        }
    }
}
