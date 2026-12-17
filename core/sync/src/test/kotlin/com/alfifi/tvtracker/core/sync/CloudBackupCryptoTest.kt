package com.alfifi.tvtracker.core.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import java.time.Instant

/** Security properties of the v2 backup envelope: confidentiality, AAD binding, tamper refusal. */
class CloudBackupCryptoTest {

    private val salt = CloudBackupCrypto.newSalt()
    private val key = CloudBackupCrypto.deriveKey("Secret123", salt, ITERATIONS)
    private val now = Instant.parse("2030-01-01T00:00:00Z")

    @Test
    fun `seal hides the plaintext and open round-trips only with the right key and account`() {
        val payload = """{"theme":"dark","privateNote":"UNIQUE_MARKER"}"""

        val envelope = CloudBackupCrypto.seal(payload, key, "ammar", salt, ITERATIONS, emptyList())

        assertThat(CloudBackupCrypto.isEnvelope(envelope)).isTrue()
        assertThat(envelope).doesNotContain("UNIQUE_MARKER")
        assertThat(envelope).doesNotContain("ammar")
        assertThat(CloudBackupCrypto.open(envelope, key, "ammar")).isEqualTo(payload)
        assertThat(CloudBackupCrypto.open(envelope, key, "sara")).isNull()
        val otherKey = CloudBackupCrypto.deriveKey("Wrong123", salt, ITERATIONS)
        assertThat(CloudBackupCrypto.open(envelope, otherKey, "ammar")).isNull()
    }

    @Test
    fun `tampered ciphertext is rejected by AEAD`() {
        val envelope = CloudBackupCrypto.seal("""{"theme":"dark"}""", key, "ammar", salt, ITERATIONS, emptyList())
        val root = Json.parseToJsonElement(envelope).jsonObject
        val ciphertext = (root.getValue("ciphertext") as JsonPrimitive).content
        val flipped = (if (ciphertext.first() == 'A') 'B' else 'A') + ciphertext.drop(1)
        val tampered = JsonObject(root.toMutableMap() + ("ciphertext" to JsonPrimitive(flipped))).toString()

        assertThat(CloudBackupCrypto.open(tampered, key, "ammar")).isNull()
    }

    @Test
    fun `a public share snapshot opens with its token only and dies at expiry`() {
        val token = "share-token-1234"
        val payload = buildJsonObject {
            put("_profile", buildJsonObject { put("username", "ammar") })
            put("theme", "dark")
            put(
                "_shareTokens",
                buildJsonObject {
                    put(
                        token,
                        buildJsonObject {
                            put("type", "profile")
                            put("nolists", true)
                            put("createdAt", "2029-01-01T00:00:00Z")
                            put("expiresAt", "2031-01-01T00:00:00Z")
                        },
                    )
                },
            )
        }.toString()
        val grants = CloudShareTokens.liveGrants(payload, now = now)
        val envelope = CloudBackupCrypto.seal(payload, key, "ammar", salt, ITERATIONS, grants)

        val opened = CloudBackupCrypto.openShare(envelope, token, now = now)
        assertThat(opened).isNotNull()
        assertThat(opened!!.noLists).isTrue()
        assertThat(opened.text).contains("\"username\":\"ammar\"")
        assertThat(opened.text).doesNotContain("_shareTokens")
        assertThat(opened.text).doesNotContain(token)
        assertThat(envelope).doesNotContain(token)
        assertThat(CloudBackupCrypto.openShare(envelope, "wrong-token", now = now)).isNull()
        assertThat(
            CloudBackupCrypto.openShare(envelope, token, now = Instant.parse("2031-01-02T00:00:00Z")),
        ).isNull()
    }

    @Test
    fun `account keys hide the username and are stable`() {
        val ammar = CloudAccountKey.of("ammar")
        assertThat(ammar).isEqualTo(CloudAccountKey.of(" ammar "))
        assertThat(ammar).isNotEqualTo("ammar")
        assertThat(ammar).hasLength(64)
        assertThat(ammar).isNotEqualTo(CloudAccountKey.of("sara"))
    }

    private companion object {
        const val ITERATIONS = 1_000
    }
}
