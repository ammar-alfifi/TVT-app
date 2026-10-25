package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary

/**
 * The explore feed: the same shape Trakt calls «Discover» — a handful of independent sections
 * that each answer "what is worth watching right now?" with one row of posters.
 *
 * Unlike [BrowseRepository] this surface is not paged and not offline-first: the feed is a
 * short-lived set of curated rows, so every section is fetched on demand and cached in memory.
 */
interface ExploreRepository {

    /**
     * The titles of one explore section for one content kind.
     *
     * Titles come back in the language chosen in settings (the implementation reads it from
     * `TmdbLanguage`), so a section is cached per language and refetched when the choice changes.
     *
     * @param type the section to load (trending, new releases, anticipated, popular).
     * @param kind movies or series.
     */
    suspend fun section(type: ExploreSectionType, kind: MediaKind): List<MediaSummary>
}
