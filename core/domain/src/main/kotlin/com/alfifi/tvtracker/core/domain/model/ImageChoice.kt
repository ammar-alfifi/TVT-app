package com.alfifi.tvtracker.core.domain.model

/**
 * One remote picture the user can give a list item.
 *
 * [url] is the full-size image the app downloads and keeps; [thumbUrl] is the smaller copy the
 * picker draws while the user decides. They are separate because a list can hold a 4K backdrop
 * without paying for it until it is actually chosen.
 */
data class ImageChoice(
    val url: String,
    val thumbUrl: String = url,
    /** True when this choice came from the work's cast rather than its own gallery. */
    val isCharacter: Boolean = false,
)
