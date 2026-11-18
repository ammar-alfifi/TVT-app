package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.MediaSummary

/** The last membership change, surfaced inline so a tap is never silent. */
sealed interface AddToListFeedback {
    data class Added(val listName: String) : AddToListFeedback

    data class Removed(val listName: String) : AddToListFeedback

    /**
     * A membership write Room rejected; the sheet says so instead of showing a confirmation that
     * never reached storage.
     */
    data object WriteFailed : AddToListFeedback
}

/** State of the "add to list" sheet for the currently targeted title. */
data class AddToListUiState(
    val target: MediaSummary? = null,
    val lists: List<CustomList> = emptyList(),
    val memberListIds: Set<Long> = emptySet(),
    val newListName: String = "",
    /** True until the first list emission arrives; the sheet shows a loader instead of "no lists". */
    val loading: Boolean = true,
    val feedback: AddToListFeedback? = null,
) {
    /** The create action stays disabled for a blank name instead of failing silently on tap. */
    val canCreate: Boolean get() = newListName.isNotBlank()
}
