package com.alfifi.tvtracker.feature.profile.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.core.ui.component.TvRemoteImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The owner's picture when the source carried one, else an initial (or person) tile. */
@Composable
internal fun SharedAvatar(name: String, imageUrl: String?) {
    val shape = CircleShape
    val ring = Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
    when {
        imageUrl.isNullOrBlank() -> AvatarInitial(name = name, modifier = ring)
        imageUrl.startsWith(DATA_URI_PREFIX) -> DataUriAvatar(
            dataUri = imageUrl,
            name = name,
            modifier = ring,
        )
        else -> TvRemoteImage(
            url = imageUrl,
            contentDescription = null,
            modifier = Modifier.size(AVATAR_SIZE).clip(shape).then(ring),
        )
    }
}

/** The fallback tile: the name's first letter, or a person glyph for an empty name. */
@Composable
private fun AvatarInitial(name: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(AVATAR_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val initial = name.firstOrNull()
        if (initial != null) {
            Text(
                text = initial.toString(),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/**
 * A `data:image/…` avatar, decoded on a background thread and downsampled to a bounded
 * size before it ever reaches the composition — a link can carry a huge string, and the
 * screen must not pay for all of it. Anything undecodable falls back to the initial.
 */
@Composable
private fun DataUriAvatar(dataUri: String, name: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, dataUri) {
        val decoded = withContext(Dispatchers.IO) { decodeDataUri(dataUri) }
        value = decoded?.asImageBitmap()
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(AVATAR_SIZE).clip(CircleShape).then(modifier),
        )
    } else {
        AvatarInitial(name = name, modifier = modifier)
    }
}

/** Decodes a base64 image data URI to a bounded bitmap, or null when it is not one. */
private fun decodeDataUri(dataUri: String): android.graphics.Bitmap? {
    val encoded = dataUri.substringAfter(',', missingDelimiterValue = "")
    val bytes = encoded.takeIf { it.isNotEmpty() }?.let { raw ->
        try {
            Base64.decode(raw, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val decoded = if (bytes == null || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        null
    } else {
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= AVATAR_MAX_DIMENSION &&
            bounds.outHeight / (sample * 2) >= AVATAR_MAX_DIMENSION
        ) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
    return decoded
}

private const val DATA_URI_PREFIX = "data:image/"
private const val AVATAR_MAX_DIMENSION = 256
private val AVATAR_SIZE = 72.dp
