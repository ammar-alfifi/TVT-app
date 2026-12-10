package com.alfifi.tvtracker.core.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.ui.R

/**
 * The localized title of an explore section.
 *
 * The titles live in `core/ui` so the feed and the drill-down screen that opens one of its
 * sections always say the same thing.
 */
@Composable
fun ExploreSectionType.title(): String = stringResource(
    when (this) {
        ExploreSectionType.TRENDING -> R.string.explore_section_trending
        ExploreSectionType.NEW_RELEASES -> R.string.explore_section_new_releases
        ExploreSectionType.ANTICIPATED -> R.string.explore_section_anticipated
        ExploreSectionType.TOP_VOTED -> R.string.explore_section_top_voted
        ExploreSectionType.TOP_RATED -> R.string.explore_section_top_rated
        ExploreSectionType.ANIME_FILMS -> R.string.explore_section_anime_films
        ExploreSectionType.SEASONAL_ANIME -> R.string.explore_section_seasonal_anime
    },
)
