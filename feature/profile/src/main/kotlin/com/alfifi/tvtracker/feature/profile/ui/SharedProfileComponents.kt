@file:Suppress("TooManyFunctions", "MatchingDeclarationName") // one cohesive read-only shared-link kit.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.personId
import com.alfifi.tvtracker.core.domain.model.toSummary
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCard
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvStatCard
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R

/** One stat tile of a shared profile, in display order. */
internal data class SharedStatItem(
    val icon: ImageVector,
    val value: Int,
    val label: String,
)

/**
 * The frame both shared-profile screens share: the same title, the same way back.
 * The library's shared-list screen keeps its own frame — its title comes from an
 * untrusted payload and its state is an import's, not a profile's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharedProfileScaffold(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.shared_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.badges_back),
                        )
                    }
                },
            )
        },
        content = content,
    )
}

/**
 * The trust note under the top bar. The snapshot card and the live cloud profile carry
 * different texts — frozen on a date vs. changing with the owner — but the note itself
 * is one surface, drawn once here.
 */
@Composable
internal fun SharedLinkNote(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(TvSpacing.sm),
        )
    }
}

/**
 * Whose profile this is: the owner's picture in the primary-ringed avatar the account
 * tab uses — the initial when the link carried none, or when the picture itself failed
 * to load — the name, and one subtitle line: the snapshot's level and points, or
 * nothing for the cloud profile, which has neither. The name takes one line and
 * yields: a long Arabic name must not push the back button off screen.
 */
@Composable
internal fun SharedProfileHero(
    name: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .size(AVATAR_SIZE)
                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .padding(2.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name.firstCodePointOrPlaceholder(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            SharedAvatarImage(imageUrl = imageUrl)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * The counters as balanced rows of at most three tiles that share the width equally.
 * The old horizontal strip hid whole tiles past the edge of a 360dp phone (5 tiles ×
 * 108dp), so the recipient never learned they existed; here every counter is on
 * screen, and splitting 4 as 2+2 keeps the last row from stretching the width of two.
 */
@Composable
internal fun SharedStatsStrip(stats: List<SharedStatItem>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        statRows(stats).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
                row.forEach { stat ->
                    TvStatCard(
                        icon = stat.icon,
                        value = stat.value,
                        label = stat.label,
                        modifier = Modifier.weight(1f),
                        width = null,
                    )
                }
            }
        }
    }
}

/** Balanced rows of at most [STATS_PER_ROW]: 5 → 3+2, 4 → 2+2, 3 → 3. */
private fun statRows(stats: List<SharedStatItem>): List<List<SharedStatItem>> {
    if (stats.size <= STATS_PER_ROW) return listOf(stats)
    val rows = (stats.size + STATS_PER_ROW - 1) / STATS_PER_ROW
    val base = stats.size / rows
    val extra = stats.size % rows
    val result = mutableListOf<List<SharedStatItem>>()
    var index = 0
    repeat(rows) { row ->
        val count = base + if (row < extra) 1 else 0
        result += stats.subList(index, index + count)
        index += count
    }
    return result
}

/**
 * The owner's picture over the initial tile. A TMDB path is completed to its CDN URL;
 * a data URI (a picked cloud avatar) loads as-is. A failed load removes the picture
 * and leaves the initial — never a broken-image glyph.
 */
@Composable
private fun SharedAvatarImage(imageUrl: String?) {
    var failed by remember(imageUrl) { mutableStateOf(false) }
    val url = imageUrl?.takeIf { it.isNotBlank() && !failed } ?: return
    TvRemoteImage(
        url = if (url.startsWith("/")) TmdbImages.profile(url) else url,
        contentDescription = null,
        modifier = Modifier.size(AVATAR_IMAGE),
        onError = { failed = true },
    )
}

/**
 * One browsable shelf of a shared profile: an optional heading and its titles as
 * poster cards that open what they name — the same cards every other grid in the app
 * opens from, at the same column counts as the badges below them.
 */
@Composable
internal fun SharedPosterSection(
    items: List<SharedContentItem>,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    if (items.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val columns = sharedColumnsFor(maxWidth)
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                items.chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                        row.forEach { item ->
                            SharedPosterCard(item = item, onOpenItem = onOpenItem, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** A poster card for one shared title; a person row borrows the card shape and opens the person. */
@Composable
internal fun SharedPosterCard(
    item: SharedContentItem,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    TvMediaPosterCard(
        media = item.displaySummary(),
        onClick = { onOpenItem(item) },
        modifier = modifier,
    )
}

/** The summary a shared title draws in a poster card, person rows included. */
internal fun SharedContentItem.displaySummary(): MediaSummary =
    toSummary() ?: MediaSummary(
        mediaId = personId() ?: 0L,
        mediaType = "person",
        title = title ?: key,
        originalTitle = null,
        posterPath = posterPath,
        backdropPath = null,
        overview = null,
        releaseDate = year?.toString(),
    )

/** Column counts at the shared screens' breakpoints, for badges and posters alike. */
internal fun sharedColumnsFor(width: Dp): Int = when {
    width < MEDIUM_WIDTH -> SHARED_COLUMNS_COMPACT
    width < EXPANDED_WIDTH -> SHARED_COLUMNS_MEDIUM
    else -> SHARED_COLUMNS_EXPANDED
}

private val AVATAR_IMAGE = 60.dp
private val MEDIUM_WIDTH = 600.dp
private val EXPANDED_WIDTH = 840.dp
private const val SHARED_COLUMNS_COMPACT = 2
private const val SHARED_COLUMNS_MEDIUM = 3
private const val SHARED_COLUMNS_EXPANDED = 4

private val AVATAR_SIZE = 64.dp
private const val STATS_PER_ROW = 3
