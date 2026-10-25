package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import kotlinx.coroutines.flow.MutableStateFlow

/** Only the session flow is read by the profile; every verb is unreachable from this screen. */
class FakeCloudAccountRepository : CloudAccountRepository {

    override val session = MutableStateFlow<CloudSession?>(null)

    override suspend fun register(username: String, password: String): CloudResult<CloudSession> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun login(
        username: String,
        password: String,
        syncCode: Long?,
    ): CloudResult<CloudSession> = CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun logout() = Unit

    override suspend fun recoverSyncCode(username: String): CloudResult<Long> =
        CloudResult.Failure(CloudFailure.NOT_FOUND)

    override suspend fun isUsernameTaken(username: String): CloudResult<Boolean> =
        CloudResult.Success(false)
}
