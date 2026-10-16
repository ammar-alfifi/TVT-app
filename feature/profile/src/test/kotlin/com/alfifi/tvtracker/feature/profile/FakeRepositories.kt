package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.BadgeTier
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.CustomListExport
import com.alfifi.tvtracker.core.domain.model.LibraryEntry
import com.alfifi.tvtracker.core.domain.model.ListField
import com.alfifi.tvtracker.core.domain.model.ListImageKind
import com.alfifi.tvtracker.core.domain.model.ListItem
import com.alfifi.tvtracker.core.domain.model.ListItemRef
import com.alfifi.tvtracker.core.domain.model.ListItemSnapshot
import com.alfifi.tvtracker.core.domain.model.ListItemType
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WatchedEpisode
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In-memory [ProfileRepository] for the profile ViewModel tests. */
internal class FakeProfileRepository : ProfileRepository {

    val profile = MutableStateFlow(UserProfile())
    val stats = MutableStateFlow(ProfileStats())
    val badgeStats = MutableStateFlow(BadgeStats())
    val badges = MutableStateFlow<List<UnlockedBadge>>(emptyList())
    val dashboard = MutableStateFlow(ProfileDashboard())

    val saved = mutableListOf<Triple<String, String?, String?>>()
    val checkCount = MutableStateFlow(0)
    var earned: List<BadgeDefinition> = emptyList()
    var link = "tvt://profile?data=payload"
    var decoded: ProfileShare? = null

    override fun observeProfile(): Flow<UserProfile> = profile

    override fun observeStats(): Flow<ProfileStats> = stats

    override fun observeBadgeStats(): Flow<BadgeStats> = badgeStats

    override fun observeBadges(): Flow<List<UnlockedBadge>> = badges

    override fun observeDashboard(): Flow<ProfileDashboard> = dashboard

    override suspend fun checkBadges(): List<BadgeDefinition> {
        checkCount.value += 1
        return earned
    }

    override suspend fun updateProfile(name: String, imageUrl: String?, coverUrl: String?) {
        saved += Triple(name, imageUrl, coverUrl)
    }

    override suspend fun shareLink(): String = link

    override fun decodeShareLink(data: String): ProfileShare? = decoded
}

/** Minimal [LibraryRepository]: only the streams the profile screen reads. */
internal class FakeLibraryRepository : LibraryRepository {

    val rated = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val watchlist = MutableStateFlow<List<LibraryEntry>>(emptyList())
    val lists = MutableStateFlow<List<CustomList>>(emptyList())
    val listItems = MutableStateFlow<Map<Long, List<ListItem>>>(emptyMap())

    override fun observeRated(): Flow<List<LibraryEntry>> = rated

    override fun observeWatchlist(mediaType: String?): Flow<List<LibraryEntry>> = watchlist

    override fun observeLists(): Flow<List<CustomList>> = lists

    override fun observeListItems(listId: Long): Flow<List<ListItem>> =
        listItems.map { items -> items[listId].orEmpty() }

    override fun observeWatched(mediaType: String?): Flow<List<LibraryEntry>> = unused()

    override fun observeWatchedEpisodes(): Flow<List<WatchedEpisode>> = unused()

    override fun observeListIdsFor(itemKey: String): Flow<Set<Long>> = unused()

    override fun observeStats(): Flow<LibraryStats> = unused()

    override suspend fun createList(name: String, description: String?, coverUrl: String?): Long = unused()

    override suspend fun updateList(
        id: Long,
        name: String,
        description: String?,
        coverUrl: String?,
    ) = unused()

    override suspend fun updateListFields(id: Long, fields: Set<ListField>) = unused()

    override suspend fun deleteList(id: Long) = unused()

    override suspend fun duplicateList(id: Long): Long? = unused()

    override suspend fun addToList(listId: Long, ref: ListItemRef, snapshot: ListItemSnapshot) = unused()

    override suspend fun addItems(
        listId: Long,
        items: List<Pair<ListItemRef, ListItemSnapshot>>,
        afterKey: String?,
    ) = unused()

    override suspend fun removeFromList(listId: Long, itemKey: String) = unused()

    override suspend fun reorderList(listId: Long, orderedKeys: List<String>) = unused()

    override suspend fun setItemRating(listId: Long, itemKey: String, rating: Double?) = unused()

    override suspend fun setItemImage(listId: Long, itemKey: String, path: String?) = unused()

    override suspend fun existingItemKeys(listId: Long): Set<String> = unused()

    override suspend fun exportList(listId: Long): CustomListExport? = unused()
}

@Suppress("LongParameterList")
internal fun libraryEntry(
    mediaId: Long,
    mediaType: String = "movie",
    title: String = "Title $mediaId",
    userRating: Double? = null,
    updatedAt: Long = 1L,
) = LibraryEntry(
    mediaId = mediaId,
    mediaType = mediaType,
    title = title,
    posterPath = null,
    backdropPath = null,
    userRating = userRating,
    review = null,
    isLiked = false,
    isInWatchlist = false,
    isWatched = false,
    watchedAt = null,
    updatedAt = updatedAt,
)

internal fun libraryItem(mediaId: Long, position: Int, title: String = "Title $mediaId") = ListItem(
    itemKey = "movie:$mediaId",
    itemType = ListItemType.MOVIE,
    title = title,
    subtitle = null,
    workTitle = null,
    imagePath = null,
    imageKind = ListImageKind.POSTER,
    personalRating = null,
    customImagePath = null,
    position = position,
)

internal fun customList(id: Long, name: String = "List $id", itemCount: Int = 0) = CustomList(
    id = id,
    name = name,
    description = null,
    coverUrl = null,
    itemCount = itemCount,
    createdAt = 1L,
    sortOrder = id.toInt(),
)

internal fun unlockedBadge(badgeId: String, unlockedAt: Long = 1L) = UnlockedBadge(
    badgeId = badgeId,
    tier = BadgesCatalog.byId(badgeId)?.tier ?: BadgeTier.BRONZE,
    unlockedAt = unlockedAt,
)

private fun unused(): Nothing = error("not used by the profile tests")
