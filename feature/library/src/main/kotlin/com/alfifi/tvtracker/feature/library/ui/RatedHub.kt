package com.alfifi.tvtracker.feature.library.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.library.R
import com.alfifi.tvtracker.feature.library.RatedCategory

/**
 * The entry screen of «تقييماتي»: three categories, each with its own count and its own list.
 *
 * A category is a destination, not a tab. The user arrives on this hub, sees what they have rated
 * in each kind, and opens the one they want; the category screen then has a single kind, a single
 * sort and a single shape, with no mixed rows and no half-empty tab.
 */
@Composable
internal fun RatedHub(
    films: Int,
    series: Int,
    anime: Int,
    episodes: Int,
    onCategoryClick: (RatedCategory) -> Unit,
    modifier: Modifier = Modifier,
    /** The episode stream has not answered yet — its count is unknown, not zero. */
    episodesPending: Boolean = false,
) {
    val total = films + series + anime + episodes
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        if (total == 0) {
            TvStateSection(
                title = stringResource(R.string.library_empty_rated_title),
                description = stringResource(R.string.library_empty_rated_desc),
                icon = Icons.Filled.Star,
                modifier = Modifier.padding(top = TvSpacing.xs),
            )
        } else {
            Text(
                text = stringResource(R.string.library_rated_hub_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = TvSpacing.xs, bottom = TvSpacing.xxs),
            )
        }
        RatedCategoryRow(
            category = RatedCategory.FILMS,
            icon = Icons.Filled.Movie,
            countLabel = ratedCategoryCount(RatedCategory.FILMS, films),
            onClick = { onCategoryClick(RatedCategory.FILMS) },
        )
        RatedCategoryRow(
            category = RatedCategory.SERIES,
            icon = Icons.Filled.Tv,
            countLabel = ratedCategoryCount(RatedCategory.SERIES, series),
            onClick = { onCategoryClick(RatedCategory.SERIES) },
        )
        RatedCategoryRow(
            category = RatedCategory.ANIME,
            icon = Icons.Filled.AutoAwesome,
            countLabel = ratedCategoryCount(RatedCategory.ANIME, anime),
            onClick = { onCategoryClick(RatedCategory.ANIME) },
        )
        RatedCategoryRow(
            category = RatedCategory.EPISODES,
            icon = Icons.Filled.PlayCircle,
            countLabel = if (episodesPending) "…" else ratedCategoryCount(RatedCategory.EPISODES, episodes),
            onClick = { onCategoryClick(RatedCategory.EPISODES) },
        )
    }
}

/** One category row: its name, how many ratings it holds, and the way in. */
@Composable
private fun RatedCategoryRow(
    category: RatedCategory,
    icon: ImageVector,
    countLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(category.labelRes)
    val hubDescription = stringResource(R.string.library_rated_hub_description, title, countLabel)
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = hubDescription },
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = TvSpacing.sm,
                vertical = TvSpacing.xs,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The name of a category; the same string labels the hub row and the category top bar. */
internal val RatedCategory.labelRes: Int
    get() = when (this) {
        RatedCategory.FILMS -> R.string.library_rated_films
        RatedCategory.SERIES -> R.string.library_rated_series
        RatedCategory.ANIME -> R.string.library_rated_anime
        RatedCategory.EPISODES -> R.string.library_rated_episodes
    }

/** The top-bar title of a category screen («تقييمات الأفلام» …). */
internal val RatedCategory.titleRes: Int
    get() = when (this) {
        RatedCategory.FILMS -> R.string.library_rated_films_title
        RatedCategory.SERIES -> R.string.library_rated_series_title
        RatedCategory.ANIME -> R.string.library_rated_anime_title
        RatedCategory.EPISODES -> R.string.library_rated_episodes_title
    }

/** The count line of one category, with the noun that matches its kind. */
@Composable
internal fun ratedCategoryCount(category: RatedCategory, count: Int): String = when (category) {
    RatedCategory.FILMS ->
        pluralStringResource(R.plurals.library_rated_films_count, count, count)

    RatedCategory.SERIES ->
        pluralStringResource(R.plurals.library_rated_series_count, count, count)

    RatedCategory.ANIME ->
        pluralStringResource(R.plurals.library_rated_anime_count, count, count)

    RatedCategory.EPISODES -> ratedEpisodesCount(count)
}
