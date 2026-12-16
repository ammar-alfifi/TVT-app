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
): SharedContentItem = copy(
    workTitle = fetched.title.takeIf { it.isNotBlank() } ?: workTitle,
    imdbRating = fetched.imdbRating?.rating ?: imdbRating,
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
        .take(MAX_ENRICHED_WORKS)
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
): List<SharedContentItem> = map { item ->
    when (val ref = parseListItemKey(item.key)) {
        is ListItemRef.Season if ref.showId == pair.first && ref.seasonNumber == pair.second -> item.copy(
            title = season.name?.takeIf { it.isNotBlank() } ?: item.title,
            posterPath = season.posterPath ?: item.posterPath,
            year = season.episodes.mapNotNull { episode ->
                episode.airDate?.take(4)?.toIntOrNull()
            }.minOrNull() ?: item.year,
        )
        is ListItemRef.Episode if ref.showId == pair.first && ref.seasonNumber == pair.second -> {
            val episode = season.episodes.firstOrNull { it.episodeNumber == ref.episodeNumber }
            item.copy(
                title = episode?.name?.takeIf { it.isNotBlank() } ?: item.title,
                posterPath = episode?.stillPath ?: item.posterPath,
                year = episode?.airDate?.take(4)?.toIntOrNull() ?: item.year,
                runtimeMinutes = episode?.runtime ?: item.runtimeMinutes,
                // The episode's own IMDb score, never the series' again: the row would
                // otherwise carry the show's number where the library shows the episode's.
                imdbRating = episodeRatings[ref.episodeNumber] ?: item.imdbRating,
            )
        }
        else -> item
    }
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
        .take(MAX_ENRICHED_WORKS)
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
