@file:Suppress("TooManyFunctions") // cohesive set of small filter-sheet sections

package com.alfifi.tvtracker.feature.browse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.BrowseMode
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.SortOption
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.browse.R
import java.util.Calendar
import kotlin.math.roundToInt

/** Filter sheet for the discover tabs: genres, year, sort, minimum votes and watch providers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TvFilterSheet(
    filters: BrowseFilters,
    genres: List<Genre>,
    providers: List<WatchProvider>,
    genresFailed: Boolean,
    providersFailed: Boolean,
    loading: Boolean,
    onRetryMetadata: () -> Unit,
    onDismiss: () -> Unit,
    onApply: (BrowseFilters) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(filters) { mutableStateOf(filters) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Text(
                text = stringResource(R.string.filter_title),
                style = MaterialTheme.typography.titleLarge,
            )
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            ChipOptionsSection(
                titleRes = R.string.filter_genres,
                items = genres,
                selected = { genre -> draft.includedGenres.contains(genre.id) },
                label = { genre -> genreLabel(genre.id, genre.name) },
                failed = genresFailed,
                onRetry = onRetryMetadata,
                onToggle = { genre -> draft = draft.toggleGenre(genre.id) },
            )
            AnimeCountryFilterSection(draft = draft, onDraftChange = { draft = it })
            YearSection(
                year = draft.year,
                onYearSelect = { year -> draft = draft.copy(year = year) },
            )
            SortAndProvidersSections(
                draft = draft,
                onDraftChange = { draft = it },
                providers = providers,
                providersFailed = providersFailed,
                onRetryMetadata = onRetryMetadata,
            )
            SheetActions(
                onReset = { draft = draft.resetForSheet() },
                onApply = { onApply(draft) },
            )
            Spacer(modifier = Modifier.height(TvSpacing.lg))
        }
    }
}

/**
 * Sort, vote floor and providers. The IMDb ranking modes fix the order and read a local
 * seed with no provider data: sort and providers would promise filters nothing can honour,
 * so those two modes offer only the vote floor of the three.
 */
@Composable
private fun SortAndProvidersSections(
    draft: BrowseFilters,
    onDraftChange: (BrowseFilters) -> Unit,
    providers: List<WatchProvider>,
    providersFailed: Boolean,
    onRetryMetadata: () -> Unit,
) {
    val ranking = draft.mode.isImdbRanking()
    if (!ranking) {
        SortSection(
            selected = draft.sort,
            onSortSelect = { sort -> onDraftChange(draft.copy(sort = sort)) },
        )
    }
    MinImdbVotesSection(
        minImdbVotes = draft.minImdbVotes,
        onChange = { votes -> onDraftChange(draft.copy(minImdbVotes = votes)) },
    )
    if (!ranking) {
        ChipOptionsSection(
            titleRes = R.string.filter_providers,
            items = providers,
            selected = { provider -> draft.providerIds.contains(provider.id) },
            label = { provider -> provider.name },
            failed = providersFailed,
            onRetry = onRetryMetadata,
            onToggle = { provider -> onDraftChange(draft.toggleProvider(provider.id)) },
            searchable = true,
            searchText = { provider -> provider.name },
        )
    }
}

/**
 * One chip-row section over [items]: a failed metadata load swaps the row for the retry
 * error, so an empty section never poses as "no options".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipOptionsSection(
    titleRes: Int,
    items: List<T>,
    selected: (T) -> Boolean,
    label: @Composable (T) -> String,
    failed: Boolean,
    onRetry: () -> Unit,
    onToggle: (T) -> Unit,
    modifier: Modifier = Modifier,
    searchable: Boolean = false,
    searchText: (T) -> String = { "" },
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(items, query, searchable) {
        if (searchable && query.isNotBlank()) {
            items.filter { item -> searchText(item).contains(query.trim(), ignoreCase = true) }
        } else {
            items
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(text = stringResource(titleRes))
        if (failed) {
            MetadataError(onRetry = onRetry)
        } else {
            if (searchable && items.size > PROVIDER_SEARCH_THRESHOLD) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(text = stringResource(R.string.filter_provider_search)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (shown.isEmpty()) {
                Text(
                    text = stringResource(R.string.filter_provider_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = TvSpacing.xs),
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    shown.forEach { item ->
                        FilterChip(
                            selected = selected(item),
                            onClick = { onToggle(item) },
                            label = { Text(text = label(item)) },
                        )
                    }
                }
            }
        }
    }
}

private const val PROVIDER_SEARCH_THRESHOLD = 8

/** The country section, present only inside the anime scope. */
@Composable
private fun AnimeCountryFilterSection(
    draft: BrowseFilters,
    onDraftChange: (BrowseFilters) -> Unit,
) {
    if (draft.animeOnly) {
        AnimeCountrySection(
            selected = draft.animeCountry,
            includeDonghua = draft.includeDonghuaInAnime,
            onSelect = { country -> onDraftChange(draft.copy(animeCountry = country)) },
        )
    }
}

/**
 * The anime scope's origin country (moved here from the Explore chips): inside the expanded
 * grid it is one filter among the others. China/Korea appear only with «include donghua».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AnimeCountrySection(
    selected: String?,
    includeDonghua: Boolean,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options: List<Pair<String?, Int>> = buildList {
        add(null to R.string.anime_country_all)
        add("JP" to R.string.anime_country_japan)
        if (includeDonghua) {
            add("CN" to R.string.anime_country_china)
            add("KR" to R.string.anime_country_korea)
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(text = stringResource(R.string.filter_anime_country))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        ) {
            options.forEach { (country, labelRes) ->
                FilterChip(
                    selected = selected == country,
                    onClick = { onSelect(country) },
                    label = { Text(text = stringResource(labelRes), maxLines = 1) },
                )
            }
        }
    }
}

@Composable
private fun YearSection(
    year: Int?,
    onYearSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentYear = remember { Calendar.getInstance().get(Calendar.YEAR) }

    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(text = stringResource(R.string.filter_year))
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(text = year?.toString() ?: stringResource(R.string.filter_all_years))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text(text = stringResource(R.string.filter_all_years)) },
                    onClick = {
                        onYearSelect(null)
                        expanded = false
                    },
                )
                for (value in maxOf(currentYear, year ?: currentYear) downTo MIN_YEAR) {
                    DropdownMenuItem(
                        text = { Text(text = value.toString()) },
                        onClick = {
                            onYearSelect(value)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SortSection(
    selected: SortOption,
    onSortSelect: (SortOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(text = stringResource(R.string.filter_sort_by))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        ) {
            SortOption.entries.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSortSelect(option) },
                    label = { Text(text = stringResource(option.labelRes())) },
                )
            }
        }
    }
}

@Composable
private fun MinImdbVotesSection(
    minImdbVotes: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(text = stringResource(R.string.filter_min_votes, minImdbVotes))
        Slider(
            value = minImdbVotes.toFloat(),
            onValueChange = { value -> onChange(value.roundToInt()) },
            valueRange = MIN_IMDB_VOTES_RANGE,
            steps = MIN_IMDB_VOTES_STEPS,
        )
    }
}

/** A failed metadata section must not look like a section with no options: say so and offer retry. */
@Composable
private fun MetadataError(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.browse_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = MIN_RETRY_HEIGHT),
        ) {
            Text(text = stringResource(R.string.browse_retry))
        }
    }
}

@Composable
private fun SheetActions(
    onReset: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onReset) {
            Text(text = stringResource(R.string.filter_reset))
        }
        Spacer(modifier = Modifier.weight(1f))
        Button(onClick = onApply) {
            Text(text = stringResource(R.string.filter_apply))
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        modifier = modifier.padding(top = TvSpacing.xxs),
    )
}

/** The two modes that list the local IMDb universe in its own fixed order. */
private fun BrowseMode.isImdbRanking(): Boolean =
    this == BrowseMode.IMDB_VOTED || this == BrowseMode.IMDB_RATED

/** Reset keeps kind/mode and the anime scope; the sheet's own fields return to default. */
private fun BrowseFilters.resetForSheet(): BrowseFilters = copy(
    includedGenres = emptySet(),
    excludedGenres = emptySet(),
    animeCountry = null,
    year = null,
    sort = SortOption.POPULARITY,
    minImdbVotes = BrowseFilters.DEFAULT_MIN_IMDB_VOTES,
    providerIds = emptySet(),
)

private fun BrowseFilters.toggleGenre(id: Int): BrowseFilters = copy(
    includedGenres = if (includedGenres.contains(id)) {
        includedGenres - id
    } else {
        includedGenres + id
    },
    // Including animation (16) deliberately does NOT lift the anime isolation: the mediator
    // still drops effective anime locally (ANIME_SUPPORT D2, tested in the mediator suite).
    // Non-Japanese animation included this way remains visible, as decided.
    excludedGenres = if (includedGenres.contains(id)) {
        excludedGenres
    } else {
        excludedGenres - id
    },
)

private fun BrowseFilters.toggleProvider(id: Int): BrowseFilters = copy(
    providerIds = if (providerIds.contains(id)) providerIds - id else providerIds + id,
)

private const val MIN_YEAR = 1950
private val MIN_RETRY_HEIGHT = 48.dp
private val MIN_IMDB_VOTES_RANGE = 0f..2000f
private const val MIN_IMDB_VOTES_STEPS = 39
