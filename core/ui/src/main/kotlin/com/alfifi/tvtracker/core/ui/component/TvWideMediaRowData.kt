package com.alfifi.tvtracker.core.ui.component

/**
 * Everything one wide media row draws, already flattened by the caller: identity lines are
 * prebuilt text (the lists compose their subtitle/date from their own strings, a shared
 * profile from its snapshot's fields), scores stay numeric because their rendering is the
 * row's own. No feature model crosses into this component.
 */
data class TvWideMediaRowData(
    val title: String,
    val subtitle: String? = null,
    val metaText: String? = null,
    val dateText: String? = null,
    val review: String? = null,
    val posterPath: String? = null,
    val secondaryPosterPath: String? = null,
    val backdropPath: String? = null,
    val mediaType: String? = null,
    val mediaId: Long? = null,
    val publicRating: Double? = null,
    val personalRating: Double? = null,
    val isLiked: Boolean = false,
)
