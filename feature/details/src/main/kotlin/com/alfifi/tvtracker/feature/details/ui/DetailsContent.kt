@file:Suppress("TooManyFunctions") // one cohesive screen: header, actions and section blocks.

package com.alfifi.tvtracker.feature.details.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.ImageItem
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProviderOffer
import com.alfifi.tvtracker.core.domain.model.VideoItem
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.R
import java.util.Locale

/** Scrollable details body: backdrop header, title/stats, personal actions and every media section. */
@Suppress("LongParameterList")
@Composable
fun DetailsContent(
    state: DetailsUiState,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    onOpenUrl: (String) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleSubscription: () -> Unit,
    onSetRating: (Double?) -> Unit,
    onOpenReview: () -> Unit,
    onAddToList: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onToggleEpisodeWatch: (EpisodeItem) -> Unit,
    onSetEpisodeRating: (EpisodeItem, Double?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val details = state.details ?: return
    val tint = rememberPosterTint(TmdbImages.poster(details.posterPath))

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
    ) {
        detailsSections(
            details = details,
            state = state,
            tint = tint,
            onMediaClick = onMediaClick,
            onPersonClick = onPersonClick,
            onOpenUrl = onOpenUrl,
            onToggleWatchlist = onToggleWatchlist,
            onToggleWatchStatus = onToggleWatchStatus,
            onToggleLike = onToggleLike,
            onToggleSubscription = onToggleSubscription,
            onSetRating = onSetRating,
            onOpenReview = onOpenReview,
            onAddToList = onAddToList,
            onSelectSeason = onSelectSeason,
            onToggleEpisodeWatch = onToggleEpisodeWatch,
            onSetEpisodeRating = onSetEpisodeRating,
        )
    }
}

@Suppress("LongParameterList", "CyclomaticComplexMethod")
private fun LazyListScope.detailsSections(
    details: MediaDetails,
    state: DetailsUiState,
    tint: Color?,
    onMediaClick: (MediaSummary) -> Unit,
    onPersonClick: (Long) -> Unit,
    onOpenUrl: (String) -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleSubscription: () -> Unit,
    onSetRating: (Double?) -> Unit,
    onOpenReview: () -> Unit,
    onAddToList: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onToggleEpisodeWatch: (EpisodeItem) -> Unit,
    onSetEpisodeRating: (EpisodeItem, Double?) -> Unit,
) {
    item { BackdropHeader(details = details, tint = tint) }
    item { TitleBlock(details = details, watchedEpisodes = state.watchedEpisodes) }
    item {
        StatusActionsBar(
            state = state,
            onToggleWatchlist = onToggleWatchlist,
            onToggleWatchStatus = onToggleWatchStatus,
            onToggleLike = onToggleLike,
            onToggleSubscription = onToggleSubscription,
            onSetRating = onSetRating,
            onOpenReview = onOpenReview,
            onAddToList = onAddToList,
        )
    }
    item { OverviewSection(details = details) }
    if (details.providers.isNotEmpty()) {
        item {
            ProvidersBlock(
                providers = details.providers,
                fallbackUrl = details.homepage,
                onOpenProvider = onOpenUrl,
            )
        }
    }
    if (details.isSeries && details.seasons.isNotEmpty()) {
        item {
            SeasonSection(
                seasons = details.seasons,
                selectedSeason = state.selectedSeason,
                season = state.selectedSeason?.let { state.seasons[it] },
                episodeStates = state.episodeStates,
                loading = state.seasonLoading,
                onSelectSeason = onSelectSeason,
                onToggleWatch = onToggleEpisodeWatch,
                onRateEpisode = onSetEpisodeRating,
            )
        }
    }
    if (details.cast.isNotEmpty()) {
        item { CastBlock(cast = details.cast, onPersonClick = onPersonClick) }
    }
    if (details.videos.isNotEmpty()) {
        item { VideosBlock(videos = details.videos, onOpenUrl = onOpenUrl) }
    }
    if (details.images.isNotEmpty()) {
        item { GalleryBlock(images = details.images, onOpenUrl = onOpenUrl) }
    }
    posterSections(details = details, onMediaClick = onMediaClick)
}

private fun LazyListScope.posterSections(
    details: MediaDetails,
    onMediaClick: (MediaSummary) -> Unit,
) {
    if (details.recommendations.isNotEmpty()) {
        item {
            PosterBlock(
                titleRes = R.string.details_recommendations,
                media = details.recommendations,
                onMediaClick = onMediaClick,
            )
        }
    }
    if (details.similar.isNotEmpty()) {
        item {
            PosterBlock(
                titleRes = R.string.details_similar,
                media = details.similar,
                onMediaClick = onMediaClick,
            )
        }
    }
}

@Composable
private fun ProvidersBlock(
    providers: List<ProviderOffer>,
    fallbackUrl: String?,
    onOpenProvider: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.details_providers))
        ProvidersSection(
            providers = providers,
            onOpenProvider = { offer -> onOpenProvider(offer.link ?: fallbackUrl.orEmpty()) },
        )
    }
}

@Composable
private fun CastBlock(
    cast: List<CastMember>,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.details_cast))
        CastRow(cast = cast, onPersonClick = onPersonClick)
    }
}

@Composable
private fun VideosBlock(
    videos: List<VideoItem>,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.details_videos))
        VideosRow(
            videos = videos,
            onOpenVideo = { video -> onOpenUrl("$YOUTUBE_WATCH${video.key}") },
        )
    }
}

@Composable
private fun GalleryBlock(
    images: List<ImageItem>,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.details_gallery))
        GalleryRow(
            images = images,
            onOpenImage = { image ->
                onOpenUrl(TmdbImages.backdrop(image.filePath, GALLERY_OPEN_SIZE).orEmpty())
            },
        )
    }
}

@Composable
private fun PosterBlock(
    @StringRes titleRes: Int,
    media: List<MediaSummary>,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(titleRes))
        PosterRow(media = media, onMediaClick = onMediaClick)
    }
}

@Composable
private fun BackdropHeader(
    details: MediaDetails,
    tint: Color?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(HEADER_HEIGHT),
    ) {
        TvRemoteImage(
            url = TmdbImages.backdrop(details.backdropPath)
                ?: TmdbImages.poster(details.posterPath, "w500"),
            contentDescription = details.title,
            modifier = Modifier.fillMaxSize(),
        )
        if (tint != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.35f to Color.Transparent,
                            1f to tint.copy(alpha = TINT_ALPHA),
                        ),
                    ),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to MaterialTheme.colorScheme.scrim.copy(alpha = TOP_SCRIM_ALPHA),
                        0.45f to Color.Transparent,
                        1f to MaterialTheme.colorScheme.surface,
                    ),
                ),
        )
    }
}

@Composable
private fun TitleBlock(
    details: MediaDetails,
    watchedEpisodes: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val originalTitle = details.originalTitle
        if (!originalTitle.isNullOrBlank() && originalTitle != details.title) {
            Text(
                text = originalTitle,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        details.tagline?.let { tagline ->
            Text(
                text = tagline,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
            )
        }
        StatsRow(details = details, watchedEpisodes = watchedEpisodes)
        if (details.genres.isNotEmpty()) {
            GenreRow(details = details)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsRow(
    details: MediaDetails,
    watchedEpisodes: Int,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        details.imdbRating?.let { rating ->
            StatChip(text = "IMDb ${formatRating(rating.rating)}", emphasized = true)
        }
        details.voteAverage?.takeIf { it > 0.0 }?.let { average ->
            StatChip(text = "TMDB ${formatRating(average)}")
        }
        val year = details.releaseDate?.take(4)
        if (!year.isNullOrBlank()) {
            StatChip(text = year)
        }
        details.runtime?.takeIf { it > 0 }?.let { runtime ->
            StatChip(text = stringResource(R.string.details_runtime_minutes, runtime))
        }
        if (details.isSeries) {
            details.numberOfSeasons?.let { seasons ->
                StatChip(text = stringResource(R.string.details_seasons_count, seasons))
            }
            if (watchedEpisodes > 0) {
                val total = details.numberOfEpisodes ?: watchedEpisodes
                StatChip(
                    text = stringResource(R.string.details_watched_progress, watchedEpisodes, total),
                    emphasized = true,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenreRow(details: MediaDetails, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        details.genres.forEach { genre -> GenreChip(name = genre.name) }
    }
}

@Composable
private fun OverviewSection(details: MediaDetails, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.details_overview),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = details.overview ?: stringResource(R.string.details_no_overview),
            style = MaterialTheme.typography.bodyMedium,
        )
        details.status?.takeIf { it.isNotBlank() }?.let { status ->
            Text(
                text = "${stringResource(R.string.details_status)}: $status",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusActionsBar(
    state: DetailsUiState,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleSubscription: () -> Unit,
    onSetRating: (Double?) -> Unit,
    onOpenReview: () -> Unit,
    onAddToList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatusButtonRow(
            state = state,
            onToggleWatchlist = onToggleWatchlist,
            onToggleWatchStatus = onToggleWatchStatus,
            onToggleLike = onToggleLike,
            onToggleSubscription = onToggleSubscription,
            onOpenReview = onOpenReview,
            onAddToList = onAddToList,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.details_rate),
                style = MaterialTheme.typography.labelLarge,
            )
            RatingStars(rating = state.userRating, onSelect = onSetRating)
        }
    }
}

@Composable
private fun StatusButtonRow(
    state: DetailsUiState,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenReview: () -> Unit,
    onAddToList: () -> Unit,
    onToggleSubscription: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttons = statusButtonSpecs(
        state = state,
        onToggleWatchlist = onToggleWatchlist,
        onToggleWatchStatus = onToggleWatchStatus,
        onToggleLike = onToggleLike,
        onOpenReview = onOpenReview,
        onAddToList = onAddToList,
        onToggleSubscription = onToggleSubscription,
    )

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        buttons.forEach { spec ->
            StatusButton(
                icon = spec.icon,
                label = spec.label,
                active = spec.active,
                onClick = spec.onClick,
            )
        }
    }
}

/** The six personal actions, as data — keeps the row itself a short, readable layout. */
@Composable
private fun statusButtonSpecs(
    state: DetailsUiState,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenReview: () -> Unit,
    onAddToList: () -> Unit,
    onToggleSubscription: () -> Unit,
): List<StatusButtonSpec> = listOf(
    StatusButtonSpec(
        icon = if (state.watchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
        label = stringResource(
            if (state.watchlist) R.string.details_watchlist_remove else R.string.details_watchlist_add,
        ),
        active = state.watchlist,
        onClick = onToggleWatchlist,
    ),
    StatusButtonSpec(
        icon = if (state.watched) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
        label = stringResource(
            if (state.watched) R.string.details_watched_remove else R.string.details_watched_add,
        ),
        active = state.watched,
        onClick = onToggleWatchStatus,
    ),
    StatusButtonSpec(
        icon = if (state.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
        label = stringResource(
            if (state.liked) R.string.details_like_remove else R.string.details_like_add,
        ),
        active = state.liked,
        onClick = onToggleLike,
    ),
    StatusButtonSpec(
        icon = Icons.Filled.Edit,
        label = stringResource(R.string.details_review),
        active = !state.userState?.review.isNullOrBlank(),
        onClick = onOpenReview,
    ),
    StatusButtonSpec(
        icon = Icons.Filled.PlaylistAdd,
        label = stringResource(R.string.details_add_to_list),
        active = false,
        onClick = onAddToList,
    ),
    StatusButtonSpec(
        icon = if (state.subscribed) Icons.Filled.Notifications else Icons.Filled.NotificationsNone,
        label = stringResource(
            if (state.subscribed) R.string.details_notify_remove else R.string.details_notify_add,
        ),
        active = state.subscribed,
        onClick = onToggleSubscription,
    ),
)

/** One personal-action button: icon, label, highlighted state and action. */
private data class StatusButtonSpec(
    val icon: ImageVector,
    val label: String,
    val active: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun StatusButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor = if (active) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = Color.Transparent,
        contentColor = contentColor,
        modifier = modifier,
        onClick = onClick,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(imageVector = icon, contentDescription = label)
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StatChip(text: String, modifier: Modifier = Modifier, emphasized: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = if (emphasized) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun GenreChip(name: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

private fun formatRating(value: Double): String = String.format(Locale.US, "%.1f", value)

private const val YOUTUBE_WATCH = "https://www.youtube.com/watch?v="
private const val GALLERY_OPEN_SIZE = "original"
private const val TOP_SCRIM_ALPHA = 0.5f
private const val TINT_ALPHA = 0.55f
private val HEADER_HEIGHT = 240.dp
