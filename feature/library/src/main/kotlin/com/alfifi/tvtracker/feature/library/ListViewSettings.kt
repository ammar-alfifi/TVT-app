package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.format.arabicCollator
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListSortMode
import com.alfifi.tvtracker.core.domain.model.ListTypeFilter

/**
 * The saved view of a list: which items it shows and in which order.
 *
 * Both halves are pure functions over the rows the list already holds, so switching the order never
 * issues a query and never changes what the list contains — the user's own order stays in the
 * database and comes back the moment the sort returns to [ListSortMode.MANUAL].
 *
 * This is the app's answer to the "saved view" of the reference apps
 * (docs/LISTS_REFERENCE_PROJECTS.md §4): the fields, the order and the filter belong to the list
 * itself, not to a temporary screen state.
 */
fun List<ListItem>.applyListView(
    sortMode: ListSortMode,
    typeFilter: ListTypeFilter,
): List<ListItem> = filter { typeFilter.matches(it.itemType) }.sortedWith(sortMode.comparator())

/**
 * The comparator behind each [ListSortMode].
 *
 * Titles are compared with an Arabic collator instead of by code point, so letters that only differ
 * by a hamza (`أ` / `ا`) or a diacritic sort as one letter, the way a reader expects. Every order
 * falls back to the item's position, which keeps equal rows (two unrated titles, two works without
 * a year) in the order the user gave them instead of shuffling on every recomposition.
 */
fun ListSortMode.comparator(): Comparator<ListItem> = when (this) {
    ListSortMode.MANUAL -> compareBy { it.position }
    // A smart list is already ordered by its query; this branch only keeps the when exhaustive.
    ListSortMode.RELEVANCE -> compareBy { it.position }
    ListSortMode.NAME -> listTitleComparator()
    ListSortMode.ADDED -> compareByDescending<ListItem> { it.addedAt }.thenBy { it.position }
    ListSortMode.RATING -> compareByDescending<ListItem> { it.personalRating ?: 0.0 }
        .thenBy { it.position }
    ListSortMode.PUBLIC_RATING -> compareByDescending<ListItem> { it.meta?.rating ?: 0.0 }
        .thenBy { it.position }

    ListSortMode.YEAR -> compareByDescending<ListItem> { it.meta?.year ?: 0 }.thenBy { it.position }
}

private fun listTitleComparator(): Comparator<ListItem> =
    Comparator { left, right -> arabicCollator.compare(left.title, right.title) }
