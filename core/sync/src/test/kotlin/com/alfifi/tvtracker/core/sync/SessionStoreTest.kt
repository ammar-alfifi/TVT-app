@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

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
 * Session persistence contract against a real preferences DataStore: round-trips, encryption at
 * rest of key/refresh token/pending backup, Drive handles update, and legacy account sessions
 * reading as signed out without touching local data.
 */
class SessionStoreTest {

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
        val session = testCloudSession(latestFileId = "file-1", profileImage = "img.png")

        store.save(session)

        assertThat(store.current()).isEqualTo(session)
        assertThat(store.session.first()).isEqualTo(session)
    }

    @Test
    fun `a connected but unconfigured session round-trips with empty key`() = runTest {
        val session = testCloudSession(configured = false)

        store.save(session)

        assertThat(store.current()!!.isConnected).isTrue()
        assertThat(store.current()!!.isConfigured).isFalse()
        assertThat(store.current()!!.refreshToken).isEqualTo(TEST_REFRESH)
    }

    @Test
    fun `a session without an image reads back without one`() = runTest {
        store.save(testCloudSession())

        assertThat(store.current()!!.profileImage).isNull()
        assertThat(store.current()!!.profileImageSet).isFalse()
    }

    @Test
    fun `a blank image counts as missing`() = runTest {
        store.save(testCloudSession(profileImage = " "))

        assertThat(store.current()!!.isProfileImageMissing).isTrue()
        assertThat(store.current()!!.profileImageSet).isTrue()
    }

    @Test
    fun `updating the avatar to null records an explicit clear and signed-out writes do nothing`() = runTest {
        store.save(testCloudSession(profileImage = "img.png"))
        store.updateProfileImage(null)
        assertThat(store.current()!!.profileImage).isEmpty()
        assertThat(store.current()!!.isProfileImageMissing).isTrue()
        assertThat(store.current()!!.profileImageSet).isTrue()

        store.clear()
        store.updateProfileImage("data:image/png;base64,AA")
        assertThat(store.current()).isNull()
        store.save(testCloudSession())
        assertThat(store.current()!!.profileImage).isNull()
    }

    @Test
    fun `saving a different account clears upload time, pending payload and previous avatar`() = runTest {
        store.save(testCloudSession(profileImage = "img.png"))
        store.savePendingPayload("payload")
        store.markBackedUp(1_234)

        store.save(testCloudSession(accountBinding = "binding-sara"))

        assertThat(store.lastBackupAt.first()).isNull()
        assertThat(store.pendingPayload()).isNull()
        assertThat(store.current()!!.profileImage).isNull()
        assertThat(store.current()!!.accountBinding).isEqualTo("binding-sara")
    }

    @Test
    fun `updating drive handles and refresh token keeps the rest`() = runTest {
        store.save(testCloudSession())

        store.updateDriveState(
            backupsFolderId = "new-backups",
            sharesFolderId = "new-shares",
            latestFileId = null,
            refreshToken = "refresh-2",
        )

        val current = store.current()!!
        assertThat(current.backupsFolderId).isEqualTo("new-backups")
        assertThat(current.sharesFolderId).isEqualTo("new-shares")
        assertThat(current.latestFileId).isNull()
        assertThat(current.refreshToken).isEqualTo("refresh-2")
        store.updateDriveState("new-backups", "new-shares", "file-9", null)
        assertThat(store.current()!!.latestFileId).isEqualTo("file-9")
        store.clear()
        store.updateDriveState("ignored", "ignored", "ignored")
        assertThat(store.current()).isNull()
    }

    @Test
    fun `clear signs out and forgets pending payload but the last upload flow keeps its value`() = runTest {
        store.save(testCloudSession())
        store.savePendingPayload("{\"customTabs\":[]}")
        store.markBackedUp(1_234)

        store.clear()

        assertThat(store.current()).isNull()
        assertThat(store.pendingPayload()).isNull()
        // clear does not remove LAST_BACKUP_AT (same as the previous behaviour).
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
    fun `clear evicts the http cache`() = runTest {
        val previousEvictor = HttpCacheEvictor.evictAll
        var evictions = 0
        HttpCacheEvictor.evictAll = { evictions++ }
        try {
            store.save(testCloudSession())
            store.clear()
            assertThat(evictions).isEqualTo(1)
        } finally {
            HttpCacheEvictor.evictAll = previousEvictor
        }
    }

    @Test
    fun `an old remote-account session reads as signed out without clearing local data`() = runTest {
        store.seedLegacySessionForTest()
        assertThat(store.current()).isNull()
        assertThat(store.session.first()).isNull()
        store.markLegacySessionLoggedOut()
        assertThat(store.current()).isNull()
    }

    @Test
    fun `protected values are not plaintext in the datastore file after save`() = runTest {
        val keyMarker = CloudBackupCrypto.encode(ByteArray(32) { 9 })
        val refreshMarker = "REFRESH_MARKER_9f8e7d6c5b4a39281706f5e4d3c2b1a0f"
        val pendingMarker = "PENDINGMARKER7a6b5c4d3e2f1908a7b6c5d4e3f2a1b0c"
        val session = testCloudSession().copy(encryptionKey = keyMarker, refreshToken = refreshMarker)

        store.save(session)
        store.savePendingPayload("""{"pending":"$pendingMarker"}""")

        assertThat(store.current()).isEqualTo(session)
        assertThat(store.pendingPayload()).isEqualTo("""{"pending":"$pendingMarker"}""")
        val raw = rawDatastoreText()
        assertThat(raw).doesNotContain(keyMarker)
        assertThat(raw).doesNotContain(refreshMarker)
        assertThat(raw).doesNotContain(pendingMarker)
    }

    @Test
    fun `a legacy plaintext session is upgraded in place on first read`() = runTest {
        val keyMarker = CloudBackupCrypto.encode(ByteArray(32) { 11 })
        val refreshMarker = "OLDREFRESH_MARKER1a2b3c4d5e6f708192a3b4c5d6e7f809"
        val pendingMarker = "OLDPENDINGMARKER0f1e2d3c4b5a69788796a5b4c3d2e1f0"
        val pending = """{"pending":"$pendingMarker"}"""
        val session = testCloudSession().copy(encryptionKey = keyMarker, refreshToken = refreshMarker)
        store.seedLegacyPlaintextForTest(session, pending)

        val seeded = rawDatastoreText()
        assertThat(seeded).contains(keyMarker)
        assertThat(seeded).contains(pendingMarker)

        assertThat(store.session.first()).isEqualTo(session)
        assertThat(store.pendingPayload()).isEqualTo(pending)

        val upgraded = rawDatastoreText()
        assertThat(upgraded).doesNotContain(keyMarker)
        assertThat(upgraded).doesNotContain(refreshMarker)
        assertThat(upgraded).doesNotContain(pendingMarker)
        assertThat(store.current()).isEqualTo(session)
    }

    private companion object {
        val SHARED_CONTEXT = FakeContext()
    }

    private fun rawDatastoreText(): String {
        val file = File(context.filesDir, "datastore/cloud_session.preferences_pb")
        repeat(500) {
            if (file.exists()) return file.readBytes().toString(Charsets.ISO_8859_1)
            Thread.sleep(10)
        }
        assertThat(file.exists()).isTrue()
        return file.readBytes().toString(Charsets.ISO_8859_1)
    }
}
