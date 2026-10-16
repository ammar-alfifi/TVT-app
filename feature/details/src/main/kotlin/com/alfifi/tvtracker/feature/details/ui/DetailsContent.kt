@file:Suppress("TooManyFunctions") // one cohesive screen: header, actions and section blocks.

package com.alfifi.tvtracker.feature.details.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.alfifi.tvtracker.core.domain.model.AgeRating
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ParentalGuideEntry
import com.alfifi.tvtracker.core.domain.model.ParentalSeverity
import com.alfifi.tvtracker.core.domain.model.ParentsGuide
import com.alfifi.tvtracker.core.domain.model.ProviderOffer
import com.alfifi.tvtracker.core.ui.component.PosterWithFallback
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
    if (state.blocked) {
        BlockedContent(modifier = modifier)
        return
    }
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
                onOpenProvider = onOpenUrl,
            )
        }
    }
    if (state.parentsGuide != null || state.parentsGuideImdbId != null) {
        item {
            ParentalGuideBlock(
                guide = state.parentsGuide,
                imdbId = state.parentsGuideImdbId,
                onOpenUrl = onOpenUrl,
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
                ratings = state.episodeRatings,
            )
        }
    }
    if (details.cast.isNotEmpty()) {
        item { CastBlock(cast = details.cast, onPersonClick = onPersonClick) }
    }
    if (details.videos.isNotEmpty() || details.images.isNotEmpty()) {
        item { MediaSection(videos = details.videos, images = details.images) }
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
}

@Composable
private fun ProvidersBlock(
    providers: List<ProviderOffer>,
    onOpenProvider: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionTitle(text = stringResource(R.string.details_providers))
        ProvidersSection(
            providers = providers,
            // A chip without a valid regional link is disabled — never falls back elsewhere.
            onOpenProvider = { offer -> offer.link?.let(onOpenProvider) },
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosterWithFallback(
                title = details.title,
                posterPath = details.posterPath,
                backdropPath = details.backdropPath,
                modifier = Modifier
                    .width(POSTER_WIDTH)
                    .height(POSTER_HEIGHT)
                    .clip(RoundedCornerShape(POSTER_RADIUS)),
            )
            TitleIdentity(details = details, modifier = Modifier.weight(1f))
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

/** Poster-side identity: title art (TMDB logo) + year + original title. */
@Composable
private fun TitleIdentity(details: MediaDetails, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TitleName(details = details)
        details.releaseDate?.take(4)?.takeIf { it.isNotBlank() }?.let { year ->
            Text(
                text = year,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val originalTitle = details.originalTitle
        if (!originalTitle.isNullOrBlank() && originalTitle != details.title) {
            Text(
                text = originalTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The title as artwork (TMDB logo — Arabic first, then English) with the plain title as the
 * fallback whenever the logo is missing or fails to load (never an empty header).
 *
 * TMDB logos are white art meant for dark backdrops; on a light surface they get a dark plate so
 * the artwork stays readable in both themes.
 */
@Composable
private fun TitleName(details: MediaDetails, modifier: Modifier = Modifier) {
    val logoUrl = details.titleLogoPath?.let { path -> TmdbImages.titleLogo(path) }
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    if (logoUrl != null && !logoFailed) {
        val needsPlate = MaterialTheme.colorScheme.surface.luminance() > LUMINANCE_THRESHOLD
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(LOGO_PLATE_RADIUS))
                .background(if (needsPlate) LOGO_PLATE_COLOR else Color.Transparent)
                .padding(LOGO_PLATE_PADDING),
            contentAlignment = Alignment.CenterStart,
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(logoUrl)
                    .listener(onError = { _, _ -> logoFailed = true })
                    .crossfade(true)
                    .build(),
                contentDescription = details.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = LOGO_MAX_HEIGHT),
            )
        }
    } else {
        Text(
            text = details.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = modifier,
        )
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
            val votes = rating.votes?.takeIf { it > 0 }
            val text = if (votes != null) {
                stringResource(
                    R.string.details_imdb_chip_votes,
                    formatRating(rating.rating),
                    formatVoteCount(votes),
                )
            } else {
                stringResource(R.string.details_imdb_chip, formatRating(rating.rating))
            }
            StatChip(text = text, emphasized = true)
        }
        details.ageRating?.let { age -> AgeRatingChip(rating = age) }
        details.runtime?.takeIf { it > 0 }?.let { runtime ->
            StatChip(text = stringResource(R.string.details_runtime_minutes, runtime.toString()))
        }
        if (details.isSeries) {
            details.numberOfSeasons?.let { seasons ->
                StatChip(text = stringResource(R.string.details_seasons_count, seasons.toString()))
            }
            if (watchedEpisodes > 0) {
                val total = details.numberOfEpisodes ?: watchedEpisodes
                StatChip(
                    text = stringResource(
                        R.string.details_watched_progress,
                        watchedEpisodes.toString(),
                        total.toString(),
                    ),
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
        ExpandableText(
            text = details.overview ?: stringResource(R.string.details_no_overview),
            style = MaterialTheme.typography.bodyMedium,
            collapsedLines = OVERVIEW_COLLAPSED_LINES,
            modifier = Modifier.fillMaxWidth(),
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

    // A fixed grid of equal cells: a label that grows when a toggle is switched on ("تنبيهات" →
    // "إلغاء التنبيهات", "مشاهدة لاحقاً" → "في قائمة المشاهدة") can never push the bar onto an
    // extra line, so the screen below never jumps.
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ACTION_ROW_GAP),
    ) {
        buttons.chunked(ACTION_COLUMNS).forEach { rowButtons ->
            Row(modifier = Modifier.fillMaxWidth()) {
                rowButtons.forEach { spec ->
                    StatusButton(
                        icon = spec.icon,
                        label = spec.label,
                        active = spec.active,
                        onClick = spec.onClick,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(ACTION_COLUMNS - rowButtons.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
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
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            Icon(imageVector = icon, contentDescription = label)
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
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

/** `%,d` IMDb vote count, e.g. `509822` → `509,822` (MODIFICATIONS §1). */
internal fun formatVoteCount(votes: Int): String = String.format(Locale.US, "%,d", votes)

@Composable
private fun AgeRatingChip(rating: AgeRating, modifier: Modifier = Modifier) {
    val container = if (rating.isMature) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val content = if (rating.isMature) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        modifier = modifier,
    ) {
        Text(
            text = rating.display,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** IMDb parents guide, collapsed to one row until opened (MODIFICATIONS §5.2). */
@Composable
private fun ParentalGuideBlock(
    guide: ParentsGuide?,
    imdbId: String?,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.details_parental_guide),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            guide?.entries
                ?.maxByOrNull { entry -> entry.severity }
                ?.let { worst -> SeverityBadge(severity = worst.severity) }
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = stringResource(R.string.details_parental_expand),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!expanded) return@Column
        if (guide != null) {
            guide.entries.forEach { entry -> ParentalGuideRow(entry = entry) }
        } else if (imdbId != null) {
            // Graceful fallback: the external IMDb page instead of an empty section.
            TextButton(
                onClick = { onOpenUrl("$IMDB_TITLE_URL$imdbId/parentalguide/") },
                modifier = Modifier.padding(horizontal = 8.dp),
            ) {
                Text(text = stringResource(R.string.details_parental_guide_imdb))
            }
        }
    }
}

@Composable
private fun ParentalGuideRow(entry: ParentalGuideEntry, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = entry.label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            SeverityBadge(severity = entry.severity)
        }
        entry.summary?.let { summary ->
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SeverityBadge(severity: ParentalSeverity, modifier: Modifier = Modifier) {
    val container = when (severity) {
        ParentalSeverity.SEVERE -> MaterialTheme.colorScheme.errorContainer
        ParentalSeverity.MODERATE -> MaterialTheme.colorScheme.tertiaryContainer
        ParentalSeverity.MILD -> MaterialTheme.colorScheme.secondaryContainer
        ParentalSeverity.NONE -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when (severity) {
        ParentalSeverity.SEVERE -> MaterialTheme.colorScheme.onErrorContainer
        ParentalSeverity.MODERATE -> MaterialTheme.colorScheme.onTertiaryContainer
        ParentalSeverity.MILD -> MaterialTheme.colorScheme.onSecondaryContainer
        ParentalSeverity.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = content, modifier = modifier) {
        Text(
            text = stringResource(severityLabel(severity)),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

private fun severityLabel(severity: ParentalSeverity): Int = when (severity) {
    ParentalSeverity.SEVERE -> R.string.details_parental_severity_severe
    ParentalSeverity.MODERATE -> R.string.details_parental_severity_moderate
    ParentalSeverity.MILD -> R.string.details_parental_severity_mild
    ParentalSeverity.NONE -> R.string.details_parental_severity_none
}

@Composable
private fun BlockedContent(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.details_blocked_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.details_blocked_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private const val YOUTUBE_WATCH = "https://www.youtube.com/watch?v="
private const val IMDB_TITLE_URL = "https://www.imdb.com/title/"
private const val TOP_SCRIM_ALPHA = 0.5f
private const val TINT_ALPHA = 0.55f
private val HEADER_HEIGHT = 240.dp
private val POSTER_WIDTH = 112.dp
private val POSTER_HEIGHT = 168.dp
private val POSTER_RADIUS = 12.dp
private val LOGO_MAX_HEIGHT = 56.dp
private val LOGO_PLATE_RADIUS = 12.dp
private val LOGO_PLATE_PADDING = 10.dp

/** White logo art needs a dark plate on light surfaces; below this luminance the plate is noise. */
private const val LUMINANCE_THRESHOLD = 0.5f
private val LOGO_PLATE_COLOR = Color(0xE6141414)

/** Fixed action-bar geometry: the button count never changes the number of rendered rows. */
private const val ACTION_COLUMNS = 3
private val ACTION_ROW_GAP = 2.dp

/** Lines of synopsis shown before the "show more" toggle appears. */
private const val OVERVIEW_COLLAPSED_LINES = 4
