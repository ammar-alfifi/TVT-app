@file:Suppress("TooManyFunctions")

package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.domain.model.AgeRating
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.regularEpisodeTotal
import com.alfifi.tvtracker.core.ui.component.PosterWithFallback
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.component.genreLabel
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.DetailsInsights
import com.alfifi.tvtracker.feature.details.DetailsUiState
import com.alfifi.tvtracker.feature.details.R
import com.alfifi.tvtracker.core.ui.R as CoreUiR

/**
 * Trakt-style hero: softened backdrop, large centred poster, title art, creator line, one metadata
 * line (with the details sheet entry), status tag, ratings strip, the primary actions and the
 * rating button that opens the shared feedback sheet.
 * Secondary actions live in [DetailsActionsSheet].
 */
@Suppress("LongMethod")
@Composable
fun DetailsHero(
    details: MediaDetails,
    state: DetailsUiState,
    tint: Color?,
    onOpenInfo: () -> Unit,
    onOpenRatings: () -> Unit,
    onOpenActions: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onOpenRating: () -> Unit,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    spoilerPosterPath: String? = null,
    spoilerPosterActive: Boolean = false,
    spoilerBackdropUrl: String? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        HeroBackdrop(details = details, tint = tint, backdropOverrideUrl = spoilerBackdropUrl)
        // A phone held sideways has ~410dp of height: the portrait metrics (96dp inset, a 168dp
        // poster stacked above the title) pushed every action below the fold, so the first screen
        // was artwork only. The compact metrics put the poster beside the title block instead.
        val compact = LocalConfiguration.current.screenHeightDp < COMPACT_SCREEN_HEIGHT
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (compact) COMPACT_ITEM_SPACING else TvSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(if (compact) COMPACT_TOP_INSET else TOP_INSET))
            if (compact) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TvSpacing.md),
                    verticalAlignment = Alignment.Top,
                ) {
                    HeroPoster(
                        details = details,
                        width = COMPACT_POSTER_WIDTH,
                        replacementPosterPath = if (spoilerPosterActive) spoilerPosterPath else null,
                        useReplacementPoster = spoilerPosterActive,
                    )
                    HeroInfo(
                        details = details,
                        state = state,
                        onOpenInfo = onOpenInfo,
                        onOpenRatings = onOpenRatings,
                        onPersonClick = onPersonClick,
                        compact = true,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = TvSpacing.md),
                    )
                }
            } else {
                HeroPoster(
                    details = details,
                    width = POSTER_WIDTH,
                    replacementPosterPath = if (spoilerPosterActive) spoilerPosterPath else null,
                    useReplacementPoster = spoilerPosterActive,
                )
                Spacer(modifier = Modifier.height(TvSpacing.md))
                HeroInfo(
                    details = details,
                    state = state,
                    onOpenInfo = onOpenInfo,
                    onOpenRatings = onOpenRatings,
                    onPersonClick = onPersonClick,
                    compact = false,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            ActionsRow(
                state = state,
                onToggleWatchlist = onToggleWatchlist,
                onToggleWatchStatus = onToggleWatchStatus,
                onOpenActions = onOpenActions,
                modifier = Modifier.padding(top = if (compact) COMPACT_ITEM_SPACING else TvSpacing.md),
            )
            RatingButton(
                rating = state.userRating,
                liked = state.liked,
                onClick = onOpenRating,
                modifier = Modifier.padding(top = if (compact) COMPACT_ITEM_SPACING else 10.dp),
            )
        }
    }
}

/** The poster, in one place: the portrait hero stacks it, the compact hero puts it beside the text. */
@Composable
private fun HeroPoster(
    details: MediaDetails,
    width: Dp,
    replacementPosterPath: String? = null,
    useReplacementPoster: Boolean = false,
) {
    // Under spoiler protection the show poster is replaced by the current season's poster, and
    // the show backdrop is dropped from the fallback chain too — a replacement that secretly
    // falls back to the original artwork would defeat the choice.
    PosterWithFallback(
        title = details.title,
        posterPath = if (useReplacementPoster) replacementPosterPath else details.posterPath,
        backdropPath = if (useReplacementPoster) null else details.backdropPath,
        modifier = Modifier
            .width(width)
            .aspectRatio(HERO_POSTER_ASPECT)
            .clip(POSTER_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        mediaType = details.mediaType,
        mediaId = details.mediaId,
    )
}

/**
 * Everything the hero says about the title: its art, its original name, who made it, and the three
 * readouts (metadata, status, ratings). [compact] drops the wide side paddings the stacked layout
 * needs, because the block already sits inside a padded row.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod") // one readout after another, in reading order
@Composable
private fun HeroInfo(
    details: MediaDetails,
    state: DetailsUiState,
    onOpenInfo: () -> Unit,
    onOpenRatings: () -> Unit,
    onPersonClick: (Long) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val side = if (compact) 0.dp else 24.dp
    val peopleSide = if (compact) 0.dp else 16.dp
    Column(
        modifier = modifier,
        // Beside the poster the block hugs the start edge (right in Arabic) instead of floating in
        // the middle of its column; stacked, it stays centred like the poster above it.
        horizontalAlignment = if (compact) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        TitleArt(details = details, modifier = Modifier.padding(horizontal = side))
        details.originalTitle
            ?.takeIf { it.isNotBlank() && it != details.title }
            ?.let { original ->
                Text(
                    text = original,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = side),
                )
            }
        // The identifying anime line (ANIME_SUPPORT Card 6): badge + studio, over the raw
        // origin the details payload carries. The romaji name above already renders.
        val isAnime = com.alfifi.tvtracker.core.domain.model.AnimeClassification.isAnime(
            mediaType = details.mediaType,
            genreIds = details.genres.map { it.id },
            originCountries = details.originCountries,
            originalLanguage = details.originalLanguage,
        )
        if (isAnime) {
            Text(
                text = stringResource(R.string.details_anime_badge),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = side, top = TvSpacing.xxs, end = side),
            )
            val studioLine = details.studios.mapNotNull { it.name.takeIf(String::isNotBlank) }
                .distinct()
                .take(2)
                .joinToString(" · ")
            if (studioLine.isNotBlank()) {
                Text(
                    text = stringResource(R.string.details_info_studio) + " " + studioLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = side),
                )
            }
        }
        val headlinePeople = DetailsInsights.headlinePeople(details)
        if (headlinePeople.isNotEmpty()) {
            HeadlinePeople(
                people = headlinePeople,
                labelRes = if (details.isSeries) {
                    R.string.details_creator_credit
                } else {
                    R.string.details_director_credit
                },
                onPersonClick = onPersonClick,
                modifier = Modifier.padding(top = TvSpacing.xxs, start = peopleSide, end = peopleSide),
            )
        }
        // The tagline is spoiler material on a started series under protection: the contract
        // hides it with the overview instead of leaking the twist above the fold.
        if (!(state.spoilerProtection && details.isSeries)) {
            details.tagline?.takeIf { it.isNotBlank() }?.let { tagline ->
                Text(
                    text = cleanExternalPunctuation(tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        horizontal = if (compact) TvSpacing.xs else TvSpacing.xl,
                        vertical = TvSpacing.xxs,
                    ),
                )
            }
        }
        MetadataLine(
            details = details,
            watchedEpisodes = state.watchedEpisodes,
            onOpenInfo = onOpenInfo,
            alignStart = compact,
        )
        StatusTag(status = details.status)
        RatingsStrip(
            state = state,
            onOpenRatings = onOpenRatings,
            modifier = Modifier.padding(top = if (compact) COMPACT_ITEM_SPACING else TvSpacing.sm),
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.HeroBackdrop(
    details: MediaDetails,
    tint: Color?,
    backdropOverrideUrl: String? = null,
) {
    val image = backdropOverrideUrl
        ?: TmdbImages.backdrop(details.backdropPath)
        ?: TmdbImages.poster(details.posterPath, TmdbImages.BACKDROP_SIZE)
    Box(modifier = Modifier.matchParentSize()) {
        TvRemoteImage(
            url = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(BACKDROP_ALPHA),
        )
        if (tint != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tint.copy(alpha = TINT_ALPHA)),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to MaterialTheme.colorScheme.scrim.copy(alpha = TOP_SCRIM_ALPHA),
                        0.35f to Color.Transparent,
                        0.86f to MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                        1f to MaterialTheme.colorScheme.surface,
                    ),
                ),
        )
    }
}

/** Title art (TMDB logo) with the plain title as a guaranteed fallback. */
@Composable
private fun TitleArt(details: MediaDetails, modifier: Modifier = Modifier) {
    // The poster usually carries the same wordmark already; stacking the logo under it reads as a
    // duplicate. Keep title art for titles that ship without a poster (Trakt shows plain text
    // beside a poster, so this matches the reference behaviour).
    val logoUrl = details.titleLogoPath
        ?.takeIf { details.posterPath == null }
        ?.let(TmdbImages::titleLogo)
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    if (logoUrl != null && !logoFailed) {
        val needsPlate = MaterialTheme.colorScheme.surface.luminance() > LUMINANCE_THRESHOLD
        Box(
            modifier = modifier
                .widthIn(max = LOGO_MAX_WIDTH)
                .clip(RoundedCornerShape(LOGO_PLATE_RADIUS))
                .background(if (needsPlate) LOGO_PLATE_COLOR else Color.Transparent)
                .padding(LOGO_PLATE_PADDING),
            contentAlignment = Alignment.Center,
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
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = modifier,
        )
    }
}

@Composable
private fun HeadlinePeople(
    people: List<com.alfifi.tvtracker.core.domain.model.CrewMember>,
    labelRes: Int,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        people.forEachIndexed { index, person ->
            if (index > 0) {
                Text(
                    text = stringResource(R.string.details_list_separator),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(modifier = Modifier.width(TvSpacing.xxs))
            }
            Text(
                text = person.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onPersonClick(person.personId) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("LongMethod")
@Composable
private fun MetadataLine(
    details: MediaDetails,
    watchedEpisodes: Int,
    onOpenInfo: () -> Unit,
    alignStart: Boolean = false,
) {
    // One wrapping line, not a flow of chips: the flow put a separator on the line break and left
    // a stray «• 20» behind, and the info button (a flow item of its own) could end a line by
    // itself. The facts are one string, the age tag and the info button are pinned at the end.
    val facts = buildList {
        details.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() }?.let(::add)
        details.runtime?.takeIf { it > 0 }?.let { add(formatDuration(it)) }
        if (details.isSeries) {
            details.numberOfSeasons?.takeIf { it > 0 }?.let {
                add(stringResource(R.string.details_seasons_count, it.toString()))
            }
            val totalEpisodes = details.regularEpisodeTotal().takeIf { it > 0 }
            // The episode total is only a fact of its own until a progress figure exists; after
            // that «1 من 20» already carries it and the row repeated the same number twice.
            totalEpisodes?.takeIf { watchedEpisodes <= 0 }?.let {
                add(stringResource(R.string.details_episode_count_short, it.toString()))
            }
            watchedProgress(watchedEpisodes, totalEpisodes)?.let { progress ->
                val total = progress.total
                if (total == null) {
                    // More watched rows than the list holds (orphans, a shortened season): a
                    // fraction with a smaller denominator reads as a bug, so show no denominator
                    // and name the surplus instead.
                    add(stringResource(R.string.details_watched_episodes_only, progress.watched.toString()))
                    add(
                        stringResource(
                            R.string.details_episodes_outside_list,
                            (progress.outside ?: 0).toString(),
                        ),
                    )
                } else {
                    add(
                        stringResource(
                            R.string.details_watched_progress,
                            progress.watched.toString(),
                            total.toString(),
                        ),
                    )
                }
            }
        }
        details.genres.takeIf { it.isNotEmpty() }?.let { genres ->
            val names = genres.map { genre -> genreLabel(genre.id, genre.name) }
            add(names.joinToString(stringResource(R.string.details_list_separator)))
        }
    }.joinToString(SEPARATOR)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        Text(
            text = facts,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = if (alignStart) TextAlign.Start else TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        details.ageRating?.let { rating -> AgeRatingText(rating = rating) }
        // The 48dp touch target is centred in the old 28dp slot: the glyph keeps its place and the
        // metadata row keeps its width. Never express this as a negative padding — Compose rejects
        // it and the whole details screen dies while being composed.
        Box(modifier = Modifier.size(INFO_BUTTON_SLOT_SIZE), contentAlignment = Alignment.Center) {
            IconButton(
                onClick = onOpenInfo,
                modifier = Modifier.requiredSize(INFO_TOUCH_TARGET_SIZE),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = stringResource(R.string.details_info),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(INFO_ICON_SIZE),
                )
            }
        }
    }
}

@Composable
private fun AgeRatingText(rating: AgeRating) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (rating.isMature) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = if (rating.isMature) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Text(
            text = rating.display.ifBlank { stringResource(R.string.details_age_unrated) },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun StatusTag(status: String?) {
    val label = statusLabel(status) ?: return
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.padding(top = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = TvSpacing.sm, vertical = TvSpacing.xxs),
        )
    }
}

@Suppress("LongMethod")
@Composable
private fun RatingsStrip(
    state: DetailsUiState,
    onOpenRatings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val imdb = state.details?.imdbRating
    // The strip is the community score; with no IMDb score there is nothing left to open here.
    if (imdb == null) return
    Surface(
        onClick = onOpenRatings,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = TvSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            if (imdb != null) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = RatingFormat.oneDecimal(imdb.rating),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "IMDb",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                imdb.votes?.takeIf { it > 0 }?.let { votes ->
                    Text(
                        text = stringResource(
                            R.string.details_fmt_compact_votes,
                            compactCount(votes),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // The user's own score is not repeated here: the primary button under this strip
            // already shows «تقييمك: 8.0 من 10», and one value drawn twice on one screen was the
            // thing the design system forbids (§4). The strip answers «what does the world say».
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.details_open_ratings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * The title's only rating entry: one button that opens the shared feedback sheet, where the
 * rating, the favorite flag and the review are edited together. It shows the stored rating so
 * the hero still answers "what did I give this?" without opening anything, and a filled heart
 * beside it when the title is liked — the same button, never a second action.
 */
@Composable
private fun RatingButton(
    rating: Double?,
    liked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val likedState = stringResource(CoreUiR.string.rating_sheet_like_state_on)
    // The primary action of the screen, so it wears the primary button every other screen's main
    // action wears ("قائمة جديدة", "استكشف الآن"); the tonal fill belongs to selected controls.
    Button(
        onClick = onClick,
        modifier = modifier.then(
            if (liked) {
                Modifier.semantics { stateDescription = likedState }
            } else {
                Modifier
            },
        ),
    ) {
        Icon(
            imageVector = Icons.Filled.Star,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(TvSpacing.xs))
        Text(
            text = if (rating == null) {
                stringResource(R.string.details_rate_add)
            } else {
                stringResource(
                    R.string.details_rating_button,
                    RatingFormat.oneDecimal(rating),
                )
            },
        )
        if (liked) {
            Spacer(modifier = Modifier.width(TvSpacing.xs))
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Suppress("LongMethod") // the remaining actions with their icon/label pairs, kept in one row.
@Composable
private fun ActionsRow(
    state: DetailsUiState,
    onToggleWatchlist: () -> Unit,
    onToggleWatchStatus: () -> Unit,
    onOpenActions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        verticalAlignment = Alignment.Top,
    ) {
        HeroAction(
            icon = if (state.effectivelyWatched) {
                Icons.Filled.CheckCircle
            } else {
                // A hollow circle with a check reads as "not checked yet"; RadioButtonUnchecked was
                // the same glyph Material uses for an unselected radio option.
                Icons.Outlined.CheckCircle
            },
            label = stringResource(
                when {
                    state.isSeries && state.effectivelyWatched -> R.string.details_series_done
                    state.isSeries -> R.string.details_series_finish
                    state.effectivelyWatched -> R.string.details_watched_remove
                    else -> R.string.details_watched_add
                },
            ),
            active = state.effectivelyWatched,
            onClick = onToggleWatchStatus,
        )
        HeroAction(
            icon = if (state.watchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
            label = stringResource(
                if (state.watchlist) R.string.details_watchlist_remove else R.string.details_watchlist_add,
            ),
            active = state.watchlist,
            onClick = onToggleWatchlist,
        )
        HeroAction(
            icon = Icons.Filled.MoreHoriz,
            label = stringResource(R.string.details_more_actions),
            active = false,
            onClick = onOpenActions,
        )
    }
}

@Composable
private fun RowScope.HeroAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        // A share of the row rather than a fixed 72dp slot: the label is the longest word of the
        // row («قائمة الانتظار») and at fontScale 2.0 a fixed slot cut it mid-word. A share grows
        // with the font and with the number of actions, so the label wraps instead.
        modifier = Modifier.weight(1f),
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = if (active) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            ),
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal val TOP_INSET = 96.dp
internal val POSTER_WIDTH = 168.dp

/** Below this height (a landscape phone) the hero switches to its compact metrics. */
internal const val COMPACT_SCREEN_HEIGHT = 600
internal val COMPACT_TOP_INSET = 8.dp
internal val COMPACT_POSTER_WIDTH = 104.dp
internal val COMPACT_ITEM_SPACING = 8.dp
internal const val HERO_POSTER_ASPECT = 2f / 3f
internal val POSTER_SHAPE = RoundedCornerShape(20.dp)

private const val BACKDROP_ALPHA = 0.55f
private const val TINT_ALPHA = 0.22f
internal const val TOP_SCRIM_ALPHA = 0.55f
private const val LUMINANCE_THRESHOLD = 0.5
private val LOGO_PLATE_RADIUS = 12.dp
private val LOGO_PLATE_PADDING = 10.dp
private val LOGO_MAX_HEIGHT = 80.dp
private val LOGO_MAX_WIDTH = 240.dp
private val LOGO_PLATE_COLOR = Color.Black.copy(alpha = 0.55f)
private const val YEAR_LENGTH = 4
private const val SEPARATOR = " • "
private val INFO_ICON_SIZE = 18.dp
private val INFO_BUTTON_SLOT_SIZE = 28.dp
private val INFO_TOUCH_TARGET_SIZE = 48.dp

/** TMDB prose sometimes arrives with a space before its punctuation; collapse it for display. */
internal fun cleanExternalPunctuation(text: String): String =
    text.trim().replace(EXTERNAL_SPACE_BEFORE_PUNCTUATION, "$1")

private val EXTERNAL_SPACE_BEFORE_PUNCTUATION = Regex("\\s+([!?،,.؛:])")
