package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ListField

/** Form state of the custom-list editor (`listId == null` means "create"). */
data class ListEditorUiState(
    val listId: Long? = null,
    val name: String = "",
    val description: String = "",
    val coverUrl: String = "",
    val fields: Set<ListField> = ListField.DEFAULT,
    val loaded: Boolean = false,
    val nameError: Boolean = false,
    val saved: Boolean = false,
)
