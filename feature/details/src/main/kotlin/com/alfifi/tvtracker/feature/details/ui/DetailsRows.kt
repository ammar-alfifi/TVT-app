package com.alfifi.tvtracker.feature.details.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.ImageItem
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProviderOffer
import com.alfifi.tvtracker.core.domain.model.VideoItem
import com.alfifi.tvtracker.core.ui.component.TvMediaPosterCard
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import com.alfifi.tvtracker.core.ui.image.TmdbImages
import com.alfifi.tvtracker.core.ui.theme.TvSpacing
import com.alfifi.tvtracker.feature.details.R

/** Small section heading reused across the details body. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(horizontal = TvSpacing.md, vertical = TvSpacing.xs),
    )
}

/** Horizontal poster strip for recommendations/similar. */
@Composable
fun PosterRow(
    media: List<MediaSummary>,
    onMediaClick: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items = media, key = { "${it.mediaType}-${it.mediaId}" }) { item ->
            TvMediaPosterCard(
                media = item,
                onClick = { onMediaClick(item) },
                modifier = Modifier.width(POSTER_ROW_WIDTH),
            )
        }
    }
}

/** Cast strip: circular avatars that navigate to the person screen. */
@Composable
fun CastRow(
    cast: List<CastMember>,
    onPersonClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(TvSpacing.sm),
    ) {
        items(items = cast, key = { "${it.personId}-${it.order}" }) { member ->
            Column(
                modifier = Modifier
                    .width(CAST_ITEM_WIDTH)
                    .clickable { onPersonClick(member.personId) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TvSpacing.xxs),
            ) {
                TvRemoteImage(
                    url = TmdbImages.profile(member.profilePath),
                    contentDescription = member.name,
                    modifier = Modifier
                        .size(CAST_AVATAR_SIZE)
                        .clip(CircleShape),
                )
                Text(
                    text = member.name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                member.character?.let { character ->
                    Text(
                        text = character,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Trailer/teaser strip; tapping a card opens the video externally (Custom Tab). */
@Composable
fun VideosRow(
    videos: List<VideoItem>,
    onOpenVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items = videos, key = { it.key }) { video ->
            Box(
                modifier = Modifier
                    .width(VIDEO_WIDTH)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onOpenVideo(video) },
            ) {
                TvRemoteImage(
                    url = youtubeThumbnail(video.key),
                    contentDescription = video.name,
                    modifier = Modifier.fillMaxWidth(),
                )
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = stringResource(R.string.details_trailer_play),
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(40.dp),
                )
                Surface(
                    color = Color.Black.copy(alpha = 0.5f),
                    contentColor = Color.White,
                    modifier = Modifier.align(Alignment.BottomStart),
                ) {
                    Text(
                        text = video.name.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

/** Backdrop/still gallery; tapping an image opens the full-size asset externally. */
@Composable
fun GalleryRow(
    images: List<ImageItem>,
    onOpenImage: (ImageItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = TvSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items = images, key = { it.filePath }) { image ->
            Box(
                modifier = Modifier
                    .width(GALLERY_WIDTH)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = stringResource(R.string.details_media_images)) {
                        onOpenImage(image)
                    },
            ) {
                TvRemoteImage(
                    url = TmdbImages.backdrop(image.filePath),
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Legal streaming offers grouped by monetization category. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProvidersSection(
    providers: List<ProviderOffer>,
    onOpenProvider: (ProviderOffer) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        for (category in PROVIDER_CATEGORIES) {
            val offers = providers.filter { it.category == category }
            if (offers.isNotEmpty()) {
                Text(
                    text = stringResource(categoryLabel(category)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = TvSpacing.md, top = TvSpacing.xxs, bottom = TvSpacing.xxs),
                )
                FlowRow(
                    modifier = Modifier.padding(horizontal = TvSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.xs),
                ) {
                    offers.forEach { offer ->
                        ProviderChip(offer = offer, onClick = { onOpenProvider(offer) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderChip(
    offer: ProviderOffer,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.xs),
        ) {
            TvRemoteImage(
                url = TmdbImages.logo(offer.logoPath),
                contentDescription = offer.name,
                modifier = Modifier
                    .size(PROVIDER_LOGO_SIZE)
                    .clip(RoundedCornerShape(6.dp)),
            )
            Text(text = offer.name, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun categoryLabel(category: String): Int = when (category) {
    "flatrate" -> R.string.details_providers_flatrate
    "free" -> R.string.details_providers_free
    "ads" -> R.string.details_providers_ads
    "rent" -> R.string.details_providers_rent
    else -> R.string.details_providers_buy
}

private fun youtubeThumbnail(key: String): String = "https://img.youtube.com/vi/$key/mqdefault.jpg"

private val POSTER_ROW_WIDTH = 116.dp
private val CAST_ITEM_WIDTH = 84.dp
private val CAST_AVATAR_SIZE = 72.dp
private val VIDEO_WIDTH = 200.dp
private val GALLERY_WIDTH = 220.dp
private val PROVIDER_LOGO_SIZE = 28.dp
private val PROVIDER_CATEGORIES = listOf("flatrate", "free", "ads", "rent", "buy")
