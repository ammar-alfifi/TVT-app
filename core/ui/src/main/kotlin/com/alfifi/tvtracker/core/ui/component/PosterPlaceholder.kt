package com.alfifi.tvtracker.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.alfifi.tvtracker.core.common.extension.firstCodePointOrPlaceholder
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing

/**
 * Designed poster fallback: a deterministic gradient derived from the title plus its first letter
 * (MODIFICATIONS §4.5). Used by every poster surface when both poster and backdrop are missing.
 */
@Composable
fun PosterPlaceholder(title: String, modifier: Modifier = Modifier) {
    val base = rememberPlaceholderColor(title)
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(base, base.copy(alpha = 0.55f), MaterialTheme.colorScheme.surfaceVariant),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title.firstCodePointOrPlaceholder(),
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomCenter).padding(TvSpacing.xs),
        )
    }
}

/** Stable hue per title so the same title always gets the same placeholder identity. */
@Composable
private fun rememberPlaceholderColor(title: String): Color {
    // `mod`, not `absoluteValue %`: Int.MIN_VALUE.absoluteValue is still negative, and Color.hsl
    // rejects a hue outside 0..360 — one such title would throw during composition and take the
    // whole grid down.
    val hue = title.hashCode().mod(360).toFloat()
    // The gradient ends on the theme's surfaceVariant, so a fixed mid-tone sits at a different
    // contrast on each theme: dark enough in dark mode, washed out in light. Lightness follows the
    // theme's own surface instead.
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    return Color.hsl(hue = hue, saturation = 0.35f, lightness = if (light) 0.82f else 0.32f)
}

/** Poster → dimmed backdrop → designed placeholder (the unified fallback chain). */
@Composable
fun PosterWithFallback(
    title: String,
    posterPath: String?,
    backdropPath: String?,
    modifier: Modifier = Modifier,
    mediaType: String? = null,
    mediaId: Long? = null,
) {
    val customPoster = currentCustomPosterUrl(mediaType, mediaId)
    // A failed load advances the chain (poster -> backdrop -> placeholder) instead of
    // settling on a blank box: a 404/expired path must not hide usable fallback art.
    var customFailed by remember(customPoster) { mutableStateOf(false) }
    var posterFailed by remember(posterPath) { mutableStateOf(false) }
    var backdropFailed by remember(backdropPath) { mutableStateOf(false) }
    when {
        customPoster != null && !customFailed -> TvRemoteImage(
            url = customPoster,
            contentDescription = title,
            modifier = modifier,
            onError = { customFailed = true },
        )

        !posterPath.isNullOrBlank() && !posterFailed -> CoilAsyncPoster(
            path = posterPath,
            contentDescription = title,
            modifier = modifier,
            mediaType = mediaType,
            mediaId = mediaId,
            onError = { posterFailed = true },
        )

        !backdropPath.isNullOrBlank() && !backdropFailed -> Box(modifier = modifier) {
            CoilAsyncPoster(
                path = backdropPath,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
                onError = { backdropFailed = true },
            )
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(TvSpacing.xs),
            )
        }

        else -> PosterPlaceholder(title = title, modifier = modifier)
    }
}

/**
 * Landscape art for wide cards, in the order the content demands: an episode's own still, then the
 * work's backdrop (its "cover"), then its poster cropped to the same box, then the designed
 * placeholder.
 *
 * Episode stills and backdrops are 16:9 while posters are 2:3, so a wide card that shows an episode
 * must ask for the episode's image, and a card that shows a title must ask for the title's backdrop.
 * A poster — custom or TMDB — is only ever the fallback: a portrait image never displaces the cover.
 * [logoPath] draws the title's wordmark over the backdrop, so a cover reads like the site's
 * logo-integrated art; the caller owns the box shape.
 */
@Composable
fun WideImageWithFallback(
    title: String,
    modifier: Modifier = Modifier,
    stillPath: String? = null,
    backdropPath: String? = null,
    posterPath: String? = null,
    logoPath: String? = null,
    mediaType: String? = null,
    mediaId: Long? = null,
) {
    val customPoster = currentCustomPosterUrl(mediaType, mediaId)
    var stillFailed by remember(stillPath) { mutableStateOf(false) }
    var backdropFailed by remember(backdropPath) { mutableStateOf(false) }
    // Separate failure flags, as in PosterWithFallback: a failed custom image must
    // fall through to the TMDB poster instead of hiding both behind one flag.
    var customFailed by remember(customPoster) { mutableStateOf(false) }
    var posterFailed by remember(posterPath) { mutableStateOf(false) }
    when (
        wideArtLayer(
            stillPath.takeUnless { stillFailed },
            backdropPath.takeUnless { backdropFailed },
            posterPath.takeUnless { posterFailed },
            customPoster.takeUnless { customFailed },
        )
    ) {
        WideArtLayer.STILL -> TvRemoteImage(
            url = TmdbImages.still(stillPath, TmdbImages.CARD_ART_SIZE),
            contentDescription = title,
            modifier = modifier,
            onError = { stillFailed = true },
        )

        WideArtLayer.COVER -> Box(modifier = modifier) {
            TvRemoteImage(
                url = TmdbImages.backdrop(backdropPath),
                contentDescription = title,
                modifier = Modifier.matchParentSize(),
                onError = { backdropFailed = true },
            )
            val logoUrl = TmdbImages.titleLogo(logoPath, TmdbImages.CARD_ART_SIZE)
            if (logoUrl != null) {
                // Wordmarks are mostly white: a hair of shade keeps them legible on bright art
                // without turning the cover into a dark tile.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = LOGO_SCRIM_ALPHA)),
                )
                TvRemoteImage(
                    url = logoUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    showLoading = false,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(LOGO_WIDTH_FRACTION)
                        .fillMaxHeight(LOGO_HEIGHT_FRACTION),
                )
            }
        }

        WideArtLayer.POSTER -> CoilAsyncPoster(
            path = posterPath,
            contentDescription = title,
            modifier = modifier,
            mediaType = mediaType,
            mediaId = mediaId,
            // After the custom image failed, load the TMDB poster directly instead of
            // resolving (and re-failing on) the same broken override.
            ignoreCustomOverride = customFailed,
            onError = {
                if (customPoster != null && !customFailed) customFailed = true else posterFailed = true
            },
        )

        WideArtLayer.PLACEHOLDER -> PosterPlaceholder(title = title, modifier = modifier)
    }
}

/** What a landscape box draws, decided once so the precedence is testable off-device. */
internal enum class WideArtLayer { STILL, COVER, POSTER, PLACEHOLDER }

/**
 * The precedence a landscape box follows: an episode's own still, then the work's cover
 * (backdrop), then its poster, then the designed placeholder.
 *
 * A custom poster is still a poster — the user picked the title's portrait art, not a cover — so it
 * only takes over the poster tier and never displaces the cover. See `WideArtLayerTest`.
 */
internal fun wideArtLayer(
    stillPath: String?,
    backdropPath: String?,
    posterPath: String?,
    customPosterUrl: String?,
): WideArtLayer = when {
    !stillPath.isNullOrBlank() -> WideArtLayer.STILL
    !backdropPath.isNullOrBlank() -> WideArtLayer.COVER
    customPosterUrl != null || !posterPath.isNullOrBlank() -> WideArtLayer.POSTER
    else -> WideArtLayer.PLACEHOLDER
}

/** The wordmark sits inside the cover, wide enough to read and never cropping the art. */
private const val LOGO_WIDTH_FRACTION = 0.55f
private const val LOGO_HEIGHT_FRACTION = 0.38f
private const val LOGO_SCRIM_ALPHA = 0.18f
