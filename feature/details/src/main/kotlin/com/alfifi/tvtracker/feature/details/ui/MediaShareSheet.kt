@file:Suppress("TooManyFunctions") // cohesive share sheet: settings, preview, card variants

package com.alfifi.tvtracker.feature.details.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Size
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.AnimeClassification
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.regularEpisodeTotal
import com.alfifi.tvtracker.core.ui.component.ShimmerBox
import com.alfifi.tvtracker.core.ui.component.ShimmerSweepProvider
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.TvSegmentedControl
import com.alfifi.tvtracker.core.ui.component.TvSwitch
import com.alfifi.tvtracker.core.ui.component.rememberPosterUrl
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.share.ShareImageWriter
import com.alfifi.tvtracker.core.ui.share.copyToClipboard
import com.alfifi.tvtracker.core.ui.share.shareImage
import com.alfifi.tvtracker.core.ui.theme.ExportTheme
import com.alfifi.tvtracker.core.ui.theme.PlexArabic
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.feature.details.SeasonRatingPoint
import com.alfifi.tvtracker.feature.details.ShareImagesViewModel
import com.alfifi.tvtracker.feature.details.ShareInsights
import kotlinx.coroutines.launch

/**
 * Shares the title as its episode-ratings chart (series with ratings) or as the poster
 * card (movies and series without episode ratings), in the same bottom sheet every other
 * details action opens from.
 *
 * The owner customises the export with the source's settings (format, poster layout, chart
 * style, ratings source, seasons, theme, and the advanced averages and rating size — see
 * [ShareSettingsSection]). The copy exit and the image exits carry the same text payload (see
 * [ShareInsights.shareText]); the image exits add the rendered card, and the gallery exit
 * saves that card as a PNG. Failures toast here: a snackbar in the host scaffold sits
 * behind this sheet's window and would never be seen.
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
    initialSource: ShareRatingsSource? = null,
    initialSeasons: Set<Int>? = null,
    shareImagesViewModel: ShareImagesViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val graphicsLayer = rememberGraphicsLayer()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val settings = remember(details.mediaId, details.mediaType, initialSource, initialSeasons) {
        ShareSettings().apply {
            initialSource?.let { source = it }
            initialSeasons?.let { selectedSeasons = it }
        }
    }
    val artworkState by shareImagesViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(details.mediaType, details.mediaId) {
        shareImagesViewModel.load(details.mediaType, details.mediaId)
    }
    // The export is handed to other apps (and upscaled there), so it asks TMDB for the
    // larger poster bucket instead of the w342 every in-app card settles for. A pick from
    // the artwork sections wins over that default: a device file first, then a TMDB choice
    // at the export's bucket, then the title's own artwork.
    val defaultPosterUrl = rememberPosterUrl(
        details.mediaType,
        details.mediaId,
        details.posterPath,
        size = TmdbImages.POSTER_LARGE_SIZE,
    )
    // In the background layout a poster without a baked-in logo avoids drawing the title
    // logo twice (the poster's own wordmark plus the card overlay).
    val autoBackgroundPoster = remember(
        settings.posterLayout,
        settings.backgroundArtwork,
        artworkState.posters,
    ) {
        backgroundTextlessPoster(
            settings.posterLayout,
            settings.backgroundArtwork,
            artworkState.posters,
        )
    }
    val posterData: Any? = settings.posterDeviceUri
        ?: settings.posterChoice?.exportPosterUrl()
        ?: autoBackgroundPoster?.exportPosterUrl()
        ?: defaultPosterUrl
    val posterPainter = rememberRemotePainter(posterData, Size(POSTER_REQUEST_WIDTH_PX, POSTER_REQUEST_HEIGHT_PX))
    val defaultBackdropUrl = remember(details.backdropPath) {
        TmdbImages.backdrop(details.backdropPath, TmdbImages.BACKDROP_LARGE_SIZE)
    }
    val backdropData: Any? = settings.backdropDeviceUri
        ?: settings.backdropChoice?.exportBackdropUrl()
        ?: defaultBackdropUrl
    val backdropPainter = rememberRemotePainter(
        backdropData,
        Size(BACKDROP_REQUEST_WIDTH_PX, BACKDROP_REQUEST_HEIGHT_PX)
    )
    val logoUrl = remember(details.titleLogoPath) {
        TmdbImages.titleLogo(details.titleLogoPath, TmdbImages.LOGO_LARGE_SIZE)
    }
    val logoPainter = rememberRemotePainter(logoUrl, Size(LOGO_REQUEST_WIDTH_PX, LOGO_REQUEST_HEIGHT_PX))
    val showPoster = posterData != null

    val publicPoints = remember(details.seasons, state.episodeRatings) {
        DetailsInsights.seasonRatingAverages(details.seasons, state.episodeRatings)
    }
    val myPoints = remember(details.seasons, state.episodeStates) {
        DetailsInsights.seasonUserRatingAverages(details.seasons, state.episodeStates)
    }
    // A source with no ratings cannot draw a chart: fall back to whichever source can.
    val ratingsSource = ShareCardModel.resolveSource(
        requested = settings.source,
        publicAvailable = publicPoints.isNotEmpty(),
        mineAvailable = myPoints.isNotEmpty(),
    )
    val sourcePoints = if (ratingsSource == ShareRatingsSource.MINE) myPoints else publicPoints
    val selectedPoints = remember(sourcePoints, settings.selectedSeasons) {
        val selected = settings.selectedSeasons
        if (selected == null) sourcePoints else sourcePoints.filter { it.seasonNumber in selected }
    }
    val chartAvailable = details.isSeries && sourcePoints.isNotEmpty()
    val effectiveChart = chartAvailable && selectedPoints.isNotEmpty()
    // The sheet grows for long runs (cells never shrink); only past the layout's caps is a
    // series cut, and the layout says what is shown.
    val chartLayout = if (effectiveChart) {
        shareChartLayout(
            columnCount = selectedPoints.size,
            rowCount = shareChartRows(details, selectedPoints),
            posterLayout = settings.posterLayout,
            chartStyle = settings.chartStyle,
            invert = settings.invertGrid,
            showAverages = settings.showAverages,
        )
    } else {
        null
    }
    val ratings = remember(state.episodeRatings, state.episodeStates, ratingsSource) {
        ShareCardModel.ratings(ratingsSource, state.episodeRatings, state.episodeStates)
    }
    // The headline row follows the chosen source too: IMDb keeps its score and votes, while
    // «my ratings» prints mine (title rating first, then my episode average) and never IMDb's.
    val headerScore = ShareCardModel.headerScore(
        details = details,
        titleRating = state.userRating,
        episodePoints = selectedPoints.ifEmpty { sourcePoints },
        source = ratingsSource,
    )
    val chartOptions = ShareChartOptions(
        posterLayout = settings.posterLayout,
        chartStyle = settings.chartStyle,
        invert = settings.invertGrid,
        showAverages = settings.showAverages,
        ratingSize = settings.ratingSize,
        theme = settings.theme,
        backgroundArtwork = settings.backgroundArtwork,
    )
    val previewKey = listOf(
        settings.format,
        settings.posterLayout,
        settings.chartStyle,
        settings.invertGrid,
        settings.showAverages,
        settings.ratingSize,
        settings.theme,
        ratingsSource,
        settings.selectedSeasons,
        effectiveChart,
        posterData?.toString(),
        backdropData?.toString(),
        settings.backgroundArtwork,
    ).joinToString()
    // Both card variants carry the poster, so wait for Coil to land it before enabling the
    // image exits: a share must never ship a blank poster. Only the artwork the chosen layout
    // actually draws is awaited (poster on the left/top, the picked background image in the
    // background layout), so an unused image never blocks the export.
    val backgroundUsesPoster = settings.posterLayout == SharePosterLayout.BACKGROUND &&
        settings.backgroundArtwork == ShareBackgroundArtwork.POSTER &&
        posterData != null
    val usesPoster = settings.posterLayout != SharePosterLayout.BACKGROUND || backgroundUsesPoster
    val usesBackdrop = settings.posterLayout == SharePosterLayout.TOP ||
        (settings.posterLayout == SharePosterLayout.BACKGROUND && !backgroundUsesPoster)
    val imagesReady = (!usesPoster || posterPainter.settled(posterData)) &&
        (!usesBackdrop || backdropPainter.settled(backdropData)) &&
        (settings.posterLayout != SharePosterLayout.BACKGROUND || logoPainter.settled(logoUrl))

    val isAnime = AnimeClassification.isAnime(
        mediaType = details.mediaType,
        genreIds = details.genres.map { it.id },
        originCountries = details.originCountries,
        originalLanguage = details.originalLanguage,
    )
    val typeLabel = stringResource(
        when {
            isAnime -> R.string.details_share_type_anime
            details.isSeries -> R.string.details_share_type_series
            else -> R.string.details_share_type_movie
        },
    )
    val metaLine = listOfNotNull(
        typeLabel,
        details.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() },
        details.genres.take(GENRE_LIMIT).joinToString(BYLINE_SEPARATOR) { it.name }
            .takeIf { it.isNotBlank() },
        shareScale(details),
    ).joinToString(BYLINE_SEPARATOR)
    val totalEpisodes = if (details.isSeries) {
        details.regularEpisodeTotal().takeIf { it > 0 }
    } else {
        null
    }
    val progressFraction = if (details.isSeries) {
        ShareInsights.watchedFraction(state.watchedEpisodes, totalEpisodes)
    } else {
        null
    }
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
        metaLine = metaLine,
        userRating = state.userRating,
        review = state.userState?.review,
        watched = state.watched,
        myRatingFormat = stringResource(R.string.details_share_my_rating),
        imdbFormat = stringResource(R.string.details_share_imdb_score),
        watchedLabel = stringResource(R.string.details_share_watched_badge),
        showImdbScore = true,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.details_share_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.details_share_close),
                    )
                }
            }
            CardPreview(
                details = details,
                state = state,
                posterPainter = posterPainter,
                backdropPainter = backdropPainter,
                logoPainter = logoPainter,
                points = selectedPoints,
                ratings = ratings,
                score = headerScore,
                chartLayout = chartLayout,
                options = chartOptions,
                format = settings.format,
                showPoster = showPoster,
                imagesReady = imagesReady,
                previewKey = previewKey,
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
            ShareSettingsSection(
                settings = settings,
                details = details,
                ratingsSource = ratingsSource,
                sourcePoints = sourcePoints,
                publicAvailable = publicPoints.isNotEmpty(),
                myAvailable = myPoints.isNotEmpty(),
                showChartControls = effectiveChart,
                artwork = artworkState,
                onRetryArtwork = { shareImagesViewModel.retry() },
                onDeviceArtwork = { isPoster, uri ->
                    if (isPoster) {
                        settings.posterDeviceUri = uri
                        settings.posterChoice = null
                    } else {
                        settings.backdropDeviceUri = uri
                        settings.backdropChoice = null
                    }
                },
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
            OutlinedButton(
                onClick = { saveCard() },
                enabled = imagesReady && !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(imageVector = Icons.Filled.Download, contentDescription = null)
                Spacer(modifier = Modifier.width(TvSpacing.xs))
                Text(
                    text = stringResource(R.string.details_share_save_image),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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

/** The owner's export choices: the source share page's settings, as one mutable holder. */
private class ShareSettings {
    var format by mutableStateOf(ShareFormat.ORIGINAL)
    var posterLayout by mutableStateOf(SharePosterLayout.LEFT)
    var backgroundArtwork by mutableStateOf(ShareBackgroundArtwork.BACKDROP)
    var chartStyle by mutableStateOf(ShareChartStyle.GRID)
    var invertGrid by mutableStateOf(false)
    var source by mutableStateOf(ShareRatingsSource.PUBLIC)
    var selectedSeasons by mutableStateOf<Set<Int>?>(null)
    var theme by mutableStateOf(ShareImageTheme.DARK)
    var showAverages by mutableStateOf(true)
    var ratingSize by mutableStateOf(ShareRatingSize.DEFAULT)
    var advancedExpanded by mutableStateOf(false)

    /**
     * The picked poster/cover for this export only; null means the title's own artwork.
     * A device pick stays a temporary Uri in memory — never copied, never persisted.
     */
    var posterChoice by mutableStateOf<ImageChoice?>(null)
    var backdropChoice by mutableStateOf<ImageChoice?>(null)
    var posterDeviceUri by mutableStateOf<Uri?>(null)
    var backdropDeviceUri by mutableStateOf<Uri?>(null)
}

/** The textless poster chosen by default while the poster itself fills the background. */
private fun backgroundTextlessPoster(
    layout: SharePosterLayout,
    artwork: ShareBackgroundArtwork,
    posters: List<ImageChoice>,
): ImageChoice? = if (
    layout == SharePosterLayout.BACKGROUND &&
    artwork == ShareBackgroundArtwork.POSTER
) {
    ShareCardModel.textlessPoster(posters)
} else {
    null
}

/** A picked TMDB poster at the export bucket, from its file path when the choice carries one. */
private fun ImageChoice.exportPosterUrl(): String =
    path?.let { TmdbImages.poster(it, TmdbImages.POSTER_LARGE_SIZE) } ?: url

/** A picked TMDB backdrop at the export bucket, from its file path when the choice carries one. */
private fun ImageChoice.exportBackdropUrl(): String =
    path?.let { TmdbImages.backdrop(it, TmdbImages.BACKDROP_LARGE_SIZE) } ?: url

/**
 * The settings panel, in the source's own sections: format; layout (poster position, chart
 * style, inversion); ratings source; seasons to draw; image theme; and the advanced pair
 * (season averages, rating size). Chart sections appear only for a series that has a chart;
 * the source's own-ratings option is this app's, its Series Graph option has no data here.
 */
@Suppress("LongMethod")
@Composable
private fun ShareSettingsSection(
    settings: ShareSettings,
    details: MediaDetails,
    ratingsSource: ShareRatingsSource,
    sourcePoints: List<SeasonRatingPoint>,
    publicAvailable: Boolean,
    myAvailable: Boolean,
    showChartControls: Boolean,
    artwork: ShareImagesViewModel.UiState,
    onRetryArtwork: () -> Unit,
    onDeviceArtwork: (Boolean, Uri) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        SettingsSectionTitle(stringResource(R.string.details_share_format_title))
        TvSegmentedControl(
            labels = listOf(
                stringResource(R.string.details_share_format_original),
                stringResource(R.string.details_share_format_portrait),
                stringResource(R.string.details_share_format_story),
                stringResource(R.string.details_share_format_square),
            ),
            selectedIndex = settings.format.ordinal,
            onSelect = { settings.format = ShareFormat.entries[it] },
            modifier = Modifier.fillMaxWidth(),
        )
        SettingsSectionTitle(stringResource(R.string.details_share_layout_title))
        SettingsLabel(stringResource(R.string.details_share_poster_label))
        TvSegmentedControl(
            labels = listOf(
                stringResource(R.string.details_share_poster_left),
                stringResource(R.string.details_share_poster_top),
                stringResource(R.string.details_share_poster_background),
            ),
            selectedIndex = settings.posterLayout.ordinal,
            onSelect = { settings.posterLayout = SharePosterLayout.entries[it] },
            modifier = Modifier.fillMaxWidth(),
        )
        if (settings.posterLayout == SharePosterLayout.BACKGROUND) {
            SettingsLabel(stringResource(R.string.details_share_bg_source_label))
            TvSegmentedControl(
                labels = listOf(
                    stringResource(R.string.details_share_artwork_backdrop),
                    stringResource(R.string.details_share_artwork_poster),
                ),
                selectedIndex = settings.backgroundArtwork.ordinal,
                onSelect = { settings.backgroundArtwork = ShareBackgroundArtwork.entries[it] },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (showChartControls) {
            SettingsLabel(stringResource(R.string.details_share_chart_label))
            TvSegmentedControl(
                labels = listOf(
                    stringResource(R.string.details_share_chart_grid),
                    stringResource(R.string.details_share_chart_wrapped),
                ),
                selectedIndex = settings.chartStyle.ordinal,
                onSelect = { index ->
                    settings.chartStyle = ShareChartStyle.entries[index]
                    if (settings.chartStyle == ShareChartStyle.WRAPPED) {
                        settings.invertGrid = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            SettingsSwitchRow(
                title = stringResource(R.string.details_share_invert_title),
                subtitle = stringResource(R.string.details_share_invert_subtitle),
                checked = settings.invertGrid,
                onCheckedChange = { settings.invertGrid = it },
                enabled = settings.chartStyle == ShareChartStyle.GRID,
            )
        }
        if (details.isSeries && (publicAvailable || myAvailable)) {
            SettingsSectionTitle(stringResource(R.string.details_share_ratings_title))
            val votes = details.imdbRating?.votes
            SettingsRadioRow(
                title = stringResource(R.string.details_share_ratings_public),
                subtitle = if (votes != null) {
                    stringResource(R.string.details_share_ratings_public_sub_votes, compactCount(votes))
                } else {
                    stringResource(R.string.details_share_ratings_public_sub)
                },
                selected = ratingsSource == ShareRatingsSource.PUBLIC,
                enabled = publicAvailable,
                onClick = { settings.source = ShareRatingsSource.PUBLIC },
            )
            SettingsRadioRow(
                title = stringResource(R.string.details_share_ratings_mine),
                subtitle = stringResource(R.string.details_share_ratings_mine_sub),
                selected = ratingsSource == ShareRatingsSource.MINE,
                enabled = myAvailable,
                onClick = { settings.source = ShareRatingsSource.MINE },
            )
        }
        if (details.isSeries && sourcePoints.isNotEmpty()) {
            SeasonsSettings(settings, details, sourcePoints)
        }
        AdvancedSettings(
            settings = settings,
            artwork = artwork,
            onRetryArtwork = onRetryArtwork,
            onDeviceArtwork = onDeviceArtwork,
            showChartOptions = details.isSeries && sourcePoints.isNotEmpty(),
        )
        SettingsSectionTitle(stringResource(R.string.details_share_theme_title))
        TvSegmentedControl(
            labels = listOf(
                stringResource(R.string.details_share_theme_light),
                stringResource(R.string.details_share_theme_dark),
            ),
            selectedIndex = settings.theme.ordinal,
            onSelect = { settings.theme = ShareImageTheme.entries[it] },
            enabled = settings.posterLayout != SharePosterLayout.BACKGROUND,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * One artwork slot of the export (poster or cover): the title's TMDB alternatives in a row,
 * or a picture from the device, with a way back to the title's own artwork. Picks live only
 * for this export session and never touch the details screen's artwork: a device picture is
 * drawn from the picker's temporary grant and is never copied or saved anywhere.
 */
@Suppress("LongParameterList") // one slot's whole contract, mirroring the lists' image sheet.
@Composable
private fun ShareArtworkSection(
    title: String,
    choices: List<ImageChoice>,
    loading: Boolean,
    failed: Boolean,
    failedMessage: String,
    emptyMessage: String,
    selectedUrl: String?,
    hasCustom: Boolean,
    thumbWidth: Dp,
    thumbAspect: Float,
    onSelect: (ImageChoice) -> Unit,
    onPickFromDevice: (Uri) -> Unit,
    onReset: () -> Unit,
    onRetry: () -> Unit,
) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onPickFromDevice(uri)
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
    ) {
        SettingsSectionTitle(title)
        ShareArtworkChoices(
            choices = choices,
            loading = loading,
            failed = failed,
            failedMessage = failedMessage,
            emptyMessage = emptyMessage,
            selectedUrl = selectedUrl,
            thumbWidth = thumbWidth,
            thumbAspect = thumbAspect,
            onSelect = onSelect,
            onRetry = onRetry,
        )
        Button(
            onClick = { picker.launch(IMAGE_MIME) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = stringResource(R.string.details_change_poster_pick))
        }
        if (hasCustom) {
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(R.string.details_change_poster_reset))
            }
        }
    }
}

/** The alternatives row in its loading, failed, empty and ready states. */
@Composable
@Suppress("LongMethod")
private fun ShareArtworkChoices(
    choices: List<ImageChoice>,
    loading: Boolean,
    failed: Boolean,
    failedMessage: String,
    emptyMessage: String,
    selectedUrl: String?,
    thumbWidth: Dp,
    thumbAspect: Float,
    onSelect: (ImageChoice) -> Unit,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> ShimmerSweepProvider {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                ) {
                    repeat(ARTWORK_CHOICE_SKELETONS) {
                        Box(
                            modifier = Modifier
                                .width(thumbWidth)
                                .aspectRatio(thumbAspect)
                                .clip(MaterialTheme.shapes.small),
                        ) {
                            ShimmerBox(modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }

            failed -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
            ) {
                Text(
                    text = failedMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = onRetry) {
                    Text(text = stringResource(R.string.details_poster_choices_retry))
                }
            }

            choices.isEmpty() -> Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            else -> LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                items(items = choices, key = { it.url }) { choice ->
                    ShareArtworkThumb(
                        choice = choice,
                        selected = choice.url == selectedUrl,
                        thumbWidth = thumbWidth,
                        thumbAspect = thumbAspect,
                        onClick = { onSelect(choice) },
                    )
                }
            }
        }
    }
}

/** One remote alternative; the ring marks the pick this export is using. */
@Composable
private fun ShareArtworkThumb(
    choice: ImageChoice,
    selected: Boolean,
    thumbWidth: Dp,
    thumbAspect: Float,
    onClick: () -> Unit,
) {
    val shape = MaterialTheme.shapes.small
    TvRemoteImage(
        url = choice.thumbUrl,
        contentDescription = null,
        modifier = Modifier
            .width(thumbWidth)
            .aspectRatio(thumbAspect)
            .clip(shape)
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick),
    )
}

/** The seasons to draw, each with its episode count; «all» is the null selection. */
@Composable
private fun SeasonsSettings(
    settings: ShareSettings,
    details: MediaDetails,
    sourcePoints: List<SeasonRatingPoint>,
) {
    val seasonsByNumber = details.seasons.associateBy { it.seasonNumber }
    val rows = sourcePoints.map { point ->
        point.seasonNumber to (seasonsByNumber[point.seasonNumber]?.effectiveNumbers?.size ?: point.episodeCount)
    }
    val selected = settings.selectedSeasons
    val shownSummaries = rows.mapNotNull { (seasonNumber, _) -> seasonsByNumber[seasonNumber] }
    val totalEpisodes = shownSummaries.regularEpisodeTotal().takeIf { it > 0 }
        ?: rows.sumOf { it.second }
    Column {
        SettingsSectionTitle(
            text = stringResource(R.string.details_share_seasons_title),
            trailing = if (selected == null) {
                pluralStringResource(R.plurals.details_share_seasons_part, rows.size, rows.size)
            } else {
                stringResource(R.string.details_share_seasons_selected, selected.size, rows.size)
            },
        )
        SettingsCheckRow(
            title = stringResource(R.string.details_share_seasons_all),
            trailing = pluralStringResource(R.plurals.details_share_episodes_part, totalEpisodes, totalEpisodes),
            checked = selected == null,
            onClick = { settings.selectedSeasons = if (selected == null) emptySet() else null },
        )
        rows.forEach { (seasonNumber, count) ->
            SettingsCheckRow(
                title = stringResource(R.string.details_share_season_row, seasonNumber),
                trailing = pluralStringResource(R.plurals.details_share_episodes_part, count, count),
                checked = selected == null || seasonNumber in selected,
                onClick = { toggleSeason(settings, seasonNumber, rows.map { it.first }.toSet()) },
            )
        }
    }
}

/** One season in or out of the selection; selecting back every season restores «all». */
private fun toggleSeason(settings: ShareSettings, seasonNumber: Int, all: Set<Int>) {
    val current = settings.selectedSeasons
    val next = when {
        current == null -> setOf(seasonNumber)
        seasonNumber in current -> current - seasonNumber
        else -> current + seasonNumber
    }
    settings.selectedSeasons = if (next.size == all.size) null else next
}

/**
 * The collapsible advanced group: the export's artwork (poster and cover, every card) and,
 * for a series with a chart, season averages and the rating size.
 */
@Composable
private fun AdvancedSettings(
    settings: ShareSettings,
    artwork: ShareImagesViewModel.UiState,
    onRetryArtwork: () -> Unit,
    onDeviceArtwork: (Boolean, Uri) -> Unit,
    showChartOptions: Boolean,
) {
    Column(modifier = Modifier.animateContentSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { settings.advancedExpanded = !settings.advancedExpanded }
                .padding(vertical = TvSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.details_share_advanced_title),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(
                        if (showChartOptions) {
                            R.string.details_share_advanced_subtitle
                        } else {
                            R.string.details_share_advanced_subtitle_plain
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = if (settings.advancedExpanded) {
                    Icons.Filled.ExpandLess
                } else {
                    Icons.Filled.ExpandMore
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (settings.advancedExpanded) {
            AdvancedArtwork(settings, artwork, onRetryArtwork, onDeviceArtwork)
            if (showChartOptions) {
                AdvancedChartOptions(settings)
            }
        }
    }
}

/** The two artwork slots inside «المتقدم»: the poster and the cover pickers. */
@Composable
private fun AdvancedArtwork(
    settings: ShareSettings,
    artwork: ShareImagesViewModel.UiState,
    onRetryArtwork: () -> Unit,
    onDeviceArtwork: (Boolean, Uri) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        val autoBackgroundPosterUrl = if (
            settings.posterChoice == null && settings.posterDeviceUri == null
        ) {
            backgroundTextlessPoster(
                settings.posterLayout,
                settings.backgroundArtwork,
                artwork.posters,
            )?.url
        } else {
            null
        }
        ShareArtworkSection(
            title = stringResource(R.string.details_share_artwork_poster),
            choices = artwork.posters,
            loading = artwork.postersLoading,
            failed = artwork.postersFailed,
            failedMessage = stringResource(R.string.details_poster_choices_failed),
            emptyMessage = stringResource(R.string.details_poster_choices_empty),
            selectedUrl = settings.posterChoice?.url ?: autoBackgroundPosterUrl,
            hasCustom = settings.posterChoice != null || settings.posterDeviceUri != null,
            thumbWidth = ARTWORK_POSTER_THUMB_WIDTH,
            thumbAspect = ARTWORK_POSTER_ASPECT,
            onSelect = { choice ->
                settings.posterChoice = choice
                settings.posterDeviceUri = null
            },
            onPickFromDevice = { uri -> onDeviceArtwork(true, uri) },
            onReset = {
                settings.posterChoice = null
                settings.posterDeviceUri = null
            },
            onRetry = onRetryArtwork,
        )
        ShareArtworkSection(
            title = stringResource(R.string.details_share_artwork_backdrop),
            choices = artwork.backdrops,
            loading = artwork.backdropsLoading,
            failed = artwork.backdropsFailed,
            failedMessage = stringResource(R.string.details_share_backdrop_choices_failed),
            emptyMessage = stringResource(R.string.details_share_backdrop_choices_empty),
            selectedUrl = settings.backdropChoice?.url,
            hasCustom = settings.backdropChoice != null || settings.backdropDeviceUri != null,
            thumbWidth = ARTWORK_BACKDROP_THUMB_WIDTH,
            thumbAspect = ARTWORK_BACKDROP_ASPECT,
            onSelect = { choice ->
                settings.backdropChoice = choice
                settings.backdropDeviceUri = null
            },
            onPickFromDevice = { uri -> onDeviceArtwork(false, uri) },
            onReset = {
                settings.backdropChoice = null
                settings.backdropDeviceUri = null
            },
            onRetry = onRetryArtwork,
        )
    }
}

/** The chart-only pair inside «المتقدم»: season averages and the cell rating size. */
@Composable
private fun AdvancedChartOptions(settings: ShareSettings) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsSwitchRow(
            title = stringResource(R.string.details_share_avg_title),
            subtitle = stringResource(R.string.details_share_avg_subtitle),
            checked = settings.showAverages,
            onCheckedChange = { settings.showAverages = it },
        )
        SettingsLabel(stringResource(R.string.details_share_rating_size))
        TvSegmentedControl(
            labels = listOf(
                stringResource(R.string.details_share_size_small),
                stringResource(R.string.details_share_size_default),
                stringResource(R.string.details_share_size_large),
            ),
            selectedIndex = settings.ratingSize.ordinal,
            onSelect = { settings.ratingSize = ShareRatingSize.entries[it] },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SettingsSectionTitle(text: String, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = TvSpacing.xs, bottom = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = TvSpacing.xs, bottom = TvSpacing.xxs),
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val titleColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TvSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange.takeIf { enabled },
            enabled = enabled,
        )
    }
}

@Composable
private fun SettingsRadioRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val titleColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick.takeIf { enabled }, enabled = enabled)
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCheckRow(
    title: String,
    trailing: String,
    checked: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = TvSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onClick() })
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = trailing,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        details.regularEpisodeTotal().takeIf { it > 0 }?.let {
            pluralStringResource(R.plurals.details_share_episodes_part, it, it)
        },
    ).joinToString(BYLINE_SEPARATOR).takeIf { it.isNotBlank() }
} else {
    details.runtime?.takeIf { it > 0 }?.let { formatDuration(it) }
}

@Composable
private fun rememberRemotePainter(data: Any?, size: Size): AsyncImagePainter {
    val context = LocalContext.current
    val request = remember(data, size) {
        ImageRequest.Builder(context)
            .data(data)
            .size(size)
            .crossfade(false)
            .build()
    }
    return rememberAsyncImagePainter(model = request)
}

/** True once the painter has drawn something or failed; a null URL needs no wait at all. */
private fun AsyncImagePainter.settled(data: Any?): Boolean =
    data == null ||
        state is AsyncImagePainter.State.Success ||
        state is AsyncImagePainter.State.Error

/** The loaded image's own width/height ratio, or null while its size is still unknown. */
private fun Painter.aspectRatioOrNull(): Float? {
    val size = intrinsicSize
    if (size.width <= 0f || size.height <= 0f) return null
    val finite = size.width.isFinite() && size.height.isFinite()
    return if (finite) size.width / size.height else null
}

/** The chart card when the series has one to draw, the title card otherwise. */
@Composable
private fun ShareCardContent(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    backdropPainter: Painter?,
    logoPainter: Painter?,
    points: List<SeasonRatingPoint>,
    ratings: Map<Int, Map<Int, Double>>,
    score: ShareCardScore?,
    chartLayout: ShareChartLayout?,
    options: ShareChartOptions,
    palette: ShareCardPalette,
    showPoster: Boolean,
    canvasSize: DpSize?,
) {
    if (chartLayout != null) {
        ShareChartCard(
            details = details,
            posterPainter = posterPainter,
            backdropPainter = backdropPainter,
            logoPainter = logoPainter,
            showPoster = showPoster,
            points = points,
            ratings = ratings,
            score = score,
            liked = state.liked,
            layout = chartLayout,
            options = options,
            palette = palette,
            canvasSize = canvasSize,
        )
    } else {
        ShareTitleCard(
            details = details,
            state = state,
            posterPainter = posterPainter,
            backdropPainter = backdropPainter,
            logoPainter = logoPainter,
            showPoster = showPoster,
            score = score,
            palette = palette,
            posterLayout = options.posterLayout,
            backgroundArtwork = options.backgroundArtwork,
            canvasSize = canvasSize,
        )
    }
}

/**
 * The preview and its capture, rendered under the export's variant of the app's theme
 * family, so the exported image wears the app's own colours and type in that mode.
 */
@Composable
private fun CardPreview(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    backdropPainter: Painter?,
    logoPainter: Painter?,
    points: List<SeasonRatingPoint>,
    ratings: Map<Int, Map<Int, Double>>,
    score: ShareCardScore?,
    chartLayout: ShareChartLayout?,
    options: ShareChartOptions,
    format: ShareFormat,
    showPoster: Boolean,
    imagesReady: Boolean,
    previewKey: String,
    graphicsLayer: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    ExportTheme(dark = options.exportDark) {
        CardPreviewThemed(
            details = details,
            state = state,
            posterPainter = posterPainter,
            backdropPainter = backdropPainter,
            logoPainter = logoPainter,
            points = points,
            ratings = ratings,
            score = score,
            chartLayout = chartLayout,
            options = options,
            palette = shareCardPalette(),
            format = format,
            showPoster = showPoster,
            imagesReady = imagesReady,
            previewKey = previewKey,
            graphicsLayer = graphicsLayer,
            modifier = modifier,
        )
    }
}

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun CardPreviewThemed(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    backdropPainter: Painter?,
    logoPainter: Painter?,
    points: List<SeasonRatingPoint>,
    ratings: Map<Int, Map<Int, Double>>,
    score: ShareCardScore?,
    chartLayout: ShareChartLayout?,
    options: ShareChartOptions,
    palette: ShareCardPalette,
    format: ShareFormat,
    showPoster: Boolean,
    imagesReady: Boolean,
    previewKey: String,
    graphicsLayer: GraphicsLayer,
    modifier: Modifier = Modifier,
) {
    val cardWidth = chartLayout?.cardWidth ?: SHARE_CARD_MIN_WIDTH
    // Unkeyed on purpose: the previous capture stays on screen while the next one lands,
    // instead of flashing the placeholder at every settings change.
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    // The card keeps its natural height in ORIGINAL; a fixed format expands the natural
    // card to the chosen aspect (see shareCanvasSize) and renders it at that full size, so
    // the export has no empty letterbox bands around the card.
    val layoutKey = listOf(
        previewKey,
        state.userRating,
        state.userState,
        state.liked,
        state.watchedEpisodes,
    ).joinToString()
    var contentSize by remember(layoutKey) { mutableStateOf<IntSize?>(null) }
    var renderSize by remember { mutableStateOf<IntSize?>(null) }
    val density = LocalDensity.current
    val fallbackHeight = if (chartLayout != null) FALLBACK_CHART_HEIGHT else FALLBACK_TITLE_HEIGHT
    val backgroundPainter = shareBackgroundPainter(
        options = options,
        showPoster = showPoster,
        posterPainter = posterPainter,
        backdropPainter = backdropPainter,
    )
    val backgroundAspect = if (options.posterLayout == SharePosterLayout.BACKGROUND) {
        backgroundPainter?.aspectRatioOrNull()
    } else {
        null
    }
    val effectiveAspect = shareCanvasAspect(format, backgroundAspect)
    val canvasSize = remember(contentSize, effectiveAspect, density) {
        val target = contentSize?.let { shareCanvasSize(it, effectiveAspect) }
            ?: return@remember null
        with(density) { DpSize(target.width.toDp(), target.height.toDp()) }
    }
    val canvasSizePx = remember(canvasSize, density) {
        canvasSize?.let {
            with(density) { IntSize(it.width.roundToPx(), it.height.roundToPx()) }
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val renderWidth = renderSize?.let { with(density) { it.width.toDp() } }
        val renderHeight = renderSize?.let { with(density) { it.height.toDp() } }
        val displayWidth = canvasSize?.width ?: renderWidth ?: cardWidth
        val displayHeight = canvasSize?.height ?: renderHeight ?: fallbackHeight
        val widthScale = (maxWidth / displayWidth).coerceAtMost(1f)
        val heightScale = (PREVIEW_MAX_HEIGHT / displayHeight).coerceAtMost(1f)
        val scale = minOf(widthScale, heightScale)
        val constraintWidth = canvasSizePx?.width ?: with(density) { cardWidth.roundToPx() }
        Box(
            modifier = Modifier
                .clipToBounds()
                .layout { measurable, _ ->
                    val placeable = measurable.measure(
                        Constraints(
                            maxWidth = constraintWidth,
                            maxHeight = Int.MAX_VALUE,
                        ),
                    )
                    layout(0, 0) { placeable.place(0, 0) }
                },
        ) {
            key(layoutKey) {
                Box(
                    modifier = Modifier
                        .onSizeChanged { size ->
                            renderSize = size
                            if (contentSize == null) contentSize = size
                        }
                        .drawWithContent {
                            graphicsLayer.record { this@drawWithContent.drawContent() }
                            drawLayer(graphicsLayer)
                        },
                ) {
                    ShareCardContent(
                        details = details,
                        state = state,
                        posterPainter = posterPainter,
                        backdropPainter = backdropPainter,
                        logoPainter = logoPainter,
                        points = points,
                        ratings = ratings,
                        score = score,
                        chartLayout = chartLayout,
                        options = options,
                        palette = palette,
                        showPoster = showPoster,
                        canvasSize = canvasSize,
                    )
                }
            }
        }
        // The card's own surface can match the sheet's, so the preview frame gets an outline:
        // the image's borders stay readable without recolouring either background.
        Box(
            modifier = Modifier
                .size(displayWidth * scale, displayHeight * scale)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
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
        layoutKey,
        previewKey,
        imagesReady,
        renderSize,
        canvasSizePx,
        effectiveAspect,
        state.userRating,
        state.userState,
        state.liked,
        state.watchedEpisodes,
    ) {
        val target = renderSize ?: return@LaunchedEffect
        if (!imagesReady) return@LaunchedEffect
        val expected = canvasSizePx ?: target
        if (canvasSizePx != null && target != canvasSizePx) return@LaunchedEffect
        // Let the layer record a frame with the final poster (or the chart data), then read
        // it — but only once the recording matches the measured size: a capture taken while
        // a settings change is still settling reads the previous card's frame, cropped.
        var captured: ImageBitmap? = null
        repeat(CAPTURE_ATTEMPTS) {
            withFrameNanos { }
            withFrameNanos { }
            captured = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
            if (captured != null && captured.width == expected.width && captured.height == expected.height) {
                previewBitmap = captured
                return@LaunchedEffect
            }
        }
        captured?.let { previewBitmap = it }
    }
}

/**
 * Title card for movies and series without a chart to draw (or with every season
 * deselected): an editorial card of its own design. Left, a tall poster column — poster,
 * score, and the brand pinned to the foot. The body column carries the title with its
 * original title, a meta line (type, year, genres, scale), the owner's review under its
 * label or the synopsis, verdict pills for their own rating, like and watched
 * state, watch progress, and a two-column facts grid. On top, a faded backdrop hero with
 * the poster overlapping it; as a background, the same body anchored to the foot of the
 * photograph. Theme and format settings apply exactly as they do to the chart.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun ShareTitleCard(
    details: MediaDetails,
    state: DetailsUiState,
    posterPainter: Painter,
    backdropPainter: Painter?,
    logoPainter: Painter?,
    showPoster: Boolean,
    score: ShareCardScore?,
    palette: ShareCardPalette,
    posterLayout: SharePosterLayout,
    backgroundArtwork: ShareBackgroundArtwork,
    modifier: Modifier = Modifier,
    canvasSize: DpSize? = null,
) {
    val bodyText = ShareInsights.cardBodyText(
        state.userState?.review,
        details.tagline,
        details.overview,
    )
    val ownReview = ShareInsights.isOwnReview(state.userState?.review)
    val people = DetailsInsights.headlinePeople(details)
    val peopleLabel = stringResource(
        if (details.isSeries) {
            R.string.details_creator_credit
        } else {
            R.string.details_director_credit
        },
    )
    val cast = DetailsInsights.mainCast(details.cast).take(CAST_LIMIT)
    val facts = buildList {
        if (people.isNotEmpty()) {
            add(peopleLabel to people.joinToString(", ") { it.name })
        }
        if (cast.isNotEmpty()) {
            add(stringResource(R.string.details_share_cast) to cast.joinToString(", ") { it.name })
        }
        details.ageRating?.let { age ->
            add(stringResource(R.string.details_share_fact_age) to age.display)
        }
    }
    val totalEpisodes = if (details.isSeries) {
        details.regularEpisodeTotal().takeIf { it > 0 }
    } else {
        null
    }
    val progress = if (details.isSeries) {
        ShareInsights.watchedFraction(state.watchedEpisodes, totalEpisodes)
    } else {
        null
    }

    // The card reads left to right like the sheet below it; the Arabic runs inside it
    // right-align themselves by their own direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier
                .then(
                    if (canvasSize != null) {
                        Modifier.size(canvasSize)
                    } else {
                        Modifier.width(SHARE_CARD_MIN_WIDTH)
                    },
                )
                .background(palette.surface),
        ) {
            when (posterLayout) {
                SharePosterLayout.LEFT -> Row(
                    modifier = Modifier
                        .padding(TITLE_CARD_PADDING)
                        .then(
                            if (canvasSize != null) {
                                Modifier.fillMaxSize()
                            } else {
                                Modifier.height(IntrinsicSize.Max)
                            },
                        ),
                    horizontalArrangement = Arrangement.spacedBy(TITLE_COLUMN_GAP),
                ) {
                    ShareTitlePosterColumn(
                        details = details,
                        posterPainter = posterPainter,
                        showPoster = showPoster,
                        score = score,
                        palette = palette,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        ShareTitleBody(
                            details = details,
                            bodyText = bodyText,
                            ownReview = ownReview,
                            userRating = state.userRating,
                            liked = state.liked,
                            watched = state.watched,
                            watchedEpisodes = state.watchedEpisodes,
                            totalEpisodes = totalEpisodes,
                            progressFraction = progress,
                            facts = facts,
                            palette = palette,
                        )
                    }
                }
                SharePosterLayout.TOP -> Column(
                    modifier = if (canvasSize != null) Modifier.fillMaxSize() else Modifier,
                ) {
                    ShareTopHeader(
                        details = details,
                        posterPainter = posterPainter,
                        backdropPainter = backdropPainter,
                        showPoster = showPoster,
                        score = score,
                        palette = palette,
                        bannerHeight = TITLE_HERO_BANNER_HEIGHT,
                        posterWidth = TITLE_HERO_POSTER_WIDTH,
                        posterHeight = TITLE_HERO_POSTER_HEIGHT,
                        showTitleBlock = false,
                        fadeBanner = true,
                    )
                    Column(
                        modifier = Modifier
                            .padding(TITLE_CARD_PADDING)
                            .then(if (canvasSize != null) Modifier.weight(1f) else Modifier),
                    ) {
                        ShareTitleBody(
                            details = details,
                            bodyText = bodyText,
                            ownReview = ownReview,
                            userRating = state.userRating,
                            liked = state.liked,
                            watched = state.watched,
                            watchedEpisodes = state.watchedEpisodes,
                            totalEpisodes = totalEpisodes,
                            progressFraction = progress,
                            facts = facts,
                            palette = palette,
                        )
                        Spacer(modifier = Modifier.height(TvSpacing.md))
                        if (canvasSize != null) Spacer(modifier = Modifier.weight(1f))
                        ShareBrandBlock(palette)
                        Spacer(modifier = Modifier.height(TvSpacing.sm))
                    }
                }
                SharePosterLayout.BACKGROUND -> {
                    // The body anchors to the foot of the photograph. Its height must be
                    // known before the box can size to it (a weight spacer inside an
                    // unbounded measure collapses), so the body reports its own height
                    // and the box grows to the taller of the floor and that measure.
                    var bodyHeight by remember { mutableStateOf<IntSize?>(null) }
                    val density = LocalDensity.current
                    val measured = bodyHeight?.let { with(density) { it.height.toDp() } }
                    val boxHeight = canvasSize?.height ?: maxOf(
                        TITLE_BACKGROUND_HEIGHT,
                        (measured ?: 0.dp) + TITLE_BACKGROUND_OVERHEAD,
                    )
                    val backgroundPainter = when {
                        backgroundArtwork == ShareBackgroundArtwork.POSTER && showPoster -> posterPainter
                        else -> backdropPainter
                    }
                    Box(modifier = Modifier.height(boxHeight)) {
                        if (backgroundPainter != null) {
                            Image(
                                painter = backgroundPainter,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            modifier = Modifier.fillMaxSize().background(
                                shareScrim(
                                    topAlpha = TITLE_SCRIM_TOP_ALPHA,
                                    bottomAlpha = TITLE_SCRIM_BOTTOM_ALPHA,
                                ),
                            ),
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(TITLE_CARD_PADDING),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            ShareBrandRow(palette)
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(TITLE_CARD_PADDING)
                                .onSizeChanged { bodyHeight = it },
                        ) {
                            ShareTitleBody(
                                details = details,
                                bodyText = bodyText,
                                ownReview = ownReview,
                                userRating = state.userRating,
                                liked = state.liked,
                                watched = state.watched,
                                watchedEpisodes = state.watchedEpisodes,
                                totalEpisodes = totalEpisodes,
                                progressFraction = progress,
                                facts = facts,
                                palette = palette,
                                logoPainter = logoPainter,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The LEFT layout's poster column: poster, score, and the brand pinned to the foot. */
@Composable
private fun ShareTitlePosterColumn(
    details: MediaDetails,
    posterPainter: Painter,
    showPoster: Boolean,
    score: ShareCardScore?,
    palette: ShareCardPalette,
) {
    Column(
        modifier = Modifier
            .width(TITLE_POSTER_WIDTH)
            .fillMaxHeight(),
    ) {
        if (showPoster) {
            Image(
                painter = posterPainter,
                contentDescription = details.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TITLE_POSTER_HEIGHT)
                    .clip(MaterialTheme.shapes.medium)
                    .background(Color.White.copy(alpha = TITLE_POSTER_PLACEHOLDER_ALPHA)),
            )
            Spacer(modifier = Modifier.height(TvSpacing.sm))
        }
        ShareScoreRow(score = score, palette = palette, textSize = TITLE_SCORE_TEXT_SIZE)
        Spacer(modifier = Modifier.weight(1f))
        ShareBrandBlock(palette)
    }
}

/**
 * The title card's body, shared by every poster layout: title and original title,
 * the meta line, a hairline, then the owner's review under its label (or the synopsis
 * quieter), the verdict as pills, watch progress, and the facts grid.
 */
@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
private fun ShareTitleBody(
    details: MediaDetails,
    bodyText: String?,
    ownReview: Boolean,
    userRating: Double?,
    liked: Boolean,
    watched: Boolean,
    watchedEpisodes: Int,
    totalEpisodes: Int?,
    progressFraction: Float?,
    facts: List<Pair<String, String>>,
    palette: ShareCardPalette,
    logoPainter: Painter? = null,
) {
    Column {
        if (logoPainter?.isShowingImage() == true) {
            Image(
                painter = logoPainter,
                contentDescription = details.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(TITLE_LOGO_HEIGHT)
                    .widthIn(max = TITLE_LOGO_MAX_WIDTH),
            )
        } else {
            Text(
                text = details.title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = palette.primary,
                    textDirection = TextDirection.Content,
                ),
                maxLines = TITLE_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            val originalTitle = details.originalTitle?.trim()
            if (!originalTitle.isNullOrEmpty() && originalTitle != details.title.trim()) {
                Spacer(modifier = Modifier.height(TvSpacing.xxs))
                Text(
                    text = originalTitle,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = palette.secondary,
                        textDirection = TextDirection.Content,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val isAnime = AnimeClassification.isAnime(
            mediaType = details.mediaType,
            genreIds = details.genres.map { it.id },
            originCountries = details.originCountries,
            originalLanguage = details.originalLanguage,
        )
        val type = stringResource(
            when {
                isAnime -> R.string.details_share_type_anime
                details.isSeries -> R.string.details_share_type_series
                else -> R.string.details_share_type_movie
            },
        )
        val year = details.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() }
        val genres = details.genres.take(GENRE_LIMIT).joinToString(BYLINE_SEPARATOR) { it.name }
        val meta = listOfNotNull(type, year, genres.takeIf { it.isNotBlank() }, shareScale(details))
            .joinToString(BYLINE_SEPARATOR)
        if (meta.isNotBlank()) {
            Spacer(modifier = Modifier.height(TvSpacing.xs))
            Text(
                text = meta,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = palette.secondary,
                    textDirection = TextDirection.Content,
                ),
                maxLines = META_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(TvSpacing.md))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.outline),
        )
        bodyText?.let { text ->
            Spacer(modifier = Modifier.height(TvSpacing.md))
            if (ownReview) {
                Column {
                    Text(
                        text = stringResource(R.string.details_share_review_heading),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = palette.secondary,
                        ),
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.height(TvSpacing.xxs))
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            color = palette.primary.copy(alpha = QUOTE_ALPHA),
                            textDirection = TextDirection.Content,
                        ),
                        maxLines = QUOTE_LINES,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = palette.primary.copy(alpha = OVERVIEW_ALPHA),
                        textDirection = TextDirection.Content,
                    ),
                    maxLines = OVERVIEW_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (userRating != null || liked || watched) {
            Spacer(modifier = Modifier.height(TvSpacing.md))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                userRating?.let { score ->
                    SharePill(
                        icon = Icons.Filled.Star,
                        iconTint = palette.accent,
                        text = stringResource(
                            R.string.details_share_my_rating,
                            RatingFormat.oneDecimal(score),
                        ),
                        palette = palette,
                    )
                }
                if (liked) {
                    SharePill(
                        icon = Icons.Filled.Favorite,
                        iconTint = palette.accent,
                        text = stringResource(R.string.details_share_liked),
                        palette = palette,
                    )
                }
                if (watched) {
                    SharePill(
                        icon = Icons.Filled.Check,
                        iconTint = palette.accent,
                        text = stringResource(R.string.details_share_watched_badge),
                        palette = palette,
                    )
                }
            }
        }
        if (progressFraction != null && totalEpisodes != null) {
            Spacer(modifier = Modifier.height(TvSpacing.md))
            Text(
                text = pluralStringResource(
                    R.plurals.details_share_watched_part,
                    watchedEpisodes,
                    watchedEpisodes,
                    totalEpisodes,
                ),
                style = TextStyle(
                    fontFamily = PlexArabic,
                    fontSize = PROGRESS_LABEL_SIZE.sp,
                    lineHeight = PROGRESS_LABEL_LINE_HEIGHT.sp,
                    color = palette.secondary,
                ),
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(TvSpacing.xxs))
            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50)),
                color = palette.accent,
                trackColor = palette.accent.copy(alpha = PROGRESS_TRACK_ALPHA),
            )
        }
        if (facts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(TvSpacing.md))
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                facts.chunked(FACT_GRID_COLUMNS).forEach { rowFacts ->
                    Row(horizontalArrangement = Arrangement.spacedBy(TvSpacing.md)) {
                        rowFacts.forEach { (label, value) ->
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = TextStyle(
                                        fontFamily = PlexArabic,
                                        fontSize = FACT_LABEL_SIZE.sp,
                                        lineHeight = FACT_LABEL_LINE_HEIGHT.sp,
                                        color = palette.secondary,
                                        textDirection = TextDirection.Content,
                                    ),
                                    maxLines = 1,
                                )
                                Spacer(modifier = Modifier.height(FACT_LABEL_GAP))
                                Text(
                                    text = value,
                                    style = TextStyle(
                                        fontFamily = PlexArabic,
                                        fontSize = FACT_VALUE_SIZE.sp,
                                        lineHeight = FACT_VALUE_LINE_HEIGHT.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.primary,
                                        textDirection = TextDirection.Content,
                                    ),
                                    maxLines = FACT_VALUE_LINES,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(FACT_GRID_COLUMNS - rowFacts.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** One verdict chip: a soft pill with its icon and short label. */
@Composable
private fun SharePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    text: String,
    palette: ShareCardPalette,
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.container)
            .border(1.dp, palette.outline, CircleShape)
            .padding(horizontal = TvSpacing.sm, vertical = PILL_PADDING_Y),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(PILL_ICON_SIZE),
        )
        Spacer(modifier = Modifier.width(PILL_ICON_GAP))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.SemiBold,
                color = palette.primary,
            ),
            maxLines = 1,
        )
    }
}

private const val IMAGE_MIME = "image/*"
private val ARTWORK_POSTER_THUMB_WIDTH = 82.dp
private const val ARTWORK_POSTER_ASPECT = 2f / 3f
private val ARTWORK_BACKDROP_THUMB_WIDTH = 128.dp
private const val ARTWORK_BACKDROP_ASPECT = 16f / 9f
private val SHEET_MAX_WIDTH = 560.dp
private val BUSY_INDICATOR_SIZE = 18.dp
private val PREVIEW_MAX_HEIGHT = 460.dp
private const val CAPTURE_ATTEMPTS = 6
private const val LOGO_REQUEST_WIDTH_PX = 780
private const val LOGO_REQUEST_HEIGHT_PX = 260
private const val POSTER_REQUEST_WIDTH_PX = 500
private const val POSTER_REQUEST_HEIGHT_PX = 750
private const val BACKDROP_REQUEST_WIDTH_PX = 1280
private const val BACKDROP_REQUEST_HEIGHT_PX = 720
private val FALLBACK_CHART_HEIGHT = 1000.dp
private val FALLBACK_TITLE_HEIGHT = 480.dp
private const val CAST_LIMIT = 3
private const val ARTWORK_CHOICE_SKELETONS = 4
private const val PROGRESS_TRACK_ALPHA = 0.18f
private val TITLE_CARD_PADDING = 20.dp
private val TITLE_COLUMN_GAP = 24.dp
private val TITLE_POSTER_WIDTH = 168.dp
private val TITLE_POSTER_HEIGHT = 252.dp
private const val TITLE_POSTER_PLACEHOLDER_ALPHA = 0.08f
private const val TITLE_SCORE_TEXT_SIZE = 20
private val TITLE_HERO_BANNER_HEIGHT = 220.dp
private val TITLE_LOGO_HEIGHT = 40.dp
private val TITLE_LOGO_MAX_WIDTH = 240.dp
private val TITLE_HERO_POSTER_WIDTH = 112.dp
private val TITLE_HERO_POSTER_HEIGHT = 168.dp
private val TITLE_BACKGROUND_HEIGHT = 430.dp
private val TITLE_BACKGROUND_OVERHEAD = 56.dp
private const val TITLE_SCRIM_TOP_ALPHA = 0.30f
private const val TITLE_SCRIM_BOTTOM_ALPHA = 0.88f
private const val TITLE_LINES = 2
private const val META_LINES = 2
private const val QUOTE_ALPHA = 0.92f
private const val QUOTE_LINES = 6
private const val OVERVIEW_ALPHA = 0.85f
private const val OVERVIEW_LINES = 5
private val PILL_PADDING_Y = 6.dp
private val PILL_ICON_SIZE = 13.dp
private val PILL_ICON_GAP = 6.dp
private const val PROGRESS_LABEL_SIZE = 13
private const val PROGRESS_LABEL_LINE_HEIGHT = 17
private const val FACT_GRID_COLUMNS = 2
private val FACT_LABEL_GAP = 2.dp
private const val FACT_LABEL_SIZE = 11
private const val FACT_LABEL_LINE_HEIGHT = 14
private const val FACT_VALUE_SIZE = 15
private const val FACT_VALUE_LINE_HEIGHT = 20
private const val FACT_VALUE_LINES = 2
private const val YEAR_LENGTH = 4
private const val GENRE_LIMIT = 3
private const val BYLINE_SEPARATOR = " · "
private const val CARD_CLIP_LABEL = "WatchTracker"
