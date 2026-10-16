package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot

/** One addable option (search hit, expansion child or pasted key). */
data class AddItemOption(
    val ref: ListItemRef,
    val snapshot: ListItemSnapshot,
    val alreadyAdded: Boolean = false,
)

/** Which flow the sheet is currently showing. */
enum class AddItemsMode { SEARCH, EXPAND }

/** State of the "add items" / "expand" sheet (MODIFICATIONS §2.4). */
data class AddItemsUiState(
    val listId: Long = 0L,
    val mode: AddItemsMode = AddItemsMode.SEARCH,
    val query: String = "",
    val paste: String = "",
    val loading: Boolean = false,
    val options: List<AddItemOption> = emptyList(),
    val selected: Set<String> = emptySet(),
    val expandTitle: String? = null,
    val afterKey: String? = null,
    val error: Boolean = false,
) {
    val canConfirm: Boolean get() = selected.isNotEmpty()

    val selectableCount: Int get() = options.count { !it.alreadyAdded }

    val allSelected: Boolean
        get() = options.filterNot { it.alreadyAdded }.all { it.ref.itemKey in selected }
}
