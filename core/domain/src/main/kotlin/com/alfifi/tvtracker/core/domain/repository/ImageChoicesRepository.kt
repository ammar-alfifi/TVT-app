package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ListItem

/**
 * Supplied pictures for one list item: a title's TMDB gallery, or the work's cast pictures from
 * TVmaze for a character. The list screen never blocks on it; an empty answer just means the user
 * keeps the picture the item already has.
 */
interface ImageChoicesRepository {
    suspend fun choices(item: ListItem): List<ImageChoice>

    /**
     * The title's own TMDB posters only (no backdrops/stills), for the details artwork picker.
     * Failures propagate so the picker can distinguish "no alternatives" from "could not load".
     */
    suspend fun posters(mediaType: String, mediaId: Long): List<ImageChoice>

    /**
     * The title's own TMDB backdrops only, for the share card's cover picker. Same contract
     * as [posters]: failures propagate.
     */
    suspend fun backdrops(mediaType: String, mediaId: Long): List<ImageChoice>
}
