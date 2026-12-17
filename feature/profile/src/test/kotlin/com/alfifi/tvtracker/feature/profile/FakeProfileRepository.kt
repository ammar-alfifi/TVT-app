package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.badges.BadgesCatalog
import com.alfifi.tvtracker.core.domain.model.BadgeDefinition
import com.alfifi.tvtracker.core.domain.model.BadgeStats
import com.alfifi.tvtracker.core.domain.model.BadgeTier
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.PreparedProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileDashboard
import com.alfifi.tvtracker.core.domain.model.ProfileShare
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileStats
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.SharedCloudProfile
import com.alfifi.tvtracker.core.domain.model.UnlockedBadge
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.alfifi.tvtracker.core.domain.model.WebImportReport
import com.alfifi.tvtracker.core.domain.repository.ProfileRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** In-memory [ProfileRepository] for the profile ViewModel tests. */
internal class FakeProfileRepository : ProfileRepository {

    val profile = MutableStateFlow(UserProfile())
    val stats = MutableStateFlow(ProfileStats())
    val badgeStats = MutableStateFlow(BadgeStats())
    val badges = MutableStateFlow<List<UnlockedBadge>>(emptyList())
    val dashboard = MutableStateFlow(ProfileDashboard())

    val saved = mutableListOf<String?>()
    val checkCount = MutableStateFlow(0)
    var earned: List<BadgeDefinition> = emptyList()
    var badgeStatsFailure: Throwable? = null
    var profileFailure: Throwable? = null
    var saveFailure: Throwable? = null
    var saveGate: CompletableDeferred<Unit>? = null
    var statsFailure: Throwable? = null

    /** Set to emit the current stats once and then fail, the way a stream dying mid-collection does. */
    var statsFailureAfterEmit: Throwable? = null
    var badgesFailure: Throwable? = null
    var dashboardFailure: Throwable? = null
    var link = "https://shownow.pages.dev/profile?data=payload"
    var sharedName = ""
    var sharedScope: ProfileShareScope? = null
    var revokedScope: ProfileShareScope? = null
    var status: List<ProfileTokenInfo> = emptyList()
    var sharedCloud: CloudResult<SharedCloudProfile> =
        CloudResult.Failure(com.alfifi.tvtracker.core.domain.model.CloudFailure.NOT_FOUND)
    var fetchedCloudUsername: String? = null
    var fetchedCloudToken: String? = null
    var fetchCloudCount = 0
    var decoded: ProfileShare? = null

    override fun observeProfile(): Flow<UserProfile> = flow {
        profileFailure?.let { throw it }
        emitAll(profile)
    }

    override fun observeStats(): Flow<ProfileStats> = flow {
        statsFailure?.let { throw it }
        val afterEmit = statsFailureAfterEmit
        if (afterEmit != null) {
            emit(stats.value)
            throw afterEmit
        }
        emitAll(stats)
    }

    override fun observeBadgeStats(): Flow<BadgeStats> = flow {
        badgeStatsFailure?.let { throw it }
        emitAll(badgeStats)
    }

    override fun observeBadges(): Flow<List<UnlockedBadge>> = flow {
        badgesFailure?.let { throw it }
        emitAll(badges)
    }

    override fun observeDashboard(): Flow<ProfileDashboard> = flow {
        dashboardFailure?.let { throw it }
        emitAll(dashboard)
    }

    override suspend fun checkBadges(): List<BadgeDefinition> {
        checkCount.value += 1
        return earned
    }

    override suspend fun updateProfile(imageUrl: String?) {
        saveFailure?.let { throw it }
        saveGate?.await()
        saved += imageUrl
    }

    override suspend fun prepareShare(name: String, scope: ProfileShareScope): PreparedProfileShare {
        sharedName = name
        sharedScope = scope
        return PreparedProfileShare(link = link, isCloud = false, scope = scope)
    }

    override suspend fun profileShareStatus(): CloudResult<List<ProfileTokenInfo>> =
        CloudResult.Success(status)

    override suspend fun rotateProfileShare(scope: ProfileShareScope): CloudResult<String> =
        CloudResult.Success(link)

    override suspend fun revokeProfileShare(scope: ProfileShareScope): CloudResult<Unit> {
        revokedScope = scope
        return CloudResult.Success(Unit)
    }

    override fun decodeShareLink(data: String): ProfileShare? = decoded

    override suspend fun fetchSharedCloudProfile(
        username: String,
        token: String,
    ): CloudResult<SharedCloudProfile> {
        fetchedCloudUsername = username
        fetchedCloudToken = token
        fetchCloudCount += 1
        return sharedCloud
    }

    var importedListName: String? = null
    var importReport: WebImportReport? = null

    override suspend fun importSharedCloudList(
        username: String,
        token: String,
        listName: String,
        listId: String?,
    ): WebImportReport? {
        importedListName = listName
        return importReport
    }
}

internal fun unlockedBadge(badgeId: String, unlockedAt: Long = 1L) = UnlockedBadge(
    badgeId = badgeId,
    tier = BadgesCatalog.byId(badgeId)?.tier ?: BadgeTier.BRONZE,
    unlockedAt = unlockedAt,
)
