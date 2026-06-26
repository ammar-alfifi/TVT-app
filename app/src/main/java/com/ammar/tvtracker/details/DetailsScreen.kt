package com.ammar.tvtracker.details

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn

import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.compose.AsyncImage
import coil3.toBitmap
import com.ammar.tvtracker.core.ui.components.CastSection
import com.ammar.tvtracker.core.ui.util.EqualHeightRow
import com.ammar.tvtracker.core.ui.util.LazyEqualRow
import com.ammar.tvtracker.core.ui.util.matchRowHeight
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueShapes
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import com.ammar.tvtracker.core.ui.theme.CinematiqueTypography
import com.ammar.tvtracker.core.ui.theme.StarIcon
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import com.ammar.tvtracker.core.util.TVTrackerLogger
import com.ammar.tvtracker.core.model.MediaItem
import com.ammar.tvtracker.core.model.MediaType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailsScreen(
    mediaType: String = "movie",
    mediaId: Int = 0,
    onBack: () -> Unit = {},
    onMediaClick: (MediaItem) -> Unit = {},
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit = { _, _ -> },
    onPersonSearchClick: (personId: Int, personName: String) -> Unit = { _, _ -> },
    viewModel: DetailsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(mediaType, mediaId) {
        val type = if (mediaType == "tv") MediaType.TV else MediaType.MOVIE
        viewModel.load(type, mediaId)
    }

    var showRatingDialog by remember { mutableStateOf(false) }
    var selectedImage by remember { mutableStateOf<String?>(null) }
    var showPosterPicker by remember { mutableStateOf(false) }
    val posterPickerState by viewModel.posterPickerState.collectAsState()
    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when {
            uiState.isLoading -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            uiState.isError -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(uiState.errorMessage, color = MaterialTheme.colorScheme.error)
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 80.dp),
                ) {
                    // Hero Section
                    item { HeroSection(uiState = uiState, onBack = onBack, onChangePoster = { showPosterPicker = true }) }

                    // Quick Stats
                    item { QuickStatsBar(uiState) }

                    // Ratings Grid (TV only)
                    if (uiState.mediaType == MediaType.TV) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "تقييم الحلقات",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f),
                                )
                                SaveGridButton(uiState)
                            }
                        }
                        item { RatingsGrid(uiState, onEpisodeClick = { s, ep -> onEpisodeClick(s, ep) }) }
                    }

                    // Featured Episodes (TV only)
                    if (uiState.topEpisodes.isNotEmpty() && uiState.mediaType == MediaType.TV) {
                        item { SectionTitle("أفضل الحلقات") }
                        item { FeaturedEpisodesRow(uiState.topEpisodes, onEpisodeClick = { s, ep -> onEpisodeClick(s, ep) }) }
                        item { SectionTitle("أسوأ الحلقات") }
                        item { FeaturedEpisodesRow(uiState.worstEpisodes, onEpisodeClick = { s, ep -> onEpisodeClick(s, ep) }) }
                    }

                    // Platforms
                    if (uiState.providers.isNotEmpty()) {
                        item { SectionTitle("منصات المشاهدة") }
                        item { PlatformsRow(uiState.providers) }
                    }

                    // Networks
                    if (uiState.networks.isNotEmpty()) {
                        item { SectionTitle("الشبكات المنتجة") }
                        item { NetworksRow(uiState.networks) }
                    }

                    // External Links
                    if (uiState.imdbId != null || uiState.homepage != null) {
                        item { SectionTitle("روابط خارجية") }
                        item { ExternalLinksSection(uiState) }
                    }

                    // Cast
                    if (uiState.cast.isNotEmpty()) {
                        item { CastSection(uiState.cast, onCastClick = { member ->
                            onPersonSearchClick(member.id, member.name)
                        }) }
                    }

                    // Media Gallery
                    if (uiState.videos.isNotEmpty() || uiState.galleryImages.isNotEmpty()) {
                        item { SectionTitle("الوسائط") }
                        item { GallerySection(uiState, onMediaClick = { media ->
                            if (media.startsWith("video:")) {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${media.removePrefix("video:")}")))
                            } else {
                                selectedImage = media
                            }
                        }) }
                    }
                }

                // Floating Action Buttons
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = CinematiqueSpacing.lg, end = CinematiqueSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                ) {
                    FloatingActionButton(
                        onClick = { showRatingDialog = true },
                        containerColor = if (uiState.userRating != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(Icons.Default.Star, contentDescription = "تقييم", tint = if (uiState.userRating != null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Image viewer overlay
        selectedImage?.let { image ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(onClick = { selectedImage = null }),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = { selectedImage = null }),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }

    if (showRatingDialog) {
        FavoritePopup(
            currentRating = uiState.userRating,
            isLiked = uiState.isLiked,
            currentReview = uiState.userReview,
            watchedDate = uiState.watchedDate,
            inWatchLater = uiState.inWatchLater,
            onDismiss = { showRatingDialog = false },
            onSave = { rating, liked, review, date, watchLater ->
                viewModel.saveRating(rating, liked, review, date)
                if (watchLater != uiState.inWatchLater) viewModel.toggleWatchLater()
                showRatingDialog = false
            },
            onDelete = { viewModel.deleteRating(); showRatingDialog = false },
        )
    }

    if (showPosterPicker) {
        LaunchedEffect(showPosterPicker) {
            viewModel.loadAlternativePosters()
        }
        PosterPickerDialog(
            posters = posterPickerState.posters,
            isLoading = posterPickerState.isLoading,
            isCustom = uiState.isCustomPoster,
            onSelect = { url ->
                viewModel.setCustomPoster(url)
                showPosterPicker = false
            },
            onRemove = if (uiState.isCustomPoster) {
                { viewModel.deleteCustomPoster(); showPosterPicker = false }
            } else null,
            onDismiss = { showPosterPicker = false; viewModel.dismissPosterPicker() },
        )
    }
}

@Composable
private fun HeroSection(uiState: DetailsUiState, onBack: () -> Unit, onChangePoster: () -> Unit = {}) {
    Box(modifier = Modifier.fillMaxWidth()) {
        uiState.backdropUrl?.let { url ->
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                contentScale = ContentScale.Crop,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, MaterialTheme.colorScheme.background),
                        startY = 150f,
                    )
                ),
        )
        IconButton(
            onClick = onBack,
            modifier = Modifier.padding(CinematiqueSpacing.sm),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color.White)
        }

        // Poster + Info
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CinematiqueSpacing.lg)
                .align(Alignment.BottomCenter)
                .offset(y = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.lg),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(modifier = Modifier.fillMaxWidth(0.3f).aspectRatio(2f / 3f)) {
                AsyncImage(
                    model = uiState.posterUrl,
                    contentDescription = uiState.title,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(CinematiqueShapes.posterRadius))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(onClick = onChangePoster),
                    contentScale = ContentScale.Crop,
                )

            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = uiState.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(CinematiqueSpacing.xs))
                if (uiState.genres.isNotEmpty()) {
                    Text(
                        text = uiState.genres.joinToString(" · ") { it.name },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(CinematiqueSpacing.sm))
                if (uiState.overview.isNotBlank()) {
                    var expanded by remember { mutableStateOf(false) }
                    Text(
                        text = uiState.overview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { expanded = !expanded },
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(48.dp))
}

@Composable
private fun QuickStatsBar(uiState: DetailsUiState) {
    EqualHeightRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
    ) {
        val displayRating = uiState.normalizedRating ?: uiState.voteAverage
        StatChip(icon = Icons.Default.Star, value = String.format(Locale.US, "%.1f", displayRating), modifier = Modifier.matchRowHeight())
        val yearText = buildString {
            append(uiState.releaseDate.take(4))
            if (uiState.status.isNotBlank()) {
                val arStatus = when (uiState.status) {
                    "Returning Series" -> "مستمر"
                    "Ended" -> "مكتمل"
                    "Canceled" -> "ملغي"
                    "In Production" -> "قيد الإنتاج"
                    "Planned" -> "قادم"
                    "Released" -> "صدر"
                    else -> uiState.status
                }
                append(" ($arStatus)")
            }
        }
        StatChip(icon = Icons.Default.DateRange, value = yearText, modifier = Modifier.matchRowHeight())
        if (uiState.numberOfEpisodes > 0) {
            StatChip(icon = Icons.Default.Tv, value = "${uiState.numberOfEpisodes} حلقة", modifier = Modifier.matchRowHeight())
        }
        val runtime = uiState.episodeRunTime.firstOrNull()
        if (runtime != null) {
            StatChip(icon = Icons.Default.Schedule, value = "${runtime}د", modifier = Modifier.matchRowHeight())
        }
    }
}

@Composable
private fun StatChip(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 0.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

@Composable
private fun PlatformsRow(providers: List<DetailsRepository.ProviderItem>) {
    LazyEqualRow(
        items = providers,
        contentPadding = PaddingValues(horizontal = CinematiqueSpacing.lg),
    ) { provider ->
        Surface(
            modifier = Modifier.fillMaxHeight(),
            shape = RoundedCornerShape(15.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxHeight().padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
            ) {
                provider.logoPath?.let { logo ->
                    AsyncImage(
                        model = logo,
                        contentDescription = provider.name,
                        modifier = Modifier.size(CinematiqueSpacing.xxl).clip(RoundedCornerShape(CinematiqueShapes.metricRadius)),
                    )
                }
                Text(provider.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ExternalLinksSection(uiState: DetailsUiState) {
    val uriHandler = LocalUriHandler.current
    EqualHeightRow(
        modifier = Modifier.padding(horizontal = CinematiqueSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.md),
    ) {
        uiState.imdbId?.let { imdbId ->
            Surface(
                modifier = Modifier.matchRowHeight(),
                onClick = { uriHandler.openUri("https://www.imdb.com/title/$imdbId") },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Row(modifier = Modifier.padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.md), horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("IMDb", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        uiState.homepage?.let { homepage ->
            Surface(
                modifier = Modifier.matchRowHeight(),
                onClick = { uriHandler.openUri(homepage) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Row(modifier = Modifier.padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.md), horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("الموقع الرسمي", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    }
}

@Composable
private fun GallerySection(uiState: DetailsUiState, onMediaClick: (String) -> Unit) {
    val items = buildList {
        uiState.videos.filter { it.site == "YouTube" }.take(5).forEach { video ->
            add("video:${video.key}")
        }
        uiState.galleryImages.forEach { image ->
            add(image)
        }
    }
    if (items.isEmpty()) return
    LazyEqualRow(
        items = items,
        contentPadding = PaddingValues(horizontal = CinematiqueSpacing.lg),
    ) { item ->
        if (item.startsWith("video:")) {
            val key = item.removePrefix("video:")
            Surface(
                onClick = { onMediaClick(item) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.width(200.dp),
            ) {
                Box(modifier = Modifier.height(120.dp)) {
                    AsyncImage(
                        model = "https://img.youtube.com/vi/$key/mqdefault.jpg",
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                }
            }
        } else {
            Surface(
                onClick = { onMediaClick(item) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.width(200.dp),
            ) {
                AsyncImage(
                    model = item,
                    contentDescription = null,
                    modifier = Modifier
                        .width(200.dp)
                        .height(120.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

@Composable
private fun NetworksRow(networks: List<DetailsRepository.NetworkItem>) {
    LazyEqualRow(
        items = networks,
        contentPadding = PaddingValues(horizontal = CinematiqueSpacing.lg),
    ) { network ->
        Surface(
                modifier = Modifier.fillMaxHeight(),
                shape = RoundedCornerShape(15.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight().padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                ) {
                    network.logoPath?.let { logo ->
                        AsyncImage(
                            model = logo,
                            contentDescription = network.name,
                            modifier = Modifier.size(CinematiqueSpacing.xxl).clip(RoundedCornerShape(CinematiqueShapes.metricRadius)),
                        )
                    }
                    Text(network.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = CinematiqueSpacing.lg, vertical = CinematiqueSpacing.md),
    )
}

@Composable
private fun RatingsGrid(
    uiState: DetailsUiState,
    onSeasonClick: (Int) -> Unit = {},
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit = { _, _ -> },
) {
    val episodes = uiState.allEpisodes
    val seasonNumbers = episodes.map { it.seasonNumber }.distinct().sorted()

    if (seasonNumbers.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .padding(horizontal = CinematiqueSpacing.lg),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        return
    }

    val maxEpisodes = seasonNumbers.maxOfOrNull { s ->
        episodes.count { it.seasonNumber == s }
    } ?: 0

    val numSeasons = seasonNumbers.size
    val cellHeight = 40.dp

    Row(modifier = Modifier.padding(horizontal = CinematiqueSpacing.lg)) {
        BoxWithConstraints {
            val availWidthDp = maxWidth
            val headerW = 48.dp
            val gap = CinematiqueSpacing.xs
            val totalGaps = gap * (numSeasons - 1).coerceAtLeast(0)
            val idealCell = if (numSeasons > 0) (availWidthDp - headerW - totalGaps) / numSeasons else 48.dp
            val minCell = 32.dp
            val cellWdp = idealCell.coerceAtLeast(minCell)
            val needsScroll = idealCell < minCell

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(
                modifier = if (needsScroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                Box(modifier = Modifier.width(headerW).height(cellHeight), contentAlignment = Alignment.Center) {
                    Text("", style = MaterialTheme.typography.labelSmall)
                }
                seasonNumbers.forEach { s ->
                    Box(modifier = Modifier.width(cellWdp).height(cellHeight).clickable { onSeasonClick(s) }, contentAlignment = Alignment.Center) {
                        Text(
                            text = "S$s",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                        )
                    }
                }
            }

            for (ep in 1..maxEpisodes) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                    Box(modifier = Modifier.width(headerW).height(cellHeight), contentAlignment = Alignment.Center) {
                        Text(
                            text = "E$ep",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    seasonNumbers.forEach { s ->
                        val episode = episodes.find { it.seasonNumber == s && it.episodeNumber == ep }
                        val cellModifier = Modifier.width(cellWdp).height(cellHeight).padding(2.dp)
                        if (episode != null) {
                            val rating = episode.voteAverage
                            val isAired = isAired(episode.airDate)

                            if (rating != null && isAired) {
                                val color = ratingColor(rating)
                                Surface(
                                    modifier = cellModifier.clickable { onEpisodeClick(s, ep) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = color,
                                    tonalElevation = 0.dp,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = String.format(Locale.US, "%.1f", rating),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ratingTextColor(rating),
                                        )
                                    }
                                }
                            } else if (!isAired) {
                                Box(modifier = cellModifier, contentAlignment = Alignment.Center) {
                                    Text("-", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                                }
                            } else {
                                Surface(
                                    modifier = cellModifier,
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        } else {
                            Box(modifier = cellModifier)
                        }
                    }
                }
            }

            // Season averages row
            Spacer(Modifier.height(2.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
                Box(modifier = Modifier.width(headerW).height(cellHeight), contentAlignment = Alignment.Center) {
                    Text(
                        text = "AVG",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                seasonNumbers.forEach { s ->
                    val avg = uiState.seasonAverages[s]
                    val cellModifier = Modifier.width(cellWdp).height(cellHeight).padding(2.dp)
                    if (avg != null && avg != "-") {
                        val avgVal = avg.toDoubleOrNull() ?: 0.0
                        val color = ratingColor(avgVal)
                        Surface(
                            modifier = cellModifier,
                            shape = RoundedCornerShape(6.dp),
                            color = color,
                            tonalElevation = 0.dp,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = avg,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ratingTextColor(avgVal),
                                )
                            }
                        }
                    } else {
                        Box(modifier = cellModifier, contentAlignment = Alignment.Center) {
                            Text("-", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                        }
                    }
                }
            }
            }
            }
        }
    }
}
@Composable
private fun FeaturedEpisodesRow(
    episodes: List<DetailsRepository.EpisodeItem>,
    onEpisodeClick: (seasonNumber: Int, episodeNumber: Int) -> Unit = { _, _ -> },
) {
    LazyEqualRow(
        items = episodes,
        contentPadding = PaddingValues(horizontal = CinematiqueSpacing.lg),
    ) { episode ->
        val rating = episode.voteAverage ?: 0.0
        val color = ratingColor(rating)
        Surface(
            shape = RoundedCornerShape(CinematiqueShapes.posterRadius),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxHeight()
                .width(140.dp)
                .clickable { onEpisodeClick(episode.seasonNumber, episode.episodeNumber) },
        ) {
            Column(
                modifier = Modifier.fillMaxHeight().padding(CinematiqueSpacing.md),
            ) {
                Text(
                    text = "S${episode.seasonNumber}E${episode.episodeNumber}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(CinematiqueSpacing.xs))
                Text(
                    text = episode.name ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = RoundedCornerShape(CinematiqueShapes.metricRadius),
                    color = color,
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", rating),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = CinematiqueSpacing.md, vertical = 6.dp),
                        color = ratingTextColor(rating),
                    )
                }
            }
        }
    }
}

@Composable
private fun SaveGridButton(uiState: DetailsUiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    if (previewBitmap != null) {
        ScreenshotPreviewDialog(
            bitmap = previewBitmap!!,
            onSave = {
                val bmp = previewBitmap ?: return@ScreenshotPreviewDialog
                previewBitmap = null
                saving = true
                scope.launch(Dispatchers.IO) {
                    try {
                        saveBitmapToGallery(context, bmp, uiState.title)
                        TVTrackerLogger.i("Screenshot saved for ${uiState.title}")
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "تم حفظ الشبكة في المعرض", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        TVTrackerLogger.e("Screenshot save failed", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "فشل الحفظ: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    } finally {
                        withContext(Dispatchers.Main) { saving = false }
                    }
                }
            },
            onShare = {
                val bmp = previewBitmap ?: return@ScreenshotPreviewDialog
                previewBitmap = null
                saving = true
                scope.launch(Dispatchers.IO) {
                    try {
                        val uri = saveBitmapToGallery(context, bmp, uiState.title)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "image/*"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "مشاركة شبكة التقييمات"))
                    } catch (e: Exception) {
                        TVTrackerLogger.e("Screenshot share failed", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "فشل المشاركة: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    } finally {
                        withContext(Dispatchers.Main) { saving = false }
                    }
                }
            },
            onDismiss = { previewBitmap = null },
        )
    }

    IconButton(
        onClick = {
            saving = true
            scope.launch(Dispatchers.IO) {
                try {
                    val bitmap = captureGridScreenshot(context, uiState)
                    withContext(Dispatchers.Main) {
                        previewBitmap = bitmap
                        saving = false
                    }
                } catch (e: Exception) {
                    TVTrackerLogger.e("Screenshot capture failed", e)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "فشل التصوير: ${e.message}", Toast.LENGTH_LONG).show()
                        saving = false
                    }
                }
            }
        },
        enabled = !saving,
    ) {
        if (saving) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            Icon(Icons.Default.Download, contentDescription = "حفظ الشبكة", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun RatingsGridScreenshot(uiState: DetailsUiState, posterBitmap: Bitmap?) {
    val seasonNumbers = uiState.allEpisodes.map { it.seasonNumber }.distinct().sorted()
    val maxEpisodes = seasonNumbers.maxOfOrNull { s -> uiState.allEpisodes.count { it.seasonNumber == s } } ?: 0
    val numSeasons = seasonNumbers.size
    val posterW = if (numSeasons > 7) 160.dp else 200.dp
    val headerWdp = if (numSeasons > 8) 32.dp else if (numSeasons > 5) 40.dp else 48.dp
    val gridSpace = 540.dp - 32.dp - posterW - 16.dp - headerWdp
    val minCell = 22.dp
    val cellWdp = (gridSpace / numSeasons.coerceAtLeast(1)).coerceAtLeast(minCell)
    val cellFont = if (gridSpace / numSeasons.coerceAtLeast(1) < 28.dp) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.Black,
    ) {
        Row(
            modifier = Modifier.padding(CinematiqueSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.lg),
        ) {
            Column(
                modifier = Modifier.width(posterW),
                verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
            ) {
                if (posterBitmap != null) {
                    Image(
                        bitmap = posterBitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1A1A1A)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = Color.White.copy(alpha = 0.2f), modifier = Modifier.size(64.dp))
                    }
                }

                if (uiState.topEpisodes.isNotEmpty()) {
                    Text("أفضل الحلقات", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFF66CC00))
                    uiState.topEpisodes.take(3).forEach { ep ->
                        ScreenshotEpisodeChip(ep, Color(0xFF66CC00))
                    }
                }

                if (uiState.worstEpisodes.isNotEmpty()) {
                    Text("أسوأ الحلقات", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFFFF6633))
                    uiState.worstEpisodes.take(3).forEach { ep ->
                        ScreenshotEpisodeChip(ep, Color(0xFFFF6633))
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = uiState.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val displayRating = uiState.normalizedRating ?: uiState.voteAverage
                    ScreenshotStatItem(Icons.Default.Tv, "${uiState.numberOfEpisodes}")
                    ScreenshotStatItem(Icons.Default.CalendarMonth, uiState.releaseDate.take(4))
                    ScreenshotStatItem(Icons.Default.Star, String.format(Locale.US, "%.1f", displayRating))
                }

                Spacer(Modifier.height(CinematiqueSpacing.sm))

                Text(
                    text = uiState.overview,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.5f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(CinematiqueSpacing.md))

                val cellH = 28.dp

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(headerWdp).height(cellH))
                        seasonNumbers.forEach { s ->
                            Box(Modifier.width(cellWdp).height(cellH), contentAlignment = Alignment.Center) {
                                Text("S$s", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f))
                            }
                        }
                    }
                    for (ep in 1..maxEpisodes) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(headerWdp).height(cellH), contentAlignment = Alignment.Center) {
                                Text("E$ep", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                            }
                            seasonNumbers.forEach { s ->
                                val episode = uiState.allEpisodes.find { it.seasonNumber == s && it.episodeNumber == ep }
                                if (episode != null && episode.voteAverage != null && isAired(episode.airDate)) {
                                    val r = episode.voteAverage
                                    Box(
                                        Modifier.width(cellWdp).height(cellH).padding(CinematiqueSpacing.xs)
                                            .background(ratingColor(r), RoundedCornerShape(6.dp)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(String.format(Locale.US, "%.1f", r), style = cellFont, fontWeight = FontWeight.Bold, color = ratingTextColor(r))
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .width(cellWdp)
                                            .height(cellH)
                                            .padding(CinematiqueSpacing.xs)
                                            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(6.dp)),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(CinematiqueSpacing.xs))
                    HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.1f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(headerWdp).height(cellH), contentAlignment = Alignment.Center) {
                            Text("AVG.", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.5f))
                        }
                        seasonNumbers.forEach { s ->
                            val avg = uiState.seasonAverages[s]
                            if (avg != null && avg != "-") {
                                val avgVal = avg.toDoubleOrNull() ?: 0.0
                                Box(
                                    Modifier.width(cellWdp).height(cellH).padding(CinematiqueSpacing.xs)
                                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                        .background(ratingColor(avgVal), RoundedCornerShape(6.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(avg, style = cellFont, fontWeight = FontWeight.Bold, color = ratingTextColor(avgVal))
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .width(cellWdp)
                                        .height(cellH)
                                        .padding(CinematiqueSpacing.xs)
                                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(6.dp)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenshotStatItem(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.5f))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
    }
}

@Composable
private fun ScreenshotEpisodeChip(episode: DetailsRepository.EpisodeItem, accentColor: Color) {
    val rating = episode.voteAverage ?: 0.0
    val color = ratingColor(rating)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.White.copy(alpha = 0.05f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "S${episode.seasonNumber}E${episode.episodeNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accentColor,
                )
                Text(
                    text = episode.name ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = color,
            ) {
                Text(
                    text = String.format(Locale.US, "%.1f", rating),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    color = ratingTextColor(rating),
                )
            }
        }
    }
}

private fun isAired(airDate: String?): Boolean {
    if (airDate == null) return false
    return try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val date = sdf.parse(airDate)
        date != null && !date.after(Date())
    } catch (_: Exception) { false }
}

private suspend fun captureGridScreenshot(
    context: Context,
    uiState: DetailsUiState,
): Bitmap {
    val targetWidth = 1080
    val activity = context.getActivity()
    val decorView = activity.window.decorView as ViewGroup

    val posterBitmap = withContext(Dispatchers.IO) {
        uiState.posterUrl?.let { url ->
            try {
                val hdUrl = url.replace("/w500/", "/w780/").replace("/w185/", "/w780/")
                val loader = ImageLoader.Builder(context).build()
                val request = ImageRequest.Builder(context)
                    .data(hdUrl)
                    .allowHardware(false)
                    .build()
                val result = loader.execute(request)
                (result as? SuccessResult)?.image?.toBitmap()
            } catch (e: Exception) {
                TVTrackerLogger.w("Failed to load poster for screenshot", e)
                null
            }
        }
    }

    return withContext(Dispatchers.Main) {
        val composeView = ComposeView(context).apply {
            setContent {
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Ltr,
                    LocalDensity provides Density(2f),
                ) {
                    MaterialTheme(typography = CinematiqueTypography) {
                        RatingsGridScreenshot(uiState, posterBitmap)
                    }
                }
            }
            visibility = View.INVISIBLE
        }

        decorView.addView(composeView, ViewGroup.LayoutParams(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT))

        try {
            suspendCancellableCoroutine<Unit> { cont ->
                composeView.post { cont.resumeWith(Result.success(Unit)) }
            }

            composeView.apply {
                val wSpec = View.MeasureSpec.makeMeasureSpec(targetWidth, View.MeasureSpec.EXACTLY)
                measure(wSpec, View.MeasureSpec.UNSPECIFIED)
                val h = measuredHeight
                layout(0, 0, targetWidth, h)
            }

            Bitmap.createBitmap(targetWidth, composeView.height, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                composeView.draw(canvas)
            }
        } finally {
            decorView.removeView(composeView)
        }
    }
}

private fun Context.getActivity(): Activity {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    throw IllegalArgumentException("Context must be an Activity, got: ${this::class.qualifiedName}")
}

private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, title: String): Uri {
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val cleanTitle = title.replace("\\s+".toRegex(), "_")
    val useWebp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val ext = if (useWebp) "webp" else "png"
    val mime = if (useWebp) "image/webp" else "image/png"
    val filename = "${cleanTitle}_Ratings_$timestamp.$ext"

    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, filename)
        put(MediaStore.Images.Media.MIME_TYPE, mime)
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/TVTracker")
        put(MediaStore.Images.Media.TITLE, title)
        put(MediaStore.Images.Media.DESCRIPTION, "شبكة تقييمات $title")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IllegalStateException("فشل إنشاء ملف في المعرض")
    try {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            if (useWebp) {
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, out)
            } else {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } ?: throw IllegalStateException("فشل فتح ملف الكتابة")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        return uri
    } catch (e: Exception) {
        context.contentResolver.delete(uri, null, null)
        throw e
    }
}

private fun ratingColor(rating: Double): Color = when {
    rating >= 10.0 -> Color(0xFF64B4FF)
    rating >= 9.0 -> Color(0xFF008000)
    rating >= 8.0 -> Color(0xFF66CC00)
    rating >= 7.0 -> Color(0xFFFFCC00)
    rating >= 6.0 -> Color(0xFFFF8000)
    rating >= 4.0 -> Color(0xFFFF3333)
    else -> Color(0xFF990000)
}

private fun ratingTextColor(rating: Double): Color = when {
    rating >= 10.0 -> Color.White
    rating >= 9.0 -> Color.White
    rating >= 8.0 -> Color(0xFF1B1B1B)
    rating >= 7.0 -> Color(0xFF1B1B1B)
    rating >= 6.0 -> Color(0xFF1B1B1B)
    rating >= 4.0 -> Color.White
    else -> Color.White
}

@Composable
private fun FavoritePopup(
    currentRating: Float?,
    isLiked: Boolean,
    currentReview: String?,
    watchedDate: String?,
    inWatchLater: Boolean,
    onDismiss: () -> Unit,
    onSave: (rating: Float, liked: Boolean, review: String?, date: String?, watchLater: Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var reviewed by remember { mutableStateOf(currentRating != null) }
    var liked by remember { mutableStateOf(isLiked) }
    var rating by remember { mutableFloatStateOf(currentRating ?: 0f) }
    var reviewText by remember { mutableStateOf(currentReview ?: "") }
    var dateText by remember { mutableStateOf(watchedDate ?: "") }
    var watchLater by remember { mutableStateOf(inWatchLater) }

    val dateFormat = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Close button
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق", modifier = Modifier.size(20.dp))
                    }
                }

                // Toggle sections
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm, Alignment.CenterHorizontally),
                ) {
                    ToggleButton(selected = reviewed, icon = Icons.Default.CheckCircle, label = "شاهدته") { reviewed = !reviewed; if (!reviewed) dateText = "" }
                    ToggleButton(selected = liked, icon = Icons.Default.Favorite, label = "أعجبني") { liked = !liked }
                    ToggleButton(selected = watchLater, icon = Icons.Default.Bookmark, label = "لاحقاً") { watchLater = !watchLater }
                }

                Spacer(Modifier.height(CinematiqueSpacing.md))

                // Date picker (shown when watched)
                if (reviewed) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                    ) {
                        Icon(Icons.Default.DateRange, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Text("تاريخ المشاهدة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = {
                            val now = java.util.Date()
                            dateText = dateFormat.format(now)
                        }) {
                            Text(dateText.ifEmpty { "اليوم" }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(CinematiqueSpacing.sm))
                }

                // Rating slider
                Text("تقييمك", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(CinematiqueSpacing.xs))

                // Stars display — tappable/swipeable with quarter-star precision
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.xs),
                        modifier = Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: continue
                                    if (change.pressed) {
                                        val w = size.width.toFloat()
                                        val slotW = w / 5f
                                        val posFromLeft = (change.position.x / slotW).toInt().coerceIn(0, 4)
                                        val localX = change.position.x - posFromLeft * slotW
                                        val fraction = (localX / slotW).coerceIn(0f, 1f)
                                        val raw = (5 - posFromLeft) * 2f - fraction * 2f
                                        rating = ((raw / 0.5f).roundToInt() * 0.5f).coerceIn(0f, 10f)
                                        change.consume()
                                    }
                                }
                            }
                        },
                    ) {
                        val starsVal = rating / 2f
                        repeat(5) { i ->
                            val remaining = starsVal - i
                            StarIcon(fillFraction = remaining.coerceIn(0f, 1f), size = 40.dp)
                        }
                    }
                }
                Spacer(Modifier.height(CinematiqueSpacing.xs))
                Text(
                    "${String.format(java.util.Locale.US, "%.1f", rating)} / 10",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )

                Spacer(Modifier.height(CinematiqueSpacing.md))

                // Review textarea
                OutlinedTextField(
                    value = reviewText,
                    onValueChange = { reviewText = it },
                    label = { Text("اكتب مراجعتك هنا (اختياري)...") },
                    modifier = Modifier.fillMaxWidth().height(100.dp),
                    shape = RoundedCornerShape(12.dp),
                )

                Spacer(Modifier.height(CinematiqueSpacing.lg))

                // Save / Delete buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    if (currentRating != null || reviewed || reviewText.isNotBlank() || liked) {
                        OutlinedButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("حذف")
                        }
                    }
                    Button(onClick = { onSave(rating, liked, reviewText.ifBlank { null }, dateText.ifBlank { null }, watchLater) }) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("حفظ التغييرات")
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleButton(selected: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = CinematiqueSpacing.md, vertical = CinematiqueSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
@Composable
private fun PosterPickerDialog(
    posters: List<String>,
    isLoading: Boolean,
    isCustom: Boolean = false,
    onSelect: (String) -> Unit,
    onRemove: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(modifier = Modifier.padding(CinematiqueSpacing.lg)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "اختر البوستر",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "إغلاق")
                    }
                }

                if (isCustom && onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.padding(bottom = CinematiqueSpacing.sm),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(CinematiqueSpacing.xs))
                        Text("إزالة البوستر المخصص")
                    }
                }

                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (posters.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("لا توجد بوسترات بديلة", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(CinematiqueSpacing.sm),
                    ) {
                        items(posters) { url: String ->
                            Surface(
                                onClick = { onSelect(url) },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 100.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenshotPreviewDialog(
    bitmap: Bitmap,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(CinematiqueSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "معاينة الصورة",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(Modifier.height(CinematiqueSpacing.md))

                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "شبكة التقييمات",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Fit,
                )

                Spacer(Modifier.height(CinematiqueSpacing.lg))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    Button(onClick = onSave) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("حفظ")
                    }
                    OutlinedButton(onClick = onShare) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("مشاركة")
                    }
                }
            }
        }
    }
}

