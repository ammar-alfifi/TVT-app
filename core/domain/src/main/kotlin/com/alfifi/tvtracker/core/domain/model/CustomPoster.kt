package com.alfifi.tvtracker.core.domain.model

/** Stable key for a title's custom poster: the same media type + TMDB id everywhere in the app. */
fun customPosterKey(mediaType: String, mediaId: Long): String = "${mediaType}_$mediaId"
