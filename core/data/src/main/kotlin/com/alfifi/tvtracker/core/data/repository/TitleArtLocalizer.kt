package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.mapper.displayTitle
import com.alfifi.tvtracker.core.data.mapper.preferredPosterPath
import com.alfifi.tvtracker.core.domain.model.ExploreSection
import com.alfifi.tvtracker.core.domain.model.ExploreSectionType
import com.alfifi.tvtracker.core.domain.model.GlobalRankEntry
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.network.TmdbLanguage
import com.alfifi.tvtracker.core.network.api.TmdbApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gives a card its title, and its poster, in the language the user picked.
 *
 * Two callers need it: the ranked rows of «أشهر الأعمال»/«الأعلى تقييماً», whose bundled seed
 * carries one captured snapshot per title, and the explore rows, whose list endpoints return the
 * poster of the *title* language — so a user who reads Arabic with English posters would still see
 * Arabic artwork. Each title is asked for once per language pair and remembered; a failed request
 * leaves the card with the values it already had.
 */
@Singleton
class TitleArtLocalizer @Inject constructor(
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
            genreIds = art?.genreIds.orEmpty(),
            originCountries = art?.originCountries.orEmpty(),
            originalLanguage = art?.originalLanguage,
        )
    }

    /** The poster in the chosen poster language, or null when TMDB has none for this title. */
    suspend fun posterFor(kind: MediaKind, mediaId: Long): String? =
        artworkOf(kind, mediaId)?.posterPath

    /** True when the rows were fetched in another language than the one their posters should be. */
    fun posterLanguageDiffersFromTitle(): Boolean {
        val languages = TmdbLanguage.snapshot()
        return languages.poster.isNotBlank() && languages.poster != languages.title
    }

    /**
     * The same rows, with each card's poster fetched in the poster language.
     *
     * List endpoints return one `poster_path` per title and TMDB picks it for the *title*
     * language, so this is the only way a user who reads Arabic with English posters gets English
     * artwork. Rows whose posters already come from here (the IMDb ranks) are left as they are.
     */
    suspend fun repostered(
        sections: List<ExploreSection>,
        kind: MediaKind,
    ): List<ExploreSection> = coroutineScope {
        sections.map { section ->
            if (!section.type.usesTitlePosters()) return@map section
            val localized = section.items.map { item ->
                async {
                    // Per-item kind: a mixed feed (the Anime tab's film section) must ask the
                    // movie endpoint for its movies — the section's own kind is only a fallback.
                    val itemKind = when (item.mediaType) {
                        MediaKind.SERIES.raw -> MediaKind.SERIES
                        MediaKind.MOVIE.raw -> MediaKind.MOVIE
                        else -> kind
                    }
                    val poster = posterFor(itemKind, item.mediaId)
                    if (poster.isNullOrBlank()) item else item.copy(posterPath = poster)
                }
            }.awaitAll()
            section.copy(items = localized)
        }
    }

    private suspend fun artworkOf(kind: MediaKind, tmdbId: Long): Artwork? {
        // One snapshot for the cache key and the fetch below: switching languages between
        // the two reads used to file the new language's artwork under the old key.
        val languages = TmdbLanguage.snapshot()
        val key = "${kind.raw}|$tmdbId|${languages.title}|${languages.poster}"
        cache[key]?.let { return it }
        val lock = locks.computeIfAbsent(key) { Mutex() }
        return lock.withLock {
            cache[key] ?: semaphore.withPermit {
                cache[key] ?: fetch(kind, tmdbId, languages)?.also { cache[key] = it }
            }
        }
    }

    private suspend fun fetch(
        kind: MediaKind,
        tmdbId: Long,
        languages: TmdbLanguage.Snapshot,
    ): Artwork? = runCatchingCancellable {
        val response = tmdbApi.titleArt(
            kind = kind.raw,
            id = tmdbId,
            language = languages.title,
        )
        val title = response.displayTitle.takeIf { it != UNKNOWN_TITLE }
        Artwork(
            title = title,
            posterPath = response.preferredPosterPath(languages.poster),
            genreIds = response.genres.map { it.id },
            originCountries = response.originCountry,
            originalLanguage = response.originalLanguage,
        )
    }.getOrNull()

    /** The localized title/artwork of one title; [posterPath] is null when TMDB has no poster. */
    private class Artwork(
        val title: String?,
        val posterPath: String?,
        val genreIds: List<Int> = emptyList(),
        val originCountries: List<String> = emptyList(),
        val originalLanguage: String? = null,
    )

    private companion object {
        const val PARALLELISM = 4
        const val UNKNOWN_TITLE = "—"
    }
}

/** The sections whose posters come from the title-language list response. */
private fun ExploreSectionType.usesTitlePosters(): Boolean =
    this == ExploreSectionType.TRENDING ||
        this == ExploreSectionType.NEW_RELEASES ||
        this == ExploreSectionType.ANTICIPATED ||
        this == ExploreSectionType.SEASONAL_ANIME ||
        this == ExploreSectionType.ANIME_FILMS
