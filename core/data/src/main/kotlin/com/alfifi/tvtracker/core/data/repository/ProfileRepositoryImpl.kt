package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.data.mapper.toUnlockedBadge
import com.alfifi.tvtracker.core.database.dao.BadgeDao
import com.alfifi.tvtracker.core.database.dao.CustomListDao
import com.alfifi.tvtracker.core.database.dao.EpisodeDao
import com.alfifi.tvtracker.core.database.dao.FavoritePersonDao
import com.alfifi.tvtracker.core.database.dao.SubscriptionDao
import com.alfifi.tvtracker.core.database.dao.UserMediaDao
import com.alfifi.tvtracker.core.database.entity.BadgeEntity
import com.alfifi.tvtracker.core.domain.badges.BadgeLevels
import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.badges.BadgesEvaluator
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.PERSONAL_RATING_SCALE
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Profile + achievements store.
 *
 * The stats snapshot is one combined Room flow, so the badge check re-runs on every write anywhere
 * in the app (rating a title, creating a list, favouriting a person, …) — the same trigger the web
 * installs by patching `localStorage.setItem`.
 */
@Singleton
class ProfileRepositoryImpl @Inject constructor(
    private val userMediaDao: UserMediaDao,
    private val episodeDao: EpisodeDao,
    private val customListDao: CustomListDao,
    private val favoritePersonDao: FavoritePersonDao,
    private val subscriptionDao: SubscriptionDao,
    private val badgeDao: BadgeDao,
    private val profileStore: ProfileHeaderStore,
) : ProfileRepository {

    override fun observeProfile(): Flow<UserProfile> = profileStore.profile

    override fun observeBadgeStats(): Flow<BadgeStats> = baseBadgeStats()
        .combine(customListDao.observeListCount()) { stats, value -> stats.copy(customLists = value) }
        .combine(customListDao.observeMaxItemsInList()) { stats, value -> stats.copy(maxItemsInList = value) }
        .combine(userMediaDao.observeClassicMovieCount(CLASSIC_MOVIE_BEFORE)) { stats, value ->
            stats.copy(classicMoviesCount = value)
        }
        .combine(userMediaDao.observeLowRatingCount()) { stats, value ->
            stats.copy(hasLowRating = value > 0)
        }
        .combine(favoritePersonDao.observeCount()) { stats, value ->
            stats.copy(hasFavoritePerson = value > 0)
        }
        .combine(subscriptionDao.observeCount()) { stats, value ->
            stats.copy(hasNotificationSub = value > 0)
        }
        .combine(profileStore.cloudUsername) { stats, value ->
            stats.copy(hasCloud = !value.isNullOrBlank())
        }

    override fun observeStats(): Flow<ProfileStats> = combine(
        observeBadgeStats(),
        userMediaDao.observeWatchlistCount(),
        episodeDao.observeWatchedCount(),
        badgeDao.observeCount(),
    ) { badgeStats, watchlist, episodes, badges ->
        ProfileStats(
            watched = badgeStats.watchedTotal,
            rated = badgeStats.totalRatings,
            watchlist = watchlist,
            liked = badgeStats.totalLikes,
            lists = badgeStats.customLists,
            episodes = episodes,
            badges = badges,
        )
    }

    override fun observeBadges(): Flow<List<UnlockedBadge>> =
        badgeDao.observeAll().map { rows -> rows.map { it.toUnlockedBadge() } }

    override suspend fun checkBadges(): List<BadgeDefinition> {
        val unlockedIds = badgeDao.observeIds().first().toSet()
        val earned = BadgesEvaluator.evaluate(observeBadgeStats().first(), unlockedIds)
        if (earned.isNotEmpty()) {
            val now = System.currentTimeMillis()
            badgeDao.insertAll(
                earned.map { badge -> BadgeEntity(badgeId = badge.id, tier = badge.tier.raw, unlockedAt = now) },
            )
        }
        return earned
    }

    override suspend fun updateProfile(name: String, imageUrl: String?, coverUrl: String?) =
        profileStore.setProfile(name, imageUrl, coverUrl)

    override suspend fun shareLink(): String = ProfileShareCodec.encode(snapshot())

    override fun decodeShareLink(data: String): ProfileShare? = ProfileShareCodec.decode(data)

    /** Five counters share one `combine`; the rest are folded in one at a time. */
    private fun baseBadgeStats(): Flow<BadgeStats> = combine(
        userMediaDao.observeWatchedMovieCount(),
        userMediaDao.observeWatchedSeriesCount(),
        userMediaDao.observeRatedCount(),
        userMediaDao.observePerfectRatedCount(PERSONAL_RATING_SCALE),
        userMediaDao.observeLikedCount(),
    ) { movies, series, ratings, perfect, likes ->
        BadgeStats(
            moviesWatched = movies,
            seriesWatched = series,
            totalRatings = ratings,
            perfectRatings = perfect,
            totalLikes = likes,
        )
    }

    private suspend fun snapshot(): ProfileShare {
        val profile = profileStore.profile.first()
        val unlockedIds = badgeDao.observeAll().first().map { it.badgeId }
        val points = BadgesCatalog.pointsOf(unlockedIds)
        return ProfileShare(
            name = profile.name,
            points = points,
            level = BadgeLevels.levelFor(points).name,
            stats = observeStats().first(),
            badgeIds = unlockedIds,
        )
    }

    private companion object {
        /** The web's `old_school` criterion: released before 1990. */
        const val CLASSIC_MOVIE_BEFORE = "1990-01-01"
    }
}
