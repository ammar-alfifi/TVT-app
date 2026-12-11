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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.MediaDetails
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
    var includeArt by remember(details.mediaId, details.mediaType) {
        mutableStateOf(posterUrl != null)
    }
    var includeBody by remember(details.mediaId, details.mediaType) { mutableStateOf(true) }
    var includeScores by remember(details.mediaId, details.mediaType) { mutableStateOf(true) }
    val showPoster = includeArt && posterUrl != null

    val seasonPoints = DetailsInsights.seasonRatingAverages(details.seasons, state.episodeRatings)
    val chartAvailable = details.isSeries && seasonPoints.isNotEmpty()
    var chart by remember(details.mediaId, details.mediaType, chartAvailable) {
        mutableStateOf(chartAvailable)
    }
    val effectiveChart = chart && chartAvailable
    // The sheet grows for long runs (cells never shrink); only past the layout's caps is a
    // series cut, and the layout says what is shown.
    val chartLayout = if (effectiveChart) {
        shareChartLayout(seasonPoints.size, shareChartRows(details, seasonPoints))
    } else {
        null
    }
    // Both card variants carry the poster, so wait for Coil to land it before enabling the
    // image exits: a share must never ship a blank poster.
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
                seasonPoints = seasonPoints,
                chart = effectiveChart,
                chartLayout = chartLayout,
                showPoster = showPoster,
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
                hasPoster = posterUrl != null,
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
    hasPoster: Boolean,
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
        if (hasPoster) {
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
    seasonPoints: List<SeasonRatingPoint>,
    chart: Boolean,
    chartLayout: ShareChartLayout?,
    showPoster: Boolean,
    includeBody: Boolean,
    includeScores: Boolean,
    imagesReady: Boolean,
    graphicsLayer: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    val cardWidth = chartLayout?.cardWidth ?: SHARE_CARD_MIN_WIDTH
    var previewBitmap by remember(chart) { mutableStateOf<ImageBitmap?>(null) }
    // The card keeps its natural height (the sheet grammar sizes to content, as the source
    // does). It is measured in an invisible layer unbounded by the preview's own bounds —
    // feeding the measured size back into those bounds would shrink it toward zero — and the
    // preview scales that size into the sheet's width.
    var naturalSize by remember(chart) { mutableStateOf<IntSize?>(null) }
    val density = LocalDensity.current
    val fallbackHeight = if (chartLayout != null) FALLBACK_CHART_HEIGHT else FALLBACK_TITLE_HEIGHT

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val naturalWidth = naturalSize?.let { with(density) { it.width.toDp() } } ?: cardWidth
        val naturalHeight = naturalSize?.let { with(density) { it.height.toDp() } } ?: fallbackHeight
        val widthScale = (maxWidth / naturalWidth).coerceAtMost(1f)
        val heightScale = (PREVIEW_MAX_HEIGHT / naturalHeight).coerceAtMost(1f)
        val scale = minOf(widthScale, heightScale)
        Box(
            modifier = Modifier
                .clipToBounds()
                .layout { measurable, _ ->
                    val placeable = measurable.measure(
                        Constraints(
                            maxWidth = with(density) { cardWidth.toPx().toInt() },
                            maxHeight = Int.MAX_VALUE,
                        ),
                    )
                    layout(0, 0) { placeable.place(0, 0) }
                },
        ) {
            Box(
                modifier = Modifier
                    .onSizeChanged { naturalSize = it }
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
                        showLegend = includeScores,
                        showPoster = showPoster,
                    )
                } else {
                    ShareTitleCard(
                        details = details,
                        state = state,
                        posterPainter = posterPainter,
                        showPoster = showPoster,
                        includeBody = includeBody,
                        includeScores = includeScores,
                    )
                }
            }
        }
        Box(modifier = Modifier.size(naturalWidth * scale, naturalHeight * scale)) {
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
        showPoster,
        includeBody,
        includeScores,
        naturalSize,
    ) {
        if (!imagesReady || naturalSize == null) return@LaunchedEffect
        // Let the layer record a frame with the final poster (or the chart data), then read it.
        withFrameNanos { }
        withFrameNanos { }
        previewBitmap = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
    }
}

/**
 * Title card for movies and series without episode ratings, in the same SeriesGraph sheet
 * grammar as the chart card (measured from seriesgraph.com/share): the shared left column
 * (poster, star-and-score row, title, years, brand) and a right column carrying this app's
 * additions — the owner's verdict or the overview, their own rating, watch progress for a
 * series in progress, and the facts list. The source is TV-only (its movie routes 404), so a
 * movie's card is this sheet without a chart where a series' would have one.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun ShareTitleCard(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    showPoster: Boolean,
    includeBody: Boolean,
    includeScores: Boolean,
    modifier: Modifier = Modifier,
) {
    val bodyText = if (includeBody) {
        ShareInsights.cardBodyText(
            state.userState?.review,
            details.tagline,
            details.overview,
        )
    } else {
        null
    }
    val userScore = if (includeScores) state.userRating else null
    val people = DetailsInsights.headlinePeople(details)
    val peopleLabel = stringResource(
        if (details.isSeries) {
            R.string.details_creator_credit
        } else {
            R.string.details_director_credit
        },
    )
    val cast = DetailsInsights.mainCast(details.cast).take(CAST_LIMIT)
    val genres = details.genres.take(GENRE_LIMIT).joinToString(", ") { it.name }
    val totalEpisodes = details.numberOfEpisodes
    val runtimeMinutes = details.runtime
    val facts = buildList {
        if (people.isNotEmpty()) {
            add(peopleLabel to people.joinToString(", ") { it.name })
        }
        if (genres.isNotEmpty()) {
            add(stringResource(R.string.details_share_fact_genre) to genres)
        }
        if (details.isSeries) {
            if (totalEpisodes != null && totalEpisodes > 0) {
                add(stringResource(R.string.details_share_fact_episodes) to totalEpisodes.toString())
            }
        } else if (runtimeMinutes != null && runtimeMinutes > 0) {
            add(stringResource(R.string.details_share_fact_runtime) to formatDuration(runtimeMinutes))
        }
        if (cast.isNotEmpty()) {
            add(stringResource(R.string.details_share_cast) to cast.joinToString(", ") { it.name })
        }
        details.ageRating?.let { age ->
            add(stringResource(R.string.details_share_fact_age) to age.display)
        }
        if (state.watched) {
            add(stringResource(R.string.details_share_watched_badge) to null)
        }
    }
    val progress = if (details.isSeries) {
        ShareInsights.watchedFraction(state.watchedEpisodes, totalEpisodes)
    } else {
        null
    }

    // The sheet grammar is left-to-right like the source's (poster column first); the Arabic
    // runs inside it right-align themselves by their own direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .width(SHARE_CARD_MIN_WIDTH)
                .background(SHARE_CARD_SURFACE),
        ) {
            Row(
                modifier = Modifier.padding(SHARE_CARD_PADDING),
                horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP),
            ) {
                ShareSeriesLeftColumn(
                    details = details,
                    posterPainter = posterPainter,
                    showPoster = showPoster,
                    includeScores = includeScores,
                )
                Column(modifier = Modifier.weight(1f)) {
                    bodyText?.let { text ->
                        Text(
                            text = text,
                            style = TextStyle(
                                fontSize = BODY_TEXT_SIZE.sp,
                                lineHeight = BODY_TEXT_LINE_HEIGHT.sp,
                                color = SHARE_TEXT_PRIMARY.copy(alpha = BODY_ALPHA),
                                textDirection = TextDirection.Content,
                            ),
                            maxLines = BODY_LINES,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (userScore != null) {
                        if (bodyText != null) Spacer(modifier = Modifier.height(TvSpacing.md))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                tint = SHARE_STAR_COLOR,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(modifier = Modifier.width(TvSpacing.xxs))
                            Text(
                                text = stringResource(
                                    R.string.details_share_my_rating,
                                    RatingFormat.oneDecimal(userScore),
                                ),
                                style = TextStyle(
                                    fontSize = BODY_TEXT_SIZE.sp,
                                    lineHeight = BODY_TEXT_LINE_HEIGHT.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SHARE_TEXT_PRIMARY,
                                ),
                                maxLines = 1,
                            )
                            if (state.liked) {
                                Spacer(modifier = Modifier.width(TvSpacing.xs))
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = null,
                                    tint = SHARE_TEXT_PRIMARY,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                    if (progress != null && totalEpisodes != null) {
                        Spacer(modifier = Modifier.height(TvSpacing.sm))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(PROGRESS_BAR_HEIGHT)
                                .clip(CircleShape)
                                .background(SHARE_TEXT_PRIMARY.copy(alpha = PROGRESS_TRACK_ALPHA)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .fillMaxHeight()
                                    .background(SHARE_STAR_COLOR, CircleShape),
                            )
                        }
                        Spacer(modifier = Modifier.height(TvSpacing.xxs))
                        Text(
                            text = pluralStringResource(
                                R.plurals.details_share_watched_part,
                                state.watchedEpisodes,
                                state.watchedEpisodes,
                                totalEpisodes,
                            ),
                            style = TextStyle(
                                fontSize = FACT_TEXT_SIZE.sp,
                                lineHeight = FACT_TEXT_LINE_HEIGHT.sp,
                                color = SHARE_TEXT_SECONDARY,
                            ),
                            maxLines = 1,
                        )
                    }
                    if (facts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(TvSpacing.md))
                        Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs)) {
                            facts.forEach { (label, value) ->
                                Text(
                                    text = factLine(label, value),
                                    style = TextStyle(
                                        fontSize = FACT_TEXT_SIZE.sp,
                                        lineHeight = FACT_TEXT_LINE_HEIGHT.sp,
                                        textDirection = TextDirection.Content,
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A profile fact: the label in bold primary, its value a step quieter; a bare label stands alone. */
@Composable
private fun factLine(label: String, value: String?): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = SHARE_TEXT_PRIMARY)) {
        append(label)
    }
    if (value != null) {
        append(": ")
        withStyle(SpanStyle(color = SHARE_TEXT_SECONDARY)) {
            append(value)
        }
    }
}

private val SHEET_MAX_WIDTH = 560.dp
private val BUSY_INDICATOR_SIZE = 18.dp
private val PREVIEW_MAX_HEIGHT = 460.dp
private val FALLBACK_CHART_HEIGHT = 1000.dp
private val FALLBACK_TITLE_HEIGHT = 480.dp
private val PROGRESS_BAR_HEIGHT = 4.dp
private const val CAST_LIMIT = 3
private const val BODY_LINES = 8
private const val BODY_TEXT_SIZE = 15
private const val BODY_TEXT_LINE_HEIGHT = 22
private const val FACT_TEXT_SIZE = 14
private const val FACT_TEXT_LINE_HEIGHT = 19
private const val BODY_ALPHA = 0.95f
private const val PROGRESS_TRACK_ALPHA = 0.18f
private const val YEAR_LENGTH = 4
private const val GENRE_LIMIT = 3
private const val BYLINE_SEPARATOR = " · "
private const val CARD_CLIP_LABEL = "TVTracker"
