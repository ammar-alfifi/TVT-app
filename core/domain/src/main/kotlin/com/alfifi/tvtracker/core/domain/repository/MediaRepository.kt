package com.alfifi.tvtracker.core.domain.repository

import com.alfifi.tvtracker.core.domain.model.MediaSummary

interface MediaRepository {

    /**
     * Trending content for the week.
     * @param refresh when true, bypass the fresh-cache path and hit the network.
     */
    suspend fun trendingMovies(language: String = "ar", refresh: Boolean = false): List<MediaSummary>

    suspend fun trendingSeries(language: String = "ar", refresh: Boolean = false): List<MediaSummary>
}
