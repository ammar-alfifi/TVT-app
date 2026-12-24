@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

package com.alfifi.tvtracker.core.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.time.Instant

/** Security properties of the v3 backup envelope and separate public share snapshot format. */
class CloudBackupCryptoTest {

    private val salt = CloudBackupCrypto.newSalt()
    private val key = CloudBackupCrypto.deriveKey(TEST_PASSWORD, salt, ITERATIONS)
    private val backupId = CloudBackupCrypto.newBackupId()
    private val now = Instant.parse("2030-01-01T00:00:00Z")

    @Test
    fun `seal hides the plaintext and open round-trips only with the right key and backup id`() {
        val payload = """{"theme":"dark","privateNote":"UNIQUE_MARKER"}"""

        val envelope = CloudBackupCrypto.seal(payload, key, backupId, salt, ITERATIONS)

        assertThat(CloudBackupCrypto.isEnvelope(envelope)).isTrue()
        assertThat(envelope).doesNotContain("UNIQUE_MARKER")
        assertThat(envelope).doesNotContain("ammar")
        assertThat(CloudBackupCrypto.open(envelope, key)).isEqualTo(payload)
        val parsed = CloudBackupCrypto.parse(envelope)
        assertThat(parsed?.backupId).isEqualTo(backupId)
        assertThat(parsed?.iterations).isEqualTo(ITERATIONS)
        val otherKey = CloudBackupCrypto.deriveKey("Wrong123", salt, ITERATIONS)
        assertThat(CloudBackupCrypto.open(parsed!!, otherKey)).isNull()
        // Moving the envelope to another backupId fails through AAD.
        val moved = parsed.copy(backupId = "other-id")
        assertThat(CloudBackupCrypto.open(moved, key)).isNull()
    }

    @Test
    fun `tampered ciphertext is rejected by AEAD`() {
        val envelope = CloudBackupCrypto.seal("""{"theme":"dark"}""", key, backupId, salt, ITERATIONS)
        val root = Json.parseToJsonElement(envelope).jsonObject
        val ciphertext = (root.getValue("ciphertext") as JsonPrimitive).content
        val flipped = (if (ciphertext.first() == 'A') 'B' else 'A') + ciphertext.drop(1)
        val tampered = JsonObject(root.toMutableMap() + ("ciphertext" to JsonPrimitive(flipped))).toString()

        assertThat(CloudBackupCrypto.open(tampered, key)).isNull()
    }

    @Test
    fun `malformed or wrong-version envelopes parse as null`() {
        val valid = Json.parseToJsonElement(
            CloudBackupCrypto.seal("{}", key, backupId, salt, ITERATIONS),
        ).jsonObject
        assertThat(CloudBackupCrypto.parse("not-json")).isNull()
        assertThat(CloudBackupCrypto.parse("{}")).isNull()
        assertThat(CloudBackupCrypto.parse(JsonObject(valid + ("format" to JsonPrimitive("tvt-backup-v2"))).toString()))
            .isNull()
        assertThat(CloudBackupCrypto.parse(JsonObject(valid + ("kdf" to JsonPrimitive("scrypt"))).toString()))
            .isNull()
        assertThat(CloudBackupCrypto.parse(JsonObject(valid + ("iterations" to JsonPrimitive("0"))).toString()))
            .isNull()
        assertThat(CloudBackupCrypto.parse(JsonObject(valid + ("salt" to JsonPrimitive("not-base64!!"))).toString()))
            .isNull()
        assertThat(CloudBackupCrypto.parse(JsonObject(valid - "backupId").toString())).isNull()
        assertThat(CloudBackupCrypto.encode(TEST_KEY)).isNotEqualTo(CloudBackupCrypto.encode(TEST_SALT))
        assertThat(CloudBackupCrypto.decodeKey("short")).isNull()
        assertThat(CloudBackupCrypto.decode("!!not-base64")).isNull()
        assertThat(CloudBackupCrypto.deriveKey("x", salt, 0).size).isEqualTo(CloudBackupCrypto.KEY_BYTES)
    }

    @Test
    fun `a public share snapshot opens with its token only and dies at expiry`() {
        val token = "share-token-1234"
        val expired = CloudBackupCrypto.sealShare(
            CloudBackupCrypto.ShareSnapshot(
                text = """{"theme":"dark"}""",
                noLists = true,
                expiresAt = "2031-01-01T00:00:00Z",
            ),
            token,
        )
        val opened = CloudBackupCrypto.openShare(expired, token, now = now)
        assertThat(opened).isNotNull()
        assertThat(opened!!.noLists).isTrue()
        assertThat(opened.text).contains("dark")
        assertThat(expired).doesNotContain(token)
        assertThat(CloudBackupCrypto.openShare(expired, "wrong-token", now = now)).isNull()
        assertThat(CloudBackupCrypto.openShare(expired, token, now = Instant.parse("2031-01-02T00:00:00Z")))
            .isNull()
        val list = CloudBackupCrypto.sealShare(
            CloudBackupCrypto.ShareSnapshot(
                text = "{}",
                noLists = false,
                listName = "My list",
                listId = "l1",
                expiresAt = "2031-01-01T00:00:00Z",
            ),
            token,
        )
        val openedList = CloudBackupCrypto.openShare(list, token, now = now)!!
        assertThat(openedList.listName).isEqualTo("My list")
        assertThat(openedList.listId).isEqualTo("l1")
        assertThat(CloudBackupCrypto.openShare("{}", token, now = now)).isNull()
        val bad = Json.parseToJsonElement(expired).jsonObject
            .let { root ->
                val c = root.getValue("ciphertext").jsonPrimitive.content
                JsonObject(root + ("ciphertext" to JsonPrimitive((if (c.first() == 'A') "B" else "A") + c.drop(1)))).toString()
            }
        assertThat(CloudBackupCrypto.openShare(bad, token, now = now)).isNull()
    }

    private companion object {
        const val ITERATIONS = 1_000
    }
}
