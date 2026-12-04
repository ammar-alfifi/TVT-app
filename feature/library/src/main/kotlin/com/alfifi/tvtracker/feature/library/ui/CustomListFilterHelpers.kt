package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.format.formatShortDate
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter
import com.alfifi.tvtracker.feature.library.R

/** Case- and diacritic-insensitive search over the fields a row actually shows. */
internal fun List<ListItem>.filterByQuery(query: String): List<ListItem> {
    val needle = query.trim().foldForSearch()
    if (needle.isEmpty()) return this
    return filter { item ->
        item.title.foldForSearch().contains(needle) ||
            item.subtitle?.foldForSearch()?.contains(needle) == true ||
            item.workTitle?.foldForSearch()?.contains(needle) == true
    }
}

/** The kinds the list actually holds, plus «الكل». */
internal fun availableFilters(items: List<ListItem>): List<ListTypeFilter> {
    val present = items.map { it.itemType.toFilter() }.toSet()
    return ListTypeFilter.entries.filter { it == ListTypeFilter.ALL || it in present }
}

internal fun ListItemType.toFilter(): ListTypeFilter = when (this) {
    ListItemType.MOVIE -> ListTypeFilter.MOVIE
    ListItemType.TV -> ListTypeFilter.TV
    ListItemType.SEASON -> ListTypeFilter.SEASON
    ListItemType.EPISODE -> ListTypeFilter.EPISODE
    ListItemType.PERSON -> ListTypeFilter.PERSON
    ListItemType.CHARACTER -> ListTypeFilter.CHARACTER
}

/** The kinds of the list in words, for the badge under its name. */
@Composable
internal fun kindLabels(items: List<ListItem>): List<String> =
    items.map { it.itemType }.distinct().map { it.kindLabel() }

@Composable
internal fun ListItemType.kindLabel(): String = when (this) {
    ListItemType.MOVIE -> stringResource(R.string.library_list_type_movie)
    ListItemType.TV -> stringResource(R.string.library_list_type_tv)
    ListItemType.SEASON -> stringResource(R.string.library_list_type_season)
    ListItemType.EPISODE -> stringResource(R.string.library_list_type_episode)
    ListItemType.PERSON -> stringResource(R.string.library_list_type_person)
    ListItemType.CHARACTER -> stringResource(R.string.library_list_type_character)
}

internal fun ListTypeFilter.labelRes(): Int = when (this) {
    ListTypeFilter.ALL -> R.string.library_list_type_all
    ListTypeFilter.MOVIE -> R.string.library_list_type_movie
    ListTypeFilter.TV -> R.string.library_list_type_tv
    ListTypeFilter.SEASON -> R.string.library_list_type_season
    ListTypeFilter.EPISODE -> R.string.library_list_type_episode
    ListTypeFilter.PERSON -> R.string.library_list_type_person
    ListTypeFilter.CHARACTER -> R.string.library_list_type_character
}

internal fun ListSortMode.labelRes(): Int = when (this) {
    ListSortMode.MANUAL -> R.string.library_list_sort_manual
    ListSortMode.RELEVANCE -> R.string.library_list_sort_relevance
    ListSortMode.NAME -> R.string.library_list_sort_name
    ListSortMode.ADDED -> R.string.library_list_sort_added
    ListSortMode.RATING -> R.string.library_list_sort_rating
    ListSortMode.YEAR -> R.string.library_list_sort_year
}

/** `dd/MM/yyyy` through the app's one date formatter. */
internal fun formatDate(timestamp: Long): String? = formatShortDate(timestamp)
