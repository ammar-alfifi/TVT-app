package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.RatedEpisode
import com.alfifi.tvtracker.core.domain.model.isAnime

/** The categories the full activity screen can narrow to; «الكل» is the default. */
enum class ActivityFilter {
    ALL,
    FILMS,
    SERIES,
    ANIME,
    EPISODES,
    REVIEWS,
}

/**
 * One row of the account's activity: a rated/reviewed work or a rated/reviewed episode.
 *
 * The profile rail and the full screen both draw this projection, so the merge, de-duplication
 * and date ordering have one implementation instead of a second copy in the composables.
 */
data class ActivityEntry(
    val key: String,
    val media: MediaSummary,
    val mediaType: String,
    val mediaId: Long,
    val title: String,
    val isEpisode: Boolean,
    val isSeries: Boolean,
    val isAnime: Boolean = false,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val stillPath: String? = null,
    val rating: Double? = null,
    val liked: Boolean = false,
    val review: String = "",
    val date: Long? = null,
) {
    val hasReview: Boolean get() = review.isNotBlank()
}

/** The five projections of one payload, newest first, with no repeated work or episode. */
data class ActivityFeed(
    val all: List<ActivityEntry> = emptyList(),
    val films: List<ActivityEntry> = emptyList(),
    val series: List<ActivityEntry> = emptyList(),
    val anime: List<ActivityEntry> = emptyList(),
    val episodes: List<ActivityEntry> = emptyList(),
    val reviews: List<ActivityEntry> = emptyList(),
) {
    fun entries(filter: ActivityFilter): List<ActivityEntry> = when (filter) {
        ActivityFilter.ALL -> all
        ActivityFilter.FILMS -> films
        ActivityFilter.SERIES -> series
        ActivityFilter.ANIME -> anime
        ActivityFilter.EPISODES -> episodes
        ActivityFilter.REVIEWS -> reviews
    }

    fun count(filter: ActivityFilter): Int = entries(filter).size
}

/**
 * Derives the activity lists from the profile's library sections.
 *
 * A work with a review appears once in [ActivityFeed.all] (a review replaces its rating card);
 * episode rows already arrive one per episode from the repository. A review-only work is in
 * «الكل» and «مراجعاتي», not in «الأفلام»/«المسلسلات» because those filters mean rated works.
 */
fun ProfileSections.toActivityFeed(): ActivityFeed {
    val ratedWorks = ratings.map { it.toActivityEntry() }
    val reviewWorks = reviews.filter { !it.review.isNullOrBlank() }.map { it.toActivityEntry() }
    val allWorks = (ratedWorks + reviewWorks)
        .distinctBy { it.key }
        .sortedWith(NEWEST_FIRST)
    val episodes = ratedEpisodes.map { it.toActivityEntry() }.sortedWith(NEWEST_FIRST)
    val reviewEpisodes = reviewEpisodes.filter { it.hasReview() }.map { it.toActivityEntry() }
    val reviews = (reviewWorks + reviewEpisodes)
        .distinctBy { it.key }
        .sortedWith(NEWEST_FIRST)
    return ActivityFeed(
        all = (allWorks + episodes).sortedWith(NEWEST_FIRST),
        films = ratedWorks.filter { !it.isSeries }.sortedWith(NEWEST_FIRST),
        series = ratedWorks.filter { it.isSeries && !it.isAnime }.sortedWith(NEWEST_FIRST),
        anime = ratedWorks.filter { it.isAnime }.sortedWith(NEWEST_FIRST),
        episodes = episodes,
        reviews = reviews,
    )
}

private fun LibraryEntry.toActivityEntry(): ActivityEntry = ActivityEntry(
    key = key,
    media = toSummary(),
    mediaType = mediaType,
    mediaId = mediaId,
    title = title,
    isEpisode = false,
    isSeries = isSeries,
    isAnime = isAnime(),
    rating = userRating,
    liked = isLiked,
    review = review.orEmpty(),
    // Never updatedAt: it is the row's last touch (an import or a watchlist toggle), not when
    // the rating/review happened. Undated legacy rows fall back to their watch date instead.
    date = (ratedAt ?: watchedAt)?.takeIf { it > 0L },
)

private fun RatedEpisode.toActivityEntry(): ActivityEntry = ActivityEntry(
    key = "episode:$key",
    media = toSummary(),
    mediaType = mediaType,
    mediaId = showId,
    title = showTitle.ifBlank { episodeTitle.orEmpty() },
    isEpisode = true,
    isSeries = mediaType == "tv",
    season = season,
    episode = episode,
    episodeTitle = episodeTitle?.takeIf { it.isNotBlank() },
    stillPath = stillPath,
    rating = rating,
    liked = isLiked,
    review = review.orEmpty(),
    date = date?.takeIf { it > 0L },
)

private fun RatedEpisode.hasReview(): Boolean = !review.isNullOrBlank()

/** Newest first; rows that predate the date columns sink to the end instead of leading. */
private val NEWEST_FIRST = compareByDescending<ActivityEntry> { it.date ?: 0L }
