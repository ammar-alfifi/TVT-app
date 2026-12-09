package com.alfifi.tvtracker.core.domain.model

/** External identifiers used to talk to non-TMDB services (IMDb rating, Watchmode). */
private const val MAX_SANE_EPISODE_COUNT = 10_000

data class ExternalIds(
    val imdbId: String? = null,
    val tvdbId: Long? = null,
    val facebookId: String? = null,
    val instagramId: String? = null,
    val twitterId: String? = null,
)

/** Aggregated IMDb rating (resolved server-side by the `/api/imdb-rating` proxy). */
data class ImdbRating(
    val rating: Double,
    val votes: Int?,
    val source: String?,
)

/** A cast credit on a title. */
data class CastMember(
    val personId: Long,
    val name: String,
    val character: String?,
    val profilePath: String?,
    val order: Int,
)

/** A key crew credit (director, writer, …). */
data class CrewMember(
    val personId: Long,
    val name: String,
    val job: String?,
    val department: String?,
    val profilePath: String?,
)

/** A playable video (YouTube trailer/teaser) attached to a title. */
data class VideoItem(
    val key: String,
    val name: String?,
    val site: String?,
    val type: String?,
    val official: Boolean,
)

/** A gallery image (backdrop or still) for a title. */
data class ImageItem(
    val filePath: String,
    val width: Int?,
    val height: Int?,
    val language: String?,
)

/** A legal streaming offer for the configured region. [category] is `flatrate`/`free`/`ads`/`rent`/`buy`. */
data class ProviderOffer(
    val providerId: Int,
    val name: String,
    val logoPath: String?,
    val category: String,
    val link: String?,
)

/** A season row in the series header (before its episodes are loaded). */
data class SeasonSummary(
    val seasonNumber: Int,
    val name: String?,
    val overview: String?,
    val posterPath: String?,
    val airDate: String?,
    /** The canonical count: the seal's when one exists, TMDB's episode count before that. */
    val episodeCount: Int,
    /** The season's spine, when it has been resolved; empty before the first seal. */
    val numbers: List<Int> = emptyList(),
) {
    /**
     * The numbers a screen can draw right now.
     *
     * A sealed season answers from its spine. Before the first seal the only claim available is
     * TMDB's dense count, which is exactly what the app drew before the spine existed — so this is
     * a display fallback, never written anywhere and never counted as a spine.
     */
    val effectiveNumbers: List<Int> get() =
        numbers.ifEmpty { (1..episodeCount.coerceIn(0, MAX_SANE_EPISODE_COUNT)).toList() }
}

/** A single episode with its TMDB metadata. */
data class EpisodeItem(
    /** TMDB's id for the episode; null when the spine knows the number but no listing backs it. */
    val episodeId: Long?,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String?,
    val overview: String?,
    val stillPath: String?,
    val airDate: String?,
    val runtime: Int?,
)

/** A season with its episode list (fetched lazily when a season tab is opened). */
data class SeasonDetails(
    val seasonNumber: Int,
    val name: String?,
    val overview: String?,
    val posterPath: String?,
    val episodes: List<EpisodeItem>,
    /** The season's spine, ascending: every episode number the app counts. */
    val numbers: List<Int> = emptyList(),
    /**
     * True when the numbering fell back to TMDB and disagrees with it, so IMDb episode scores are
     * numbered differently from the rows and must not be drawn on them.
     */
    val ratingsUnavailable: Boolean = false,
)

/**
 * The full aggregate the details screen renders: TMDB title payload + IMDb rating + provider
 * offers, assembled once by the repository and cached as a single offline-first payload.
 */
data class MediaDetails(
    val mediaId: Long,
    val mediaType: String,
    val title: String,
    val originalTitle: String?,
    val tagline: String?,
    val overview: String?,
    val posterPath: String?,
    val backdropPath: String?,
    val releaseDate: String?,
    /** Final air date from TMDB (`last_air_date`) for series; null for movies/unknown. */
    val lastAirDate: String? = null,
    val runtime: Int?,
    val status: String?,
    val homepage: String?,
    val genres: List<Genre>,
    val externalIds: ExternalIds?,
    val imdbRating: ImdbRating?,
    val numberOfSeasons: Int?,
    val numberOfEpisodes: Int?,
    val seasons: List<SeasonSummary>,
    val cast: List<CastMember>,
    val crew: List<CrewMember>,
    val videos: List<VideoItem>,
    val images: List<ImageItem>,
    val recommendations: List<MediaSummary>,
    val similar: List<MediaSummary> = emptyList(),
    val reviews: List<Review> = emptyList(),
    val providers: List<ProviderOffer>,
    val networks: List<WatchProvider>,
    val studios: List<WatchProvider> = emptyList(),
    val countries: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    /** Series creators (`created_by`); movies leave this empty and use the directing crew. */
    val creators: List<CrewMember> = emptyList(),
    /** Age classification (MODIFICATIONS §5.1); null when TMDB has no certification. */
    val ageRating: AgeRating? = null,
    /** TMDB adult flag — blocks the screen while the adult filter is on (MODIFICATIONS §5.3). */
    val isAdult: Boolean = false,
    /** TMDB title logo (the stylised title art); null when the title ships without one. */
    val titleLogoPath: String? = null,
    val fetchedAt: Long,
) {
    val isSeries: Boolean get() = mediaType == "tv"

    /** Runtime for series is the typical episode length. */
    val displayRuntime: Int? get() = runtime
}

/** The user's own tracking state for a title (mirrors a `user_media` row). */
data class UserMediaState(
    val mediaId: Long,
    val mediaType: String,
    val userRating: Double?,
    val review: String?,
    val isLiked: Boolean,
    val isInWatchlist: Boolean,
    val isWatched: Boolean = false,
    val watchedAt: Long? = null,
)

/**
 * One episode to write as watched/unwatched in a batch.
 *
 * [seasonTotal] travels per episode because a bulk write spans seasons of different sizes; the
 * library reads it to tell a finished season from a half-watched one.
 */
data class EpisodeMark(
    val season: Int,
    val number: Int,
    /** The listing's id when the caller has one; null means «keep whatever the row already stores». */
    val episodeId: Long? = null,
    val title: String? = null,
    val seasonTotal: Int? = null,
    val stillPath: String? = null,
)

/** Watch/rating state of one episode for the tracked series. */
data class EpisodeWatchState(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val isWatched: Boolean,
    val userRating: Double?,
    /** When the episode was watched — the date editor opens on it instead of on today. */
    val watchedAt: Long? = null,
    /** The same personal record a list item carries: like and short review. */
    val isLiked: Boolean = false,
    val review: String? = null,
)
