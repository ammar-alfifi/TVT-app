package com.alfifi.tvtracker.feature.details.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.ui.component.StarRatingDisplay
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.component.TvSwitch
import com.alfifi.tvtracker.core.ui.component.rememberPosterUrl
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.share.ShareImageWriter
import com.alfifi.tvtracker.core.ui.share.copyToClipboard
import com.alfifi.tvtracker.core.ui.share.shareImage
import com.alfifi.tvtracker.core.ui.share.shareText
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SeasonRatingPoint
import com.alfifi.tvtracker.feature.details.ShareInsights
import kotlinx.coroutines.launch

/**
 * Shares the title as its episode-ratings chart (series with ratings) or as the poster
 * card (movies and series without episode ratings), in the same bottom sheet every other
 * details action opens from. A series that has both can switch: the chart used to be forced
 * on it, so recommending the show itself meant cropping the ratings grid.
 *
 * The owner picks what the card carries (artwork, review/overview, scores) and the choice
 * applies to the picture and to the shared text alike. Every exit carries the same text
 * payload (see [ShareInsights.shareText]); the image exits add the rendered card, and the
 * gallery exit saves that card as a PNG. Failures toast here: a snackbar in the host
 * scaffold sits behind this sheet's window and would never be seen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("LongMethod", "CyclomaticComplexMethod")
fun MediaShareSheet(
    details: MediaDetails,
    state: DetailsUiState,
    onDismiss: () -> Unit,
    onCopySuccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val graphicsLayer = rememberGraphicsLayer()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val link = ShareInsights.shareLink(details)

    // The export is handed to other apps (and upscaled there), so it asks TMDB for the
    // larger poster bucket instead of the w342 every in-app card settles for.
    val posterUrl = rememberPosterUrl(
        details.mediaType,
        details.mediaId,
        details.posterPath,
        size = TmdbImages.POSTER_LARGE_SIZE,
    )
    val posterPainter = rememberRemotePainter(posterUrl)
    val backdropUrl = TmdbImages.backdrop(details.backdropPath)
    var includeArt by remember(details.mediaId, details.mediaType) {
        mutableStateOf(details.backdropPath != null)
    }
    var includeBody by remember(details.mediaId, details.mediaType) { mutableStateOf(true) }
    var includeScores by remember(details.mediaId, details.mediaType) { mutableStateOf(true) }
    val showArt = includeArt && backdropUrl != null
    val backdropPainter = rememberRemotePainter(if (showArt) backdropUrl else null)

    val seasonPoints = DetailsInsights.seasonRatingAverages(details.seasons, state.episodeRatings)
    val chartAvailable = details.isSeries && seasonPoints.isNotEmpty()
    var chart by remember(details.mediaId, details.mediaType, chartAvailable) {
        mutableStateOf(chartAvailable)
    }
    val effectiveChart = chart && chartAvailable
    // The whole series is fitted into the card (cells shrink past its bounds); only a series
    // too large even at minimum cell sizes is cut, and the layout says what is shown.
    val chartLayout = if (effectiveChart) {
        shareChartLayout(seasonPoints.size, shareChartRows(details, seasonPoints))
    } else {
        null
    }
    val chartStats = remember(seasonPoints, state.episodeStates) {
        ShareInsights.chartStats(seasonPoints, state.episodeStates)
    }
    val showChartStats = includeScores && chartStats != null
    // Both card variants carry the poster (and the title card its backdrop), so wait for Coil
    // to land them before enabling the image exits: a share must never ship a blank hero.
    // The chart card never draws the backdrop, so it must not wait on it either.
    val imagesReady = posterPainter.settled(posterUrl) &&
        (effectiveChart || backdropPainter.settled(if (showArt) backdropUrl else null))

    val typeLabel = stringResource(
        if (details.isSeries) {
            R.string.details_share_type_series
        } else {
            R.string.details_share_type_movie
        },
    )
    val metaLine = listOfNotNull(
        typeLabel,
        details.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() },
        details.genres.take(GENRE_LIMIT).joinToString(BYLINE_SEPARATOR) { it.name }
            .takeIf { it.isNotBlank() },
        shareScale(details),
    ).joinToString(BYLINE_SEPARATOR)
    val progressFraction = if (details.isSeries) {
        ShareInsights.watchedFraction(state.watchedEpisodes, details.numberOfEpisodes)
    } else {
        null
    }
    val totalEpisodes = details.numberOfEpisodes
    val progressLabel = if (progressFraction != null && totalEpisodes != null) {
        pluralStringResource(
            R.plurals.details_share_watched_part,
            state.watchedEpisodes,
            state.watchedEpisodes,
            totalEpisodes,
        )
    } else {
        null
    }
    val textPayload = ShareInsights.shareText(
        details = details,
        link = link,
        metaLine = metaLine,
        userRating = if (includeScores) state.userRating else null,
        review = if (includeBody) state.userState?.review else null,
        watched = state.watched,
        myRatingFormat = stringResource(R.string.details_share_my_rating),
        imdbFormat = stringResource(R.string.details_share_imdb_score),
        watchedLabel = stringResource(R.string.details_share_watched_badge),
        showImdbScore = includeScores,
        likedLabel = stringResource(R.string.details_share_liked).takeIf { state.liked },
        progressLabel = progressLabel,
    )
    val fileName = ShareInsights.shareFileName(details)
    val shareTitle = stringResource(R.string.details_share_title)
    val failedMessage = stringResource(R.string.details_share_failed)
    val savedMessage = stringResource(R.string.details_share_saved)

    var busy by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<Bitmap?>(null) }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    suspend fun captureBitmap(): Bitmap? = runCatching {
        graphicsLayer.toImageBitmap().asAndroidBitmap()
    }.getOrNull()

    fun saveBitmap(bitmap: Bitmap) {
        scope.launch {
            busy = true
            val saved = ShareImageWriter.saveToGallery(context, bitmap, fileName)
            busy = false
            toast(if (saved) savedMessage else failedMessage)
        }
    }

    // Only API 28 and below need the runtime permission; the manifest caps it there.
    val storageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val bitmap = pendingSave
        pendingSave = null
        if (granted) bitmap?.let { saveBitmap(it) } else toast(failedMessage)
    }

    fun shareBitmap() {
        scope.launch {
            busy = true
            val written = captureBitmap()?.let { ShareImageWriter.write(context, it, fileName) }
            // Awaited: shareImage discards the temp card once the sheet returns, and
            // reports false when the sheet could not open, which reads as a failed share.
            val launched = written != null &&
                shareImage(context, written, textPayload, dialogTitle = shareTitle)
            busy = false
            if (!launched) toast(failedMessage)
        }
    }

    fun saveCard() {
        scope.launch {
            val bitmap = captureBitmap()
            if (bitmap == null) {
                toast(failedMessage)
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingSave = bitmap
                storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                saveBitmap(bitmap)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .fillMaxWidth()
                .widthIn(max = SHEET_MAX_WIDTH)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = TvSpacing.lg)
                .padding(bottom = TvSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
        ) {
            Text(
                text = stringResource(R.string.details_share_title),
                style = MaterialTheme.typography.titleLarge,
            )
            if (chartAvailable) {
                TvSegmentedControl(
                    labels = listOf(
                        stringResource(R.string.details_share_mode_poster),
                        stringResource(R.string.details_share_mode_chart),
                    ),
                    selectedIndex = if (effectiveChart) 1 else 0,
                    onSelect = { chart = it == 1 },
                    icons = listOf(Icons.Filled.Image, Icons.Filled.Star),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            CardPreview(
                details = details,
                state = state,
                posterPainter = posterPainter,
                backdropPainter = backdropPainter,
                seasonPoints = seasonPoints,
                chart = effectiveChart,
                chartLayout = chartLayout,
                showChartStats = showChartStats,
                showArt = showArt,
                includeBody = includeBody,
                includeScores = includeScores,
                imagesReady = imagesReady,
                graphicsLayer = graphicsLayer,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(
                        if (effectiveChart) {
                            R.string.details_share_note
                        } else {
                            R.string.details_share_note_plain
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (chartLayout?.truncated == true) {
                    Text(
                        text = stringResource(
                            R.string.details_share_chart_truncated,
                            chartLayout.shownColumns,
                            chartLayout.shownRows,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            ShareOptionsSection(
                hasBackdrop = backdropUrl != null,
                includeArt = includeArt,
                includeBody = includeBody,
                includeScores = includeScores,
                onIncludeArtChange = { includeArt = it },
                onIncludeBodyChange = { includeBody = it },
                onIncludeScoresChange = { includeScores = it },
            )
            Button(
                onClick = { shareBitmap() },
                enabled = imagesReady && !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(BUSY_INDICATOR_SIZE),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(imageVector = Icons.Filled.Image, contentDescription = null)
                }
                Spacer(modifier = Modifier.width(TvSpacing.xs))
                Text(text = stringResource(R.string.details_share_image_action))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                OutlinedButton(
                    onClick = { saveCard() },
                    enabled = imagesReady && !busy,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(imageVector = Icons.Filled.Download, contentDescription = null)
                    Spacer(modifier = Modifier.width(TvSpacing.xs))
                    Text(
                        text = stringResource(R.string.details_share_save_image),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = { shareText(context, textPayload) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(imageVector = Icons.Filled.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(TvSpacing.xs))
                    Text(
                        text = stringResource(R.string.details_share_text_action),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(
                onClick = {
                    copyToClipboard(context, CARD_CLIP_LABEL, textPayload)
                    onCopySuccess()
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(imageVector = Icons.Filled.ContentCopy, contentDescription = null)
                Spacer(modifier = Modifier.width(TvSpacing.xs))
                Text(text = stringResource(R.string.details_share_copy_text))
            }
        }
    }
}

/** What the exported card carries; every switch writes through to the picture and the text. */
@Composable
private fun ShareOptionsSection(
    hasBackdrop: Boolean,
    includeArt: Boolean,
    includeBody: Boolean,
    includeScores: Boolean,
    onIncludeArtChange: (Boolean) -> Unit,
    onIncludeBodyChange: (Boolean) -> Unit,
    onIncludeScoresChange: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.details_share_options_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(bottom = TvSpacing.xxs),
        )
        if (hasBackdrop) {
            ShareOptionRow(
                label = stringResource(R.string.details_share_include_art),
                checked = includeArt,
                onCheckedChange = onIncludeArtChange,
            )
        }
        ShareOptionRow(
            label = stringResource(R.string.details_share_include_body),
            checked = includeBody,
            onCheckedChange = onIncludeBodyChange,
        )
        ShareOptionRow(
            label = stringResource(R.string.details_share_include_scores),
            checked = includeScores,
            onCheckedChange = onIncludeScoresChange,
        )
    }
}

@Composable
private fun ShareOptionRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(text = label) },
        trailingContent = {
            TvSwitch(checked = checked, onCheckedChange = onCheckedChange)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
    )
}

/**
 * The scale segment of the share meta line: a movie's runtime, a series' season and
 * episode counts in proper plurals. Absent numbers stay absent — never a fabricated 0.
 */
@Composable
private fun shareScale(details: MediaDetails): String? = if (details.isSeries) {
    listOfNotNull(
        details.numberOfSeasons?.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.details_share_seasons_part, it, it)
        },
        details.numberOfEpisodes?.takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.details_share_episodes_part, it, it)
        },
    ).joinToString(BYLINE_SEPARATOR).takeIf { it.isNotBlank() }
} else {
    details.runtime?.takeIf { it > 0 }?.let { formatDuration(it) }
}

@Composable
private fun rememberRemotePainter(url: String?): AsyncImagePainter {
    val context = LocalContext.current
    val request = remember(url) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(false)
            .build()
    }
    return rememberAsyncImagePainter(model = request)
}

/** True once the painter has drawn something or failed; a null URL needs no wait at all. */
private fun AsyncImagePainter.settled(url: String?): Boolean =
    url == null ||
        state is AsyncImagePainter.State.Success ||
        state is AsyncImagePainter.State.Error

@Suppress("LongMethod")
@Composable
private fun CardPreview(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    backdropPainter: AsyncImagePainter,
    seasonPoints: List<SeasonRatingPoint>,
    chart: Boolean,
    chartLayout: ShareChartLayout?,
    showChartStats: Boolean,
    showArt: Boolean,
    includeBody: Boolean,
    includeScores: Boolean,
    imagesReady: Boolean,
    graphicsLayer: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    val cardWidth = if (chartLayout != null) SHARE_CHART_WIDTH else TITLE_CARD_WIDTH
    val cardHeight = chartLayout?.let { shareChartHeight(it, showChartStats) } ?: TITLE_CARD_HEIGHT
    var previewBitmap by remember(chart) { mutableStateOf<ImageBitmap?>(null) }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val widthScale = (maxWidth / cardWidth).coerceAtMost(1f)
        val heightScale = if (chart) {
            (PREVIEW_MAX_HEIGHT / cardHeight).coerceAtMost(1f)
        } else {
            1f
        }
        val scale = minOf(widthScale, heightScale)
        Box(modifier = Modifier.size(cardWidth * scale, cardHeight * scale)) {
            // The card is laid out at export size and clipped to the preview viewport; the
            // recorder still captures all of it. The bitmap below is what the user sees, so the
            // preview never crops the chart or depends on graphics-layer pivot bookkeeping.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
            ) {
                Box(
                    modifier = Modifier
                        .requiredSize(cardWidth, cardHeight)
                        .drawWithContent {
                            graphicsLayer.record { this@drawWithContent.drawContent() }
                            drawLayer(graphicsLayer)
                        },
                ) {
                    if (chartLayout != null) {
                        ShareChartCard(
                            details = details,
                            state = state,
                            posterPainter = posterPainter,
                            seasonPoints = seasonPoints,
                            layout = chartLayout,
                            showStats = showChartStats,
                        )
                    } else {
                        ShareTitleCard(
                            details = details,
                            state = state,
                            posterPainter = posterPainter,
                            backdropPainter = backdropPainter,
                            showArt = showArt,
                            includeBody = includeBody,
                            includeScores = includeScores,
                        )
                    }
                }
            }
            val bitmap = previewBitmap
            if (bitmap == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            } else {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
    LaunchedEffect(
        chart,
        chartLayout,
        imagesReady,
        state.episodeRatings,
        showArt,
        includeBody,
        includeScores,
        showChartStats,
    ) {
        if (!imagesReady) return@LaunchedEffect
        // Let the layer record a frame with the final poster (or the chart data), then read it.
        withFrameNanos { }
        withFrameNanos { }
        previewBitmap = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
    }
}

/**
 * Title-card fallback for movies and series without episode ratings, presented the way the app
 * presents a title everywhere: the artwork hero with the poster's title block melted into its
 * gradient foot, both scores side by side (mine with its stars, IMDb with its vote count), the
 * owner's verdict quoted against an accent bar — or the tagline/overview when there is none —
 * progress for a series in progress, and the brand line both share cards sign with.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun ShareTitleCard(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    backdropPainter: AsyncImagePainter,
    showArt: Boolean,
    includeBody: Boolean,
    includeScores: Boolean,
    modifier: Modifier = Modifier,
) {
    val year = details.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() }
    val genres = details.genres
        .take(GENRE_LIMIT)
        .joinToString(BYLINE_SEPARATOR) { it.name }
        .takeIf { it.isNotBlank() }
    val typeLabel = stringResource(
        if (details.isSeries) R.string.details_share_type_series else R.string.details_share_type_movie,
    )
    val meta = listOfNotNull(year, genres, shareScale(details)).joinToString(BYLINE_SEPARATOR)
    val originalTitle = details.originalTitle?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals(details.title.trim(), ignoreCase = true) }
    val imdb = details.imdbRating
    val userScore = state.userRating
    val review = state.userState?.review?.trim()?.takeIf { it.isNotEmpty() }
    val bodyText = if (includeBody) {
        ShareInsights.cardBodyText(review, details.tagline, details.overview)
    } else {
        null
    }
    val ownReview = includeBody && ShareInsights.isOwnReview(review)
    // The names behind the title (creator for series, director for movies, top-billed cast) are
    // what a recommendation is actually traded on; the byline above stays facts-only.
    val people = DetailsInsights.headlinePeople(details)
    val peopleLabel = stringResource(
        if (details.isSeries) {
            R.string.details_creator_credit
        } else {
            R.string.details_director_credit
        },
    )
    val cast = DetailsInsights.mainCast(details.cast).take(CAST_LIMIT)
    val castLabel = stringResource(R.string.details_share_cast)
    val progress = if (details.isSeries) {
        ShareInsights.watchedFraction(state.watchedEpisodes, details.numberOfEpisodes)
    } else {
        null
    }
    val secondary = Color.White.copy(alpha = SECONDARY_ALPHA)

    Box(
        modifier = modifier
            .width(TITLE_CARD_WIDTH)
            .height(TITLE_CARD_HEIGHT)
            .clip(MaterialTheme.shapes.large)
            .background(SHARE_CARD_SURFACE)
            .border(1.dp, SHARE_CARD_OUTLINE, MaterialTheme.shapes.large),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HERO_HEIGHT),
            ) {
                // Always composed when art is on: a Coil painter only loads while it is drawn,
                // and drawing nothing until Success would wait on a load that never starts.
                // While loading (or after an error) it paints nothing over the card surface.
                if (showArt) {
                    Image(
                        painter = backdropPainter,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // The hero melts into the card surface at its foot, where the poster and title
                // sit: no hard seam, and the title always lands on the quiet surface.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                HERO_FADE_START to Color.Transparent,
                                1f to SHARE_CARD_SURFACE,
                            ),
                        ),
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(TvSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    ShareBadge(text = typeLabel)
                    if (state.watched) {
                        ShareBadge(
                            text = stringResource(R.string.details_share_watched_badge),
                            icon = Icons.Filled.CheckCircle,
                        )
                    }
                    if (state.liked) {
                        ShareBadge(
                            text = stringResource(R.string.details_share_liked),
                            icon = Icons.Filled.Favorite,
                        )
                    }
                }
                details.ageRating?.let { age ->
                    ShareBadge(
                        text = age.display,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(TvSpacing.md),
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Image(
                        painter = posterPainter,
                        contentDescription = details.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(TITLE_CARD_POSTER_WIDTH)
                            .height(TITLE_CARD_POSTER_WIDTH * POSTER_ASPECT)
                            .clip(MaterialTheme.shapes.medium)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, SHARE_CARD_OUTLINE, MaterialTheme.shapes.medium),
                    )
                    Spacer(modifier = Modifier.width(TvSpacing.sm))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(bottom = TvSpacing.xxs),
                        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                    ) {
                        Text(
                            text = details.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                textDirection = TextDirection.Content,
                            ),
                            color = Color.White,
                            maxLines = TITLE_MAX_LINES,
                            overflow = TextOverflow.Ellipsis,
                        )
                        originalTitle?.let { original ->
                            Text(
                                text = original,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDirection = TextDirection.Content,
                                ),
                                color = secondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDirection = TextDirection.Content,
                                ),
                                color = secondary,
                                maxLines = GENRE_LINES,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.padding(TvSpacing.md),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                if (people.isNotEmpty()) {
                    Text(
                        text = "$peopleLabel: ${people.joinToString(", ") { it.name }}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = TextDirection.Content,
                        ),
                        color = secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (cast.isNotEmpty()) {
                    Text(
                        text = "$castLabel: ${cast.joinToString(", ") { it.name }}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = TextDirection.Content,
                        ),
                        color = secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (includeScores && (userScore != null || imdb != null)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                        userScore?.let { value ->
                            ScoreBox(
                                label = stringResource(R.string.details_my_rating),
                                value = RatingFormat.oneDecimal(value),
                                stars = value,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        imdb?.let { rating ->
                            ScoreBox(
                                label = stringResource(R.string.details_share_imdb_label),
                                value = RatingFormat.oneDecimal(rating.rating),
                                footer = rating.votes?.let {
                                    stringResource(
                                        R.string.details_share_chart_rated,
                                        compactCount(it),
                                    )
                                },
                                stars = rating.rating.takeIf { rating.votes == null },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                bodyText?.let { text ->
                    if (ownReview) {
                        Row(
                            modifier = Modifier.height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(REVIEW_BAR_WIDTH)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(SHARE_ACCENT_COLOR),
                            )
                            Text(
                                text = "“$text”",
                                // Reviews come in both languages; let the first strong character
                                // decide, otherwise the RTL screen reorders English punctuation.
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    textDirection = TextDirection.Content,
                                ),
                                color = Color.White.copy(alpha = BODY_ALPHA),
                                maxLines = REVIEW_LINES,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                textDirection = TextDirection.Content,
                            ),
                            color = Color.White.copy(alpha = BODY_ALPHA),
                            maxLines = SYNOPSIS_LINES,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val totalEpisodes = details.numberOfEpisodes
                if (progress != null && totalEpisodes != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.details_share_watched_part,
                                state.watchedEpisodes,
                                state.watchedEpisodes,
                                totalEpisodes,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = secondary,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(PROGRESS_BAR_HEIGHT)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = PROGRESS_TRACK_ALPHA)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .fillMaxHeight()
                                    .background(SHARE_ACCENT_COLOR, CircleShape),
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            ShareBrandFooter(modifier = Modifier.padding(bottom = TvSpacing.md))
        }
    }
}

/** A verdict chip over the hero art: dark enough to read on any still, never tinted by the art. */
@Composable
private fun ShareBadge(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = BADGE_ALPHA))
            .padding(horizontal = TvSpacing.xs, vertical = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(BADGE_ICON_SIZE),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
        )
    }
}

/** One score block of the pair: the number leads, stars or the vote count carry the evidence. */
@Composable
private fun ScoreBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    footer: String? = null,
    stars: Double? = null,
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(Color.White.copy(alpha = SCORE_BOX_ALPHA))
            .padding(TvSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = SECONDARY_ALPHA),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        if (stars != null) {
            StarRatingDisplay(rating = stars, starSize = TITLE_CARD_STAR_SIZE)
        } else if (footer != null) {
            Text(
                text = footer,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = SECONDARY_ALPHA),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The sign-off both share cards carry: the brand tile and the app's name, centered. */
@Composable
private fun ShareBrandFooter(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(BRAND_TILE_SIZE)
                .clip(RoundedCornerShape(BRAND_TILE_CORNER))
                .background(SHARE_ACCENT_COLOR),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = BRAND_TILE_TEXT,
                fontSize = BRAND_TILE_TEXT_SIZE.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }
        Spacer(modifier = Modifier.width(TvSpacing.xs))
        Text(
            text = stringResource(R.string.details_share_card_footer),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = FOOTER_ALPHA),
        )
    }
}

private val SHEET_MAX_WIDTH = 560.dp
private val BUSY_INDICATOR_SIZE = 18.dp
private val PREVIEW_MAX_HEIGHT = 460.dp
private val TITLE_CARD_WIDTH = 360.dp
private val TITLE_CARD_HEIGHT = 500.dp
private val HERO_HEIGHT = 190.dp
private val TITLE_CARD_POSTER_WIDTH = 92.dp
private val TITLE_CARD_STAR_SIZE = 16.dp
private val REVIEW_BAR_WIDTH = 3.dp
private val PROGRESS_BAR_HEIGHT = 6.dp
private val BADGE_ICON_SIZE = 12.dp
private val BRAND_TILE_SIZE = 20.dp
private val BRAND_TILE_CORNER = 6.dp
private const val BRAND_TILE_TEXT = "TV"
private const val BRAND_TILE_TEXT_SIZE = 7
private const val CAST_LIMIT = 2
private const val SYNOPSIS_LINES = 3
private const val REVIEW_LINES = 3
private const val TITLE_MAX_LINES = 2
private const val GENRE_LINES = 2
private const val POSTER_ASPECT = 1.5f
private const val HERO_FADE_START = 0.55f
private const val SECONDARY_ALPHA = 0.62f
private const val BODY_ALPHA = 0.84f
private const val FOOTER_ALPHA = 0.92f
private const val BADGE_ALPHA = 0.55f
private const val SCORE_BOX_ALPHA = 0.06f
private const val PROGRESS_TRACK_ALPHA = 0.12f
private const val YEAR_LENGTH = 4
private const val GENRE_LIMIT = 3
private const val BYLINE_SEPARATOR = " · "
private const val CARD_CLIP_LABEL = "TVTracker"
