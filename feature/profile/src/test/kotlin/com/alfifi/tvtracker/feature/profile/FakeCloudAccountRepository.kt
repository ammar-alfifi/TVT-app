package com.alfifi.tvtracker.feature.profile

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.repository.CloudAccountRepository
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow

/** Only the session flow is read by the profile; every verb is unreachable from this screen. */
class FakeCloudAccountRepository : CloudAccountRepository {

    /** Set to make the session stream fail when the profile ViewModel subscribes. */
    var sessionFailure: Throwable? = null

    private val sessionState = MutableStateFlow<CloudSession?>(null)
    val savedImages = mutableListOf<String?>()

    override val session: MutableStateFlow<CloudSession?> =
        FailingSessionFlow(sessionState) { sessionFailure }

    override suspend fun startGoogleAuthorization(): CloudResult<String> =
        CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE)

    override suspend fun completeGoogleAuthorization(callbackUri: String): CloudResult<CloudSession> =
        CloudResult.Failure(CloudFailure.OAUTH_CANCELLED)

    override suspend fun setupPassphrase(passphrase: String, displayName: String): CloudResult<CloudSession> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun restoreWithPassphrase(passphrase: String): CloudResult<CloudSession> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)

    override suspend fun updateProfileImage(imageUrl: String?) {
        savedImages += imageUrl
    }

    override suspend fun logout() = Unit

    override suspend fun deleteDriveBackups(): CloudResult<Unit> =
        CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED)
}

/** Keeps [value] writable for existing tests while allowing an injected failure on subscribe. */
private class FailingSessionFlow(
    private val state: MutableStateFlow<CloudSession?>,
    private val failure: () -> Throwable?,
) : MutableStateFlow<CloudSession?> by state {

    override suspend fun collect(collector: FlowCollector<CloudSession?>): Nothing {
        failure()?.let { throw it }
        state.collect(collector)
    }
}
