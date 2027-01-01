package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.formatIsoDate
import com.alfifi.tvtracker.core.ui.component.ListItemImage
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.AddEpisodesUiState
import com.alfifi.tvtracker.feature.library.EpisodeOption
import com.alfifi.tvtracker.feature.library.EpisodePickerStep
import com.alfifi.tvtracker.feature.library.EpisodeSeasonOption
import com.alfifi.tvtracker.feature.library.EpisodeShowOption
import com.alfifi.tvtracker.feature.library.R
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * The «حلقات ومواسم» section of the add sheet.
 *
 * It replaces the old per-item «توسيع» menu action. The flow is deliberately one screen at a time
 * with a labelled back button — shows, then seasons, then episodes — so the user can always see
 * where they are and step back, and a whole season can be added in one tap without opening it.
 */
@Composable
internal fun AddEpisodesSection(
    state: AddEpisodesUiState,
    onQueryChange: (String) -> Unit,
    onRetrySearch: () -> Unit,
    onPickShow: (EpisodeShowOption) -> Unit,
    onPickSeason: (EpisodeSeasonOption) -> Unit,
    onAddSeason: (Int) -> Unit,
    onToggleEpisode: (Int) -> Unit,
    onSelectAll: () -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        state.message?.let { message ->
            val dismiss = rememberUpdatedState(onDismissMessage)
            LaunchedEffect(message) {
                delay(MESSAGE_VISIBLE_MS)
                dismiss.value()
            }
            MessageBanner(text = message, failed = state.messageFailed)
        }
        when (state.step) {
            EpisodePickerStep.SHOWS -> ShowPickerStep(
                state = state,
                onQueryChange = onQueryChange,
                onRetrySearch = onRetrySearch,
                onPickShow = onPickShow,
            )

            EpisodePickerStep.SEASONS -> SeasonPickerStep(
                state = state,
                onBack = onBack,
                onPickSeason = onPickSeason,
                onAddSeason = onAddSeason,
                onRetry = onRetry,
            )

            EpisodePickerStep.EPISODES -> EpisodePickerStep(
                state = state,
                onBack = onBack,
                onToggleEpisode = onToggleEpisode,
                onSelectAll = onSelectAll,
                onRetry = onRetry,
            )
        }
    }
}

@Composable
private fun ShowPickerStep(
    state: AddEpisodesUiState,
    onQueryChange: (String) -> Unit,
    onRetrySearch: () -> Unit,
    onPickShow: (EpisodeShowOption) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            label = { Text(text = stringResource(R.string.library_episodes_search_show)) },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = ImeAction.Search,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs),
        )
        if (state.searching) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvSpacing.md),
            )
        }
        val query = state.query.trim()
        val showsInList = state.inListShows.takeIf { query.isEmpty() }.orEmpty()
        when {
            query.length < MIN_SEARCH && showsInList.isEmpty() -> HintText(
                title = stringResource(R.string.library_episodes_idle_title),
                description = stringResource(R.string.library_episodes_idle_desc),
            )

            query.length >= MIN_SEARCH && state.searchFailed && !state.searching -> SearchFailedRow(
                title = stringResource(R.string.library_add_items_search_failed),
                description = stringResource(R.string.library_add_items_search_failed_desc),
                onRetry = onRetrySearch,
            )

            query.length >= MIN_SEARCH && state.results.isEmpty() && !state.searching -> HintText(
                title = stringResource(R.string.library_add_items_empty),
                description = stringResource(R.string.library_episodes_empty_desc),
            )

            else -> LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = LIST_MAX_HEIGHT)) {
                if (showsInList.isNotEmpty()) {
                    item(key = "in-list-label") {
                        SectionLabel(text = stringResource(R.string.library_episodes_shows_title))
                    }
                    items(showsInList, key = { "in-list-${it.mediaId}" }) { show ->
                        ShowRow(show = show, onClick = { onPickShow(show) })
                    }
                    if (state.results.isNotEmpty()) {
                        item(key = "results-label") {
                            SectionLabel(text = stringResource(R.string.library_episodes_search_results))
                        }
                    }
                }
                items(state.results, key = { "result-${it.mediaId}" }) { show ->
                    ShowRow(show = show, onClick = { onPickShow(show) })
                }
            }
        }
    }
}

@Composable
private fun SeasonPickerStep(
    state: AddEpisodesUiState,
    onBack: () -> Unit,
    onPickSeason: (EpisodeSeasonOption) -> Unit,
    onAddSeason: (Int) -> Unit,
    onRetry: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PickerHeader(
            backLabel = stringResource(R.string.library_episodes_back_shows),
            title = state.show?.title.orEmpty(),
            subtitle = pluralStringResource(
                R.plurals.library_seasons_count,
                state.seasons.size,
                state.seasons.size,
            ),
            posterPath = state.show?.posterPath,
            onBack = onBack,
        )
        when {
            state.loading -> PickerListSkeleton()
            state.error -> ErrorRow(onRetry = onRetry)
            state.seasons.isEmpty() -> HintText(
                title = stringResource(R.string.library_episodes_no_seasons),
                description = stringResource(R.string.library_episodes_no_seasons_desc),
            )

            else -> LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = LIST_MAX_HEIGHT)) {
                items(state.seasons, key = { it.number }) { season ->
                    SeasonRow(
                        season = season,
                        onOpen = { onPickSeason(season) },
                        onAdd = { onAddSeason(season.number) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodePickerStep(
    state: AddEpisodesUiState,
    onBack: () -> Unit,
    onToggleEpisode: (Int) -> Unit,
    onSelectAll: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PickerHeader(
            backLabel = stringResource(R.string.library_episodes_back_seasons),
            title = state.season?.title.orEmpty(),
            subtitle = state.show?.title.orEmpty(),
            posterPath = state.season?.posterPath,
            onBack = onBack,
        )
        when {
            state.loading -> PickerListSkeleton()
            state.error -> ErrorRow(onRetry = onRetry)
            state.episodes.isEmpty() -> HintText(
                title = stringResource(R.string.library_episodes_no_episodes),
                description = stringResource(R.string.library_episodes_no_episodes_desc),
            )

            else -> {
                if (state.selectable.isNotEmpty()) {
                    PickerSelectAllRow(
                        checked = state.allSelected,
                        label = stringResource(R.string.library_episodes_select_all),
                        selectedCount = state.selected.size,
                        onToggle = onSelectAll,
                    )
                }
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = LIST_MAX_HEIGHT)) {
                    items(state.episodes, key = { it.number }) { episode ->
                        EpisodeRow(
                            episode = episode,
                            selected = episode.number in state.selected,
                            onToggle = { onToggleEpisode(episode.number) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowRow(show: EpisodeShowOption, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs)
            .heightIn(min = MIN_ROW_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        ListItemImage(
            path = show.posterPath,
            contentDescription = null,
            modifier = Modifier
                .width(POSTER_WIDTH)
                .height(POSTER_HEIGHT)
                .clip(RoundedCornerShape(POSTER_CORNER)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = show.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            show.year?.takeIf { it.isNotBlank() }?.let { year ->
                Text(
                    text = year,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SeasonRow(
    season: EpisodeSeasonOption,
    onOpen: () -> Unit,
    onAdd: () -> Unit,
) {
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs)
                .heightIn(min = MIN_ROW_HEIGHT),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            ListItemImage(
                path = season.posterPath,
                contentDescription = null,
                modifier = Modifier
                    .width(POSTER_WIDTH)
                    .height(POSTER_HEIGHT)
                    .clip(RoundedCornerShape(POSTER_CORNER)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = season.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.library_episodes_count,
                        season.episodeCount,
                        season.episodeCount,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (season.added) {
                Text(
                    text = stringResource(R.string.library_episodes_added_badge),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                TextButton(
                    onClick = onAdd,
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(text = stringResource(R.string.library_episodes_add_season)) }
            }
        }
    }
}

@Composable
private fun EpisodeRow(
    episode: EpisodeOption,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !episode.added, onClick = onToggle)
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xxs)
            .heightIn(min = MIN_ROW_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        ListItemImage(
            path = episode.stillPath,
            contentDescription = null,
            modifier = Modifier
                .width(STILL_WIDTH)
                .height(STILL_HEIGHT)
                .clip(RoundedCornerShape(POSTER_CORNER)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.library_episode_short, episode.number),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = episode.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            episode.airDate?.takeIf { it.isNotBlank() }?.let { airDate ->
                Text(
                    text = rememberPickerAirDate(airDate) ?: airDate,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (episode.added) {
            Text(
                text = stringResource(R.string.library_episodes_added_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Checkbox(checked = selected, onCheckedChange = { onToggle() })
        }
    }
}

/** Same localized date shape as the details screen (`17 أبريل 2011`), Western digits included. */
@Composable
private fun rememberPickerAirDate(raw: String): String? {
    val locale = LocalConfiguration.current.locales.let {
        if (it.size() > 0) it[0] else Locale.getDefault()
    }
    return remember(raw, locale) { formatIsoDate(raw, locale) }
}

private val LIST_MAX_HEIGHT = 360.dp
private val MIN_ROW_HEIGHT = 64.dp
private val POSTER_WIDTH = 44.dp
private val POSTER_HEIGHT = 66.dp
private val STILL_WIDTH = 88.dp
private val STILL_HEIGHT = 50.dp
private val POSTER_CORNER = 6.dp
private const val MESSAGE_VISIBLE_MS = 3200L
private const val MIN_SEARCH = 2
