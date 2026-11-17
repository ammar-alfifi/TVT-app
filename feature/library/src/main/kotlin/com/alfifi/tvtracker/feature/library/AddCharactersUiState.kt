package com.alfifi.tvtracker.feature.library

/** Which step of the character picker is on screen: pick a work, then pick its characters. */
enum class CharacterPickerStep { WORKS, CAST }

/** A movie or series whose cast can be opened. */
data class CharacterWorkOption(
    val mediaId: Long,
    val title: String,
    val year: String? = null,
    val posterPath: String? = null,
    val isMovie: Boolean = false,
)

/**
 * One role of the open work. [imagePath] is the TVmaze portrait of the character when the show has
 * one, otherwise the actor's TMDB profile path; [added] rows stay visible but cannot be picked twice.
 */
data class CharacterOption(
    val personId: Long,
    val characterName: String,
    val actorName: String,
    val imagePath: String? = null,
    val added: Boolean = false,
)

/** A one-shot result the section shows after an add attempt. */
sealed interface CharacterMessage {
    data class Added(val count: Int) : CharacterMessage
    data object Failed : CharacterMessage
}

/** State of the «شخصيات» part of the add sheet. */
data class AddCharactersUiState(
    val listId: Long = 0L,
    val step: CharacterPickerStep = CharacterPickerStep.WORKS,
    val query: String = "",
    val searching: Boolean = false,
    val results: List<CharacterWorkOption> = emptyList(),
    /** A failed search must not be mistaken for a valid «no results» answer. */
    val searchFailed: Boolean = false,
    val inListWorks: List<CharacterWorkOption> = emptyList(),
    val work: CharacterWorkOption? = null,
    val characters: List<CharacterOption> = emptyList(),
    val loading: Boolean = false,
    val error: Boolean = false,
    val selected: Set<Long> = emptySet(),
    val message: CharacterMessage? = null,
) {
    /** Characters that are not in the list yet — the only ones worth selecting. */
    val selectable: List<CharacterOption> get() = characters.filterNot { it.added }

    val canConfirm: Boolean get() = selected.isNotEmpty()

    val allSelected: Boolean
        get() = selectable.isNotEmpty() && selectable.all { it.personId in selected }

    val addedCount: Int get() = characters.count { it.added }
}
