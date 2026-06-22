package com.ammar.tvtracker.profile

import com.ammar.tvtracker.core.notification.NotificationHelper
import com.ammar.tvtracker.core.database.dao.BadgeDao
import com.ammar.tvtracker.sync.SyncRepository
import com.ammar.tvtracker.core.database.dao.CustomListDao
import com.ammar.tvtracker.core.database.dao.NotificationDao
import com.ammar.tvtracker.core.database.dao.RatingDao
import com.ammar.tvtracker.core.database.dao.UserDao
import com.ammar.tvtracker.core.database.dao.WatchLaterDao
import com.ammar.tvtracker.core.database.entity.BadgeEntity
import com.ammar.tvtracker.core.database.entity.CustomListEntity
import com.ammar.tvtracker.core.database.entity.NotificationEntity
import com.ammar.tvtracker.core.database.entity.RatingEntity
import com.ammar.tvtracker.core.database.entity.UserEntity
import com.ammar.tvtracker.core.database.entity.WatchLaterEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepository @Inject constructor(
    private val ratingDao: RatingDao,
    private val watchLaterDao: WatchLaterDao,
    private val badgeDao: BadgeDao,
    private val notificationDao: NotificationDao,
    private val notificationHelper: NotificationHelper,
    private val userDao: UserDao,
    private val customListDao: CustomListDao,
    private val syncRepository: SyncRepository,
) {
    suspend fun user(): UserEntity? = userDao.get()

    fun ratings(contentType: String = "all"): Flow<List<RatingEntity>> =
        ratingDao.getAllRatings().map { ratings ->
            when (contentType) {
                "movies" -> ratings.filter { it.mediaType == "MOVIE" }
                "series" -> ratings.filter { it.mediaType == "TV" }
                else -> ratings
            }
        }

    fun watchLater(contentType: String = "all"): Flow<List<WatchLaterEntity>> =
        watchLaterDao.getAll().map { items ->
            when (contentType) {
                "movies" -> items.filter { it.mediaType == "MOVIE" }
                "series" -> items.filter { it.mediaType == "TV" }
                else -> items
            }
        }

    // Watched items = rated items (since rating implies watched)
    fun watched(contentType: String = "all"): Flow<List<RatingEntity>> =
        ratings(contentType)

    // Liked items = isLiked == true
    fun liked(contentType: String = "all"): Flow<List<RatingEntity>> =
        ratings(contentType).map { it.filter { it.isLiked } }

    fun badges(): Flow<List<BadgeEntity>> = badgeDao.getAll()

    suspend fun deleteRating(mediaId: Int, mediaType: String) {
        val all = ratingDao.getRatingsByMedia(mediaId, mediaType)
        for (r in all) {
            ratingDao.delete(r.listId, r.mediaId, r.mediaType, r.seasonNum, r.episodeNum, r.isMovieChar)
        }
        syncRepository.requestBackup()
    }

    suspend fun removeWatchLater(mediaId: Int, mediaType: String) {
        watchLaterDao.delete(mediaId, mediaType)
        syncRepository.requestBackup()
    }

    // ── Badge Stats ──
    suspend fun totalPoints(): Int = badgeDao.totalPoints()

    suspend fun gatherStats(): BadgeStats {
        val moviesWatched = ratingDao.countByType("MOVIE")
        val seriesWatched = ratingDao.countByType("TV")
        val totalRatings = moviesWatched + seriesWatched
        val perfectRatings = ratingDao.countPerfectRatings()
        val highRatings = ratingDao.countHighRatings()
        val lowRatings = ratingDao.countLowRatings()
        val totalLikes = ratingDao.countLiked()
        return BadgeStats(
            moviesWatched = moviesWatched,
            seriesWatched = seriesWatched,
            totalRatings = totalRatings,
            perfectRatings = perfectRatings,
            highRatings = highRatings,
            totalLikes = totalLikes,
            lowRatings = lowRatings,
            hasCloud = false,
            hasFavoritePerson = false,
            hasNotificationSub = false,
        )
    }

    suspend fun checkAndUnlockBadges(): List<BadgeDef> {
        val stats = gatherStats()
        val unlocked = badgeDao.getByKeys(BadgeCatalog.all.map { it.id })
        val unlockedKeys = unlocked.map { it.badgeKey }.toSet()

        val newlyUnlocked = BadgeCatalog.all.filter { def ->
            def.id !in unlockedKeys && def.condition(stats)
        }

        for (def in newlyUnlocked) {
            badgeDao.insert(
                BadgeEntity(
                    badgeKey = def.id,
                    badgeName = def.title,
                    badgeIcon = null,
                    badgeCategory = def.category,
                    description = def.description,
                    tier = def.tier,
                    points = def.points,
                )
            )
            notificationDao.insert(
                NotificationEntity(
                    title = "تم فتح شارة جديدة: ${def.title}",
                    body = def.description,
                    notifType = "badge",
                    priority = "normal",
                )
            )
            notificationHelper.showBadgeNotification(
                title = "تم فتح شارة جديدة: ${def.title}",
                body = def.description,
            )
        }
        if (newlyUnlocked.isNotEmpty()) {
            syncRepository.requestBackup()
        }
        return newlyUnlocked
    }

    fun customLists(): Flow<List<CustomListEntity>> = customListDao.getAll()

    suspend fun updateRatingPosterPath(id: Long, posterPath: String) {
        val rating = ratingDao.getRatingById(id) ?: return
        ratingDao.insert(rating.copy(posterPath = posterPath))
        syncRepository.requestBackup()
    }

    suspend fun updateWatchLater(id: Long, posterPath: String?, title: String) {
        watchLaterDao.update(id, posterPath, title)
        syncRepository.requestBackup()
    }

    suspend fun createCustomList(list: CustomListEntity) {
        customListDao.insert(list)
        syncRepository.requestBackup()
    }

    suspend fun countByName(name: String): Int = customListDao.countByName(name)

    suspend fun deleteCustomList(id: String) {
        customListDao.delete(id)
        syncRepository.requestBackup()
    }

    suspend fun reorderLists(a: CustomListEntity, b: CustomListEntity) {
        val temp = a.sortOrder
        customListDao.updateSortOrder(a.id, b.sortOrder)
        customListDao.updateSortOrder(b.id, temp)
        syncRepository.requestBackup()
    }
}
