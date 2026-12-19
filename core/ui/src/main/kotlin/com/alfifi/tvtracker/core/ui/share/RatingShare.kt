package com.alfifi.tvtracker.core.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import com.alfifi.tvtracker.core.domain.format.RatingFormat
import com.alfifi.tvtracker.core.ui.R
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import java.util.Locale

/**
 * One rating the user can share. The shape decides the payload: a work carries its identity,
 * year, type and IMDb score; an episode carries the show it belongs to and its S/E pair. The
 * share format itself is chosen once in [RatingShareText] so every screen speaks the same way.
 */
sealed interface RatingShare {
    data class Work(
        val title: String,
        val isSeries: Boolean,
        val year: String? = null,
        val myRating: Double? = null,
        val imdbRating: Double? = null,
        val review: String? = null,
    ) : RatingShare

    data class Episode(
        val showTitle: String,
        val season: Int,
        val episode: Int,
        val episodeTitle: String? = null,
        val myRating: Double? = null,
        val review: String? = null,
    ) : RatingShare
}

/** The localized fragments of a rating payload; the order and omissions live in the builder. */
data class RatingShareLabels(
    val typeSeries: String,
    val typeMovie: String,
    val myRating: String,
    val episodeRating: String,
    val imdb: String,
    val episodeCode: String,
    val separator: String,
)

/**
 * Builds the text carried by every text share of a rating. A missing value is omitted rather
 * than printed as a placeholder.
 */
object RatingShareText {
    fun build(share: RatingShare, labels: RatingShareLabels): String = when (share) {
        is RatingShare.Work -> work(share, labels)
        is RatingShare.Episode -> episode(share, labels)
    }

    private fun work(share: RatingShare.Work, labels: RatingShareLabels): String = buildList {
        add(share.title.trim())
        val type = if (share.isSeries) labels.typeSeries else labels.typeMovie
        val meta = listOfNotNull(type, share.year?.trim()?.takeIf { it.isNotEmpty() })
            .joinToString(labels.separator)
        if (meta.isNotBlank()) add(meta)
        share.myRating?.takeIf { it.isFinite() && it > 0.0 }?.let { rating ->
            add(labels.myRating.format(RatingFormat.oneDecimal(rating)))
        }
        share.imdbRating?.takeIf { it.isFinite() && it > 0.0 }?.let { rating ->
            add(labels.imdb.format(RatingFormat.oneDecimal(rating)))
        }
        share.review?.trim()?.takeIf { it.isNotEmpty() }?.let { add("“$it”") }
    }.filter { it.isNotBlank() }.joinToString("\n")

    private fun episode(share: RatingShare.Episode, labels: RatingShareLabels): String = buildList {
        add(share.showTitle.trim())
        add(String.format(Locale.US, labels.episodeCode, share.season, share.episode))
        share.episodeTitle?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        share.myRating?.takeIf { it.isFinite() && it > 0.0 }?.let { rating ->
            add(labels.episodeRating.format(RatingFormat.oneDecimal(rating)))
        }
        share.review?.trim()?.takeIf { it.isNotEmpty() }?.let { add("“$it”") }
    }.filter { it.isNotBlank() }.joinToString("\n")
}

/** The localized [RatingShareLabels] read from resources at composition time. */
@Composable
fun rememberRatingShareLabels(): RatingShareLabels = RatingShareLabels(
    typeSeries = stringResource(R.string.rating_share_series),
    typeMovie = stringResource(R.string.rating_share_movie),
    myRating = stringResource(R.string.rating_share_my_rating),
    episodeRating = stringResource(R.string.rating_share_episode_rating),
    imdb = stringResource(R.string.rating_share_imdb),
    episodeCode = stringResource(R.string.rating_share_episode_code),
    separator = stringResource(R.string.rating_share_separator),
)

/** Shares one rating as text, with a preview and a copy exit, from any screen. */
@Composable
fun RatingShareDialog(
    share: RatingShare,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val labels = rememberRatingShareLabels()
    val clipboardLabel = stringResource(R.string.rating_share_title)
    val text = remember(share, labels) { RatingShareText.build(share, labels) }
    var copied by remember(share) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(R.string.rating_share_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(TvSpacing.sm)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = TextDirection.Content,
                        ),
                        modifier = Modifier.padding(TvSpacing.sm),
                    )
                }
                TextButton(onClick = {
                    copyToClipboard(context, clipboardLabel, text)
                    copied = true
                }) {
                    Text(
                        text = stringResource(
                            if (copied) R.string.rating_share_copied else R.string.rating_share_copy,
                        ),
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { shareText(context, text) }) {
                Text(text = stringResource(R.string.rating_share_share))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.rating_share_close))
            }
        },
    )
}
