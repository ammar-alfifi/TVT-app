package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot

/** One addable option (search hit or pasted key). */
data class AddItemOption(
    val ref: ListItemRef,
    val snapshot: ListItemSnapshot,
    val alreadyAdded: Boolean = false,
)

/** State of the "add items" sheet (MODIFICATIONS §2.4). */
data class AddItemsUiState(
    val listId: Long = 0L,
    val query: String = "",
    val paste: String = "",
    val loading: Boolean = false,
    val options: List<AddItemOption> = emptyList(),
    val selected: Set<String> = emptySet(),
    val error: Boolean = false,
    /** The search itself failed (offline, timeout) — not «no results», which is a valid answer. */
    val searchFailed: Boolean = false,
) {
    val canConfirm: Boolean get() = selected.isNotEmpty()

    val selectableCount: Int get() = options.count { !it.alreadyAdded }

    val allSelected: Boolean
        get() = options.filterNot { it.alreadyAdded }.all { it.ref.itemKey in selected }
}
