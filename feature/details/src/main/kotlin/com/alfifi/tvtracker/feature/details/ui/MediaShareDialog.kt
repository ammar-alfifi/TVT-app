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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.ui.component.StarRatingDisplay
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.component.rememberPosterUrl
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
 * card (movies and series without episode ratings). A series that has both can switch:
 * the chart used to be forced on it, so recommending the show itself meant cropping the
 * ratings grid. Every exit carries the same text payload (see [ShareInsights.shareText]);
 * the image exits add the rendered card, and the gallery exit saves that card as a PNG.
 * Failures toast here: a snackbar in the host scaffold sits behind this dialog's window
 * and would never be seen.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun MediaShareDialog(
    details: MediaDetails,
    state: DetailsUiState,
    onDismiss: () -> Unit,
    onCopySuccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val graphicsLayer = rememberGraphicsLayer()
    val link = ShareInsights.shareLink(details)

    val posterUrl = rememberPosterUrl(details.mediaType, details.mediaId, details.posterPath)
    val posterPainter = rememberRemotePainter(posterUrl)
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
    // Both card variants carry the poster, so wait for Coil to land it before enabling the share.
    val imagesReady = posterPainter.settled(posterUrl)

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
    val textPayload = ShareInsights.shareText(
        details = details,
        link = link,
        metaLine = metaLine,
        userRating = state.userRating,
        review = state.userState?.review,
        watched = state.watched,
        myRatingFormat = stringResource(R.string.details_share_my_rating),
        imdbFormat = stringResource(R.string.details_share_imdb_score),
        watchedLabel = stringResource(R.string.details_share_watched_badge),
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(DIALOG_CORNER),
            tonalElevation = 6.dp,
            modifier = modifier
                .widthIn(max = DIALOG_MAX_WIDTH)
                .fillMaxWidth(DIALOG_WIDTH_FRACTION),
        ) {
            Column(
                modifier = Modifier.padding(DIALOG_PADDING),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.details_share_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (chartAvailable) {
                    TvSegmentedControl(
                        labels = listOf(
                            stringResource(R.string.details_share_mode_poster),
                            stringResource(R.string.details_share_mode_chart),
                        ),
                        selectedIndex = if (effectiveChart) 1 else 0,
                        onSelect = { chart = it == 1 },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                CardPreview(
                    details = details,
                    state = state,
                    posterPainter = posterPainter,
                    seasonPoints = seasonPoints,
                    chart = effectiveChart,
                    chartLayout = chartLayout,
                    imagesReady = imagesReady,
                    graphicsLayer = graphicsLayer,
                )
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
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                        ShareAction(
                            icon = Icons.Filled.Image,
                            label = stringResource(R.string.details_share_image_action),
                            enabled = imagesReady && !busy,
                            modifier = Modifier.weight(1f),
                            onClick = { shareBitmap() },
                        )
                        ShareAction(
                            icon = Icons.Filled.Download,
                            label = stringResource(R.string.details_share_save_image),
                            enabled = imagesReady && !busy,
                            modifier = Modifier.weight(1f),
                            onClick = { saveCard() },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                        ShareAction(
                            icon = Icons.Filled.Share,
                            label = stringResource(R.string.details_share_text_action),
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            onClick = { shareText(context, textPayload) },
                        )
                        ShareAction(
                            icon = Icons.Filled.ContentCopy,
                            label = stringResource(R.string.details_share_copy_text),
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                copyToClipboard(context, CARD_CLIP_LABEL, textPayload)
                                onCopySuccess()
                            },
                        )
                    }
                }
            }
        }
    }
}

/** One share exit: icon + label, the same shape in all four actions. */
@Composable
private fun ShareAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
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
    seasonPoints: List<SeasonRatingPoint>,
    chart: Boolean,
    chartLayout: ShareChartLayout?,
    imagesReady: Boolean,
    graphicsLayer: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    val cardWidth = if (chartLayout != null) SHARE_CHART_WIDTH else TITLE_CARD_WIDTH
    val cardHeight = chartLayout?.let { shareChartHeight(it) } ?: TITLE_CARD_HEIGHT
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
                        )
                    } else {
                        ShareTitleCard(
                            details = details,
                            state = state,
                            posterPainter = posterPainter,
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
    LaunchedEffect(chart, chartLayout, imagesReady, state.episodeRatings) {
        if (!imagesReady) return@LaunchedEffect
        // Let the layer record a frame with the final poster (or the chart data), then read it.
        withFrameNanos { }
        withFrameNanos { }
        previewBitmap = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
    }
}

/**
 * Title-card fallback for movies and series without episode ratings, presented the way the app
 * presents a title everywhere: a bordered surface on the shared share palette, the poster at the
 * medium shape, the theme's type scale, and the app's own star run next to the number that
 * carries the meaning. No season strip: the ratings chart lives in the other mode.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun ShareTitleCard(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    modifier: Modifier = Modifier,
) {
    val year = details.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() }
    val genres = details.genres
        .take(GENRE_LIMIT)
        .joinToString(" · ") { it.name }
        .takeIf { it.isNotBlank() }
    val typeLabel = stringResource(
        if (details.isSeries) R.string.details_share_type_series else R.string.details_share_type_movie,
    )
    val imdbScore = details.imdbRating?.rating
    val userScore = state.userRating
    val score = userScore ?: imdbScore
    // The rating block already carries the IMDb number when it is the headline score; only add the
    // second source to the byline when the user rated the title themselves.
    val byline = listOfNotNull(
        typeLabel,
        year,
        genres,
        imdbScore?.takeIf { userScore != null }?.let {
            stringResource(R.string.details_share_imdb_score, RatingFormat.oneDecimal(it))
        },
        stringResource(R.string.details_share_watched_badge).takeIf { state.watched },
    ).joinToString(BYLINE_SEPARATOR)
    val review = state.userState?.review?.trim()?.takeIf { it.isNotEmpty() }
    val bodyText = review?.let { "“$it”" }
        ?: details.overview?.trim()?.takeIf { it.isNotEmpty() }
    // The name behind the title (creator for series, director for movies) is what a
    // recommendation is actually traded on; the byline above stays facts-only.
    val people = DetailsInsights.headlinePeople(details)
    val peopleLabel = stringResource(
        if (details.isSeries) {
            R.string.details_creator_credit
        } else {
            R.string.details_director_credit
        },
    )
    val secondary = Color.White.copy(alpha = SECONDARY_ALPHA)

    Box(
        modifier = modifier
            .width(TITLE_CARD_WIDTH)
            .height(TITLE_CARD_HEIGHT)
            .clip(MaterialTheme.shapes.large)
            .background(SHARE_CARD_SURFACE)
            .border(1.dp, SHARE_CARD_OUTLINE, MaterialTheme.shapes.large),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(TvSpacing.md),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            Text(
                text = details.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = TITLE_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            if (byline.isNotEmpty()) {
                Text(
                    text = byline,
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (people.isNotEmpty()) {
                Text(
                    text = "$peopleLabel: ${people.joinToString(", ") { it.name }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
                ) {
                    score?.let { value ->
                        Text(
                            text = stringResource(
                                if (userScore != null) {
                                    R.string.details_my_rating
                                } else {
                                    R.string.details_share_imdb_label
                                },
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = secondary,
                        )
                        Text(
                            text = RatingFormat.oneDecimal(value),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        StarRatingDisplay(rating = value, starSize = TITLE_CARD_STAR_SIZE)
                    }
                }
            }
            bodyText?.let { text ->
                Text(
                    text = text,
                    // Reviews and overviews come in both languages; let the first strong character
                    // decide, otherwise the RTL screen reorders English punctuation (`.`, quotes).
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    color = Color.White.copy(alpha = BODY_ALPHA),
                    maxLines = SYNOPSIS_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.details_share_card_footer),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = FOOTER_ALPHA),
            )
        }
    }
}

private const val DIALOG_WIDTH_FRACTION = 0.96f
private val DIALOG_MAX_WIDTH = 340.dp
private val DIALOG_PADDING = 12.dp
private val DIALOG_CORNER = 28.dp
private val PREVIEW_MAX_HEIGHT = 460.dp
private val TITLE_CARD_WIDTH = 360.dp
private val TITLE_CARD_HEIGHT = 450.dp
private val TITLE_CARD_POSTER_WIDTH = 120.dp
private val TITLE_CARD_STAR_SIZE = 18.dp
private const val SYNOPSIS_LINES = 3
private const val TITLE_MAX_LINES = 2
private const val POSTER_ASPECT = 1.5f
private const val SECONDARY_ALPHA = 0.62f
private const val BODY_ALPHA = 0.84f
private const val FOOTER_ALPHA = 0.92f
private const val YEAR_LENGTH = 4
private const val GENRE_LIMIT = 3
private const val BYLINE_SEPARATOR = " · "
private const val CARD_CLIP_LABEL = "TVTracker"
