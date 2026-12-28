package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * The wide row every list of titles draws: a veiled backdrop, the poster at the start flush
 * with the edges (split 60/40 when a second image exists), then title, subtitle, the
 * metadata line and the score stack. This is the one implementation — the custom-list row
 * and the shared-profile row are this component with different data and chrome around it.
 *
 * Posters resolve through [ListItemImage] everywhere, so a title draws the same here as it
 * does in the lists. [posterOverlay] sits over the primary poster (the lists' selection
 * checkbox).
 * [selected] non-null puts the row in checkbox semantics for a selection mode.
 * [pending] with a blank title draws the shimmer info column at its final height (a shared
 * profile still enriching its titles), so nothing jumps when the real lines land.
 * The description strings stay with the callers: each module words its own ratings.
 */
@Composable
fun TvWideMediaRow(
    data: TvWideMediaRowData,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean? = null,
    pending: Boolean = false,
    posterOverlay: (@Composable BoxScope.() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
    likedDescription: String? = null,
    ratingDescription: String? = null,
    imdbDescription: String? = null,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        ArtBackdrop(path = data.backdropPath, url = TmdbImages::backdrop)
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ROW_MIN_HEIGHT)
                .height(IntrinsicSize.Min)
                .then(
                    if (selected != null) {
                        Modifier.semantics { this.selected = selected }
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (onLongClick != null) {
                        Modifier.combinedClickable(
                            onClick = onClick,
                            onLongClick = onLongClick,
                            role = if (selected != null) Role.Checkbox else Role.Button,
                        )
                    } else {
                        Modifier.clickable(
                            onClick = onClick,
                            role = if (selected != null) Role.Checkbox else Role.Button,
                        )
                    },
                ),
        ) {
            WideRowPoster(data = data, posterOverlay = posterOverlay)
            WideRowInfo(
                data = data,
                pending = pending,
                likedDescription = likedDescription,
                ratingDescription = ratingDescription,
                imdbDescription = imdbDescription,
                trailing = trailing,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The poster at the row's start (right, in Arabic), flush with the row edges and as tall as the content. */
@Composable
private fun WideRowPoster(
    data: TvWideMediaRowData,
    posterOverlay: (@Composable BoxScope.() -> Unit)?,
) {
    val split = !data.secondaryPosterPath.isNullOrBlank()
    Column(
        verticalArrangement = Arrangement.spacedBy(POSTER_GAP),
        modifier = Modifier
            .width(ROW_POSTER_WIDTH + POSTER_MARGIN)
            .height(POSTER_HEIGHT)
            .padding(start = POSTER_MARGIN, top = POSTER_MARGIN, bottom = POSTER_MARGIN),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (split) PRIMARY_SHARE else 1f)
                .clip(MaterialTheme.shapes.medium),
        ) {
            ListItemImage(
                path = data.posterPath,
                contentDescription = data.title,
                modifier = Modifier.fillMaxSize(),
            )
            posterOverlay?.invoke(this)
        }
        if (split) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(SECONDARY_SHARE)
                    .clip(MaterialTheme.shapes.medium),
            ) {
                ListItemImage(
                    path = data.secondaryPosterPath,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** The row's content: identity, subtitle, metadata, the score stack and the date line. */
@Composable
private fun WideRowInfo(
    data: TvWideMediaRowData,
    pending: Boolean,
    likedDescription: String?,
    ratingDescription: String?,
    imdbDescription: String?,
    trailing: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(
            start = TvSpacing.sm,
            end = TvSpacing.xxs,
            top = TvSpacing.xxs,
            bottom = TvSpacing.xs,
        ),
    ) {
        if (pending && data.title.isBlank()) {
            WideRowShimmer()
            return@Column
        }
        WideRowTitleLine(data = data, trailing = trailing)
        WideRowScores(
            data = data,
            likedDescription = likedDescription,
            ratingDescription = ratingDescription,
            imdbDescription = imdbDescription,
        )
        data.dateText?.let { date ->
            Text(
                text = date,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = TvSpacing.xxs),
            )
        }
    }
}

/** The title line with its trailing affordance, then the subtitle and metadata lines. */
@Composable
private fun WideRowTitleLine(data: TvWideMediaRowData, trailing: @Composable () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = data.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            trailing()
        }
        data.subtitle?.let { subtitle ->
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        data.metaText?.let { meta ->
            Text(
                text = meta,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
}

/**
 * The score stack: the public score takes its own line, labelled by the IMDb wordmark, and
 * the owner's own marks (heart, stars) sit under it with the review beneath. A row with no
 * score, heart or review draws none of it.
 */
@Composable
private fun WideRowScores(
    data: TvWideMediaRowData,
    likedDescription: String?,
    ratingDescription: String?,
    imdbDescription: String?,
) {
    val rating = data.personalRating?.takeIf { it > 0.0 }
    val public = data.publicRating?.takeIf { it > 0.0 }
    val review = data.review?.takeIf { it.isNotBlank() }
    val hasOwnMarks = rating != null || data.isLiked || review != null
    if (public == null && !hasOwnMarks) return
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = TvSpacing.xxs),
    ) {
        if (public != null) {
            WideRowPublicScore(public = public, imdbDescription = imdbDescription)
        }
        if (data.isLiked || rating != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
            ) {
                if (data.isLiked) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = likedDescription,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp),
                    )
                }
                if (rating != null) {
                    StarRatingDisplay(
                        rating = rating,
                        starSize = 14.dp,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                    // The numeric value always carries the meaning beside the stars: at 0.1 the
                    // fill is a sliver that reads as empty, and colour alone is never the message.
                    val score = RatingFormat.oneDecimal(rating)
                    Text(
                        text = score,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics {
                            contentDescription = ratingDescription ?: score
                        },
                    )
                }
            }
        }
        review?.let { text ->
            val reviewDescription = stringResource(R.string.card_review_desc, text)
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics {
                    contentDescription = reviewDescription
                },
            )
        }
    }
}

/** The public score line, labelled by the IMDb wordmark rather than a star (the star is the owner's). */
@Composable
private fun WideRowPublicScore(public: Double, imdbDescription: String?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
        modifier = if (imdbDescription != null) {
            Modifier.semantics { contentDescription = imdbDescription }
        } else {
            Modifier
        },
    ) {
        Image(
            painter = painterResource(R.drawable.ic_imdb),
            contentDescription = null,
            modifier = Modifier
                .height(11.dp)
                .aspectRatio(IMDB_LOGO_RATIO),
        )
        Text(
            text = RatingFormat.oneDecimal(public),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** The shimmer stand-in for a title whose enrichment has not landed yet, at the lines' widths. */
@Composable
private fun WideRowShimmer() {
    Column(
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        modifier = Modifier.padding(top = TvSpacing.xs),
    ) {
        ShimmerBox(
            modifier = Modifier
                .size(width = 170.dp, height = 14.dp)
                .clip(MaterialTheme.shapes.medium),
        )
        ShimmerBox(
            modifier = Modifier
                .size(width = 120.dp, height = 14.dp)
                .clip(MaterialTheme.shapes.medium),
        )
        ShimmerBox(
            modifier = Modifier
                .size(width = 84.dp, height = 14.dp)
                .clip(MaterialTheme.shapes.medium),
        )
    }
}

/** The loading twin of [TvWideMediaRow]: poster and info lines at the row's settled height. */
@Composable
fun TvWideMediaRowSkeleton(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
    val smallLine = with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TvWideMediaRowHeight),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(ROW_POSTER_WIDTH + POSTER_MARGIN)
                .height(TvWideMediaRowHeight)
                .padding(POSTER_MARGIN)
                .clip(MaterialTheme.shapes.medium),
        ) {
            ShimmerBox(modifier = Modifier.fillMaxSize())
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(
                    start = TvSpacing.sm,
                    end = TvSpacing.xxs,
                    top = TvSpacing.xxs,
                    bottom = TvSpacing.xs,
                ),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth(0.78f)
                    .height(titleLine)
                    .clip(MaterialTheme.shapes.small),
            )
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(smallLine)
                    .clip(MaterialTheme.shapes.small),
            )
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth(0.42f)
                    .height(smallLine)
                    .clip(MaterialTheme.shapes.small),
            )
            ShimmerBox(
                modifier = Modifier
                    .fillMaxWidth(0.30f)
                    .height(smallLine)
                    .clip(MaterialTheme.shapes.small),
            )
        }
    }
}

private val ROW_MIN_HEIGHT = 144.dp
private val ROW_POSTER_WIDTH = 100.dp
private val POSTER_MARGIN = 4.dp
private val POSTER_GAP = 2.dp
private val POSTER_HEIGHT = ROW_POSTER_WIDTH / ROW_POSTER_RATIO + POSTER_MARGIN * 2 + POSTER_GAP

/** The row's real settled height: the poster column is taller than the info column's minimum. */
val TvWideMediaRowHeight = POSTER_HEIGHT
private const val PRIMARY_SHARE = 0.6f
private const val SECONDARY_SHARE = 0.4f
private const val ROW_POSTER_RATIO = 2f / 3f
private const val IMDB_LOGO_RATIO = 575f / 289.83f
