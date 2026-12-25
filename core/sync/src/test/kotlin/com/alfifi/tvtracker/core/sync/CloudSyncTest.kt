@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.UserProfile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Test
import java.time.Instant

/**
 * Protocol against a fake Google Drive: OAuth connect → passphrase setup → encrypted backup →
 * restore, plus share-file publication and every refusal that protects the account's data.
 */
@Suppress("LargeClass")
class CloudSyncTest {

    @Test
    fun `connect discovers folders then setup creates the first encrypted backup`() = runTest {
        val fixture = Fixture()

        val connected = fixture.accounts.completeGoogleAuthorization("com.alfifi.tvtracker:/oauth2redirect?code=c&state=s")
        assertThat(connected).isInstanceOf(CloudResult.Success::class.java)
        val session = (connected as CloudResult.Success).value
        assertThat(session.isConnected).isTrue()
        assertThat(session.isConfigured).isFalse()
        assertThat(session.accountBinding).isEqualTo(TEST_BINDING)
        assertThat(session.backupsFolderId).isEqualTo("folder-backups")

        val setup = fixture.accounts.setupPassphrase(TEST_PASSWORD, "أمّار")
        assertThat(setup).isInstanceOf(CloudResult.Success::class.java)
        val configured = (setup as CloudResult.Success).value
        assertThat(configured.isConfigured).isTrue()
        assertThat(configured.latestFileId).isNotNull()
        assertThat(fixture.profiles.state.value.displayName).isEqualTo("أمّار")
        val backup = fixture.lastPayload()
        assertThat(backup).contains("\"accountBinding\":\"$TEST_BINDING\"")
        assertThat(backup).contains("\"username\":\"أمّار\"")
        assertThat(backup).doesNotContain("ammar@example.com")
    }

    @Test
    fun `connect exposes the newest Drive backup timestamp for the connected screen`() = runTest {
        val fixture = Fixture()
        fixture.gateway.addBackup("old", byteArrayOf(1), time = "2026-01-01T00:00:00Z")
        fixture.gateway.addBackup("new", byteArrayOf(2), time = "2026-02-03T04:05:06Z")

        val connected = fixture.accounts.completeGoogleAuthorization("any") as CloudResult.Success
        assertThat(connected.value.latestFileId).isEqualTo("new")
        assertThat(fixture.storage.lastBackupAt.first())
            .isEqualTo(Instant.parse("2026-02-03T04:05:06Z").toEpochMilli())
    }

    @Test
    fun `connect failures and unconfigured oauth are typed`() = runTest {
        val fixture = Fixture()
        fixture.oauth.authUrl = CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE)
        assertThat(fixture.accounts.startGoogleAuthorization())
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_UNAVAILABLE))

        fixture.oauth.exchangeResult = CloudResult.Failure(CloudFailure.OAUTH_CANCELLED)
        assertThat(fixture.accounts.completeGoogleAuthorization("any"))
            .isEqualTo(CloudResult.Failure(CloudFailure.OAUTH_CANCELLED))

        fixture.oauth.exchangeResult = CloudResult.Success(
            GoogleIdentity("a", TEST_REFRESH, "ammar@example.com", TEST_BINDING),
        )
        fixture.gateway.discoverResult = CloudResult.Failure(CloudFailure.NETWORK)
        assertThat(fixture.accounts.completeGoogleAuthorization("any"))
            .isEqualTo(CloudResult.Failure(CloudFailure.NETWORK))
    }

    @Test
    fun `reconnect preserves the key for the same account and clears config for another`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(
            testCloudSession(latestFileId = "file-1", needsReconnect = true),
        )
        fixture.oauth.exchangeResult = CloudResult.Success(
            GoogleIdentity("a", TEST_REFRESH, "ammar@example.com", TEST_BINDING),
        )
        val same = (fixture.accounts.completeGoogleAuthorization("any") as CloudResult.Success).value
        assertThat(same.isConfigured).isTrue()
        assertThat(same.backupId).isEqualTo(TEST_BACKUP_ID)
        assertThat(same.needsReconnect).isFalse()

        fixture.oauth.exchangeResult = CloudResult.Success(
            GoogleIdentity("a2", "refresh-2", "sara@example.com", "binding-bbbb"),
        )
        val other = (fixture.accounts.completeGoogleAuthorization("any") as CloudResult.Success).value
        assertThat(other.isConfigured).isFalse()
        assertThat(other.accountBinding).isEqualTo("binding-bbbb")
        assertThat(other.refreshToken).isEqualTo("refresh-2")
    }

    @Test
    fun `setup rejects an invalid passphrase and missing connection`() = runTest {
        val fixture = Fixture()
        assertThat(fixture.accounts.setupPassphrase(TEST_PASSWORD, "أمّار"))
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED))
        fixture.storage.save(testCloudSession(configured = false))
        assertThat(fixture.accounts.setupPassphrase("short", "أمّار"))
            .isEqualTo(CloudResult.Failure(CloudFailure.INVALID_PASSWORD))
        assertThat(fixture.accounts.setupPassphrase("shortpass", "أمّار"))
            .isEqualTo(CloudResult.Failure(CloudFailure.INVALID_PASSWORD))
    }

    @Test
    fun `restore with the right passphrase applies the backup and refuses wrong or foreign ones`() = runTest {
        val source = Fixture()
        source.accounts.completeGoogleAuthorization("any")
        source.accounts.setupPassphrase(TEST_PASSWORD, "أمّار")
        val fileId = source.storage.current()!!.latestFileId!!
        val encrypted = source.gateway.files.getValue(fileId)

        val target = Fixture()
        target.storage.save(testCloudSession(configured = false, latestFileId = fileId))
        target.gateway.addBackup(fileId, encrypted)
        val restored = target.accounts.restoreWithPassphrase(TEST_PASSWORD)
        assertThat(restored).isInstanceOf(CloudResult.Success::class.java)
        assertThat((restored as CloudResult.Success).value.isConfigured).isTrue()
        assertThat(target.import.imported).hasSize(1)

        val wrong = Fixture()
        wrong.storage.save(testCloudSession(configured = false, latestFileId = fileId))
        wrong.gateway.addBackup(fileId, encrypted)
        assertThat((wrong.accounts.restoreWithPassphrase("Wrong123") as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.INVALID_PASSWORD)
        assertThat(wrong.import.imported).isEmpty()

        val foreign = Fixture()
        foreign.storage.save(
            testCloudSession(configured = false, latestFileId = fileId, accountBinding = "binding-other"),
        )
        foreign.gateway.addBackup(fileId, encrypted)
        assertThat((foreign.accounts.restoreWithPassphrase(TEST_PASSWORD) as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.ACCOUNT_MISMATCH)

        val missing = Fixture()
        missing.storage.save(testCloudSession(configured = false))
        assertThat(missing.accounts.restoreWithPassphrase(TEST_PASSWORD))
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND))
        missing.storage.save(testCloudSession(configured = false, latestFileId = "missing"))
        assertThat(missing.accounts.restoreWithPassphrase(TEST_PASSWORD))
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND))
        missing.storage.save(testCloudSession(configured = false, latestFileId = "bad"))
        missing.gateway.files["bad"] = "not-an-envelope".toByteArray()
        assertThat(missing.accounts.restoreWithPassphrase(TEST_PASSWORD))
            .isEqualTo(CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD))
        missing.gateway.downloadFailure = CloudResult.Failure(CloudFailure.NETWORK)
        assertThat(missing.accounts.restoreWithPassphrase(TEST_PASSWORD))
            .isEqualTo(CloudResult.Failure(CloudFailure.NETWORK))
        missing.storage.save(testCloudSession(configured = false, needsReconnect = true))
        assertThat(missing.accounts.restoreWithPassphrase(TEST_PASSWORD))
            .isEqualTo(CloudResult.Failure(CloudFailure.NEEDS_RECONNECT))
        missing.storage.save(testCloudSession(configured = false, latestFileId = "x"))
        assertThat(missing.accounts.restoreWithPassphrase(""))
            .isEqualTo(CloudResult.Failure(CloudFailure.INVALID_PASSWORD))
    }

    @Test
    fun `backup refuses empty, preferences-only and inactive sessions`() = runTest {
        val fixture = Fixture()
        assertThat(fixture.backups.backupNow())
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED))
        fixture.storage.save(testCloudSession(configured = false))
        assertThat(fixture.backups.backupNow())
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_CONFIGURED))
        fixture.storage.save(testCloudSession(needsReconnect = true))
        assertThat(fixture.backups.backupNow())
            .isEqualTo(CloudResult.Failure(CloudFailure.NEEDS_RECONNECT))
        fixture.storage.save(testCloudSession())
        fixture.export.payload = null
        assertThat(fixture.backups.backupNow())
            .isEqualTo(CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD))
        fixture.export.payload = """{"theme":"dark","animationsEnabled":"true","personalRatingScale":"10"}"""
        assertThat(fixture.backups.backupNow())
            .isEqualTo(CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD))
        assertThat(fixture.gateway.files).isEmpty()
    }

    @Test
    fun `avatar-only accounts upload and explicit clears travel as blank tombstones`() = runTest {
        val avatarOnly = Fixture()
        avatarOnly.storage.save(testCloudSession(profileImage = "data:image/png;base64,AA"))
        avatarOnly.export.payload = null
        assertThat(avatarOnly.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java)
        assertThat(avatarOnly.lastPayload()).contains("\"cloud_profile_image\":\"data:image/png;base64,AA\"")

        val cleared = Fixture()
        cleared.storage.save(testCloudSession(profileImage = ""))
        cleared.export.payload = null
        assertThat(cleared.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java)
        assertThat(cleared.lastPayload()).contains("\"profileImage\":\"\"")
    }

    @Test
    fun `backup materializes a remote avatar as portable bytes and saves a local copy`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(profileImage = "https://host.example/avatar.png"))

        assertThat(fixture.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java)

        assertThat(fixture.profiles.preparedRemoteSources).containsExactly("https://host.example/avatar.png")
        assertThat(fixture.profiles.state.value.imageUrl).isEqualTo("file:///avatar.jpg")
        assertThat(fixture.storage.current()!!.profileImage).isEqualTo("data:image/png;base64,AA")
        val payload = fixture.lastPayload()
        assertThat(payload).doesNotContain("https://host.example/avatar.png")
        assertThat(payload).contains("\"profileImage\":\"data:image/png;base64,AA\"")
        assertThat(payload).contains("\"cloud_profile_image\":\"data:image/png;base64,AA\"")
    }

    @Test
    fun `backup includes a local device avatar even when the session never recorded one`() = runTest {
        val fixture = Fixture()
        fixture.profiles.state.value = UserProfile(displayName = "أمّار", imageUrl = "file:///device/avatar.png")
        fixture.storage.save(testCloudSession(profileImage = null, profileImageSet = false))

        assertThat(fixture.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java)

        assertThat(fixture.profiles.preparedRemoteSources).containsExactly("file:///device/avatar.png")
        assertThat(fixture.storage.current()!!.profileImage).isEqualTo("data:image/png;base64,AA")
        val payload = fixture.lastPayload()
        assertThat(payload).doesNotContain("file:///device/avatar.png")
        assertThat(payload).contains("\"profileImage\":\"data:image/png;base64,AA\"")
        assertThat(payload).contains("\"cloud_profile_image\":\"data:image/png;base64,AA\"")
    }

    @Test
    fun `a remote avatar that cannot be downloaded does not block the backup`() = runTest {
        val fixture = Fixture()
        fixture.profiles.preparedRemote = null
        fixture.storage.save(testCloudSession(profileImage = "https://host.example/missing.png"))

        assertThat(fixture.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java)

        assertThat(fixture.lastPayload()).contains("https://host.example/missing.png")
    }

    @Test
    fun `upload or verification failure deletes the new file and keeps the session pointer`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(latestFileId = "old-file"))
        fixture.gateway.uploadFailure = CloudResult.Failure(CloudFailure.NETWORK)
        assertThat(fixture.backups.backupNow()).isEqualTo(CloudResult.Failure(CloudFailure.NETWORK))

        fixture.gateway.uploadFailure = null
        fixture.gateway.verifyFailure = CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
        assertThat(fixture.backups.backupNow())
            .isEqualTo(CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD))
        assertThat(fixture.gateway.files).isEmpty()
        assertThat(fixture.storage.current()!!.latestFileId).isEqualTo("old-file")
    }

    @Test
    fun `backup marks time, trims to three newest and keeps the current file`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        repeat(5) { assertThat(fixture.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java) }

        assertThat(fixture.gateway.metadata.values.count { it.appProperties?.get("tvtRole") == "backup" }).isEqualTo(3)
        assertThat(fixture.storage.lastBackupAt.first()).isNotNull()
        // A backup delete failure is tolerated during trimming.
        fixture.gateway.deleteFailure = CloudResult.Failure(CloudFailure.NETWORK)
        assertThat(fixture.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java)
    }

    @Test
    fun `restore applies own backup and refuses a foreign binding or corrupt import`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        fixture.import.failing = true
        assertThat(fixture.backups.restore()).isEqualTo(CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD))

        fixture.import.failing = false
        val restored = fixture.backups.restore()
        assertThat(restored).isInstanceOf(CloudResult.Success::class.java)
        assertThat(fixture.import.imported).hasSize(1)
        assertThat(fixture.storage.pendingPayload()).isNotNull()

        val foreign = Fixture()
        foreign.storage.save(testCloudSession())
        foreign.backups.backupNow()
        val fileId = foreign.storage.current()!!.latestFileId!!
        foreign.storage.save(testCloudSession(accountBinding = "binding-other"))
        assertThat(foreign.backups.restore())
            .isEqualTo(CloudResult.Failure(CloudFailure.ACCOUNT_MISMATCH))

        val missing = Fixture()
        missing.storage.save(testCloudSession())
        assertThat(missing.backups.restore()).isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND))
        missing.gateway.downloadFailure = CloudResult.Failure(CloudFailure.NETWORK)
        missing.storage.save(testCloudSession(latestFileId = "x"))
        assertThat(missing.backups.restore()).isEqualTo(CloudResult.Failure(CloudFailure.NETWORK))
        missing.gateway.downloadFailure = null
        missing.gateway.files["x"] = "not-json".toByteArray()
        assertThat(missing.backups.restore()).isEqualTo(CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD))
        // Fall back to discovering the newest file when the session pointer is stale/null.
        val discover = Fixture()
        discover.storage.save(testCloudSession())
        discover.backups.backupNow()
        val discovered = discover.storage.current()!!.copy(latestFileId = null)
        discover.storage.save(discovered)
        assertThat(discover.backups.restore()).isInstanceOf(CloudResult.Success::class.java)
        assertThat(fileId).isNotEmpty()
    }

    @Test
    fun `publishing a profile share creates a public encrypted file and updates it on backup`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()

        val result = fixture.backups.publishProfileShare(ProfileShareScope.FULL)
        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val link = (result as CloudResult.Success).value
        assertThat(link).startsWith("https://shownow.pages.dev/share?file=")
        assertThat(link).contains("&token=")
        val fileId = link.substringAfter("file=").substringBefore("&")
        val token = link.substringAfter("token=")
        val shareText = fixture.gateway.files.getValue(fileId).toString(Charsets.UTF_8)
        assertThat(shareText).doesNotContain(token)
        val opened = CloudBackupCrypto.openShare(shareText, token, Instant.now())
        assertThat(opened).isNotNull()
        assertThat(opened!!.noLists).isFalse()
        assertThat(opened.text).contains("movie:603")
        assertThat(opened.text).doesNotContain("_shareTokens")
        val doc = fixture.lastPayload()
        assertThat(doc).contains("\"fileId\":\"$fileId\"")
        assertThat(doc).contains("\"$token\"")

        // A later backup refreshes the live share file in place.
        fixture.backups.backupNow()
        assertThat(fixture.gateway.updatedShareIds).contains(fileId)

        // Publishing again reuses the same token/file without creating a second share.
        val sharesBefore = fixture.gateway.metadata.values.count { it.appProperties?.get("tvtRole") == "share" }
        val second = (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        assertThat(second).isEqualTo(link)
        assertThat(fixture.gateway.metadata.values.count { it.appProperties?.get("tvtRole") == "share" })
            .isEqualTo(sharesBefore)

        val status = (fixture.backups.profileShareStatus() as CloudResult.Success).value
        assertThat(status.map { it.scope }).containsExactly(ProfileShareScope.FULL)
    }

    @Test
    fun `rotating and revoking profile share deletes old public files`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        val first = (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        val firstFile = first.substringAfter("file=").substringBefore("&")
        val rotated = (fixture.backups.publishProfileShare(ProfileShareScope.FULL, rotate = true)
            as CloudResult.Success).value
        val secondFile = rotated.substringAfter("file=").substringBefore("&")
        assertThat(secondFile).isNotEqualTo(firstFile)
        assertThat(fixture.gateway.deletedIds).contains(firstFile)

        assertThat(fixture.backups.revokeProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Success(Unit))
        assertThat(fixture.gateway.deletedIds).contains(secondFile)
        // Revoking again with no stored token is an idempotent success.
        assertThat(fixture.backups.revokeProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Success(Unit))
    }

    @Test
    fun `publishing list shares scopes to that list and revokes only its file`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        val list = fixture.backups.publishListShare("قائمتي", "l1")
        assertThat(list).isInstanceOf(CloudResult.Success::class.java)
        val link = (list as CloudResult.Success).value
        val fileId = link.substringAfter("file=").substringBefore("&")
        val token = link.substringAfter("token=")
        val opened = CloudBackupCrypto.openShare(
            fixture.gateway.files.getValue(fileId).toString(Charsets.UTF_8),
            token,
            Instant.now(),
        )!!
        assertThat(opened.listName).isEqualTo("قائمتي")
        assertThat(opened.listId).isEqualTo("l1")
        val missingList = fixture.backups.publishListShare("no-such-list", "x")
        assertThat(missingList).isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND, "القائمة لم تعد موجودة"))
        assertThat(fixture.backups.revokeListShare("قائمتي", "l1"))
            .isEqualTo(CloudResult.Success(Unit))
        assertThat(fixture.gateway.deletedIds).contains(fileId)
        assertThat(fixture.backups.revokeListShare("قائمتي", "l1"))
            .isEqualTo(CloudResult.Success(Unit))
    }

    @Test
    fun `share failures are typed and a created file is cleaned when the backup upload fails`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        fixture.gateway.shareFailure = CloudResult.Failure(CloudFailure.QUOTA_EXCEEDED)
        assertThat(fixture.backups.publishProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Failure(CloudFailure.QUOTA_EXCEEDED))
        fixture.gateway.shareFailure = null
        fixture.gateway.uploadFailure = CloudResult.Failure(CloudFailure.NETWORK)
        assertThat(fixture.backups.publishProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Failure(CloudFailure.NETWORK))
        assertThat(fixture.gateway.metadata.values.none { it.appProperties?.get("tvtRole") == "share" }).isTrue()
    }

    @Test
    fun `public fetch opens a share file with its token and rejects revoked or expired ones`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        val link = (fixture.backups.publishProfileShare(ProfileShareScope.NO_LISTS) as CloudResult.Success).value
        val fileId = link.substringAfter("file=").substringBefore("&")
        val token = link.substringAfter("token=")

        val public = fixture.backups.fetchPublicDocument(fileId, token)
        assertThat(public).isInstanceOf(CloudResult.Success::class.java)
        val doc = (public as CloudResult.Success).value
        assertThat(doc.noLists).isTrue()
        assertThat(doc.text).doesNotContain("customTabItems_l1")
        assertThat(fixture.backups.fetchPublicDocument(fileId, "bad-token"))
            .isEqualTo(CloudResult.Failure(CloudFailure.INVALID_SHARE, "الرابط غير صالح أو أُلغي"))
        assertThat(fixture.backups.fetchPublicDocument("missing", token))
            .isEqualTo(CloudResult.Failure(CloudFailure.INVALID_SHARE))
    }

    @Test
    fun `expired share tokens are pruned on backup and their public files deleted`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.storage.savePendingPayload(
            buildJsonObject {
                put(
                    "_shareTokens",
                    buildJsonObject {
                        put(
                            "expired-token",
                            buildJsonObject {
                                put("type", "profile")
                                put("nolists", false)
                                put("expiresAt", "2020-01-01T00:00:00Z")
                                put("fileId", "old-share-file")
                            },
                        )
                    },
                )
            }.toString(),
        )
        assertThat(fixture.backups.backupNow()).isInstanceOf(CloudResult.Success::class.java)
        assertThat(fixture.gateway.deletedIds).contains("old-share-file")
        assertThat(fixture.lastPayload()).doesNotContain("expired-token")
    }

    @Test
    fun `restore is in progress blocks a concurrent backup`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        fixture.import.gate = CompletableDeferred()
        val restore = async { fixture.backups.restore() }
        kotlinx.coroutines.yield()
        assertThat(fixture.backups.backupNow())
            .isEqualTo(CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS))
        fixture.import.gate!!.complete(Unit)
        restore.await()
    }

    @Test
    fun `publish and status need an active configured session`() = runTest {
        val fixture = Fixture()
        assertThat(fixture.backups.publishProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED))
        fixture.storage.save(testCloudSession(configured = false))
        assertThat(fixture.backups.profileShareStatus())
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_CONFIGURED))
        fixture.storage.save(testCloudSession(needsReconnect = true))
        assertThat(fixture.backups.revokeProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Failure(CloudFailure.NEEDS_RECONNECT))
        fixture.storage.save(testCloudSession())
        assertThat(fixture.backups.restore())
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_FOUND))
    }

    @Test
    fun `delete drive backups deletes app files, revokes the token and clears the session`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.backups.backupNow()
        fixture.backups.publishProfileShare(ProfileShareScope.FULL)

        assertThat(fixture.accounts.deleteDriveBackups()).isEqualTo(CloudResult.Success(Unit))
        assertThat(fixture.oauth.revoked).isEqualTo(TEST_REFRESH)
        assertThat(fixture.oauth.cleared).isTrue()
        assertThat(fixture.storage.current()).isNull()
        assertThat(fixture.gateway.files).isEmpty()
        assertThat(fixture.gateway.deletedIds).contains("folder-backups")
        assertThat(fixture.gateway.deletedIds).contains("folder-shares")

        val failing = Fixture()
        failing.storage.save(testCloudSession())
        failing.gateway.deleteAppDataFailure = CloudResult.Failure(CloudFailure.NETWORK)
        assertThat(failing.accounts.deleteDriveBackups())
            .isEqualTo(CloudResult.Failure(CloudFailure.NETWORK))
        assertThat(failing.storage.current()).isNotNull()
        assertThat(Fixture().accounts.deleteDriveBackups())
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED))
    }

    @Test
    fun `logout clears local session without touching drive and update avatar reaches storage`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession())
        fixture.accounts.updateProfileImage("https://img")
        assertThat(fixture.storage.current()!!.profileImage).isEqualTo("https://img")
        fixture.accounts.logout()
        assertThat(fixture.storage.current()).isNull()
        assertThat(fixture.oauth.cleared).isTrue()
    }

    private class Fixture(
        val gateway: FakeDriveGateway = FakeDriveGateway(),
        val storage: FakeSessionStorage = FakeSessionStorage(),
        val oauth: FakeOAuthClient = FakeOAuthClient(),
        val profiles: FakeProfileHeaderStore = FakeProfileHeaderStore(),
        val export: FakeWebExport = FakeWebExport(SAMPLE_PAYLOAD),
        val import: FakeWebImport = FakeWebImport(),
        val settings: SyncSettingsSource = FakeSyncSettings(),
    ) {
        val backups = CloudBackupRepositoryImpl(
            sessions = storage,
            settings = settings,
            gateway = gateway,
            profiles = profiles,
            exportRepository = export,
            importRepository = import,
        )
        val accounts = CloudAccountRepositoryImpl(
            sessions = storage,
            oauth = oauth,
            gateway = gateway,
            backups = backups,
            profiles = profiles,
        )

        suspend fun lastPayload(): String {
            val session = storage.current()!!
            val fileId = session.latestFileId!!
            val raw = gateway.files.getValue(fileId).toString(Charsets.UTF_8)
            val key = CloudBackupCrypto.decodeKey(session.encryptionKey)!!
            return CloudBackupCrypto.open(raw, key)!!
        }
    }
}
