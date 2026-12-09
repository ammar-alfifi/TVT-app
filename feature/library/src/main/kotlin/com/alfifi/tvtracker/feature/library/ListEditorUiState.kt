package com.alfifi.tvtracker.feature.library

import com.alfifi.tvtracker.core.domain.model.ListField

/**
 * What a new list shows in its rows: every web default plus the genre.
 *
 * The row itself is fixed — art, title, genre, age/length/year, the public score, the user's stars
 * and their review — and these switches only turn the optional parts of it off. The web flags the
 * editor does not show stay in the set and travel back untouched.
 */
internal val EDITOR_DEFAULT_FIELDS: Set<ListField> = ListField.DEFAULT + ListField.GENRES

/** Form state of the custom-list editor (`listId == null` means "create"). */
data class ListEditorUiState(
    val listId: Long? = null,
    val name: String = "",
    val description: String = "",
    val coverUrl: String = "",
    /** The row fields; a new list starts with every optional part on. */
    val fields: Set<ListField> = EDITOR_DEFAULT_FIELDS,
    val loaded: Boolean = false,
    val nameError: Boolean = false,
    /** The cover field holds something that is not a usable image link. */
    val coverError: Boolean = false,
    /** True once the user changed anything since the last load/save — gates the discard prompt. */
    val dirty: Boolean = false,
    val saved: Boolean = false,
    /** The load failed; the editor opens empty instead of crashing. */
    val loadError: Boolean = false,
    /** A save is in flight; a second tap must not create a second list. */
    val saving: Boolean = false,
    /** The last save was refused; the draft stays on screen. */
    val saveFailed: Boolean = false,
)
