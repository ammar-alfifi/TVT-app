package com.ammar.tvtracker.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.util.TVTrackerLogger

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    onMediaClick: (MediaItem) -> Unit,
    viewModel: BrowseViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.reloadPosters()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when {
        uiState.isError -> ErrorState(uiState.errorMessage)
        uiState.sectionsLoaded == 0 -> LoadingState()
        else -> BrowseContent(uiState, onMediaClick, viewModel)
    }
}

@Composable
private fun BrowseContent(
    uiState: BrowseUiState,
    onMediaClick: (MediaItem) -> Unit,
    viewModel: BrowseViewModel,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 80.dp),
    ) {
        item(key = "header_popular_tv") {
            SectionHeader("الأكثر شهرة - مسلسلات")
        }
        item(key = "popular_tv") {
            SectionRow(
                items = uiState.popularTV,
                sectionBits = uiState.sectionsLoaded,
                sectionBit = SECTION_POPULAR_TV,
                isLoadingMore = uiState.isLoadingMorePopularTV,
                onLoadMore = viewModel::loadMorePopularTV,
                onMediaClick = onMediaClick,
            )
        }
        item(key = "header_trending_tv") {
            SectionHeader("الرائج حالياً - مسلسلات")
        }
        item(key = "trending_tv") {
            SectionRow(
                items = uiState.trendingTV,
                sectionBits = uiState.sectionsLoaded,
                sectionBit = SECTION_TRENDING_TV,
                isLoadingMore = uiState.isLoadingMoreTV,
                onLoadMore = viewModel::loadMoreTrendingTV,
                onMediaClick = onMediaClick,
            )
        }
        item(key = "header_popular_movies") {
            SectionHeader("الأكثر شهرة - أفلام")
        }
        item(key = "popular_movies") {
            SectionRow(
                items = uiState.popularMovies,
                sectionBits = uiState.sectionsLoaded,
                sectionBit = SECTION_POPULAR_MOVIES,
                isLoadingMore = uiState.isLoadingMorePopularMovies,
                onLoadMore = viewModel::loadMorePopularMovies,
                onMediaClick = onMediaClick,
            )
        }
        item(key = "header_trending_movies") {
            SectionHeader("الرائج حالياً - أفلام")
        }
        item(key = "trending_movies") {
            SectionRow(
                items = uiState.trendingMovies,
                sectionBits = uiState.sectionsLoaded,
                sectionBit = SECTION_TRENDING_MOVIES,
                isLoadingMore = uiState.isLoadingMoreMovies,
                onLoadMore = viewModel::loadMoreTrendingMovies,
                onMediaClick = onMediaClick,
            )
        }
    }
}

@Composable
private fun SectionRow(
    items: List<MediaItem>,
    sectionBits: Int,
    sectionBit: Int,
    isLoadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    onMediaClick: (MediaItem) -> Unit,
) {
    if (items.isNotEmpty()) {
        InfiniteRow(
            items = items,
            isLoadingMore = isLoadingMore,
            onLoadMore = onLoadMore,
            onMediaClick = onMediaClick,
        )
    } else if ((sectionBits and (1 shl sectionBit)) == 0) {
        SkeletonRow()
    }
}

@Composable
private fun InfiniteRow(
    items: List<MediaItem>,
    isLoadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    onMediaClick: (MediaItem) -> Unit,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(nearEnd, isLoadingMore) {
        if (nearEnd && isLoadingMore.not() && onLoadMore != null) {
            TVTrackerLogger.d("InfiniteRow: nearEnd triggered, calling onLoadMore (totalItems=${listState.layoutInfo.totalItemsCount})")
            onLoadMore()
        } else if (nearEnd && onLoadMore != null) {
            TVTrackerLogger.d("InfiniteRow: nearEnd=true but blocked by isLoadingMore=$isLoadingMore")
        }
    }

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items) { item ->
            MediaCard(item, onClick = { onMediaClick(item) })
        }
        if (isLoadingMore) {
            item {
                Box(Modifier.width(60.dp).height(100.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
fun MediaCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(120.dp)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = item.posterPath,
            contentDescription = item.title,
            modifier = Modifier
                .width(120.dp)
                .height(180.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item.releaseDate?.take(4)?.let { year ->
                Text(
                    text = year,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val displayRating = item.normalizedRating?.let { (it * 10).toInt() }
            if (displayRating != null) {
                Text(
                    text = "$displayRating%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun LoadingState() {
    SkeletonBrowseContent()
}

@Composable
private fun SkeletonBrowseContent() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 80.dp),
    ) {
        val sections = listOf(
            "الأكثر شهرة - مسلسلات",
            "الرائج حالياً - مسلسلات",
            "الأكثر شهرة - أفلام",
            "الرائج حالياً - أفلام",
        )
        sections.forEachIndexed { index, title ->
            item(key = "skeleton_header_$index") {
                SectionHeader(title)
            }
            item(key = "skeleton_row_$index") {
                SkeletonRow()
            }
        }
    }
}

@Composable
private fun SkeletonRow() {
    val shimmerBrush = rememberShimmerBrush()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(7) {
            SkeletonCard(shimmerBrush)
        }
    }
}

@Composable
private fun SkeletonCard(shimmerBrush: Brush) {
    Column(modifier = Modifier.width(120.dp)) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(180.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(shimmerBrush),
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(80.dp)
                .height(12.dp)
                .clip(MaterialTheme.shapes.small)
                .background(shimmerBrush),
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(12.dp)
                .clip(MaterialTheme.shapes.small)
                .background(shimmerBrush),
        )
    }
}

@Composable
private fun rememberShimmerBrush(): Brush {
    val base = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f)
    val highlight = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.20f)
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_translate",
    )
    return Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(translateAnim - 200f, 0f),
        end = Offset(translateAnim, 0f),
    )
}

@Composable
private fun ErrorState(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.error)
    }
}

