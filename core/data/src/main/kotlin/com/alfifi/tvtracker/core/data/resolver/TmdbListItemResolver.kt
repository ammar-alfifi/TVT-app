package com.alfifi.tvtracker.core.data.resolver

import android.content.Context
import android.content.res.Configuration
import androidx.core.os.ConfigurationCompat
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.R
import com.alfifi.tvtracker.core.domain.format.withWesternDigits
import com.alfifi.tvtracker.core.domain.model.EpisodeItem
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListMeta
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.RatingValue
import com.alfifi.tvtracker.core.domain.model.SeasonSummary
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import com.alfifi.tvtracker.core.domain.repository.CharacterCastRepository
import com.alfifi.tvtracker.core.domain.repository.DetailsRepository
import com.alfifi.tvtracker.core.domain.repository.ListItemResolver
import com.alfifi.tvtracker.core.domain.repository.RatingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves a list item through the app's existing offline-first repositories, so an enrichment
 * costs nothing extra: `refreshDetails` fills the same cache the details screen reads, and the
 * person payload comes from the same browse repository the person screen uses.
 *
 * Kind by kind:
 * - **movie / series** → title, release year, poster.
 * - **season** → «الموسم N», the season poster, and the series title as the work.
 * - **episode** → episode name, still image, series title as the work.
 * - **person** → name and profile image.
 * - **character** → the character's name from the work's cast plus the actor's profile, with the
 *   work title — exactly the three lines the web shows for a character.
 *
 * Every kind except a person also carries a [ListMeta]: the same public chips the web resolves live
 * for each card (rating, year, genres, runtime, network, counts, synopsis, still, adult flag). The
 * app captures them here, once, so a list drawn offline still looks like the web.
 */
@Singleton
class TmdbListItemResolver @Inject constructor(
    private val detailsRepository: DetailsRepository,
    private val browseRepository: BrowseRepository,
    private val ratingsRepository: RatingsRepository,
    private val characterCastRepository: CharacterCastRepository,
    @ApplicationContext context: Context,
) : ListItemResolver {

    // R5 keeps numerals Western in both locales, as it does for generated notification text.
    private val westernContext: Context = westernContext(context)

    override suspend fun resolve(ref: ListItemRef): ListItemSnapshot? = withContext(Dispatchers.IO) {
        runCatchingCancellable { resolveOrNull(ref) }
            .onFailure { Timber.w(it, "تعذّر إثراء العنصر %s", ref.itemKey) }
            .getOrNull()
    }

    override suspend fun episodeRatings(showId: Long, seasonNumber: Int): Map<Int, Double> =
        withContext(Dispatchers.IO) {
            val imdbId = detailsRepository.refreshDetails("tv", showId)?.externalIds?.imdbId
                ?: return@withContext emptyMap()
            val ratings = runCatchingCancellable {
                ratingsRepository.episodeRatings(imdbId, seasonNumber)
            }.onFailure {
                Timber.w(it, "تعذّر جلب تقييمات الموسم %s من %s", seasonNumber, showId)
            }.getOrNull() ?: return@withContext emptyMap()
            ratings.mapNotNull { (episode, rating) ->
                rating.value.takeIf { value -> value.isFinite() && value > 0.0 }
                    ?.let { value -> episode to value }
            }.toMap()
        }

    private suspend fun resolveOrNull(ref: ListItemRef): ListItemSnapshot? = when (ref) {
        is ListItemRef.Movie -> media("movie", ref.mediaId)
        is ListItemRef.Series -> media("tv", ref.mediaId)
        is ListItemRef.Season -> season(ref)
        is ListItemRef.Episode -> episode(ref)
        is ListItemRef.Person -> person(ref.personId)
        is ListItemRef.Character -> character(ref)
    }

    private suspend fun media(kind: String, mediaId: Long): ListItemSnapshot? {
        val details = detailsRepository.refreshDetails(kind, mediaId) ?: return null
        return ListItemSnapshot(
            title = details.title,
            // No subtitle: the web draws the year as a stat chip, never as a line under the title
            // (js/list.js `infoHtml` — `yearHtml` is built inside `.series-stats`).
            imagePath = details.posterPath,
            imageKind = ListImageKind.POSTER,
            meta = details.toListMeta(),
        )
    }

    private suspend fun season(ref: ListItemRef.Season): ListItemSnapshot? {
        val show = detailsRepository.refreshDetails("tv", ref.showId) ?: return null
        val season = show.seasons.firstOrNull { it.seasonNumber == ref.seasonNumber }
        return ListItemSnapshot(
            title = season?.name?.takeIf { it.isNotBlank() }
                ?: westernContext.getString(R.string.web_fallback_season, ref.seasonNumber),
            // No subtitle: it would only repeat the title, and the season number is a chip.
            workTitle = show.title,
            imagePath = season?.posterPath ?: show.posterPath,
            imageKind = ListImageKind.POSTER,
            meta = season?.toListMeta(show) ?: show.toListMeta(),
        )
    }

    @Suppress("ReturnCount") // show-only fallback is an explicit early exit
    private suspend fun episode(ref: ListItemRef.Episode): ListItemSnapshot? {
        val show = detailsRepository.refreshDetails("tv", ref.showId)
        val season = runCatchingCancellable { detailsRepository.season(ref.showId, ref.seasonNumber) }
            .getOrNull()
            ?: return show?.let {
                // The season could not be read, but the series is known: keep its context
                // instead of discarding the whole snapshot.
                ListItemSnapshot(
                    title = westernContext.getString(R.string.web_fallback_episode, ref.episodeNumber),
                    workTitle = it.title,
                    imagePath = it.posterPath,
                    imageKind = ListImageKind.STILL,
                    meta = it.toListMeta(),
                )
            }
        // The details screen's own IMDb chain: one cached lookup per show season, keyed by the
        // episode number. Never the series rating again — an episode's score is its own.
        // No score when the season's numbering fell back to TMDB and disagrees with it: the
        // rating rows are numbered by the store, so drawing them here would score another episode.
        val episodeRating = if (season.ratingsUnavailable) {
            null
        } else {
            show?.externalIds?.imdbId?.let { imdbId ->
                runCatchingCancellable { ratingsRepository.episodeRatings(imdbId, ref.seasonNumber) }.getOrNull()
            }?.get(ref.episodeNumber)
        }
        val episode = season.episodes.firstOrNull { it.episodeNumber == ref.episodeNumber }
            ?: return show?.let {
                // The episode is unknown to TMDB but the series is not: keep the series context.
                ListItemSnapshot(
                    title = westernContext.getString(R.string.web_fallback_episode, ref.episodeNumber),
                    // The S/E chip carries the numbers, exactly as the web's `episodeMetaHtml` does.
                    workTitle = it.title,
                    imagePath = it.posterPath,
                    imageKind = ListImageKind.STILL,
                    meta = it.toListMeta().withRating(episodeRating),
                )
            }
        return ListItemSnapshot(
            title = episode.name?.takeIf { it.isNotBlank() }
                ?: westernContext.getString(R.string.web_fallback_episode, ref.episodeNumber),
            workTitle = show?.title ?: season.name,
            imagePath = episode.stillPath ?: season.posterPath ?: show?.posterPath,
            imageKind = ListImageKind.STILL,
            meta = episode.toListMeta(show, episodeRating),
        )
    }

    private suspend fun person(personId: Long): ListItemSnapshot? {
        val detail = browseRepository.personDetail(personId)
        val name = detail.person.name.takeIf { it.isNotBlank() } ?: return null
        return ListItemSnapshot(
            title = name,
            subtitle = detail.person.knownForDepartment,
            imagePath = detail.person.profilePath,
            imageKind = ListImageKind.PROFILE,
            // A person has no rating, runtime or network — the web draws no chips for one either.
            meta = null,
        )
    }

    private suspend fun character(ref: ListItemRef.Character): ListItemSnapshot? {
        val work = detailsRepository.refreshDetails(if (ref.isMovie) "movie" else "tv", ref.workId)
        // TVmaze pictures the role itself; its cast is the only source for that portrait. The
        // repository matches the actor's credit to the show's cast (and memoizes the lookup).
        val castMember = characterCastRepository.cast(ref.workId, ref.isMovie)
            ?.firstOrNull { it.personId == ref.personId }
        val actor = runCatchingCancellable { browseRepository.personDetail(ref.personId) }.getOrNull()
        val characterName = castMember?.characterName
            ?: work?.cast?.firstOrNull { it.personId == ref.personId }?.character
        val actorName = castMember?.actorName ?: actor?.person?.name
        val title = characterName?.takeIf { it.isNotBlank() }
            ?: actorName?.takeIf { it.isNotBlank() }
            ?: return null
        return ListItemSnapshot(
            title = title,
            subtitle = actorName?.takeIf { it.isNotBlank() },
            workTitle = work?.title,
            imagePath = castMember?.characterImageUrl
                ?: castMember?.actorProfilePath
                ?: actor?.person?.profilePath
                ?: work?.posterPath,
            imageKind = ListImageKind.PROFILE,
            // The chips describe the work the character belongs to, which is what the web shows.
            meta = work?.toListMeta(),
        )
    }
}

/** The chips of a title: rating, year, genres, runtime, network, counts, synopsis, still, adult. */
private fun MediaDetails.toListMeta(): ListMeta = ListMeta(
    rating = imdbRating?.rating,
    votes = imdbRating?.votes,
    year = releaseDate?.take(4)?.toIntOrNull(),
    runtimeMinutes = runtime,
    network = networks.firstOrNull()?.name,
    episodeCount = numberOfEpisodes,
    seasonCount = numberOfSeasons,
    genres = genres.map { it.name },
    // The classification inputs ride along so a list row can be judged anime offline (Card 3);
    // names alone could not.
    genreIds = genres.map { it.id },
    originCountries = originCountries,
    originalLanguage = originalLanguage,
    overview = overview,
    stillPath = backdropPath,
    isAdult = isAdult,
    ageRating = ageRating?.display,
)

/** A season borrows its show's rating, network and genres; the year and still are its own. */
private fun SeasonSummary.toListMeta(show: MediaDetails): ListMeta = ListMeta(
    rating = show.imdbRating?.rating,
    votes = show.imdbRating?.votes,
    year = airDate?.take(4)?.toIntOrNull(),
    runtimeMinutes = show.runtime,
    network = show.networks.firstOrNull()?.name,
    episodeCount = episodeCount,
    seasonCount = show.numberOfSeasons,
    genres = show.genres.map { it.name },
    genreIds = show.genres.map { it.id },
    originCountries = show.originCountries,
    originalLanguage = show.originalLanguage,
    overview = overview,
    // A season payload has no backdrop of its own; the show's is what the row paints behind it.
    stillPath = show.backdropPath,
    isAdult = show.isAdult,
    ageRating = show.ageRating?.display,
)

/** An episode has its own still, air date, runtime and IMDb score; the rest is its series. */
private fun EpisodeItem.toListMeta(show: MediaDetails?, imdbRating: RatingValue?): ListMeta = ListMeta(
    rating = imdbRating?.value,
    votes = imdbRating?.votes,
    year = airDate?.take(4)?.toIntOrNull(),
    runtimeMinutes = runtime,
    network = show?.networks?.firstOrNull()?.name,
    episodeCount = show?.numberOfEpisodes,
    seasonCount = show?.numberOfSeasons,
    genres = show?.genres?.map { it.name }.orEmpty(),
    genreIds = show?.genres?.map { it.id }.orEmpty(),
    originCountries = show?.originCountries.orEmpty(),
    originalLanguage = show?.originalLanguage,
    overview = overview,
    stillPath = stillPath,
    isAdult = show?.isAdult ?: false,
    ageRating = show?.ageRating?.display,
)

/** The series meta with the episode's own IMDb score where the source has one. */
private fun ListMeta.withRating(rating: RatingValue?): ListMeta =
    if (rating == null) this else copy(rating = rating.value, votes = rating.votes)

/** The same UI language with Western digits; `nu-arab` is the only thing dropped. */
private fun westernContext(context: Context): Context {
    val configuration = Configuration(context.resources.configuration)
    val locale = ConfigurationCompat.getLocales(configuration)[0] ?: return context
    configuration.setLocale(locale.withWesternDigits())
    return context.createConfigurationContext(configuration)
}
