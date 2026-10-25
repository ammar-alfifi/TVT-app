package com.alfifi.tvtracker.feature.explore.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.title
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import com.alfifi.tvtracker.feature.explore.ExploreSectionState
import com.alfifi.tvtracker.feature.explore.R
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/**
 * One explore section: a collapsible header plus a horizontal row of posters.
 *
 * The header mirrors Trakt's discover rows — the title opens the full list of the section and a
 * chevron on the far side folds the row away so only the header stays visible.
 */
@Composable
internal fun ExploreSectionBlock(
    section: ExploreSectionState,
    onToggleCollapse: (ExploreSectionType) -> Unit,
    onSeeAll: (ExploreSectionType) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onMediaLongClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val todayLabel = stringResource(CoreUiR.string.explore_airs_today)
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExploreSectionHeader(
            title = section.type.title(),
            collapsed = section.collapsed,
            onSeeAll = { onSeeAll(section.type) },
            onToggleCollapse = { onToggleCollapse(section.type) },
        )
        if (section.collapsed) return@Column

        when {
            section.loading -> ExploreSectionSkeleton()
            section.items.isEmpty() -> ExploreSectionEmpty()
            else -> LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(items = section.items, key = { "${it.mediaType}-${it.mediaId}" }) { media ->
                    ExplorePosterCard(
                        media = media,
                        onClick = { onMediaClick(media) },
                        onLongClick = { onMediaLongClick(media) },
                        metaLabel = if (section.airsToday) todayLabel else null,
                    )
                }
            }
        }
    }
}

/** The section header: title + "open the full list" chevron on the start side, fold toggle on the end. */
@Composable
internal fun ExploreSectionHeader(
    title: String,
    collapsed: Boolean,
    onSeeAll: () -> Unit,
    onToggleCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            IconButton(onClick = onSeeAll) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                    contentDescription = stringResource(R.string.explore_see_all),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        IconButton(onClick = onToggleCollapse) {
            Icon(
                imageVector = if (collapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                contentDescription = stringResource(
                    if (collapsed) R.string.explore_expand_section else R.string.explore_collapse_section,
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Placeholder posters shown while the section is still loading. */
@Composable
private fun ExploreSectionSkeleton(modifier: Modifier = Modifier) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        items(count = SKELETON_COUNT) {
            Box(
                modifier = Modifier
                    .size(width = 124.dp, height = 186.dp)
                    .aspectRatio(2f / 3f),
            ) {
                ShimmerBox(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f))
            }
        }
    }
}

@Composable
private fun ExploreSectionEmpty(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.explore_section_empty),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

private const val SKELETON_COUNT = 6

@Preview(showBackground = true)
@Composable
private fun ExploreSectionHeaderPreview() {
    BaseTheme(darkTheme = true) {
        ExploreSectionHeader(
            title = "رائج الآن",
            collapsed = false,
            onSeeAll = {},
            onToggleCollapse = {},
        )
    }
}
