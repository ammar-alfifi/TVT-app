package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/**
 * The session's persistence contract, against a real preferences DataStore in a temporary
 * directory: round-trips, the half-written states a crash can leave behind, and what `clear`
 * deliberately keeps.
 */
class SessionStoreTest {

    private val store = SessionStore(FakeContext())

    @Before
    fun signedOut() {
        runBlocking {
            store.clear()
            store.savePendingPayload(null)
        }
    }

    @Test
    fun `a saved session round-trips through storage`() = runTest {
        val session = CloudSession("ammar", "hash-1", syncCode = 42, profileImage = "img.png")

        store.save(session)

        assertThat(store.current()).isEqualTo(session)
        assertThat(store.session.first()).isEqualTo(session)
    }

    @Test
    fun `a session without an image reads back without one`() = runTest {
        store.save(CloudSession("ammar", "hash-1", syncCode = 42))

        assertThat(store.current()!!.profileImage).isNull()
    }

    @Test
    fun `a blank image counts as missing`() = runTest {
        store.save(CloudSession("ammar", "hash-1", syncCode = 42, profileImage = " "))

        assertThat(store.current()!!.isProfileImageMissing).isTrue()
    }

    @Test
    fun `saving without an image keeps the previous one`() = runTest {
        val withImage = CloudSession("ammar", "hash-1", syncCode = 42, profileImage = "img.png")
        store.save(withImage)

        store.save(withImage.copy(profileImage = null))

        assertThat(store.current()!!.profileImage).isEqualTo("img.png")
    }

    @Test
    fun `the sync code rotates without touching the rest`() = runTest {
        val session = CloudSession("ammar", "hash-1", syncCode = 42, profileImage = "img.png")
        store.save(session)

        store.updateSyncCode(99)

        assertThat(store.current()).isEqualTo(session.copy(syncCode = 99))
    }

    @Test
    fun `a code rotation without a session stays signed out`() = runTest {
        store.updateSyncCode(99)

        assertThat(store.current()).isNull()
        assertThat(store.session.first()).isNull()
    }

    @Test
    fun `clear signs out and forgets the pending payload but remembers the last upload`() = runTest {
        val session = CloudSession("ammar", "hash-1", syncCode = 42)
        store.save(session)
        store.savePendingPayload("{\"customTabs\":[]}")
        store.markBackedUp(1_234)

        store.clear()

        assertThat(store.current()).isNull()
        assertThat(store.pendingPayload()).isNull()
        assertThat(store.lastBackupAt.first()).isEqualTo(1_234L)
    }

    @Test
    fun `the pending payload round-trips and can be removed`() = runTest {
        store.savePendingPayload("{\"customTabs\":[]}")

        assertThat(store.pendingPayload()).isEqualTo("{\"customTabs\":[]}")

        store.savePendingPayload(null)

        assertThat(store.pendingPayload()).isNull()
    }

    @Test
    fun `the last upload time is recorded`() = runTest {
        store.markBackedUp(77)

        assertThat(store.lastBackupAt.first()).isEqualTo(77L)
    }
}
