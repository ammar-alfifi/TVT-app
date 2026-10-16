package com.alfifi.tvtracker.feature.details.ui

import com.alfifi.tvtracker.core.domain.model.ImageItem
import com.alfifi.tvtracker.core.domain.model.VideoItem

/** One entry of the merged media carousel. */
internal sealed interface MediaEntry {
    data class Video(val item: VideoItem) : MediaEntry
    data class Image(val item: ImageItem) : MediaEntry
}
