package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.displayTitle
import com.alfifi.tvtracker.core.data.mapper.preferredPosterPath
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gives a ranked row its title and poster in the language the user picked.
 *
 * The ranking itself is language-free (IMDb votes) and its bundled seed carries one captured
 * snapshot per title, so without this the rows of «أشهر الأعمال» and «الأعلى تقييماً» would stay in
 * whichever language the seed was built with. Each title is asked for once per language pair and
 * remembered; a failed request falls back to the seed values.
 */
@Singleton
class RankedRowLocalizer @Inject constructor(
    private val tmdbApi: TmdbApi,
) {

    private val cache = ConcurrentHashMap<String, Artwork>()
    private val semaphore = Semaphore(PARALLELISM)

    /** Per-key locks so two identical requests never leave the device twice. */
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun localize(entry: GlobalRankEntry, kind: MediaKind): MediaSummary? {
        val tmdbId = entry.tmdbId
        val seedTitle = entry.title
        if (tmdbId == null || seedTitle == null) return null
        val art = artworkOf(kind, tmdbId)
        return MediaSummary(
            mediaId = tmdbId,
            mediaType = kind.raw,
            title = art?.title ?: seedTitle,
            originalTitle = null,
            posterPath = art?.posterPath ?: entry.posterPath,
            backdropPath = null,
            overview = null,
            releaseDate = entry.year?.toString(),
            imdbRating = entry.rating,
            imdbVotes = entry.votes,
        )
    }

    private suspend fun artworkOf(kind: MediaKind, tmdbId: Long): Artwork? {
        val key = "${kind.raw}|$tmdbId|${TmdbLanguage.title}|${TmdbLanguage.poster}"
        cache[key]?.let { return it }
        val lock = locks.getOrPut(key) { Mutex() }
        return lock.withLock {
            cache[key] ?: semaphore.withPermit {
                cache[key] ?: fetch(kind, tmdbId)?.also { cache[key] = it }
            }
        }
    }

    private suspend fun fetch(kind: MediaKind, tmdbId: Long): Artwork? = runCatching {
        val response = tmdbApi.titleArt(
            kind = kind.raw,
            id = tmdbId,
            language = TmdbLanguage.title,
        )
        val title = response.displayTitle.takeIf { it != UNKNOWN_TITLE }
        Artwork(title = title, posterPath = response.preferredPosterPath(TmdbLanguage.poster))
    }.getOrNull()

    /** The localized title/artwork of one title; [posterPath] is null when TMDB has no poster. */
    private class Artwork(val title: String?, val posterPath: String?)

    private companion object {
        const val PARALLELISM = 4
        const val UNKNOWN_TITLE = "—"
    }
}
