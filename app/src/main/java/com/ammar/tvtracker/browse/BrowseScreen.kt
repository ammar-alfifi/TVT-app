package com.ammar.tvtracker.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.remember
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.ui.components.MoviePosterCard
import com.ammar.tvtracker.core.ui.util.LazyEqualRow
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import com.ammar.tvtracker.core.util.TVTrackerLogger
import java.text.NumberFormat
import kotlinx.coroutines.delay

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
        modifier = Modifier.fillMaxSize().background(CinematiqueColors.CosmicBlack),
        contentPadding = PaddingValues(bottom = 80.dp),
    ) {
        item(key = "header_popular_tv") {
            SectionHeader("\u0627\u0644\u0623\u0643\u062B\u0631 \u0634\u0647\u0631\u0629 - \u0645\u0633\u0644\u0633\u0644\u0627\u062A")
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
            SectionHeader("\u0627\u0644\u0631\u0627\u0626\u062C \u062D\u0627\u0644\u064A\u0627\u064B - \u0645\u0633\u0644\u0633\u0644\u0627\u062A")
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
            SectionHeader("\u0627\u0644\u0623\u0643\u062B\u0631 \u0634\u0647\u0631\u0629 - \u0623\u0641\u0644\u0627\u0645")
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
            SectionHeader("\u0627\u0644\u0631\u0627\u0626\u062C \u062D\u0627\u0644\u064A\u0627\u064B - \u0623\u0641\u0644\u0627\u0645")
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

    var maxHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = CinematiqueSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.md),
    ) {
        items(items) { item ->
            val displayRating = item.normalizedRating?.let { (it * 10).toInt() }
            Box(
                modifier = Modifier
                    .onSizeChanged { size ->
                        val h = with(density) { size.height.toDp() }
                        if (h > maxHeight) maxHeight = h
                    }
                    .then(if (maxHeight > 0.dp) Modifier.height(maxHeight) else Modifier),
            ) {
                MoviePosterCard(
                    modifier = Modifier.fillMaxHeight(),
                    posterUrl = item.posterPath,
                    title = item.title,
                    ratingText = displayRating?.let { NumberFormat.getPercentInstance().format(it / 100.0) } ?: item.releaseDate?.take(4),
                    onClick = { onMediaClick(item) },
                )
            }
        }
        if (isLoadingMore) {
            item {
                Box(
                    modifier = Modifier.width(60.dp).height(100.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = CinematiqueColors.ActiveAccent,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        color = CinematiqueColors.ActiveAccent,
        modifier = Modifier.padding(
            horizontal = CinematiqueSpacing.lg,
            vertical = CinematiqueSpacing.md,
        ),
    )
}

@Composable
private fun LoadingState() {
    SkeletonBrowseContent()
}

@Composable
private fun SkeletonBrowseContent() {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(CinematiqueColors.CosmicBlack),
        contentPadding = PaddingValues(bottom = 80.dp),
    ) {
        val sections = listOf(
            "\u0627\u0644\u0623\u0643\u062B\u0631 \u0634\u0647\u0631\u0629 - \u0645\u0633\u0644\u0633\u0644\u0627\u062A",
            "\u0627\u0644\u0631\u0627\u0626\u062C \u062D\u0627\u0644\u064A\u0627\u064B - \u0645\u0633\u0644\u0633\u0644\u0627\u062A",
            "\u0627\u0644\u0623\u0643\u062B\u0631 \u0634\u0647\u0631\u0629 - \u0623\u0641\u0644\u0627\u0645",
            "\u0627\u0644\u0631\u0627\u0626\u062C \u062D\u0627\u0644\u064A\u0627\u064B - \u0623\u0641\u0644\u0627\u0645",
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
    LazyEqualRow(
        items = List(7) { it },
        contentPadding = PaddingValues(horizontal = CinematiqueSpacing.lg),
    ) {
        SkeletonCard(shimmerBrush)
    }
}

@Composable
private fun SkeletonCard(shimmerBrush: Brush) {
    Box(
        modifier = Modifier
            .width(120.dp)
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(CinematiqueShapes.posterRadius))
            .background(shimmerBrush),
    )
}

@Composable
private fun rememberShimmerBrush(): Brush {
    val base = CinematiqueColors.SlateSilver.copy(alpha = 0.08f)
    val highlight = CinematiqueColors.SlateSilver.copy(alpha = 0.20f)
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
    Box(
        modifier = Modifier.fillMaxSize().background(CinematiqueColors.CosmicBlack),
        contentAlignment = Alignment.Center,
    ) {
        Text(message, color = MaterialTheme.colorScheme.error)
    }
}
