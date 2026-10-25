package com.alfifi.tvtracker.core.domain.model

/**
 * A community review attached to a title (TMDB `/reviews`).
 *
 * [rating] is the author's 0–10 score when they left one; reviews without a score are still shown
 * because the text is the value. [createdAt] is the raw ISO timestamp — formatting belongs to the
 * UI so the domain stays locale-free.
 */
data class Review(
    val id: String,
    val author: String,
    val avatarPath: String? = null,
    val rating: Double? = null,
    val content: String,
    val createdAt: String? = null,
    val url: String? = null,
)
