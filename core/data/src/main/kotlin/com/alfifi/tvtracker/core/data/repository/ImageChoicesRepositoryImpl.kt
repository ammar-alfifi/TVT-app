package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.domain.model.ImageChoice
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.parseListItemKey
import com.alfifi.tvtracker.core.domain.repository.ImageChoicesRepository
import com.alfifi.tvtracker.core.network.api.TmdbApi
import com.alfifi.tvtracker.core.network.api.TvMazeApi
import com.alfifi.tvtracker.core.network.model.TmdbImageDto
import com.alfifi.tvtracker.core.network.model.TvMazeCastDto
import com.alfifi.tvtracker.core.network.model.TvMazeImageDto
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pictures for the list's image picker.
 *
 * A title's choices are its own TMDB gallery (posters first, then backdrops/stills); a character's
 * are the portraits of the actor and the role in the work's TVmaze cast. Movies and people have no
 * TVmaze show, so a movie character falls back to the actor's TMDB portraits.
 *
 * Nothing is cached: the sheet is opened on demand and the answer is small; a stale gallery is
 * worse than one extra request.
 */
@Singleton
@Suppress("TooManyFunctions") // one small mapping helper per picture shape.
class ImageChoicesRepositoryImpl @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val tvMazeApi: TvMazeApi,
) : ImageChoicesRepository {

    override suspend fun choices(item: ListItem): List<ImageChoice> {
        val ref = parseListItemKey(item.itemKey) ?: return emptyList()
        val choices = when (ref) {
            is ListItemRef.Movie -> tmdbChoices(ref.mediaId, kind = "movie")
            is ListItemRef.Series -> tmdbChoices(ref.mediaId, kind = "tv")
            is ListItemRef.Season -> seasonChoices(ref)
            is ListItemRef.Episode -> episodeChoices(ref)
            is ListItemRef.Person -> personChoices(ref.personId)
            is ListItemRef.Character -> characterChoices(ref, item)
        }
        return choices.distinctBy { it.url }.take(MAX_CHOICES)
    }

    override suspend fun posters(mediaType: String, mediaId: Long): List<ImageChoice> {
        val images = if (mediaType == "tv") {
            tmdbApi.tvImages(mediaId)
        } else {
            tmdbApi.movieImages(mediaId)
        }
        return images.posters
            .mapNotNull { it.posterChoice() }
            .distinctBy { it.url }
            .take(MAX_CHOICES)
    }

    override suspend fun backdrops(mediaType: String, mediaId: Long): List<ImageChoice> {
        val images = if (mediaType == "tv") {
            tmdbApi.tvImages(mediaId)
        } else {
            tmdbApi.movieImages(mediaId)
        }
        return images.backdrops
            .mapNotNull { it.backdropChoice() }
            .distinctBy { it.url }
            .take(MAX_CHOICES)
    }

    private suspend fun tmdbChoices(id: Long, kind: String): List<ImageChoice> {
        val images = runCatchingCancellable {
            if (kind == "movie") tmdbApi.movieImages(id) else tmdbApi.tvImages(id)
        }.getOrNull() ?: return emptyList()
        // IMDb has no image-gallery API; its public primary photo is the one picture it can give
        // (the same endpoint the web client uses). The app's own TMDB gallery supplies the rest.
        val imdb = runCatchingCancellable { tmdbApi.externalIds(kind, id).imdbId }.getOrNull()
        val imdbChoice = imdb?.takeIf { it.isNotBlank() }?.let {
            ImageChoice(url = "$IMDB_PHOTO/$it", thumbUrl = "$IMDB_PHOTO/$it")
        }
        return listOfNotNull(imdbChoice) +
            images.posters.mapNotNull { it.posterChoice() } +
            images.backdrops.mapNotNull { it.backdropChoice() } +
            images.stills.mapNotNull { it.stillChoice() }
    }

    private suspend fun seasonChoices(ref: ListItemRef.Season): List<ImageChoice> {
        val season = runCatchingCancellable { tmdbApi.seasonImages(ref.showId, ref.seasonNumber) }.getOrNull()
        val show = runCatchingCancellable { tmdbApi.tvImages(ref.showId) }.getOrNull()
        return season?.posters.orEmpty().mapNotNull { it.posterChoice() } +
            show?.posters.orEmpty().mapNotNull { it.posterChoice() } +
            show?.backdrops.orEmpty().take(MAX_SHOW_BACKDROPS).mapNotNull { it.backdropChoice() }
    }

    private suspend fun episodeChoices(ref: ListItemRef.Episode): List<ImageChoice> {
        val episode = runCatchingCancellable {
            tmdbApi.episodeImages(ref.showId, ref.seasonNumber, ref.episodeNumber)
        }.getOrNull()
        val show = runCatchingCancellable { tmdbApi.tvImages(ref.showId) }.getOrNull()
        return episode?.stills.orEmpty().mapNotNull { it.stillChoice() } +
            show?.posters.orEmpty().mapNotNull { it.posterChoice() } +
            show?.backdrops.orEmpty().take(MAX_SHOW_BACKDROPS).mapNotNull { it.backdropChoice() }
    }

    private suspend fun personChoices(personId: Long): List<ImageChoice> {
        val images = runCatchingCancellable { tmdbApi.personImages(personId) }.getOrNull() ?: return emptyList()
        return images.profiles.mapNotNull { it.profileChoice() }
    }

    /**
     * A character: TVmaze's pictures of the role and the actor first (the work's cast is the only
     * source that has both), then the actor's TMDB portraits as a fallback.
     */
    private suspend fun characterChoices(ref: ListItemRef.Character, item: ListItem): List<ImageChoice> {
        val tvmaze = if (ref.isMovie) emptyList() else tvmazeChoices(ref, item)
        return tvmaze + personChoices(ref.personId)
    }

    private suspend fun tvmazeChoices(ref: ListItemRef.Character, item: ListItem): List<ImageChoice> {
        val show = runCatchingCancellable {
            tmdbApi.details(
                kind = "tv",
                id = ref.workId,
                language = "en",
                appendToResponse = "external_ids",
            )
        }.getOrNull()
        val mazeShow = show?.let { details ->
            details.externalIds?.imdbId
                ?.let { imdb -> runCatchingCancellable { tvMazeApi.lookupShow(imdb) }.getOrNull() }
                ?: details.originalTitle?.let { name ->
                    runCatchingCancellable { tvMazeApi.searchShow(name) }.getOrNull()
                }
        }
        val cast = mazeShow?.let { runCatchingCancellable { tvMazeApi.cast(it.id) }.getOrNull() }.orEmpty()
        val actorName = runCatchingCancellable { tmdbApi.person(ref.personId, "en", "external_ids").name }
            .getOrNull()
        val member = cast.firstOrNull { castMember ->
            actorName != null && castMember.person.name.equals(actorName, ignoreCase = true)
        } ?: cast.firstOrNull { castMember ->
            castMember.character.name.equals(item.title, ignoreCase = true)
        }
        return member?.choices().orEmpty()
    }

    private fun TvMazeCastDto.choices(): List<ImageChoice> {
        val images = listOfNotNull(
            character.image?.toChoice(original = false),
            character.image?.toChoice(original = true),
            person.image?.toChoice(original = false),
            person.image?.toChoice(original = true),
        )
        return images.distinctBy { it.url }
    }

    private fun TvMazeImageDto.toChoice(original: Boolean): ImageChoice? {
        val full = if (original) (this.original ?: medium) else (medium ?: this.original)
        return full?.let { ImageChoice(url = it, thumbUrl = medium ?: it, isCharacter = true) }
    }

    private fun TmdbImageDto.posterChoice(): ImageChoice? =
        if (filePath.isBlank()) {
            null
        } else {
            ImageChoice(
                url = tmdbUrl(filePath, "w500"),
                thumbUrl = tmdbUrl(filePath, "w185"),
                path = filePath,
                isTextless = language.isNullOrBlank() || language.equals("xx", ignoreCase = true),
            )
        }

    private fun TmdbImageDto.backdropChoice(): ImageChoice? =
        if (filePath.isBlank()) {
            null
        } else {
            ImageChoice(
                url = tmdbUrl(filePath, "w780"),
                thumbUrl = tmdbUrl(filePath, "w300"),
                path = filePath,
            )
        }

    private fun TmdbImageDto.stillChoice(): ImageChoice? =
        if (filePath.isBlank()) {
            null
        } else {
            ImageChoice(
                url = tmdbUrl(filePath, "w300"),
                thumbUrl = tmdbUrl(filePath, "w185"),
                path = filePath,
            )
        }

    private fun TmdbImageDto.profileChoice(): ImageChoice? =
        if (filePath.isBlank()) {
            null
        } else {
            ImageChoice(
                url = tmdbUrl(filePath, "w342"),
                thumbUrl = tmdbUrl(filePath, "w185"),
                path = filePath,
            )
        }

    private fun tmdbUrl(path: String, size: String): String = "$TMDB_BASE/$size$path"

    private companion object {
        private const val TMDB_BASE = "https://image.tmdb.org/t/p"
        private const val IMDB_PHOTO = "https://imdb.iamidiotareyoutoo.com/photo"
        private const val MAX_CHOICES = 30
        private const val MAX_SHOW_BACKDROPS = 6
    }
}
