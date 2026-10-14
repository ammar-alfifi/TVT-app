package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.MediaSummary

/** State of the "add to list" sheet for the currently targeted title. */
data class AddToListUiState(
    val target: MediaSummary? = null,
    val lists: List<CustomList> = emptyList(),
    val memberListIds: Set<Long> = emptySet(),
    val newListName: String = "",
)
