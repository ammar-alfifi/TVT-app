package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.MediaDetails
import com.alfifi.tvtracker.core.domain.model.SeasonDetails
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.SharedContentItem
import com.alfifi.tvtracker.core.domain.model.parseListItemKey

/** A plain work's own fields from its details: title, art, year and the shared score fields. */
internal fun SharedContentItem.filledByWork(
    fetched: MediaDetails,
    year: Int?,
): SharedContentItem = copy(
    title = fetched.title.takeIf { it.isNotBlank() } ?: title,
    posterPath = fetched.posterPath ?: posterPath,
    backdropPath = fetched.backdropPath ?: backdropPath,
    year = year ?: this.year,
    imdbRating = fetched.imdbRating?.rating ?: imdbRating,
    genreIds = fetched.genres.map { genre -> genre.id }.ifEmpty { genreIds },
    ageRating = fetched.ageRating?.display ?: ageRating,
    runtimeMinutes = fetched.runtime ?: runtimeMinutes,
)

/**
 * A season or episode item's shared fields from its work's details: the work title its
 * subtitle carries plus IMDb, genres, age and runtime. Its own name and poster come from
 * the season phase, so they are deliberately not overwritten here.
 */
internal fun SharedContentItem.contextFilledByWork(
    fetched: MediaDetails,
    includeSeriesImdb: Boolean = true,
): SharedContentItem = copy(
    workTitle = fetched.title.takeIf { it.isNotBlank() } ?: workTitle,
    // A season borrows the show's IMDb score like the library does; an episode must never:
    // its own score arrives from the season phase and stays null when unknown.
    imdbRating = if (includeSeriesImdb) fetched.imdbRating?.rating ?: imdbRating else imdbRating,
    genreIds = fetched.genres.map { genre -> genre.id }.ifEmpty { genreIds },
    ageRating = fetched.ageRating?.display ?: ageRating,
    runtimeMinutes = fetched.runtime ?: runtimeMinutes,
)

/** The distinct seasons behind every season/episode item, in shelf order. */
internal fun enrichmentSeasonTargets(profile: SharedCloudProfile): List<Pair<Long, Int>> {
    val shelves = profile.likedItems + profile.ratedItems + profile.watchlistItems +
        profile.lists.flatMap { list -> list.items }
    return shelves
        .mapNotNull { item ->
            when (val ref = parseListItemKey(item.key)) {
                is ListItemRef.Season -> ref.showId to ref.seasonNumber
                is ListItemRef.Episode -> ref.showId to ref.seasonNumber
                else -> null
            }
        }
        .distinct()
}

internal fun SharedCloudProfile.enriched(
    pair: Pair<Long, Int>,
    season: SeasonDetails,
    episodeRatings: Map<Int, Double> = emptyMap(),
): SharedCloudProfile = copy(
    likedItems = likedItems.enriched(pair, season, episodeRatings),
    ratedItems = ratedItems.enriched(pair, season, episodeRatings),
    watchlistItems = watchlistItems.enriched(pair, season, episodeRatings),
    lists = lists.map { list ->
        list.copy(items = list.items.enriched(pair, season, episodeRatings))
    },
)

/**
 * One season's own fields onto its items: the season's name and poster for season rows, each
 * episode's name, still, year and runtime for episode rows. Missing pieces keep what the item
 * already had (a list item's stored still, the work's year), never blank it.
 */
internal fun List<SharedContentItem>.enriched(
    pair: Pair<Long, Int>,
    season: SeasonDetails,
    episodeRatings: Map<Int, Double> = emptyMap(),
): List<SharedContentItem> = map { item -> item.enrichedBySeason(pair, season, episodeRatings) }

/**
 * One row's own fields from its season: the season's name and poster for season rows, each
 * episode's name, still, year, runtime and its own IMDb score for episode rows. Missing pieces
 * keep what the item already had, never blank it.
 */
private fun SharedContentItem.enrichedBySeason(
    pair: Pair<Long, Int>,
    season: SeasonDetails,
    episodeRatings: Map<Int, Double>,
): SharedContentItem = when (val ref = parseListItemKey(key)) {
    is ListItemRef.Season ->
        if (ref.showId == pair.first && ref.seasonNumber == pair.second) seasonFields(season) else this
    is ListItemRef.Episode ->
        if (ref.showId == pair.first && ref.seasonNumber == pair.second) {
            episodeFields(season, ref.episodeNumber, episodeRatings)
        } else {
            this
        }
    else -> this
}

/** A season row: the season's own name and poster, and the earliest year its episodes aired. */
private fun SharedContentItem.seasonFields(season: SeasonDetails): SharedContentItem = copy(
    title = season.name?.takeIf { it.isNotBlank() } ?: title,
    posterPath = season.posterPath ?: posterPath,
    year = season.episodes.mapNotNull { episode ->
        episode.airDate?.take(4)?.toIntOrNull()
    }.minOrNull() ?: year,
)

/** An episode row: its name, still, year, runtime and its own IMDb score. */
private fun SharedContentItem.episodeFields(
    season: SeasonDetails,
    episodeNumber: Int,
    episodeRatings: Map<Int, Double>,
): SharedContentItem {
    val episode = season.episodes.firstOrNull { it.episodeNumber == episodeNumber }
    return copy(
        title = episode?.name?.takeIf { it.isNotBlank() } ?: title,
        posterPath = episode?.stillPath ?: posterPath,
        year = episode?.airDate?.take(4)?.toIntOrNull() ?: year,
        runtimeMinutes = episode?.runtime ?: runtimeMinutes,
        // The episode's own IMDb score, never the series' again: the row would otherwise
        // carry the show's number where the library shows the episode's.
        imdbRating = episodeRatings[episodeNumber] ?: imdbRating,
        // The still behind the row, as the library draws an episode.
        backdropPath = episode?.stillPath ?: backdropPath,
    )
}

/** The distinct works behind character items: work id to whether its key named it a movie. */
internal fun enrichmentCharacterWorks(profile: SharedCloudProfile): List<Pair<Long, Boolean>> {
    val shelves = profile.likedItems + profile.ratedItems + profile.watchlistItems +
        profile.lists.flatMap { list -> list.items }
    return shelves
        .mapNotNull { item ->
            (parseListItemKey(item.key) as? ListItemRef.Character)?.let { ref ->
                ref.workId to ref.isMovie
            }
        }
        .distinct()
}

internal fun SharedCloudProfile.enrichedCharacterWork(
    workId: Long,
    fetched: MediaDetails,
): SharedCloudProfile = copy(
    likedItems = likedItems.enrichedCharacterWork(workId, fetched),
    ratedItems = ratedItems.enrichedCharacterWork(workId, fetched),
    watchlistItems = watchlistItems.enrichedCharacterWork(workId, fetched),
    lists = lists.map { list ->
        list.copy(items = list.items.enrichedCharacterWork(workId, fetched))
    },
)

/**
 * A character item draws as the lists draw it: the character's own name from the work's cast
 * (the actor's name only when the cast does not credit them there), with the work's context
 * line and shared fields — but never its poster, backdrop or runtime.
 */
internal fun List<SharedContentItem>.enrichedCharacterWork(
    workId: Long,
    fetched: MediaDetails,
): List<SharedContentItem> = map { item ->
    val ref = parseListItemKey(item.key) as? ListItemRef.Character
    if (ref?.workId == workId) {
        val characterName = fetched.cast
            .firstOrNull { cast -> cast.personId == ref.personId }
            ?.character
            ?.takeIf { it.isNotBlank() }
        item.copy(
            title = characterName ?: item.title,
            workTitle = fetched.title.takeIf { it.isNotBlank() } ?: item.workTitle,
            year = fetched.releaseDate?.take(4)?.toIntOrNull() ?: item.year,
            imdbRating = fetched.imdbRating?.rating ?: item.imdbRating,
            genreIds = fetched.genres.map { genre -> genre.id }
                .ifEmpty { item.genreIds },
            ageRating = fetched.ageRating?.display ?: item.ageRating,
        )
    } else {
        item
    }
}
