package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.data.webimport.WebIndexCodec
import com.alfifi.tvtracker.core.data.webimport.WebPasswordHasher
import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.CloudSession
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Test

/**
 * The protocol against a fake channel: register → upload → index → restore, plus the four ways it
 * must refuse to corrupt an account (empty payload, failed rotation, wrong password, restore racing
 * with an upload).
 */
class CloudSyncTest {

    @Test
    fun `register creates the account document, the first backup and the index`() = runTest {
        val fixture = Fixture()

        val result = fixture.accounts.register("ammar", "Secret123")

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val session = (result as CloudResult.Success).value
        assertThat(session.username).isEqualTo("ammar")
        val key = CloudBackupCrypto.decodeKey(session.encryptionKey)
        assertThat(key).isNotNull()
        assertThat(session.keySalt).isNotEmpty()

        val init = fixture.api.documents.values.first()
        assertThat(CloudBackupCrypto.isEnvelope(init.body)).isTrue()
        val initPayload = requireNotNull(CloudBackupCrypto.open(init.body, key!!, "ammar"))
        assertThat(initPayload).contains("\"_init\":true")
        assertThat(init.body).doesNotContain("passwordHash")
        assertThat(initPayload).doesNotContain("passwordHash")

        val index = WebIndexCodec.decode(fixture.api.indexDocument()?.body)
        assertThat(index.getValue(CloudAccountKey.of("ammar")).first()).isEqualTo(session.syncCode)
        assertThat(index.keys).doesNotContain("ammar")
        assertThat(fixture.api.pinnedMessageId).isEqualTo(fixture.api.indexDocument()?.id)

        // Two documents besides the index: the init placeholder and the real backup.
        val backups = fixture.api.documents.values.filter { it.caption != "CLOUD_INDEX" }
        assertThat(backups).hasSize(2)
        assertThat(fixture.lastDocumentPayload()).contains("\"_profile\"")
    }

    @Test
    fun `the uploaded payload carries the settings the web reads`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")

        val backup = fixture.lastDocumentPayload()
        assertThat(backup).contains("\"theme\"")
        assertThat(backup).contains("\"titleLanguage\":\"ar\"")
        assertThat(backup).contains("\"posterLanguage\":\"en\"")
        assertThat(backup).contains("\"personalRatingScale\":\"10\"")
        assertThat(backup).contains("\"animationsEnabled\":\"true\"")
    }

    @Test
    fun `the index keeps two backups and the third is deleted`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 0))
        // Give the account a sync code without going through register, to isolate the rotation.
        fixture.backups.backupNow()
        fixture.backups.backupNow()
        fixture.backups.backupNow()

        val index = WebIndexCodec.decode(fixture.api.indexDocument()?.body)
        val ids = index.getValue(CloudAccountKey.of("ammar"))
        assertThat(ids).hasSize(WebIndexCodec.HISTORY)
        val alive = fixture.api.documents.keys
        assertThat(ids).containsAtLeastElementsIn(alive.intersect(ids.toSet()))
        assertThat(fixture.api.calls.count { it.startsWith("deleteMessage") }).isAtLeast(1)
    }

    @Test
    fun `an empty library is never uploaded`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 5))
        fixture.export.payload = null

        val result = fixture.backups.backupNow()

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD))
        assertThat(fixture.api.documents).isEmpty()
    }

    @Test
    fun `an avatar-only account uploads even with an empty library`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(
            CloudSession(
                username = "ammar",
                encryptionKey = CloudBackupCrypto.encode(TEST_KEY),
                keySalt = CloudBackupCrypto.encode(TEST_SALT),
                syncCode = 5,
                profileImage = "data:image/png;base64,AA",
            ),
        )
        fixture.export.payload = null

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastDocumentPayload()
        assertThat(backup).contains("\"profileImage\":\"data:image/png;base64,AA\"")
        assertThat(backup).contains("\"cloud_profile_image\":\"data:image/png;base64,AA\"")
    }

    @Test
    fun `an explicit avatar clear is uploaded as a blank cloud value`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(
            CloudSession(
                username = "ammar",
                encryptionKey = CloudBackupCrypto.encode(TEST_KEY),
                keySalt = CloudBackupCrypto.encode(TEST_SALT),
                syncCode = 5,
                profileImage = "",
            ),
        )
        fixture.export.payload = null
        fixture.storage.savePendingPayload(
            """{"_profile":{"username":"ammar","profileImage":"data:image/png;base64,AA"}}""",
        )

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastDocumentPayload()
        assertThat(backup).contains("\"profileImage\":\"\"")
        assertThat(backup).contains("\"cloud_profile_image\":\"\"")
    }

    @Test
    fun `a fresh register with an empty library uploads no avatar tombstone`() = runTest {
        val fixture = Fixture()
        fixture.export.payload = null

        val result = fixture.accounts.register("ammar", "Secret123")

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        // A fresh account records no avatar choice: the session must not read as one, or the
        // first upload would carry a blank `_profile.profileImage` tombstone.
        assertThat(fixture.storage.current()!!.profileImage).isNull()
        assertThat(fixture.storage.current()!!.profileImageSet).isFalse()
        // Only the init placeholder travels; the first backup is skipped because there is
        // nothing to upload — not even a blank `_profile.profileImage`.
        val documents = fixture.api.documents.values.filter { it.caption != "CLOUD_INDEX" }
        assertThat(documents).hasSize(1)
        val initPayload = fixture.payloadOf(documents.single())
        assertThat(initPayload).doesNotContain("profileImage")
        assertThat(documents.single().body).doesNotContain("profileImage")
        assertThat(CloudBackupCrypto.isEnvelope(documents.single().body)).isTrue()
    }

    @Test
    fun `a session without an avatar choice omits avatar keys instead of blanking the web`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 5))

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastDocumentPayload()
        assertThat(backup).doesNotContain("\"profileImage\"")
        assertThat(backup).doesNotContain("cloud_profile_image")
    }

    @Test
    fun `a session without an avatar choice carries forward a restored web avatar`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 5))
        fixture.storage.savePendingPayload(
            buildJsonObject {
                put(
                    "_profile",
                    buildJsonObject {
                        put("profileImage", "data:image/png;base64,AA")
                    },
                )
                put("cloud_profile_image", "data:image/png;base64,AA")
            }.toString(),
        )

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastDocumentPayload()
        assertThat(backup).contains("\"profileImage\":\"data:image/png;base64,AA\"")
        assertThat(backup).contains("\"cloud_profile_image\":\"data:image/png;base64,AA\"")
    }

    @Test
    fun `an explicit avatar clear while signed in still uploads the blank tombstone`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 5))
        fixture.export.payload = null
        fixture.storage.updateProfileImage(null)

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val backup = fixture.lastDocumentPayload()
        assertThat(backup).contains("\"profileImage\":\"\"")
        assertThat(backup).contains("\"cloud_profile_image\":\"\"")
    }

    @Test
    fun `a preferences-only payload is refused`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 5))
        fixture.export.payload = """{"theme":"dark","animationsEnabled":"true","personalRatingScale":"10"}"""

        val result = fixture.backups.backupNow()

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.EMPTY_PAYLOAD))
        assertThat(fixture.api.documents).isEmpty()
    }

    @Test
    fun `publishing a share uploads the document with a profile token`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")

        val result = fixture.backups.publishProfileShare(ProfileShareScope.FULL)

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val link = (result as CloudResult.Success).value
        assertThat(link).startsWith("https://shownow.pages.dev/?cloudProfile=ammar&token=")
        val token = link.substringAfter("token=")
        val document = fixture.lastDocumentPayload()
        assertThat(document).contains("\"_shareTokens\"")
        assertThat(document).contains("\"$token\"")
        assertThat(document).contains("\"type\":\"profile\"")
        assertThat(document).contains("\"nolists\":false")
    }

    @Test
    fun `a second share reuses the token already in the document`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")

        val first =
            (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        val second =
            (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value

        assertThat(second).isEqualTo(first)
        val document = fixture.lastDocumentPayload()
        val shares = Json.parseToJsonElement(document)
            .jsonObject.getValue("_shareTokens")
            .jsonObject
        assertThat(shares.keys).containsExactly(first.substringAfter("token="))
    }

    @Test
    fun `each scope gets its own token and the no-lists form is flagged in the document`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")

        val full =
            (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        val noLists =
            (fixture.backups.publishProfileShare(ProfileShareScope.NO_LISTS) as CloudResult.Success).value

        assertThat(noLists).isNotEqualTo(full)
        val document = fixture.lastDocumentPayload()
        assertThat(document).contains("\"nolists\":true")
        assertThat(document).contains("\"${full.substringAfter("token=")}\"")
        assertThat(document).contains("\"${noLists.substringAfter("token=")}\"")
    }

    @Test
    fun `rotation replaces only that scope's token`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val full =
            (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        val noLists =
            (fixture.backups.publishProfileShare(ProfileShareScope.NO_LISTS) as CloudResult.Success).value

        val rotated = (
            fixture.backups.publishProfileShare(ProfileShareScope.FULL, rotate = true)
                as CloudResult.Success
            ).value

        assertThat(rotated).isNotEqualTo(full)
        val document = fixture.lastDocumentPayload()
        assertThat(document).doesNotContain(full.substringAfter("token="))
        assertThat(document).contains(rotated.substringAfter("token="))
        assertThat(document).contains(noLists.substringAfter("token="))
    }

    @Test
    fun `revoking a scope removes its token and leaves the other scope live`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val full =
            (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        fixture.backups.publishProfileShare(ProfileShareScope.NO_LISTS)

        assertThat(fixture.backups.revokeProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Success(Unit))
        // Revoking again is a no-op success, not an error the user must make sense of.
        assertThat(fixture.backups.revokeProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Success(Unit))

        val document = fixture.lastDocumentPayload()
        assertThat(document).doesNotContain(full.substringAfter("token="))
        val status = (fixture.backups.profileShareStatus() as CloudResult.Success).value
        assertThat(status.map { it.scope }).containsExactly(ProfileShareScope.NO_LISTS)
    }

    @Test
    fun `status reports the scopes that have a live link`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")

        assertThat((fixture.backups.profileShareStatus() as CloudResult.Success).value).isEmpty()

        fixture.backups.publishProfileShare(ProfileShareScope.NO_LISTS)

        val status = (fixture.backups.profileShareStatus() as CloudResult.Success).value
        assertThat(status.map { it.scope }).containsExactly(ProfileShareScope.NO_LISTS)
        assertThat(status.single().createdAtMillis).isGreaterThan(0L)
    }

    @Test
    fun `a published token fetches the public document for its scope`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val full =
            (fixture.backups.publishProfileShare(ProfileShareScope.FULL) as CloudResult.Success).value
        val noLists =
            (fixture.backups.publishProfileShare(ProfileShareScope.NO_LISTS) as CloudResult.Success).value

        val fullDoc = fixture.backups.fetchPublicDocument("ammar", full.substringAfter("token="))
        val noListsDoc = fixture.backups.fetchPublicDocument("ammar", noLists.substringAfter("token="))

        assertThat((fullDoc as CloudResult.Success).value.noLists).isFalse()
        assertThat((noListsDoc as CloudResult.Success).value.noLists).isTrue()
    }

    @Test
    fun `an unknown token and an unknown user are refused`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        fixture.backups.publishProfileShare(ProfileShareScope.FULL)

        assertThat(fixture.backups.fetchPublicDocument("ammar", "no-such-token"))
            .isEqualTo(
                CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "الرابط غير صالح أو أُلغي"),
            )
        assertThat(fixture.backups.fetchPublicDocument("ghost", "whatever"))
            .isInstanceOf(CloudResult.Failure::class.java)
    }

    @Test
    fun `publishing without a session uploads nothing`() = runTest {
        val fixture = Fixture()

        assertThat(fixture.backups.publishProfileShare(ProfileShareScope.FULL))
            .isEqualTo(CloudResult.Failure(CloudFailure.NOT_AUTHENTICATED))
        assertThat(fixture.api.documents).isEmpty()
    }

    @Test
    fun `restore applies the payload and keeps the document for the next upload`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 1))
        fixture.api.documents[1] = FakeTelegramApi.Stored(1, "backup_1.json", "حساب", RESTORED_PAYLOAD)

        val result = fixture.backups.restore()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val receipt = (result as CloudResult.Success).value
        assertThat(receipt.items).isEqualTo(2)
        assertThat(fixture.import.imported).containsExactly(RESTORED_PAYLOAD)
        assertThat(fixture.storage.pendingPayload()).contains("unlocked_badges")
        assertThat(fixture.storage.pendingPayload()).contains("\"customTabs\"")
    }

    @Test
    fun `a failed index rotation deletes the new document and keeps the old code`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val before = fixture.storage.current()!!
        val documentsBefore = fixture.api.documents.keys.toSet()

        fixture.api.failPin = true
        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Failure::class.java)
        assertThat(fixture.storage.current()!!.syncCode).isEqualTo(before.syncCode)
        // Every document the failed attempt created is gone: the upload, and the index it could not pin.
        val leftovers = fixture.api.documents.keys - documentsBefore
        assertThat(leftovers).isEmpty()
    }

    @Test
    fun `an unreadable pinned index refuses the backup instead of stealing other codes`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        // A second account lives in the same channel. A fallback to an empty index would rewrite
        // the pinned document with only "ammar" and delete the message carrying this code.
        val otherStorage = FakeSessionStorage()
        val otherBackups = CloudBackupRepositoryImpl(
            sessions = otherStorage,
            gateway = fixture.gateway,
            index = fixture.index,
            documents = fixture.documents,
            exportRepository = FakeWebExport(PAYLOAD),
            importRepository = FakeWebImport(),
            settings = fixture.settings,
        )
        val registered = CloudAccountRepositoryImpl(
            sessions = otherStorage,
            gateway = fixture.gateway,
            index = fixture.index,
            documents = fixture.documents,
            backups = otherBackups,
        ).register("other", "Secret123")
        assertThat(registered).isInstanceOf(CloudResult.Success::class.java)

        val documentsBefore = fixture.api.documents.keys.toSet()
        val indexBefore = fixture.api.indexDocument()?.body
        val pinBefore = fixture.api.pinnedMessageId
        assertThat(indexBefore).contains("\"${CloudAccountKey.of("other")}\"")

        fixture.api.failFileLookup = true
        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Failure::class.java)
        assertThat((result as CloudResult.Failure).reason).isEqualTo(CloudFailure.NOT_FOUND)
        // The upload was rolled back: no orphan document, no rewritten index, no new pin.
        assertThat(fixture.api.documents.keys).containsExactlyElementsIn(documentsBefore)
        assertThat(fixture.api.indexDocument()?.body).isEqualTo(indexBefore)
        assertThat(fixture.api.indexDocument()?.body).contains("\"${CloudAccountKey.of("other")}\"")
        assertThat(fixture.api.pinnedMessageId).isEqualTo(pinBefore)
    }

    @Test
    fun `a concurrent index rotation is merged, not overwritten`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val oldSyncCode = fixture.storage.current()!!.syncCode

        // A second device rotates the index between our read and our pin-check: its index
        // (message 900_001) carries another username and a different ammar sync code (900_002).
        fixture.api.onIndexUpload = {
            fixture.api.onIndexUpload = null
            val concurrentBody = WebIndexCodec.encode(
                mapOf(
                    CloudAccountKey.of("ammar") to listOf(900_002L, oldSyncCode),
                    CloudAccountKey.of("other") to listOf(900_003L),
                ),
            )
            fixture.api.documents[900_001L] = FakeTelegramApi.Stored(
                900_001L,
                "index.json",
                "CLOUD_INDEX",
                concurrentBody,
            )
            fixture.api.files["file-900001"] = concurrentBody
            fixture.api.documents[900_002L] = FakeTelegramApi.Stored(
                900_002L,
                "backup_900002.json",
                "concurrent",
                "{}",
            )
            fixture.api.pinnedMessageId = 900_001L
        }

        val result = fixture.backups.backupNow()

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val receipt = (result as CloudResult.Success).value
        // The one-shot hook disarmed itself, so the retry's index write was not interfered with.
        assertThat(fixture.api.onIndexUpload).isNull()
        val pinnedId = fixture.api.pinnedMessageId
        assertThat(pinnedId).isNotNull()
        val entries = WebIndexCodec.decode(fixture.api.documents.getValue(pinnedId!!).body)
        // Same-username merge: our new id is prepended and the concurrent device's id is kept
        // within HISTORY; the other username's entry is carried over, not overwritten.
        assertThat(entries.getValue(CloudAccountKey.of("ammar")))
            .containsExactly(receipt.messageId, 900_002L)
            .inOrder()
        assertThat(entries.getValue(CloudAccountKey.of("other"))).containsExactly(900_003L)
        assertThat(fixture.storage.current()!!.syncCode).isEqualTo(receipt.messageId)
        assertThat(receipt.messageId).isNotEqualTo(oldSyncCode)
    }

    @Test
    fun `persistent index contention fails explicitly and keeps the old sync code`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val oldSyncCode = fixture.storage.current()!!.syncCode
        val documentsBefore = fixture.api.documents.keys.toSet()
        var contention = 0
        // Every index upload is answered by a fresh concurrent rotation (ids spaced far above
        // anything allocateId can reach between attempts, so a hook seed never overwrites the
        // index document it is meant to shadow).
        fixture.api.onIndexUpload = {
            contention += 1
            val indexId = 910_000L + contention * 10_000L
            val concurrentCode = 980_000L + contention * 10_000L
            val body = WebIndexCodec.encode(
                mapOf(
                    CloudAccountKey.of("ammar") to listOf(concurrentCode),
                    CloudAccountKey.of("other") to listOf(concurrentCode + 1L),
                ),
            )
            fixture.api.documents[indexId] = FakeTelegramApi.Stored(
                indexId,
                "index.json",
                "CLOUD_INDEX",
                body,
            )
            fixture.api.files["file-$indexId"] = body
            fixture.api.documents[concurrentCode] = FakeTelegramApi.Stored(
                concurrentCode,
                "backup_$concurrentCode.json",
                "concurrent",
                "{}",
            )
            fixture.api.pinnedMessageId = indexId
        }

        val result = fixture.backups.backupNow()
        fixture.api.onIndexUpload = null

        assertThat(result).isInstanceOf(CloudResult.Failure::class.java)
        val failure = result as CloudResult.Failure
        assertThat(failure.reason).isEqualTo(CloudFailure.SERVER)
        assertThat(failure.message).isEqualTo(INDEX_CHANGED_MESSAGE)
        assertThat(contention).isEqualTo(3)
        assertThat(fixture.storage.current()!!.syncCode).isEqualTo(oldSyncCode)
        // The uploaded backup document was deleted, as was each refused index upload: the only
        // new documents are the concurrent device's own seeds.
        val newIds = fixture.api.documents.keys - documentsBefore
        assertThat(newIds).isNotEmpty()
        assertThat(newIds.all { it >= 910_000L }).isTrue()
        // Ours was never pinned over the concurrent rotation: the last concurrent index stands.
        val pinnedId = fixture.api.pinnedMessageId
        assertThat(pinnedId)
            .isEqualTo(910_000L + 3 * 10_000L)
        val entries = WebIndexCodec.decode(fixture.api.documents.getValue(pinnedId!!).body)
        assertThat(entries.getValue(CloudAccountKey.of("ammar")))
            .containsExactly(980_000L + 3 * 10_000L)
        assertThat(entries.getValue(CloudAccountKey.of("other"))).isNotEmpty()
    }

    @Test
    fun `restore in flight makes a backup refuse instead of overwriting`() = runTest {
        val fixture = Fixture()
        fixture.storage.save(testCloudSession(syncCode = 1))
        fixture.api.documents[1] = FakeTelegramApi.Stored(1, "backup_1.json", "حساب", RESTORED_PAYLOAD)
        val gate = CompletableDeferred<Unit>()
        fixture.import.gate = gate

        val restore = launch { fixture.backups.restore() }
        runCurrent()
        val result = fixture.backups.backupNow()

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.RESTORE_IN_PROGRESS))
        gate.complete(Unit)
        restore.join()
        assertThat(fixture.restoreCompleted).isTrue()
    }

    @Test
    fun `a rate limit is retried after the stated delay`() = runTest {
        val fixture = Fixture()
        fixture.api.rateLimitOnce = 1

        val result = fixture.accounts.register("ammar", "Secret123")

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        assertThat(fixture.api.calls.count { it.startsWith("sendDocument") }).isAtLeast(2)
        assertThat(fixture.storage.current()).isNotNull()
    }

    @Test
    fun `login rejects a wrong password and accepts the right one`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val session = fixture.storage.current()!!
        fixture.accounts.logout()
        assertThat(fixture.storage.current()).isNull()

        val wrong = fixture.accounts.login("ammar", "Wrong123")
        assertThat(wrong).isEqualTo(
            CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "كلمة المرور غير صحيحة"),
        )

        val right = fixture.accounts.login("ammar", "Secret123")
        assertThat(right).isInstanceOf(CloudResult.Success::class.java)
        // The backup document carries a blank avatar slot for an account with no picture. Login
        // must not promote that default to an explicit clear: a fresh account has no avatar choice
        // and uploads no tombstone.
        val signedIn = fixture.storage.current()!!
        assertThat(signedIn).isEqualTo(session)
        assertThat(signedIn.profileImage).isNull()
        assertThat(signedIn.profileImageSet).isFalse()
    }

    @Test
    fun `login recovers from a stale sync code through the index`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val current = fixture.storage.current()!!

        val result = fixture.accounts.login("ammar", "Secret123", syncCode = 999_999L)

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        assertThat((result as CloudResult.Success).value.syncCode).isEqualTo(current.syncCode)
    }

    @Test
    fun `login refuses a document that names another account`() = runTest {
        val fixture = Fixture()
        // BUG-01: the sync code is a client-chosen message id, so a valid password plus someone
        // else's code must not become a session for the typed name.
        val sara = (fixture.accounts.register("sara", "Secret123") as CloudResult.Success).value
        fixture.accounts.logout()

        val result = fixture.accounts.login("ammar", "Secret123", syncCode = sara.syncCode)

        assertThat((result as CloudResult.Failure).reason)
            .isEqualTo(CloudFailure.INVALID_CREDENTIALS)
        // The envelope AAD binds ciphertext to the typed username: another account's document
        // cannot be opened as this user even with the same password.
        assertThat(fixture.storage.current()).isNull()
    }

    @Test
    fun `a legacy document hash is upgraded on the first sign-in`() = runTest {
        val fixture = Fixture()
        val legacy = WebPasswordHasher.hash("Secret123")
        fixture.api.documents[1] = FakeTelegramApi.Stored(
            1,
            "backup_1.json",
            "حساب",
            """{"_profile":{"username":"ammar","passwordHash":"$legacy"}}""",
        )

        val result = fixture.accounts.login("ammar", "Secret123", syncCode = 1)

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val session = fixture.storage.current()!!
        assertThat(CloudBackupCrypto.decodeKey(session.encryptionKey)).isNotNull()
        // The migration is written back as an encrypted envelope; no plaintext digest remains.
        val uploadedRaw = fixture.api.documents.values.last { it.caption != "CLOUD_INDEX" }.body
        assertThat(CloudBackupCrypto.isEnvelope(uploadedRaw)).isTrue()
        assertThat(uploadedRaw).doesNotContain(legacy)
        assertThat(fixture.lastDocumentPayload()).doesNotContain("passwordHash")
    }

    @Test
    fun `a failed restore never lets the hash upgrade overwrite the account document`() = runTest {
        val fixture = Fixture()
        val legacy = WebPasswordHasher.hash("Secret123")
        fixture.api.documents[1] = FakeTelegramApi.Stored(
            1,
            "backup_1.json",
            "حساب",
            """{"_profile":{"username":"ammar","passwordHash":"$legacy"}}""",
        )
        // The document exists and is readable by the channel, but this build cannot apply it. The
        // upload that writes the re-hashed profile would then carry this device's data instead of
        // the account's — the one path where signing in could destroy the user's library.
        fixture.import.failing = true
        val documentsBefore = fixture.api.documents.keys.toSet()

        val result = fixture.accounts.login("ammar", "Secret123", syncCode = 1)

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        // The session holds a real derived key; the encrypted migration lands on the next backup.
        assertThat(CloudBackupCrypto.decodeKey(fixture.storage.current()!!.encryptionKey)).isNotNull()
        assertThat(fixture.api.documents.keys).containsExactlyElementsIn(documentsBefore)
    }

    @Test
    fun `legacy plaintext index and document are purged after encrypted migration`() = runTest {
        val fixture = Fixture()
        val legacy = WebPasswordHasher.hash("Secret123")
        val legacyBody = """{"_profile":{"username":"ammar","passwordHash":"$legacy"},"theme":"dark"}"""
        fixture.api.documents[1] = FakeTelegramApi.Stored(1, "backup_1.json", "حساب", legacyBody)
        val indexBody = WebIndexCodec.encode(mapOf("ammar" to listOf(1L)))
        fixture.api.documents[2] = FakeTelegramApi.Stored(2, "index.json", "CLOUD_INDEX", indexBody)
        fixture.api.files["file-2"] = indexBody
        fixture.api.pinnedMessageId = 2L

        val result = fixture.accounts.login("ammar", "Secret123")

        assertThat(result).isInstanceOf(CloudResult.Success::class.java)
        val newCode = (result as CloudResult.Success).value.syncCode
        assertThat(newCode).isNotEqualTo(1L)
        assertThat(fixture.api.documents).doesNotContainKey(1L)
        val entries = WebIndexCodec.decode(fixture.api.indexDocument()?.body)
        assertThat(entries).containsKey(CloudAccountKey.of("ammar"))
        assertThat(entries).doesNotContainKey("ammar")
        val uploaded = fixture.api.documents.getValue(newCode).body
        assertThat(CloudBackupCrypto.isEnvelope(uploaded)).isTrue()
        assertThat(uploaded).doesNotContain(legacy)
        assertThat(uploaded).doesNotContain("passwordHash")
    }

    @Test
    fun `login requires a username`() = runTest {
        val fixture = Fixture()

        val result = fixture.accounts.login("   ", "Secret123", syncCode = 1)

        assertThat(result).isEqualTo(
            CloudResult.Failure(CloudFailure.INVALID_CREDENTIALS, "اسم المستخدم مطلوب"),
        )
    }

    @Test
    fun `a taken username is refused before any document is uploaded`() = runTest {
        val fixture = Fixture()
        fixture.accounts.register("ammar", "Secret123")
        val uploadsBefore = fixture.api.calls.count { it.startsWith("sendDocument") }

        val result = fixture.accounts.register("ammar", "Another1")

        assertThat(result).isEqualTo(CloudResult.Failure(CloudFailure.USERNAME_TAKEN))
        assertThat(fixture.api.calls.count { it.startsWith("sendDocument") }).isEqualTo(uploadsBefore)
    }

    private class Fixture(
        val api: FakeTelegramApi = FakeTelegramApi(),
        val storage: FakeSessionStorage = FakeSessionStorage(),
        val export: FakeWebExport = FakeWebExport(PAYLOAD),
        val import: FakeWebImport = FakeWebImport(),
        val settings: SyncSettingsSource = FakeSyncSettings(),
    ) {
        val gateway = TelegramGateway(api, api)
        val index = CloudIndex(gateway)
        val documents = CloudDocuments(gateway)
        val backups = CloudBackupRepositoryImpl(
            sessions = storage,
            gateway = gateway,
            index = index,
            documents = documents,
            exportRepository = export,
            importRepository = import,
            settings = settings,
        )
        val accounts = CloudAccountRepositoryImpl(
            sessions = storage,
            gateway = gateway,
            index = index,
            documents = documents,
            backups = backups,
        )

        val restoreCompleted: Boolean get() = import.imported.isNotEmpty()

        /** Decrypts a stored document with the current session key; legacy plaintext returns as-is. */
        suspend fun payloadOf(stored: FakeTelegramApi.Stored): String {
            val session = storage.current()
            val key = session?.let { CloudBackupCrypto.decodeKey(it.encryptionKey) }
            return if (session != null && key != null) {
                CloudBackupCrypto.open(stored.body, key, session.username) ?: stored.body
            } else {
                stored.body
            }
        }

        suspend fun lastDocumentPayload(): String =
            payloadOf(api.documents.values.last { it.caption != "CLOUD_INDEX" })
    }

    private class FakeSyncSettings : SyncSettingsSource {
        override suspend fun snapshot(): SyncSettings = SyncSettings(
            theme = "dark",
            titleLanguage = "ar",
            posterLanguage = "en",
        )
    }

    private companion object {
        val PAYLOAD: String = buildJsonObject {
            put(
                "customTabs",
                """[{"id":"l1","type":"list","tabName":"قائمتي","viewType":"cards","createdAt":1}]""",
            )
            put("customTabItems_l1", """["movie:603"]""")
            put("personalRating_l1_movie:603", """{"rating":9,"reviewed":false,"liked":true}""")
            put("theme", "dark")
            put("animationsEnabled", "true")
            put("personalRatingScale", "10")
            put("titleLanguage", "ar")
            put("notification_history", "[]")
        }.toString()

        val RESTORED_PAYLOAD: String = buildJsonObject {
            put("customTabs", "[]")
            put("theme", "light")
            put("unlocked_badges", """["first_list"]""")
            put("_profile", buildJsonObject { put("username", "ammar") })
            put("personalRatingScale", "10")
            put("animationsEnabled", "true")
        }.toString()
    }
}
