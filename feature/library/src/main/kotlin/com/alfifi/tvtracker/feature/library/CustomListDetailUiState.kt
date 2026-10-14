package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryItem

/** State of one custom list screen: its metadata, its ordered items and the pending export. */
data class CustomListDetailUiState(
    val listId: Long = 0L,
    val loading: Boolean = true,
    val list: CustomList? = null,
    val items: List<LibraryItem> = emptyList(),
    val export: CustomListExport? = null,
)
