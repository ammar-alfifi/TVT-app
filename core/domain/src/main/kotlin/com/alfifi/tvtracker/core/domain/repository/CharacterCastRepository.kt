package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.CharacterCastMember

/**
 * The cast of one work, resolved for the "add characters" flow.
 *
 * TMDB supplies the credit list (actor + role); for a series, TVmaze adds the character's own
 * portrait from the show's cast — the only source that pictures the role rather than the actor.
 *
 * `null` means the work itself could not be read (no cache and no network), so the UI can offer a
 * retry instead of claiming the work has no cast. An empty list is a real answer.
 */
interface CharacterCastRepository {

    suspend fun cast(mediaId: Long, isMovie: Boolean): List<CharacterCastMember>?
}
