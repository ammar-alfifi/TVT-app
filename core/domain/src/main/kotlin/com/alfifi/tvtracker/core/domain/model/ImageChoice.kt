package com.alfifi.tvtracker.core.domain.model

/**
 * One remote picture the user can give a list item (or a share card).
 *
 * [url] is the full-size image the app downloads and keeps; [thumbUrl] is the smaller copy the
 * picker draws while the user decides. They are separate because a list can hold a 4K backdrop
 * without paying for it until it is actually chosen. [path] is the TMDB file path behind the
 * two URLs when the choice came from a TMDB gallery, so a consumer that needs another size
 * bucket (the share export's large poster/backdrop) can ask for it instead of settling.
 */
data class ImageChoice(
    val url: String,
    val thumbUrl: String = url,
    /** True when this choice came from the work's cast rather than its own gallery. */
    val isCharacter: Boolean = false,
    /** The TMDB file path (`/abc.jpg`) behind [url]; null for non-TMDB sources. */
    val path: String? = null,
    /** True for a textless picture with no baked-in title logo or lettering. */
    val isTextless: Boolean = false,
)
