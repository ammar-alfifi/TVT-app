package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.BaseTheme
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * 2:3 poster card (M3 `elevated` semantics) that navigates to the details screen.
 * Used across browse/library/detail grids. [onLongClick] opens the quick
 * "add to list" sheet on browse grids.
 *
 * A poster and its title, nothing else: no score is drawn on the artwork (the owner does not want
 * a rating badge over a cover anywhere in the app; the score lives on the details screen).
 */
@Composable
fun TvMediaPosterCard(
    media: MediaSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    // One merged semantics unit: poster, title and year are a single TalkBack stop. The poster
    // art carries no semantics of its own here (its content description / placeholder title would
    // repeat the title text below), and the root is clipped to the poster shape so the ripple is
    // bounded by it instead of washing over the whole column. Clipping the root also clips the
    // title/year area to that rounded shape — at the bottom corners the ripple (and, in the
    // extreme, descenders near the edge) is cut by the 12dp radius.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .semantics(mergeDescendants = true) {}
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = if (onLongClick != null) {
                    stringResource(R.string.card_long_press_actions)
                } else {
                    null
                },
            ),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        PosterArt(media = media)
        Text(
            text = media.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        // The year, not the score: a rating badge over a cover is the owner's explicit no, and
        // that decision is about the number's place, so the grid still names no score. A year is
        // the least a title needs to be told apart from its sequel.
        val year = media.releaseDate?.take(YEAR_LENGTH)?.takeIf { it.isNotBlank() }
        if (year != null) {
            Text(
                text = year,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

/** The 2:3 artwork box; its semantics are cleared so only the card's title text is announced. */
@Composable
private fun PosterArt(media: MediaSummary) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        PosterWithFallback(
            title = media.title,
            posterPath = media.posterPath,
            backdropPath = media.backdropPath,
            modifier = Modifier.fillMaxSize().clearAndSetSemantics {},
            mediaType = media.mediaType,
            mediaId = media.mediaId,
        )
        Box(
            modifier = Modifier.fillMaxSize().background(
                brush = Brush.verticalGradient(
                    0.5f to Color.Transparent,
                    1f to MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f),
                ),
            ),
        )
    }
}

private const val YEAR_LENGTH = 4

/** The loading twin of [TvMediaPosterCard]: poster, two title lines and the year line, same box. */
@Composable
fun TvMediaPosterCardSkeleton(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val titleLine = with(density) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    val yearLine = with(density) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
    ) {
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(MaterialTheme.shapes.medium),
        )
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(titleLine)
                .clip(MaterialTheme.shapes.small),
        )
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.62f)
                .height(titleLine)
                .clip(MaterialTheme.shapes.small),
        )
        ShimmerBox(
            modifier = Modifier
                .fillMaxWidth(0.32f)
                .height(yearLine)
                .clip(MaterialTheme.shapes.small),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TvMediaPosterCardPreview() {
    BaseTheme(darkTheme = false) {
        TvMediaPosterCard(
            media = MediaSummary(
                mediaId = 1,
                mediaType = "movie",
                title = "سبايدر-مان: يوم جديد",
                originalTitle = "Spider-Man: Brand New Day",
                posterPath = null,
                backdropPath = null,
                overview = null,
                imdbRating = 7.8,
                releaseDate = "2026-07-31",
            ),
            onClick = {},
        )
    }
}
