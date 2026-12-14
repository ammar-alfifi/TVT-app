package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.network.HttpCacheEvictor
import com.alfifi.tvtracker.core.testing.fake.FakeContext
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * The session's persistence contract, against a real preferences DataStore in a temporary
 * directory: round-trips, the half-written states a crash can leave behind, and what `clear`
 * deliberately keeps.
 */
class SessionStoreTest {

    // The preferencesDataStore delegate in SessionStore caches ONE store per process, built from
    // the first Context it sees; sharing one FakeContext keeps the on-disk file these tests
    // inspect the file that store actually writes. Isolation between tests is the @Before clear.
    private val context = SHARED_CONTEXT
    private val store = SessionStore(context)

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
    fun `clear evicts the http cache and signs out`() = runTest {
        val previousEvictor = HttpCacheEvictor.evictAll
        var evictions = 0
        HttpCacheEvictor.evictAll = { evictions++ }
        try {
            store.save(CloudSession("ammar", "hash-1", syncCode = 42))

            store.clear()

            assertThat(evictions).isEqualTo(1)
            assertThat(store.current()).isNull()
        } finally {
            HttpCacheEvictor.evictAll = previousEvictor
        }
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

    @Test
    fun `protected values are not plaintext in the datastore file after save`() = runTest {
        val hashMarker = "LEGACYHASHMARKER9f8e7d6c5b4a39281706f5e4d3c2b1a0f"
        val syncMarker = 9_876_543_210_987L
        val pendingMarker = "PENDINGMARKER7a6b5c4d3e2f1908a7b6c5d4e3f2a1b0c"
        val session = CloudSession("ammar", hashMarker, syncCode = syncMarker, profileImage = "img.png")

        store.save(session)
        store.savePendingPayload("""{"pending":"$pendingMarker"}""")

        assertThat(store.current()).isEqualTo(session)
        assertThat(store.pendingPayload()).isEqualTo("""{"pending":"$pendingMarker"}""")
        val raw = rawDatastoreText()
        assertThat(raw).doesNotContain(hashMarker)
        assertThat(raw).doesNotContain(syncMarker.toString())
        assertThat(raw).doesNotContain(pendingMarker)
    }

    @Test
    fun `a legacy plaintext session is upgraded in place on first read`() = runTest {
        val hashMarker = "OLDHASHMARKER1a2b3c4d5e6f708192a3b4c5d6e7f8091a"
        val syncMarker = 8_765_432_109_876L
        val pendingMarker = "OLDPENDINGMARKER0f1e2d3c4b5a69788796a5b4c3d2e1f0"
        val pending = """{"pending":"$pendingMarker"}"""
        val session = CloudSession("ammar", hashMarker, syncCode = syncMarker, profileImage = "img.png")
        store.seedLegacyPlaintextForTest(session, pending)

        // Sanity: the seed really wrote plaintext, so the assertions below test the upgrade.
        val seeded = rawDatastoreText()
        assertThat(seeded).contains(hashMarker)
        assertThat(seeded).contains(pendingMarker)

        // A plain flow read (not current()) must already leave the file migrated.
        assertThat(store.session.first()).isEqualTo(session)
        assertThat(store.pendingPayload()).isEqualTo(pending)

        val upgraded = rawDatastoreText()
        assertThat(upgraded).doesNotContain(hashMarker)
        assertThat(upgraded).doesNotContain(syncMarker.toString())
        assertThat(upgraded).doesNotContain(pendingMarker)
        // And the upgraded values still read back exactly.
        assertThat(store.current()).isEqualTo(session)
    }

    @Test
    fun `the pending payload marker is absent from the raw file after savePendingPayload`() = runTest {
        val pendingMarker = "SAVEDPENDINGMARKERabcdef0123456789fedcba9876543"
        val pending = """{"pending":"$pendingMarker"}"""

        store.savePendingPayload(pending)

        assertThat(store.pendingPayload()).isEqualTo(pending)
        assertThat(rawDatastoreText()).doesNotContain(pendingMarker)
    }

    /**
     * The DataStore file decoded byte-for-byte (ISO-8859-1 maps bytes 1:1), so a plaintext
     * marker would show up verbatim if it were stored unencrypted.
     */
    private companion object {
        val SHARED_CONTEXT = FakeContext()
    }

    private fun rawDatastoreText(): String {
        val file = File(context.filesDir, "datastore/cloud_session.preferences_pb")
        // DataStore flushes on its own IO dispatcher, which runTest's virtual clock does not
        // block on: poll briefly (real time) until the flushed file is visible.
        repeat(500) {
            if (file.exists()) return file.readBytes().toString(Charsets.ISO_8859_1)
            Thread.sleep(10)
        }
        assertThat(file.exists()).isTrue()
        return file.readBytes().toString(Charsets.ISO_8859_1)
    }
}
