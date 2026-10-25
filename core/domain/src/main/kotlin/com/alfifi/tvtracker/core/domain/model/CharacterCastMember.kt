package com.alfifi.tvtracker.core.domain.model

/**
 * One role of a work's cast, as the "add characters" picker shows it.
 *
 * [characterImageUrl] is the role's own portrait when the source has one (TVmaze keeps a picture of
 * the character, not only of the actor); it is an absolute URL, while [actorProfilePath] stays the
 * TMDB relative path the rest of the app resolves through `TmdbImages`. The picker and the list row
 * prefer the character picture and fall back to the actor's portrait.
 */
data class CharacterCastMember(
    val personId: Long,
    val characterName: String,
    val actorName: String,
    val characterImageUrl: String? = null,
    val actorProfilePath: String? = null,
) {
    /** The picture to store on the list item: the role first, the actor second. */
    val imagePath: String? get() = characterImageUrl ?: actorProfilePath

    /** The web's character key for this role in [workId]. */
    fun itemRef(workId: Long, isMovie: Boolean): ListItemRef.Character =
        ListItemRef.Character(personId = personId, workId = workId, isMovie = isMovie)
}
