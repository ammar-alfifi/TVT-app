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
        // The register path relies on this: no avatar choice was recorded, so the session must
        // not upload a blank tombstone over the web account's own picture.
        assertThat(store.current()!!.profileImageSet).isFalse()
    }

    @Test
    fun `a blank image counts as missing`() = runTest {
        store.save(CloudSession("ammar", "hash-1", syncCode = 42, profileImage = " "))

        assertThat(store.current()!!.isProfileImageMissing).isTrue()
    }

    @Test
    fun `saving a new session without an image clears the previous account avatar`() = runTest {
        val withImage = CloudSession("ammar", "hash-1", syncCode = 42, profileImage = "img.png")
        store.save(withImage)

        store.save(CloudSession("sara", "hash-2", syncCode = 43))

        assertThat(store.current()!!.profileImage).isNull()
        assertThat(store.current()!!.profileImageSet).isFalse()
    }

    @Test
    fun `updating the avatar to null records an explicit cloud clear`() = runTest {
        store.save(CloudSession("ammar", "hash-1", syncCode = 42, profileImage = "img.png"))

        store.updateProfileImage(null)

        assertThat(store.current()!!.profileImage).isEmpty()
        assertThat(store.current()!!.isProfileImageMissing).isTrue()
        assertThat(store.current()!!.profileImageSet).isTrue()
    }

    @Test
    fun `updating the avatar while signed out writes nothing`() = runTest {
        store.updateProfileImage("data:image/png;base64,AA")

        assertThat(store.current()).isNull()

        // A signed-out write must not survive into the next account's session.
        store.save(CloudSession("ammar", "hash-1", syncCode = 42))

        assertThat(store.current()!!.profileImage).isNull()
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

    @Test
    fun `a different account does not inherit the previous upload time`() = runTest {
        store.save(CloudSession("ammar", "hash-1", syncCode = 42))
        store.markBackedUp(1_234)

        store.save(CloudSession("sara", "hash-2", syncCode = 43))

        // The settings screen would otherwise tell Sara her account was backed up at Ammar's time.
        assertThat(store.lastBackupAt.first()).isNull()
        assertThat(store.current()!!.username).isEqualTo("sara")
    }

    @Test
    fun `re-saving the same account keeps its upload time`() = runTest {
        store.save(CloudSession("ammar", "hash-1", syncCode = 42))
        store.markBackedUp(1_234)

        // A sign-in writes the session again (new hash, new sync code); the stamp it earned stays.
        store.save(CloudSession("ammar", "hash-2", syncCode = 99))

        assertThat(store.lastBackupAt.first()).isEqualTo(1_234L)
    }
}
