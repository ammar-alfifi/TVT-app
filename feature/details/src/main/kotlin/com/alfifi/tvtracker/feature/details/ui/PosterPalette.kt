package com.alfifi.tvtracker.feature.details.ui

import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest

/**
 * Derives a header tint from the poster (N6): the artwork's dark-muted colour. Returns `null`
 * while loading or when extraction fails, so callers can fall back to a plain scrim.
 */
@Composable
fun rememberPosterTint(url: String?): Color? {
    val context = LocalContext.current
    var tint by remember(url) { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) {
        tint = if (url.isNullOrBlank()) {
            null
        } else {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .allowHardware(false)
                    .size(PALETTE_SAMPLE_SIZE)
                    .build()
                val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
                if (bitmap == null) {
                    null
                } else {
                    val palette = Palette.from(bitmap).generate()
                    val argb = palette.getDarkMutedColor(
                        palette.getMutedColor(palette.getDominantColor(FALLBACK_ARGB)),
                    )
                    if (argb == FALLBACK_ARGB) null else Color(argb)
                }
            }.getOrNull()
        }
    }
    return tint
}

private const val PALETTE_SAMPLE_SIZE = 120
private const val FALLBACK_ARGB = 0
