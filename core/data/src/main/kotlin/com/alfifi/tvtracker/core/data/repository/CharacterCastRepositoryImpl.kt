package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.CastMember
import com.alfifi.tvtracker.core.domain.model.CharacterCastMember
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.repository.CharacterCastRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.network.api.TvMazeApi
import com.alfifi.tvtracker.core.network.model.TvMazeCastDto
import com.alfifi.tvtracker.core.network.model.TvMazeImageDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves a work's cast through the app's offline-first details cache and, for series, TVmaze.
 *
 * TMDB is the credit list — every actor and the role they play. TVmaze is the only source with a
 * portrait of the *character*; its cast is matched to TMDB by the actor's name first, then by the
 * role's name, because translations and credit order differ between the two services.
 *
 * Results are memoized for [CACHE_TTL_MS]: enriching a list of characters repeats the same work
 * lookup for every row, and the cast of a show does not change between those calls.
 */
@Singleton
class CharacterCastRepositoryImpl @Inject constructor(
    private val detailsRepository: DetailsRepository,
    private val tvMazeApi: TvMazeApi,
) : CharacterCastRepository {

    private val mutex = Mutex()
    private val cache = mutableMapOf<String, CachedCast>()

    override suspend fun cast(mediaId: Long, isMovie: Boolean): List<CharacterCastMember>? {
        val key = "${if (isMovie) "movie" else "tv"}:$mediaId"
        val cached = mutex.withLock {
            cache[key]?.takeIf { now() - it.fetchedAt < CACHE_TTL_MS }?.members
        }
        return cached ?: load(key, mediaId, isMovie)
    }

    private suspend fun load(
        key: String,
        mediaId: Long,
        isMovie: Boolean,
    ): List<CharacterCastMember>? {
        val work = detailsRepository.refreshDetails(
            mediaType = if (isMovie) "movie" else "tv",
            mediaId = mediaId,
        ) ?: return null
        val mazeCast = if (isMovie) emptyList() else tvmazeCast(work)
        val members = work.cast
            .map { credit -> credit.toMember(mazeCast) }
            .distinctBy { it.personId to it.characterName }
        mutex.withLock {
            if (cache.size >= MAX_CACHED_WORKS) cache.remove(cache.keys.first())
            cache[key] = CachedCast(members = members, fetchedAt = now())
        }
        return members
    }

    private fun CastMember.toMember(mazeCast: List<TvMazeCastDto>): CharacterCastMember {
        val match = mazeCast.firstOrNull { it.person.name.equals(name, ignoreCase = true) }
            ?: mazeCast.firstOrNull { maze ->
                character != null && maze.character.name.equals(character, ignoreCase = true)
            }
        return CharacterCastMember(
            personId = personId,
            characterName = character?.takeIf { it.isNotBlank() }
                ?: match?.character?.name?.takeIf { it.isNotBlank() }
                ?: name,
            actorName = name,
            characterImageUrl = match?.character?.image?.fullUrl(),
            actorProfilePath = profilePath,
        )
    }

    /**
     * The show's TVmaze cast: by IMDb id when the series has one, otherwise by its original title
     * (the localized title would search TVmaze in the wrong language).
     */
    private suspend fun tvmazeCast(work: MediaDetails): List<TvMazeCastDto> {
        val show = work.externalIds?.imdbId?.takeIf { it.isNotBlank() }
            ?.let { imdb -> runCatchingCancellable { tvMazeApi.lookupShow(imdb) }.getOrNull() }
            ?: work.originalTitle?.takeIf { it.isNotBlank() }
                ?.let { title -> runCatchingCancellable { tvMazeApi.searchShow(title) }.getOrNull() }
            ?: return emptyList()
        return runCatchingCancellable { tvMazeApi.cast(show.id) }.getOrDefault(emptyList())
    }

    private fun TvMazeImageDto.fullUrl(): String? = original ?: medium

    private fun now(): Long = System.currentTimeMillis()

    private data class CachedCast(val members: List<CharacterCastMember>, val fetchedAt: Long)

    private companion object {
        /** Long enough to cover one enrichment pass, short enough to notice a recast. */
        const val CACHE_TTL_MS = 10 * 60 * 1000L
        const val MAX_CACHED_WORKS = 16
    }
}
