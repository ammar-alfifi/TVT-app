@file:Suppress("TooManyFunctions", "MatchingDeclarationName") // one cohesive read-only shared-link kit.

package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.toLibraryEntry
import com.alfifi.tvtracker.core.ui.component.TvLibraryCard
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvStatCard
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        modifier = modifier.fillMaxWidth(),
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
            .padding(vertical = 10.dp),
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
        modifier = modifier.fillMaxWidth(),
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
 * The owner's picture over the initial tile. A TMDB path is completed to its CDN URL
 * and an https portrait loads as-is — but a data URI (a picked picture, in a cloud
 * document or downsized into a snapshot) is decoded here, on a background thread and
 * downsampled to avatar size, because Coil cannot fetch one (the header store works
 * around the same fact by writing local files). Any failure removes the picture and
 * leaves the initial — never a broken-image glyph.
 */
@Composable
private fun SharedAvatarImage(imageUrl: String?) {
    val url = imageUrl?.trim().orEmpty()
    when {
        url.isEmpty() -> Unit
        url.startsWith("data:image/") -> DataUriAvatar(url)
        else -> RemoteAvatar(url)
    }
}

/** A picked picture, decoded locally because Coil cannot fetch a data URI. */
@Composable
private fun DataUriAvatar(url: String) {
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, url) {
        value = withContext(Dispatchers.IO) { decodeAvatarDataUri(url) }
    }
    val decoded = bitmap ?: return
    Image(
        bitmap = decoded.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier.size(AVATAR_IMAGE),
    )
}

/** A remote portrait (TMDB path completed to its CDN URL, or an https address as-is). */
@Composable
private fun RemoteAvatar(url: String) {
    var failed by remember(url) { mutableStateOf(false) }
    if (!failed) {
        TvRemoteImage(
            url = if (url.startsWith("/")) TmdbImages.profile(url) else url,
            contentDescription = null,
            modifier = Modifier.size(AVATAR_IMAGE),
            onError = { failed = true },
        )
    }
}

/** Decodes a bounded avatar data URI at avatar size; null when the bytes are not a picture. */
private fun decodeAvatarDataUri(dataUri: String): android.graphics.Bitmap? = runCatching {
    val bytes = android.util.Base64.decode(dataUri.substringAfter(","), android.util.Base64.DEFAULT)
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > AVATAR_DECODE_DIMENSION ||
        bounds.outHeight / sample > AVATAR_DECODE_DIMENSION
    ) {
        sample *= 2
    }
    android.graphics.BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        android.graphics.BitmapFactory.Options().apply { inSampleSize = sample },
    )
}.getOrNull()

/** A shelf heading in the account tab's voice: one line, never wrapped. */
@Composable
internal fun SharedSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * One shared title drawn with the lists' own card — poster, the owner's rating badge
 * when the source knew it, and the title: the identical card a pinned list draws, so a
 * title looks the same here as it does in the recipient's own shelves. Person rows
 * borrow the shape and open the person.
 */
@Composable
internal fun SharedPosterCard(
    item: SharedContentItem,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    TvLibraryCard(
        entry = item.toLibraryEntry(),
        onClick = { onOpenItem(item) },
        modifier = modifier,
    )
}

/** One stop on the shared page's section rail: its label and the grid item it jumps to. */
internal data class SharedSection(
    val key: String,
    val label: String,
    val firstItemIndex: Int,
)

/**
 * The section whose heading currently tops the grid — the last section whose first
 * item is at or above the first visible row.
 */
internal fun sharedSectionIndexFor(firstVisibleItem: Int, sections: List<SharedSection>): Int {
    var selected = 0
    sections.forEachIndexed { index, section ->
        if (firstVisibleItem >= section.firstItemIndex) selected = index
    }
    return selected
}

/**
 * The sticky section rail under the top bar, in the pinned lists' chip voice: tap a
 * section and the page scrolls to it; scroll the page and the rail follows. It stays
 * pinned (outside the grid) so navigating long shelves never means scrolling back up.
 */
@Composable
internal fun SharedSectionNav(
    sections: List<SharedSection>,
    selectedIndex: Int,
    onSelect: (SharedSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (sections.size <= 1) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        itemsIndexed(sections, key = { _, section -> section.key }) { index, section ->
            FilterChip(
                selected = index == selectedIndex,
                onClick = { onSelect(section) },
                label = {
                    Text(
                        text = section.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

/**
 * The shared page's frame below the top bar: the sticky section rail over one scrolling
 * grid. The rail reads the grid's first visible item to stay in sync, and a tap scrolls
 * the grid to that section's heading — the pinned lists' chips-over-grid pattern.
 */
@Composable
internal fun SharedSectionGrid(
    sections: List<SharedSection>,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(LazyGridState) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val selectedIndex by remember(gridState, sections) {
        derivedStateOf { sharedSectionIndexFor(gridState.firstVisibleItemIndex, sections) }
    }
    Column(modifier = modifier) {
        SharedSectionNav(
            sections = sections,
            selectedIndex = selectedIndex,
            onSelect = { section ->
                scope.launch { gridState.animateScrollToItem(section.firstItemIndex) }
            },
        )
        content(gridState)
    }
}

/** Column counts at the shared screens' breakpoints, for badges and posters alike. */
internal fun sharedColumnsFor(width: Dp): Int = when {
    width < MEDIUM_WIDTH -> SHARED_COLUMNS_COMPACT
    width < EXPANDED_WIDTH -> SHARED_COLUMNS_MEDIUM
    else -> SHARED_COLUMNS_EXPANDED
}

private val AVATAR_IMAGE = 60.dp
private const val AVATAR_DECODE_DIMENSION = 256

/** The poster cell size every many-title grid in the app shares (the pinned lists'). */
internal val SHARED_POSTER_MIN_WIDTH = 104.dp
private val MEDIUM_WIDTH = 600.dp
private val EXPANDED_WIDTH = 840.dp
private const val SHARED_COLUMNS_COMPACT = 2
private const val SHARED_COLUMNS_MEDIUM = 3
private const val SHARED_COLUMNS_EXPANDED = 4

private val AVATAR_SIZE = 64.dp
private const val STATS_PER_ROW = 3
