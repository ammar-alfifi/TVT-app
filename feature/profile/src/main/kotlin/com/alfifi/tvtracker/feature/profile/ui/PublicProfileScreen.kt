@file:Suppress("TooManyFunctions") // one cohesive surface: frame, identity, stats, rows and states.

package com.alfifi.tvtracker.feature.profile.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.personId
import com.alfifi.tvtracker.core.domain.model.toSummary
import com.alfifi.tvtracker.core.ui.component.ArtBackdrop
import com.alfifi.tvtracker.core.ui.component.PosterWithFallback
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.TvBadgeCard
import com.alfifi.tvtracker.core.ui.component.TvCard
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.PublicProfileProvenance
import com.alfifi.tvtracker.feature.profile.PublicProfileSection
import com.alfifi.tvtracker.feature.profile.PublicProfileStat
import com.alfifi.tvtracker.feature.profile.PublicProfileUiState
import com.alfifi.tvtracker.feature.profile.PublicProfileView
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/**
 * «ملف عامّ» — someone else's profile, opened read-only from the link they shared, rebuilt
 * from scratch as one continuous surface in the voice of the screens around it: the person
 * page's scroll-aware title, the account tab's identity block and quiet headings, and the
 * lists' own wide row — backdrop veiled behind, poster at the start, title, genre, the
 * age/length/year line and the labelled public score — carrying the owner's own rating
 * under it. No tab chips hiding most of the profile behind a tap. A title tap opens its
 * real details page.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PublicProfileScreen(
    state: PublicProfileUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSection: (String) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // The hero repeats the owner's name; the bar only takes it once the hero has scrolled away,
    // the person page's own bargain. Before anything loads the bar names the screen itself.
    val showTitle by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }
    val loaded = state as? PublicProfileUiState.Loaded
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    // The bar stays nameless until the owner's own name has scrolled into it:
                    // a generic «ملف عامّ» flashed for the first second of every load and told
                    // the visitor nothing the header below does not say better.
                    Text(
                        text = if (loaded != null && showTitle) loaded.profile.name else "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.public_profile_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        PublicProfileBody(
            state = state,
            listState = listState,
            onBack = onBack,
            onRetry = onRetry,
            onRefresh = onRefresh,
            onOpenSection = onOpenSection,
            onMediaClick = onMediaClick,
            onPersonClick = onPersonClick,
            modifier = Modifier.padding(padding),
        )
    }
}

/** The four faces of the screen: skeleton, dead link, healable failure, and the profile. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PublicProfileBody(
    state: PublicProfileUiState,
    listState: LazyListState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSection: (String) -> Unit,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        PublicProfileUiState.Loading -> PublicProfileSkeleton(modifier = modifier)
        PublicProfileUiState.Invalid -> PublicInvalidBox(onBack = onBack, modifier = modifier)
        PublicProfileUiState.Retryable -> PublicRetryBox(onRetry = onRetry, modifier = modifier)

        is PublicProfileUiState.Loaded -> {
            val content: @Composable () -> Unit = {
                PublicProfileContent(
                    profile = state.profile,
                    listState = listState,
                    onOpenSection = onOpenSection,
                    onOpenItem = { item -> openPublicItem(item, onMediaClick, onPersonClick) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // A live document can be pulled fresh; a frozen snapshot would only pretend to.
            if (state.profile.provenance is PublicProfileProvenance.Live) {
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = onRefresh,
                    modifier = modifier,
                ) { content() }
            } else {
                Box(modifier = modifier) { content() }
            }
        }
    }
}

/** The dead-link face, shared by the overview and the section screen: reason, then a way back. */
@Composable
private fun PublicInvalidBox(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        TvStateSection(
            title = stringResource(R.string.public_profile_invalid),
            description = stringResource(R.string.public_profile_invalid_desc),
            actionLabel = stringResource(R.string.public_profile_back),
            onAction = onBack,
            icon = Icons.Filled.LinkOff,
        )
    }
}

/** The healable-failure face: say so in the user's words and offer the one remedy. */
@Composable
private fun PublicRetryBox(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        TvErrorSection(
            message = stringResource(R.string.public_profile_error),
            onRetry = onRetry,
        )
    }
}

/** The whole profile in one scroll: identity, stats, then every shelf as wide rows. */
@Composable
private fun PublicProfileContent(
    profile: PublicProfileView,
    listState: LazyListState,
    onOpenSection: (String) -> Unit,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PublicContentPadding,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        item(key = "identity") {
            PublicIdentityHeader(profile = profile)
        }
        item(key = "stats") {
            PublicStatsCard(stats = profile.stats, onSectionClick = onOpenSection)
        }
        profile.sections.forEach { section ->
            publicSectionItems(
                section = section,
                pending = profile.pendingEnrichment,
                onOpenSection = onOpenSection,
                onOpenItem = onOpenItem,
            )
        }
    }
}

/** One section of the scroll: its sticky heading, then whatever the section carries. */
@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.publicSectionItems(
    section: PublicProfileSection,
    pending: Boolean,
    onOpenSection: (String) -> Unit,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    when (section) {
        is PublicProfileSection.Titles -> {
            stickyHeader(key = "heading:${section.key}") {
                PublicSectionHeading(
                    title = stringResource(section.headingRes),
                    count = section.items.size,
                    onOpen = { onOpenSection(section.key) },
                )
            }
            items(section.items, key = { item -> "${section.key}:${item.key}" }) { item ->
                PublicMediaRow(item = item, pending = pending, onOpenItem = onOpenItem)
            }
        }

        is PublicProfileSection.Badges -> {
            stickyHeader(key = "heading:badges") {
                PublicSectionHeading(
                    title = stringResource(R.string.public_profile_badges_title),
                    count = section.badgeIds.size,
                    onOpen = { onOpenSection(SECTION_KEY_BADGES) },
                )
            }
            item(key = "badges") {
                PublicBadgesRail(badgeIds = section.badgeIds)
            }
        }

        is PublicProfileSection.Lists -> {
            stickyHeader(key = "heading:lists") {
                PublicSectionHeading(
                    title = stringResource(R.string.public_profile_lists),
                    count = section.lists.size,
                    onOpen = { onOpenSection(SECTION_KEY_LISTS) },
                )
            }
            section.lists.forEachIndexed { index, list ->
                publicListItems(
                    list = list,
                    listIndex = index,
                    pending = pending,
                    onOpenItem = onOpenItem,
                )
            }
        }

        PublicProfileSection.ListsHidden -> {
            item(key = "lists-hidden") {
                PublicListsHiddenLine()
            }
        }
    }
}

/** One owner's list inside the scroll: its name and count over its wide rows. */
private fun LazyListScope.publicListItems(
    list: SharedCloudList,
    listIndex: Int,
    pending: Boolean,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    item(key = "list-heading:$listIndex") {
        Column(modifier = Modifier.padding(top = TvSpacing.md, bottom = TvSpacing.xxs)) {
            Text(
                text = list.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.public_profile_list_items,
                    list.itemCount,
                    list.itemCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    items(list.items, key = { item -> "list$listIndex:${item.key}" }) { item ->
        PublicMediaRow(item = item, pending = pending, onOpenItem = onOpenItem)
    }
}

/**
 * One shared title as the lists draw it: the work's wide art veiled behind the row, its
 * poster at the start flush with the edges, then title, genre, the age/length/year line,
 * the labelled public score and the owner's own rating under it. Every line drops out
 * quietly when the source never knew it, exactly as the lists' row drops its own.
 */
@Composable
private fun PublicMediaRow(
    item: SharedContentItem,
    pending: Boolean,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    // Still waiting on the enrichment fetch: the row already stands at its final height, so
    // only its contents shimmer — no «؟» tile, no jump when the real art lands.
    val awaitingTitle = pending && item.title.isNullOrBlank()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .clickable { onOpenItem(item) },
    ) {
        Box {
            ArtBackdrop(path = item.backdropPath, url = TmdbImages::backdrop)
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ROW_MIN_HEIGHT)
                    .height(IntrinsicSize.Min),
            ) {
                PublicRowPoster(item = item, shimmer = awaitingTitle)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            start = TvSpacing.sm,
                            end = TvSpacing.xxs,
                            top = TvSpacing.xxs,
                            bottom = TvSpacing.xs,
                        ),
                ) {
                    if (awaitingTitle) {
                        PublicRowShimmer()
                    } else {
                        PublicRowTitle(item = item)
                        PublicRowMeta(item = item)
                        PublicRowScores(item = item)
                    }
                }
            }
        }
    }
}

/**
 * The poster at the row's start, flush with its edges and filling its height, clipped to the
 * row's own radius — the lists row's poster, with the unified fallback chain behind it.
 */
@Composable
private fun PublicRowPoster(item: SharedContentItem, shimmer: Boolean) {
    val summary = item.toSummary()
    val person = item.personId()
    Box(
        modifier = Modifier
            .width(ROW_POSTER_WIDTH + TvSpacing.xxs)
            .height(ROW_POSTER_HEIGHT)
            .padding(
                start = TvSpacing.xxs,
                top = TvSpacing.xxs,
                bottom = TvSpacing.xxs,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(MaterialTheme.shapes.medium),
        ) {
            if (shimmer && item.posterPath.isNullOrBlank()) {
                ShimmerBox(modifier = Modifier.fillMaxSize())
                return@Box
            }
            PosterWithFallback(
                title = item.title.orEmpty(),
                posterPath = item.posterPath,
                backdropPath = item.backdropPath,
                mediaType = summary?.mediaType ?: person?.let { "person" },
                mediaId = summary?.mediaId ?: person,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The shimmer stand-in for a title whose enrichment has not landed yet, at the lines' widths. */
@Composable
private fun PublicRowShimmer() {
    Column(
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        modifier = Modifier.padding(top = TvSpacing.xs),
    ) {
        ShimmerBox(
            modifier = Modifier
                .size(width = ROW_SHIMMER_TITLE_WIDTH, height = ROW_SHIMMER_BAR_HEIGHT)
                .clip(MaterialTheme.shapes.medium),
        )
        ShimmerBox(
            modifier = Modifier
                .size(width = ROW_SHIMMER_META_WIDTH, height = ROW_SHIMMER_BAR_HEIGHT)
                .clip(MaterialTheme.shapes.medium),
        )
        ShimmerBox(
            modifier = Modifier
                .size(width = ROW_SHIMMER_SCORE_WIDTH, height = ROW_SHIMMER_BAR_HEIGHT)
                .clip(MaterialTheme.shapes.medium),
        )
    }
}

/** The work's name and genre; an item still waiting on its enrichment leaves both lines out. */
@Composable
private fun PublicRowTitle(item: SharedContentItem) {
    val title = item.title?.takeIf { it.isNotBlank() } ?: return
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val genre = item.genreIds.firstOrNull()
            ?.let { genreId -> genreLabel(genreId, "") }
            ?.takeIf { it.isNotBlank() }
        if (genre != null) {
            Text(
                text = genre,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}

/** Age rating, length and year — one quiet metadata line, missing pieces dropped. */
@Composable
private fun PublicRowMeta(item: SharedContentItem) {
    val pieces = buildList {
        item.ageRating?.takeIf { it.isNotBlank() }?.let(::add)
        item.runtimeMinutes?.takeIf { it > 0 }?.let {
            add(stringResource(R.string.public_profile_row_minutes, it.toString()))
        }
        item.year?.let { add(it.toString()) }
    }
    if (pieces.isEmpty()) return
    Text(
        text = pieces.joinToString(ROW_META_SEPARATOR),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    )
}

/**
 * The score stack: the public IMDb score on its own line, labelled by the wordmark so the
 * star underneath can keep meaning the owner's own rating — the lists row's own reading.
 */
@Composable
private fun PublicRowScores(item: SharedContentItem) {
    val imdb = item.imdbRating?.takeIf { it > 0.0 }
    val owner = item.rating?.takeIf { it > 0.0 }
    if (imdb == null && owner == null) return
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.padding(top = TvSpacing.xxs),
    ) {
        if (imdb != null) {
            val score = RatingFormat.oneDecimal(imdb)
            val description = stringResource(R.string.public_profile_imdb_desc, score)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                modifier = Modifier.semantics { contentDescription = description },
            ) {
                Text(
                    text = score,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Image(
                    painter = painterResource(CoreUiR.drawable.ic_imdb),
                    contentDescription = null,
                    modifier = Modifier.height(IMDB_LOGO_HEIGHT).aspectRatio(IMDB_LOGO_RATIO),
                )
            }
        }
        if (owner != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(OWNER_STAR_SIZE),
                )
                Text(
                    text = RatingFormat.oneDecimal(owner),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * The section heading voice of the account tab: bold title, its count at the far edge, and
 * breathing room above. The background is the page's own, so the heading can stick to the
 * top while its rows scroll beneath without a seam.
 */
@Composable
private fun PublicSectionHeading(title: String, count: Int, onOpen: (() -> Unit)? = null) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = TvSpacing.lg, bottom = TvSpacing.xs),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (onOpen != null) {
                TextButton(onClick = onOpen) {
                    Text(text = stringResource(R.string.profile_see_all))
                }
            }
        }
    }
}

/** The honest line where the link's token hides the owner's lists. */
@Composable
private fun PublicListsHiddenLine() {
    Row(
        modifier = Modifier.padding(top = TvSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.List,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(ICON_SIZE),
        )
        Text(
            text = stringResource(R.string.public_profile_lists_hidden),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The identity block: the ringed avatar of the account header at hero size, the owner's
 * name, the snapshot's level line when it has one, and the provenance caption — dated or
 * honestly undated for older snapshot links, live for the cloud document.
 */
@Composable
private fun PublicIdentityHeader(profile: PublicProfileView) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = TvSpacing.md, bottom = TvSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        PublicProfileAvatar(name = profile.name, imageUrl = profile.imageUrl)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        ) {
            Text(
                text = profile.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val levelId = profile.levelId
            if (levelId != null) {
                Text(
                    text = pluralStringResource(
                        R.plurals.profile_level_points,
                        profile.points,
                        levelLabel(levelId),
                        profile.points,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        PublicProvenanceLine(provenance = profile.provenance)
    }
}

/** Where this profile came from, as one quiet caption instead of a boxed announcement. */
@Composable
private fun PublicProvenanceLine(provenance: PublicProfileProvenance) {
    val icon = when (provenance) {
        is PublicProfileProvenance.Snapshot -> Icons.Filled.History
        PublicProfileProvenance.Live -> Icons.Filled.CloudDone
    }
    val text = when (provenance) {
        is PublicProfileProvenance.Snapshot -> {
            val date = formatShareDate(provenance.createdAtMillis)
            if (date.isBlank()) {
                stringResource(R.string.public_profile_snapshot_note_undated)
            } else {
                stringResource(R.string.public_profile_snapshot_note, date)
            }
        }

        PublicProfileProvenance.Live -> stringResource(R.string.public_profile_live_note)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(PROVENANCE_ICON_SIZE),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/**
 * The counters as one calm card: big values over small captions, the badges hero's voice.
 * No per-stat tiles competing for attention — the numbers are one strip, not five boxes.
 */
@Composable
private fun PublicStatsCard(
    stats: List<PublicProfileStat>,
    onSectionClick: (String) -> Unit,
) {
    val perRow = statsPerRow(stats.size)
    TvCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            stats.chunked(perRow).forEach { rowStats ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                ) {
                    rowStats.forEach { stat ->
                        PublicStatCell(
                            stat = stat,
                            onClick = stat.sectionKey?.let { key -> { onSectionClick(key) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(perRow - rowStats.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Three counters to a row; four balance as two by two rather than a lonely last cell. */
private fun statsPerRow(count: Int): Int = if (count == FOUR_STATS) TWO_PER_ROW else THREE_PER_ROW

/**
 * One counter: the value large, its caption small and muted under it. A counter that names
 * a shelf below opens that shelf on its own screen — the ripple is its only affordance, as
 * on other tappable numbers in the app.
 */
@Composable
private fun PublicStatCell(
    stat: PublicProfileStat,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = if (onClick != null) {
            modifier.clickable(onClick = onClick)
        } else {
            modifier
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Text(
            text = stat.value.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Text(
            text = stringResource(stat.labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The snapshot's unlocked badges as the achievements rail draws them: compact tiles in a row. */
@Composable
private fun PublicBadgesRail(badgeIds: List<String>) {
    val unlocked = remember(badgeIds) { unlockedBadges(badgeIds) }
    if (unlocked.isEmpty()) return
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        items(unlocked, key = { badge -> badge.id }) { badge ->
            BadgeRailTile(
                unlocked = UnlockedBadge(
                    badgeId = badge.id,
                    tier = badge.tier,
                    unlockedAt = 0L,
                ),
            )
        }
    }
}

/**
 * The owner's picture when the source carried one, else the name's initial tile — the
 * account header's ringed avatar at hero size. A data URI is decoded locally (the image
 * loader cannot fetch those) and downsampled; anything undecodable falls back to the tile.
 */
@Composable
private fun PublicProfileAvatar(
    name: String,
    imageUrl: String?,
    size: androidx.compose.ui.unit.Dp = AVATAR_SIZE,
) {
    val ring = Modifier.border(AVATAR_RING, MaterialTheme.colorScheme.primary, CircleShape)
    when {
        imageUrl.isNullOrBlank() -> AvatarInitial(name = name, modifier = ring, size = size)
        imageUrl.startsWith(DATA_URI_PREFIX) -> DataUriAvatar(
            dataUri = imageUrl,
            name = name,
            modifier = ring,
            size = size,
        )

        else -> TvRemoteImage(
            url = imageUrl,
            contentDescription = null,
            modifier = Modifier.size(size).clip(CircleShape).then(ring),
        )
    }
}

/** The fallback tile: the name's first letter, or a person glyph for an empty name. */
@Composable
private fun AvatarInitial(
    name: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = AVATAR_SIZE,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (name.isBlank()) {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            Text(
                text = name.firstCodePointOrPlaceholder(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** A `data:image/…` avatar, decoded on a background thread into a bounded size. */
@Composable
private fun DataUriAvatar(
    dataUri: String,
    name: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = AVATAR_SIZE,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, dataUri) {
        val decoded = withContext(Dispatchers.IO) { decodeDataUri(dataUri) }
        value = decoded?.asImageBitmap()
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape).then(modifier),
        )
    } else {
        AvatarInitial(name = name, modifier = modifier, size = size)
    }
}

/** Decodes a base64 image data URI to a bounded bitmap, or null when it is not one. */
private fun decodeDataUri(dataUri: String): android.graphics.Bitmap? {
    val encoded = dataUri.substringAfter(',', missingDelimiterValue = "")
    val bytes = encoded.takeIf { it.isNotEmpty() }?.let { raw ->
        try {
            Base64.decode(raw, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val decoded = if (bytes == null || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= AVATAR_MAX_DIMENSION &&
            bounds.outHeight / (sample * 2) >= AVATAR_MAX_DIMENSION
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
    return decoded
}

/**
 * The loading skeleton at the loaded screen's own dimensions — avatar, name bars, the stats
 * card and a first screen of wide rows — so nothing jumps when the profile lands.
 */
@Composable
private fun PublicProfileSkeleton(modifier: Modifier = Modifier) {
    val loadingDescription = stringResource(R.string.public_profile_loading)
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics { contentDescription = loadingDescription },
        contentPadding = PublicContentPadding,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        userScrollEnabled = false,
    ) {
        item(key = "skeleton-identity") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = TvSpacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            ) {
                ShimmerBox(
                    modifier = Modifier.size(AVATAR_SIZE).clip(CircleShape),
                )
                ShimmerBox(
                    modifier = Modifier
                        .size(width = SKELETON_NAME_WIDTH, height = SKELETON_BAR_HEIGHT)
                        .clip(MaterialTheme.shapes.medium),
                )
                ShimmerBox(
                    modifier = Modifier
                        .size(width = SKELETON_SUBTITLE_WIDTH, height = SKELETON_BAR_HEIGHT)
                        .clip(MaterialTheme.shapes.medium),
                )
            }
        }
        item(key = "skeleton-stats") {
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SKELETON_STATS_HEIGHT)
                    .clip(MaterialTheme.shapes.large),
            )
        }
        items(count = SKELETON_ROW_COUNT) {
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ROW_POSTER_HEIGHT)
                    .clip(MaterialTheme.shapes.large),
            )
        }
    }
}

/** Opens a public title where every other row opens it: its details page, or the person. */
private fun openPublicItem(
    item: SharedContentItem,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
) {
    val person = item.personId()
    if (person != null) {
        onPersonClick(person)
    } else {
        item.toSummary()?.let(onMediaClick)
    }
}

/** The catalog entries a snapshot had unlocked, in catalog order. */
internal fun unlockedBadges(badgeIds: List<String>): List<BadgeDefinition> {
    val ids = badgeIds.toSet()
    return BadgesCatalog.all.filter { badge -> badge.id in ids }
}

/**
 * The shelf a section key names — the same key a stat carries and a heading opens — or null
 * when this profile has no such shelf (a snapshot without highlights, a token hiding lists).
 */
internal fun findPublicSection(
    sections: List<PublicProfileSection>,
    sectionKey: String,
): PublicProfileSection? = sections.firstOrNull { section -> sectionKeyOf(section) == sectionKey }

private fun sectionKeyOf(section: PublicProfileSection): String = when (section) {
    is PublicProfileSection.Titles -> section.key
    is PublicProfileSection.Badges -> SECTION_KEY_BADGES
    is PublicProfileSection.Lists -> SECTION_KEY_LISTS
    PublicProfileSection.ListsHidden -> SECTION_KEY_LISTS
}

/**
 * One shelf of the public profile on its own screen: the owner's header stays pinned above
 * it — avatar, name and provenance, compact — while the shelf's rows scroll beneath. The
 * bar's title names the shelf; back returns to the whole profile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PublicProfileSectionScreen(
    state: PublicProfileUiState,
    sectionKey: String,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
    onMediaClick: (MediaSummary) -> Unit = {},
    onPersonClick: (Long) -> Unit = {},
) {
    var selectedKey by remember(sectionKey) { mutableStateOf(sectionKey) }
    val loaded = state as? PublicProfileUiState.Loaded
    val section = loaded?.profile?.sections?.let { sections -> findPublicSection(sections, selectedKey) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = section?.sectionTitle().orEmpty(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.public_profile_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        val contentModifier = Modifier.padding(padding)
        when (state) {
            PublicProfileUiState.Loading -> PublicSectionSkeleton(modifier = contentModifier)
            PublicProfileUiState.Invalid -> PublicInvalidBox(onBack = onBack, modifier = contentModifier)
            PublicProfileUiState.Retryable -> PublicRetryBox(onRetry = onRetry, modifier = contentModifier)
            is PublicProfileUiState.Loaded -> if (section == null) {
                PublicInvalidBox(onBack = onBack, modifier = contentModifier)
            } else {
                PublicSectionBody(
                    profile = state.profile,
                    section = section,
                    selectedKey = selectedKey,
                    onSelectSection = { selectedKey = it },
                    refreshing = state.refreshing,
                    onRefresh = onRefresh,
                    onOpenItem = { item -> openPublicItem(item, onMediaClick, onPersonClick) },
                    modifier = contentModifier,
                )
            }
        }
    }
}

/** The heading a section's bar carries. */
@Composable
private fun PublicProfileSection.sectionTitle(): String = when (this) {
    is PublicProfileSection.Titles -> stringResource(headingRes)
    is PublicProfileSection.Badges -> stringResource(R.string.public_profile_badges_title)
    is PublicProfileSection.Lists -> stringResource(R.string.public_profile_lists)
    PublicProfileSection.ListsHidden -> stringResource(R.string.public_profile_lists)
}

/** The pinned header and the shelf under it; a live profile pulls to refresh here too. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PublicSectionBody(
    profile: PublicProfileView,
    section: PublicProfileSection,
    selectedKey: String,
    onSelectSection: (String) -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        PublicSectionHeader(profile = profile)
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = TvSpacing.md),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        PublicSectionSwitcher(
            sections = profile.sections,
            selectedKey = selectedKey,
            onSelectSection = onSelectSection,
        )
        val content: @Composable () -> Unit = {
            PublicSectionContent(
                profile = profile,
                section = section,
                onOpenItem = onOpenItem,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (profile.provenance is PublicProfileProvenance.Live) {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f),
            ) { content() }
        } else {
            Box(modifier = Modifier.weight(1f)) { content() }
        }
    }
}

/**
 * The shelf switcher under the header: hop between the owner's shelves without going back
 * to the overview and hunting for the next heading. Hidden when there is only one shelf.
 */
@Composable
private fun PublicSectionSwitcher(
    sections: List<PublicProfileSection>,
    selectedKey: String,
    onSelectSection: (String) -> Unit,
) {
    if (sections.size <= 1) return
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        items(sections, key = { candidate -> sectionKeyOf(candidate) }) { candidate ->
            FilterChip(
                selected = sectionKeyOf(candidate) == selectedKey,
                onClick = { onSelectSection(sectionKeyOf(candidate)) },
                label = {
                    Text(
                        text = candidate.sectionTitle(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

/** The shelf itself: wide rows, the badges grid, or the owner's lists under their names. */
@Composable
private fun PublicSectionContent(
    profile: PublicProfileView,
    section: PublicProfileSection,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (section) {
        is PublicProfileSection.Titles -> LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            items(section.items, key = { item -> item.key }) { item ->
                PublicMediaRow(
                    item = item,
                    pending = profile.pendingEnrichment,
                    onOpenItem = onOpenItem,
                )
            }
        }

        is PublicProfileSection.Badges -> BoxWithConstraints(modifier = modifier) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(badgeColumnsFor(maxWidth)),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(TvSpacing.md),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            ) {
                items(unlockedBadges(section.badgeIds), key = { badge -> badge.id }) { badge ->
                    TvBadgeCard(badge = badge, unlockedAt = null, unlocked = true)
                }
            }
        }

        is PublicProfileSection.Lists -> LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            section.lists.forEachIndexed { index, list ->
                publicListItems(
                    list = list,
                    listIndex = index,
                    pending = profile.pendingEnrichment,
                    onOpenItem = onOpenItem,
                )
            }
        }

        PublicProfileSection.ListsHidden -> Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            PublicListsHiddenLine()
        }
    }
}

/**
 * The owner's header, kept above the shelf: the ringed avatar at section size, the name,
 * and the provenance caption — who this shelf belongs to never scrolls away.
 */
@Composable
private fun PublicSectionHeader(profile: PublicProfileView) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        PublicProfileAvatar(name = profile.name, imageUrl = profile.imageUrl, size = SECTION_HEADER_AVATAR_SIZE)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        ) {
            Text(
                text = profile.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PublicProvenanceLine(provenance = profile.provenance)
        }
    }
}

/** The section screen's loading face: the pinned header's outline over a first screen of rows. */
@Composable
private fun PublicSectionSkeleton(modifier: Modifier = Modifier) {
    val loadingDescription = stringResource(R.string.public_profile_loading)
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics { contentDescription = loadingDescription },
        contentPadding = PaddingValues(TvSpacing.md),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        userScrollEnabled = false,
    ) {
        item(key = "skeleton-header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
            ) {
                ShimmerBox(modifier = Modifier.size(SECTION_HEADER_AVATAR_SIZE).clip(CircleShape))
                Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                    ShimmerBox(
                        modifier = Modifier
                            .size(width = SKELETON_NAME_WIDTH, height = SKELETON_BAR_HEIGHT)
                            .clip(MaterialTheme.shapes.medium),
                    )
                    ShimmerBox(
                        modifier = Modifier
                            .size(width = SKELETON_SUBTITLE_WIDTH, height = SKELETON_BAR_HEIGHT)
                            .clip(MaterialTheme.shapes.medium),
                    )
                }
            }
        }
        items(count = SKELETON_ROW_COUNT) {
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ROW_POSTER_HEIGHT)
                    .clip(MaterialTheme.shapes.large),
            )
        }
    }
}

/** Badges per row at the badges screen's breakpoints. */
private fun badgeColumnsFor(width: androidx.compose.ui.unit.Dp): Int = when {
    width < BADGE_MEDIUM_WIDTH -> BADGE_COLUMNS_COMPACT
    width < BADGE_EXPANDED_WIDTH -> BADGE_COLUMNS_MEDIUM
    else -> BADGE_COLUMNS_EXPANDED
}

private val PublicContentPadding = PaddingValues(
    start = TvSpacing.md,
    top = TvSpacing.xs,
    end = TvSpacing.md,
    bottom = TvSpacing.xl,
)

/** The lists row's own poster geometry: 100dp wide at 2:3, with its 4dp margins and 2dp gap. */
private val ROW_POSTER_WIDTH = 100.dp
private val ROW_POSTER_HEIGHT = ROW_POSTER_WIDTH / ROW_POSTER_RATIO + TvSpacing.xxs * 2 + 2.dp
private val ROW_MIN_HEIGHT = 144.dp
private const val ROW_POSTER_RATIO = 2f / 3f
private const val ROW_META_SEPARATOR = " · "

private const val IMDB_LOGO_RATIO = 575f / 289.83f
private val IMDB_LOGO_HEIGHT = 11.dp
private val OWNER_STAR_SIZE = 14.dp

private val SECTION_HEADER_AVATAR_SIZE = 56.dp
private val BADGE_MEDIUM_WIDTH = 600.dp
private val BADGE_EXPANDED_WIDTH = 840.dp
private const val BADGE_COLUMNS_COMPACT = 2
private const val BADGE_COLUMNS_MEDIUM = 3
private const val BADGE_COLUMNS_EXPANDED = 4

private val AVATAR_SIZE = 88.dp
private val AVATAR_RING = 2.dp
private val ICON_SIZE = 18.dp
private val PROVENANCE_ICON_SIZE = 14.dp
private val SKELETON_NAME_WIDTH = 160.dp
private val SKELETON_SUBTITLE_WIDTH = 112.dp
private val SKELETON_BAR_HEIGHT = 18.dp
private val SKELETON_STATS_HEIGHT = 104.dp

private val ROW_SHIMMER_TITLE_WIDTH = 170.dp
private val ROW_SHIMMER_META_WIDTH = 120.dp
private val ROW_SHIMMER_SCORE_WIDTH = 84.dp
private val ROW_SHIMMER_BAR_HEIGHT = 14.dp

private const val SECTION_KEY_BADGES = "badges"
private const val SECTION_KEY_LISTS = "lists"
private const val FOUR_STATS = 4
private const val TWO_PER_ROW = 2
private const val THREE_PER_ROW = 3
private const val SKELETON_ROW_COUNT = 4

private const val DATA_URI_PREFIX = "data:image/"
private const val AVATAR_MAX_DIMENSION = 256
