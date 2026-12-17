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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Favorite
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.SharedCloudList
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.model.personId
import com.alfifi.tvtracker.core.domain.model.toSummary
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.TvBadgeCard
import com.alfifi.tvtracker.core.ui.component.TvCard
import com.alfifi.tvtracker.core.ui.component.TvErrorSection
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvStateSection
import com.alfifi.tvtracker.core.ui.component.TvWideMediaRow
import com.alfifi.tvtracker.core.ui.component.TvWideMediaRowData
import com.alfifi.tvtracker.core.ui.component.TvWideMediaRowHeight
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.profile.PublicProfileImportNotice
import com.alfifi.tvtracker.feature.profile.PublicProfileProvenance
import com.alfifi.tvtracker.feature.profile.PublicProfileSection
import com.alfifi.tvtracker.feature.profile.PublicProfileStat
import com.alfifi.tvtracker.feature.profile.PublicProfileUiState
import com.alfifi.tvtracker.feature.profile.PublicProfileView
import com.alfifi.tvtracker.feature.profile.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shows the one-shot import outcome as a snackbar, then clears it from the state. */
@Composable
private fun PublicProfileImportNoticeEffect(
    state: PublicProfileUiState,
    hostState: SnackbarHostState,
    onConsume: () -> Unit,
) {
    val notice = (state as? PublicProfileUiState.Loaded)?.importNotice
    val importedText = stringResource(
        R.string.public_profile_imported,
        (notice as? PublicProfileImportNotice.Imported)?.listName.orEmpty(),
    )
    val failedText = stringResource(R.string.public_profile_import_failed)
    val currentOnConsume by rememberUpdatedState(onConsume)
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        hostState.showSnackbar(
            if (notice is PublicProfileImportNotice.Imported) importedText else failedText,
        )
        currentOnConsume()
    }
}

/**
 * «ملف عامّ» — someone else's profile, opened read-only from the link they shared: the
 * person page's scroll-aware title, the account tab's identity block, and then the shelves
 * drawn with the lists' own wide row (the same core row a custom list draws), gathered
 * behind one tab row so a sparse snapshot does not read as one endless scroll. A title
 * tap opens its real details page.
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
    onImportList: ((SharedCloudList) -> Unit)? = null,
    onConsumeImportNotice: () -> Unit = {},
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
    val snackbarHostState = remember { SnackbarHostState() }
    PublicProfileImportNoticeEffect(state, snackbarHostState, onConsumeImportNotice)
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
            onImportList = onImportList,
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
    onImportList: ((SharedCloudList) -> Unit)? = null,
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
                    onImportList = onImportList,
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

/**
 * Identity and stats stay on top; the shelves sit behind one tab row («الكل» plus one chip
 * per shelf) instead of one endless scroll, drawn as the lists' own wide rows.
 */
@Composable
private fun PublicProfileContent(
    profile: PublicProfileView,
    listState: LazyListState,
    onOpenSection: (String) -> Unit,
    onOpenItem: (SharedContentItem) -> Unit,
    modifier: Modifier = Modifier,
    onImportList: ((SharedCloudList) -> Unit)? = null,
) {
    var selectedTab by remember(profile.name, profile.provenance) { mutableStateOf<String?>(null) }
    val visibleSections = if (selectedTab == null) {
        profile.sections
    } else {
        profile.sections.filter { section -> sectionKeyOf(section) == selectedTab }
    }
    val listsSection = profile.sections.filterIsInstance<PublicProfileSection.Lists>().firstOrNull()
    val showListChips = listsSection != null && listsSection.lists.size > 1 && selectedTab == SECTION_KEY_LISTS
    var selectedListIndex by remember(profile.name, profile.provenance, selectedTab) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val listHeadingIndices = remember(profile, selectedTab, showListChips) {
        overviewListHeadingIndices(profile, visibleSections, selectedTab, showListChips)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PublicContentPadding,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        publicOverviewHeaderItems(
            profile = profile,
            selectedTab = selectedTab,
            onSelectTab = { selectedTab = it },
            onOpenSection = onOpenSection,
        )
        if (showListChips) {
            val chipLists = listsSection.lists
            if (chipLists.isNotEmpty()) {
                publicListChipsItem(
                    lists = chipLists,
                    selectedIndex = selectedListIndex,
                    onSelect = { index ->
                        selectedListIndex = index
                        val target = listHeadingIndices.getOrNull(index)
                        if (target != null) scope.launch { listState.animateScrollToItem(target) }
                    },
                )
            }
        }
        visibleSections.forEach { section ->
            publicSectionItems(
                section = section,
                showHeading = selectedTab == null,
                pending = profile.pendingEnrichment,
                onOpenSection = onOpenSection,
                onOpenItem = onOpenItem,
                onImportList = onImportList,
            )
        }
    }
}

/** Identity, stats and the shelf switcher at the top of the overview scroll. */
private fun LazyListScope.publicOverviewHeaderItems(
    profile: PublicProfileView,
    selectedTab: String?,
    onSelectTab: (String?) -> Unit,
    onOpenSection: (String) -> Unit,
) {
    item(key = "identity") { PublicIdentityHeader(profile = profile) }
    if (profile.stats.isNotEmpty()) {
        item(key = "stats") {
            PublicStatsCard(stats = profile.stats, onSectionClick = onOpenSection)
        }
    }
    if (profile.sections.size > 1) {
        item(key = "tabs") {
            PublicOverviewTabs(
                sections = profile.sections,
                selectedKey = selectedTab,
                onSelect = onSelectTab,
            )
        }
    }
}

/** The overview's shelf switcher: «الكل» redraws every shelf; a shelf chip shows only its own. */
@Composable
private fun PublicOverviewTabs(
    sections: List<PublicProfileSection>,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        contentPadding = PaddingValues(vertical = TvSpacing.xxs),
    ) {
        item(key = "tab:all") {
            FilterChip(
                selected = selectedKey == null,
                onClick = { onSelect(null) },
                label = { Text(text = stringResource(R.string.public_profile_tab_all)) },
            )
        }
        items(sections, key = { section -> "tab:${sectionKeyOf(section)}" }) { section ->
            FilterChip(
                selected = selectedKey == sectionKeyOf(section),
                onClick = { onSelect(sectionKeyOf(section)) },
                label = { Text(text = section.sectionTitle()) },
            )
        }
    }
}

/**
 * The per-list switcher: hop between the owner's lists by name instead of scrolling the
 * whole stack. Hidden when there is only one list to hop to.
 */
@Composable
private fun PublicListChips(
    lists: List<SharedCloudList>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    contentPadding: PaddingValues = PaddingValues(vertical = TvSpacing.xxs),
) {
    val rowState = rememberLazyListState()
    LaunchedEffect(selectedIndex) {
        rowState.animateScrollToItem(selectedIndex.coerceAtLeast(0))
    }
    LazyRow(
        state = rowState,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        contentPadding = contentPadding,
    ) {
        itemsIndexed(lists, key = { index, _ -> "list-chip:$index" }) { index, list ->
            FilterChip(
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                label = {
                    Text(
                        text = list.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}

/** The sticky per-list switcher row inside the overview column (lists tab only). */
@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.publicListChipsItem(
    lists: List<SharedCloudList>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    stickyHeader(key = "lists-chips") {
        Box(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
            PublicListChips(lists = lists, selectedIndex = selectedIndex, onSelect = onSelect)
        }
    }
}

/**
 * Where each owner's-list heading sits in the overview column (identity, stats, tabs and
 * the sticky chips row first), so a list chip can scroll straight to its list.
 */
private fun overviewListHeadingIndices(
    profile: PublicProfileView,
    visibleSections: List<PublicProfileSection>,
    selectedTab: String?,
    showListChips: Boolean,
): List<Int> {
    val indices = mutableListOf<Int>()
    var index = if (profile.stats.isNotEmpty()) 2 else 1
    if (profile.sections.size > 1) index++
    if (showListChips) index++
    for (section in visibleSections) {
        when (section) {
            is PublicProfileSection.Titles -> {
                if (selectedTab == null) index++
                index += section.items.size
            }
            is PublicProfileSection.Badges -> {
                if (selectedTab == null) index++
                index++
            }
            is PublicProfileSection.Lists -> {
                if (selectedTab == null) index++
                section.lists.forEach { list ->
                    indices += index
                    index += 1 + list.items.size
                }
            }
            PublicProfileSection.ListsHidden -> index++
        }
    }
    return indices
}

/** One shelf of the scroll: its sticky heading (overview only), then whatever it carries. */
@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.publicSectionItems(
    section: PublicProfileSection,
    showHeading: Boolean,
    pending: Boolean,
    onOpenSection: (String) -> Unit,
    onOpenItem: (SharedContentItem) -> Unit,
    onImportList: ((SharedCloudList) -> Unit)? = null,
) {
    when (section) {
        is PublicProfileSection.Titles -> {
            if (showHeading) {
                stickyHeader(key = "heading:${section.key}") {
                    PublicSectionHeading(
                        title = stringResource(section.headingRes),
                        count = section.items.size,
                        onOpen = { onOpenSection(section.key) },
                    )
                }
            }
            items(section.items, key = { item -> "${section.key}:${item.key}" }) { item ->
                PublicWideRow(item = item, pending = pending, onOpenItem = onOpenItem)
            }
        }

        is PublicProfileSection.Badges -> {
            if (showHeading) {
                stickyHeader(key = "heading:badges") {
                    PublicSectionHeading(
                        title = stringResource(R.string.public_profile_badges_title),
                        count = section.badgeIds.size,
                        onOpen = { onOpenSection(SECTION_KEY_BADGES) },
                    )
                }
            }
            item(key = "badges") {
                PublicBadgesRail(badgeIds = section.badgeIds)
            }
        }

        is PublicProfileSection.Lists -> {
            if (showHeading) {
                stickyHeader(key = "heading:lists") {
                    PublicSectionHeading(
                        title = stringResource(R.string.public_profile_lists),
                        count = section.lists.size,
                        onOpen = { onOpenSection(SECTION_KEY_LISTS) },
                    )
                }
            }
            section.lists.forEachIndexed { index, list ->
                publicListItems(
                    list = list,
                    listIndex = index,
                    pending = pending,
                    onOpenItem = onOpenItem,
                    onImportList = onImportList,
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

/**
 * One shared title as the lists draw it: the wide row the custom lists use, fed from the
 * snapshot's own fields — nothing of our own in the drawing, so a shared title and a
 * shelved title are the same row everywhere.
 */
@Composable
private fun PublicWideRow(
    item: SharedContentItem,
    pending: Boolean,
    onOpenItem: (SharedContentItem) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        val genre = item.genreIds.firstOrNull()
            ?.let { genreId -> genreLabel(genreId, "") }
            ?.takeIf { it.isNotBlank() }
        val subtitle = listOfNotNull(item.workTitle?.takeIf { it.isNotBlank() }, genre)
            .joinToString(" · ")
            .takeIf { it.isNotBlank() }
        val displayTitle = item.title?.takeIf { it.isNotBlank() }
            ?: if (pending) "" else publicItemFallbackTitle(item)
        TvWideMediaRow(
            data = TvWideMediaRowData(
                title = displayTitle,
                subtitle = subtitle,
                metaText = publicItemMetaText(item),
                posterPath = item.posterPath,
                secondaryPosterPath = item.secondaryPosterPath,
                backdropPath = item.backdropPath,
                publicRating = item.imdbRating,
                personalRating = item.rating,
                review = item.review,
                isLiked = item.isLiked,
            ),
            onClick = { onOpenItem(item) },
            pending = pending,
            imdbDescription = item.imdbRating?.takeIf { it > 0.0 }?.let { rating ->
                stringResource(R.string.public_profile_imdb_desc, RatingFormat.oneDecimal(rating))
            },
            likedDescription = if (item.isLiked) {
                stringResource(R.string.public_profile_liked_desc)
            } else {
                null
            },
            ratingDescription = item.rating?.takeIf { it > 0.0 }?.let { rating ->
                stringResource(
                    R.string.public_profile_rating_desc,
                    RatingFormat.oneDecimal(rating),
                    PUBLIC_RATING_SCALE_MAX.toString(),
                )
            },
        )
    }
}

/** The web's 0-10 personal rating scale, named for the row's accessibility line. */
private const val PUBLIC_RATING_SCALE_MAX = 10

/** The label an untitled episode or season draws until (or unless) enrichment names it. */
@Composable
private fun publicItemFallbackTitle(item: SharedContentItem): String = when (
    val ref = parseListItemKey(item.key)
) {
    is ListItemRef.Episode -> stringResource(
        R.string.public_profile_episode_fallback,
        ref.episodeNumber,
    )
    is ListItemRef.Season -> stringResource(
        R.string.public_profile_season_fallback,
        ref.seasonNumber,
    )
    else -> item.title.orEmpty()
}

/** Age rating, length and year — one quiet metadata line, missing pieces dropped. */
@Composable
private fun publicItemMetaText(item: SharedContentItem): String? {
    val pieces = buildList {
        item.ageRating?.takeIf { it.isNotBlank() }?.let(::add)
        item.runtimeMinutes?.takeIf { it > 0 }?.let {
            add(stringResource(R.string.public_profile_row_minutes, it.toString()))
        }
        item.year?.let { add(it.toString()) }
    }
    return pieces.joinToString(ROW_META_SEPARATOR).takeIf { pieces.isNotEmpty() }
}

/** One owner's list inside the scroll: its name and count over its wide rows. */
private fun LazyListScope.publicListItems(
    list: SharedCloudList,
    listIndex: Int,
    pending: Boolean,
    onOpenItem: (SharedContentItem) -> Unit,
    onImportList: ((SharedCloudList) -> Unit)? = null,
) {
    item(key = "list-heading:$listIndex") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = TvSpacing.md, bottom = TvSpacing.xxs),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = list.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listMetaLine(list),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onImportList != null) {
                TextButton(onClick = { onImportList(list) }) {
                    Text(text = stringResource(R.string.public_profile_import_list))
                }
            }
        }
    }
    items(list.items, key = { item -> "list$listIndex:${item.key}" }) { item ->
        PublicWideRow(item = item, pending = pending, onOpenItem = onOpenItem)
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

/**
 * The list's summary line, in the same shape the owner's list screen writes it: the item count,
 * then how many seasons and episodes it holds (each only when it holds any).
 */
@Composable
private fun listMetaLine(list: SharedCloudList): String {
    val refs = list.items.mapNotNull { item -> parseListItemKey(item.key) }
    val seasons = refs.count { ref -> ref is ListItemRef.Season }
    val episodes = refs.count { ref -> ref is ListItemRef.Episode }
    return listOfNotNull(
        pluralStringResource(R.plurals.public_profile_list_items, list.itemCount, list.itemCount),
        if (seasons > 0) {
            pluralStringResource(R.plurals.public_profile_seasons_count, seasons, seasons)
        } else {
            null
        },
        if (episodes > 0) {
            pluralStringResource(R.plurals.public_profile_episodes_count, episodes, episodes)
        } else {
            null
        },
    ).joinToString(" · ")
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
 * The counters as one calm card: an icon medallion over the value and its caption, cells
 * parted by hairlines — one strip, not five boxes, but each number now reads at a glance.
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
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    rowStats.forEachIndexed { index, stat ->
                        if (index > 0) {
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(STAT_DIVIDER_HEIGHT)
                                    .background(MaterialTheme.colorScheme.outlineVariant),
                            )
                        }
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

/** The medallion glyph each counter carries, by the caption it already shows. */
private fun statIcon(labelRes: Int): androidx.compose.ui.graphics.vector.ImageVector = when (labelRes) {
    R.string.profile_stat_watched -> Icons.Filled.History
    R.string.profile_stat_rated -> Icons.Filled.Star
    R.string.profile_stat_liked -> Icons.Filled.Favorite
    R.string.profile_stat_watchlist -> Icons.Filled.Bookmark
    R.string.profile_stat_badges -> Icons.Filled.EmojiEvents
    R.string.public_profile_lists -> Icons.AutoMirrored.Filled.List
    else -> Icons.Filled.Star
}

/** Three counters to a row; four balance as two by two rather than a lonely last cell. */
private fun statsPerRow(count: Int): Int = if (count == FOUR_STATS) TWO_PER_ROW else THREE_PER_ROW

/**
 * One counter: its medallion, the value large under it, its caption small and muted. A
 * counter that names a shelf below opens that shelf on its own screen, and its value takes
 * the primary colour so the affordance reads before the tap, as on other tappable numbers.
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
        Box(
            modifier = Modifier
                .size(STAT_MEDALLION_SIZE)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = statIcon(stat.labelRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(ICON_SIZE),
            )
        }
        Text(
            text = stat.value.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = if (onClick != null) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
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
        item(key = "skeleton-identity") { SkeletonIdentityBlock() }
        item(key = "skeleton-stats") {
            SkeletonBlock(height = SKELETON_STATS_HEIGHT, shape = MaterialTheme.shapes.large)
        }
        item(key = "skeleton-tabs") {
            Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs)) {
                repeat(SKELETON_TAB_COUNT) {
                    SkeletonBlock(
                        width = SKELETON_TAB_WIDTH,
                        height = SKELETON_TAB_HEIGHT,
                        shape = MaterialTheme.shapes.large,
                    )
                }
            }
        }
        items(count = SKELETON_ROW_COUNT) {
            SkeletonBlock(height = TvWideMediaRowHeight, shape = MaterialTheme.shapes.large)
        }
    }
}

@Composable
private fun SkeletonIdentityBlock() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = TvSpacing.md, bottom = TvSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        ShimmerBox(modifier = Modifier.size(AVATAR_SIZE).clip(CircleShape))
        SkeletonBar(SKELETON_NAME_WIDTH)
        SkeletonBar(SKELETON_SUBTITLE_WIDTH)
        SkeletonBar(SKELETON_PROVENANCE_WIDTH)
    }
}

@Composable
private fun SkeletonBar(width: androidx.compose.ui.unit.Dp) {
    ShimmerBox(
        modifier = Modifier
            .size(width = width, height = SKELETON_BAR_HEIGHT)
            .clip(MaterialTheme.shapes.medium),
    )
}

@Composable
private fun SkeletonBlock(
    height: androidx.compose.ui.unit.Dp,
    shape: androidx.compose.ui.graphics.Shape,
    width: androidx.compose.ui.unit.Dp? = null,
) {
    val modifier = if (width == null) {
        Modifier.fillMaxWidth().height(height)
    } else {
        Modifier.size(width = width, height = height)
    }
    ShimmerBox(modifier = modifier.clip(shape))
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
    onImportList: ((SharedCloudList) -> Unit)? = null,
    onConsumeImportNotice: () -> Unit = {},
) {
    var selectedKey by remember(sectionKey) { mutableStateOf(sectionKey) }
    val loaded = state as? PublicProfileUiState.Loaded
    val section = loaded?.profile?.sections?.let { sections -> findPublicSection(sections, selectedKey) }
    val snackbarHostState = remember { SnackbarHostState() }
    PublicProfileImportNoticeEffect(state, snackbarHostState, onConsumeImportNotice)
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
                    onImportList = onImportList,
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
    onImportList: ((SharedCloudList) -> Unit)? = null,
) {
    val listState = remember(selectedKey) { LazyListState() }
    val scope = rememberCoroutineScope()
    var selectedListIndex by remember(selectedKey) { mutableIntStateOf(0) }
    val listsSection = section as? PublicProfileSection.Lists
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
        if (listsSection != null && listsSection.lists.size > 1) {
            PublicListChips(
                lists = listsSection.lists,
                selectedIndex = selectedListIndex,
                contentPadding = PaddingValues(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
                onSelect = { index ->
                    selectedListIndex = index
                    scope.launch {
                        listState.animateScrollToItem(listHeadingIndex(listsSection.lists, index))
                    }
                },
            )
        }
        val content: @Composable () -> Unit = {
            PublicSectionContent(
                section = section,
                pending = profile.pendingEnrichment,
                onOpenItem = onOpenItem,
                onImportList = onImportList,
                listState = listState,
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

/** Where one owner's-list heading sits inside the section column. */
private fun listHeadingIndex(lists: List<SharedCloudList>, targetIndex: Int): Int =
    lists.take(targetIndex).sumOf { list -> 1 + list.items.size }

/** The shelf itself: wide rows, the badges grid, or the owner's lists under their names. */
@Composable
private fun PublicSectionContent(
    section: PublicProfileSection,
    pending: Boolean,
    onOpenItem: (SharedContentItem) -> Unit,
    onImportList: ((SharedCloudList) -> Unit)?,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    when (section) {
        is PublicProfileSection.Titles -> LazyColumn(
            state = listState,
            modifier = modifier,
            contentPadding = PaddingValues(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            items(section.items, key = { item -> item.key }) { item ->
                PublicWideRow(item = item, pending = pending, onOpenItem = onOpenItem)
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
            state = listState,
            modifier = modifier,
            contentPadding = PaddingValues(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            section.lists.forEachIndexed { index, list ->
                publicListItems(
                    list = list,
                    listIndex = index,
                    pending = pending,
                    onOpenItem = onOpenItem,
                    onImportList = onImportList,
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
                    .height(TvWideMediaRowHeight)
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

private val STAT_MEDALLION_SIZE = 36.dp
private val STAT_DIVIDER_HEIGHT = 44.dp

private const val ROW_META_SEPARATOR = " · "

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
private val SKELETON_PROVENANCE_WIDTH = 148.dp
private val SKELETON_BAR_HEIGHT = 18.dp
private val SKELETON_STATS_HEIGHT = 208.dp
private val SKELETON_TAB_WIDTH = 72.dp
private val SKELETON_TAB_HEIGHT = 32.dp
private const val SKELETON_TAB_COUNT = 3

private const val SECTION_KEY_BADGES = "badges"
private const val SECTION_KEY_LISTS = "lists"
private const val FOUR_STATS = 4
private const val TWO_PER_ROW = 2
private const val THREE_PER_ROW = 3
private const val SKELETON_ROW_COUNT = 4

private const val DATA_URI_PREFIX = "data:image/"
private const val AVATAR_MAX_DIMENSION = 256
