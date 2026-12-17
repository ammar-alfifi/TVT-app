package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test
import java.time.Instant

class CloudShareTokensTest {

    private val mintedAt: Instant = Instant.parse("2026-01-01T00:00:00Z")

    /** mintedAt plus the 90-day TTL: 2026-01-01 + 90 days. */
    private val expiresAt: Instant = Instant.parse("2026-04-01T00:00:00Z")

    /** A token written before scopes or expiry existed: no `nolists`, no `expiresAt`. */
    private val legacy = buildJsonObject {
        put(
            "legacy-token",
            buildJsonObject {
                put("type", "profile")
                put("createdAt", "2026-01-01T00:00:00Z")
            },
        )
    }

    @Test
    fun `a legacy token belongs to the full scope but is expired so publishing mints fresh`() {
        val (token, shares) = CloudShareTokens.withToken(
            legacy,
            ProfileShareScope.FULL,
            rotate = false,
            now = mintedAt,
        )

        assertThat(token).isNotEqualTo("legacy-token")
        assertThat(shares.keys).containsExactly(token)
        val stored = shares.getValue(token) as JsonObject
        assertThat((stored.getValue("createdAt") as JsonPrimitive).content)
            .isEqualTo(mintedAt.toString())
        assertThat((stored.getValue("expiresAt") as JsonPrimitive).content)
            .isEqualTo(expiresAt.toString())
    }

    @Test
    fun `the no-lists scope mints its own token and keeps the legacy entry in the map`() {
        val (token, shares) = CloudShareTokens.withToken(
            legacy,
            ProfileShareScope.NO_LISTS,
            rotate = false,
            now = mintedAt,
        )

        assertThat(token).isNotEqualTo("legacy-token")
        assertThat(shares.keys).containsExactly("legacy-token", token)
    }

    @Test
    fun `rotating the full scope retires the legacy token only`() {
        val (token, shares) = CloudShareTokens.withToken(
            legacy,
            ProfileShareScope.FULL,
            rotate = true,
            now = mintedAt,
        )

        assertThat(token).isNotEqualTo("legacy-token")
        assertThat(shares.keys).containsExactly(token)
        val stored = shares.getValue(token) as JsonObject
        assertThat((stored.getValue("type") as JsonPrimitive).content).isEqualTo("profile")
        assertThat((stored.getValue("nolists") as JsonPrimitive).content).isEqualTo("false")
        assertThat(stored.getValue("createdAt")).isNotNull()
        assertThat((stored.getValue("expiresAt") as JsonPrimitive).content)
            .isEqualTo(expiresAt.toString())
    }

    @Test
    fun `revoking the full scope removes a legacy token, revoking no-lists leaves it`() {
        assertThat(CloudShareTokens.withoutScope(legacy, ProfileShareScope.FULL)).isEmpty()
        assertThat(CloudShareTokens.withoutScope(legacy, ProfileShareScope.NO_LISTS)).isEqualTo(legacy)
    }

    @Test
    fun `status excludes a legacy token without expiresAt`() {
        assertThat(CloudShareTokens.infos(legacy, now = mintedAt)).isEmpty()
    }

    @Test
    fun `a fresh token is accepted just before its expiry for both scopes`() {
        val (fullToken, fullShares) = CloudShareTokens.withToken(
            JsonObject(emptyMap()),
            ProfileShareScope.FULL,
            rotate = false,
            now = mintedAt,
        )
        val (noListsToken, bothShares) = CloudShareTokens.withToken(
            fullShares,
            ProfileShareScope.NO_LISTS,
            rotate = false,
            now = mintedAt,
        )
        val justBefore = expiresAt.minusSeconds(1)

        assertThat(CloudShareTokens.noListsOf(bothShares, fullToken, now = justBefore))
            .isFalse()
        assertThat(CloudShareTokens.noListsOf(bothShares, noListsToken, now = justBefore))
            .isTrue()
        assertThat(CloudShareTokens.noListsOf(bothShares, fullToken, now = mintedAt)).isFalse()
    }

    @Test
    fun `a token at or past its expiry is rejected`() {
        val (token, shares) = CloudShareTokens.withToken(
            JsonObject(emptyMap()),
            ProfileShareScope.FULL,
            rotate = false,
            now = mintedAt,
        )

        assertThat(CloudShareTokens.noListsOf(shares, token, now = expiresAt)).isNull()
        assertThat(
            CloudShareTokens.noListsOf(shares, token, now = expiresAt.plusSeconds(1)),
        ).isNull()
    }

    @Test
    fun `a token with no expiresAt or an unparsable expiresAt is rejected`() {
        assertThat(CloudShareTokens.noListsOf(legacy, "legacy-token", now = mintedAt)).isNull()

        val unparsable = buildJsonObject {
            put(
                "bad-token",
                buildJsonObject {
                    put("type", "profile")
                    put("nolists", false)
                    put("createdAt", "2026-01-01T00:00:00Z")
                    put("expiresAt", "not-an-instant")
                },
            )
        }
        assertThat(CloudShareTokens.noListsOf(unparsable, "bad-token", now = mintedAt)).isNull()
        assertThat(CloudShareTokens.infos(unparsable, now = mintedAt)).isEmpty()
    }

    @Test
    fun `an expired token is not reused and its entry is replaced`() {
        val (oldToken, minted) = CloudShareTokens.withToken(
            JsonObject(emptyMap()),
            ProfileShareScope.FULL,
            rotate = false,
            now = mintedAt,
        )
        val later = expiresAt.plusSeconds(1)
        val (newToken, shares) = CloudShareTokens.withToken(
            minted,
            ProfileShareScope.FULL,
            rotate = false,
            now = later,
        )

        assertThat(newToken).isNotEqualTo(oldToken)
        assertThat(shares.keys).containsExactly(newToken)
        val stored = shares.getValue(newToken) as JsonObject
        assertThat((stored.getValue("createdAt") as JsonPrimitive).content)
            .isEqualTo(later.toString())
        assertThat(
            Instant.parse((stored.getValue("expiresAt") as JsonPrimitive).content),
        ).isGreaterThan(later)
        assertThat(CloudShareTokens.noListsOf(shares, newToken, now = later)).isFalse()
        assertThat(CloudShareTokens.noListsOf(shares, oldToken, now = later)).isNull()
    }

    @Test
    fun `a live token is reused as-is when not rotating`() {
        val (token, minted) = CloudShareTokens.withToken(
            JsonObject(emptyMap()),
            ProfileShareScope.NO_LISTS,
            rotate = false,
            now = mintedAt,
        )
        val (again, shares) = CloudShareTokens.withToken(
            minted,
            ProfileShareScope.NO_LISTS,
            rotate = false,
            now = expiresAt.minusSeconds(1),
        )

        assertThat(again).isEqualTo(token)
        assertThat(shares).isEqualTo(minted)
    }

    @Test
    fun `rotating past expiry yields a live token and preserves the other scope`() {
        val (fullToken, fullShares) = CloudShareTokens.withToken(
            JsonObject(emptyMap()),
            ProfileShareScope.FULL,
            rotate = false,
            now = mintedAt,
        )
        val (noListsToken, bothShares) = CloudShareTokens.withToken(
            fullShares,
            ProfileShareScope.NO_LISTS,
            rotate = false,
            now = mintedAt,
        )
        val later = expiresAt.plusSeconds(1)
        val (newFullToken, shares) = CloudShareTokens.withToken(
            bothShares,
            ProfileShareScope.FULL,
            rotate = true,
            now = later,
        )

        assertThat(newFullToken).isNotEqualTo(fullToken)
        assertThat(shares.keys).containsExactly(newFullToken, noListsToken)
        assertThat(CloudShareTokens.noListsOf(shares, newFullToken, now = later)).isFalse()
        assertThat(CloudShareTokens.noListsOf(shares, fullToken, now = later)).isNull()
        // The other scope's entry is untouched here; it dies at fetch, not at rotation.
        assertThat(CloudShareTokens.noListsOf(shares, noListsToken, now = later)).isNull()
    }

    @Test
    fun `infos includes fresh tokens and excludes expired ones`() {
        val (_, fullShares) = CloudShareTokens.withToken(
            JsonObject(emptyMap()),
            ProfileShareScope.FULL,
            rotate = false,
            now = mintedAt,
        )
        val (_, bothShares) = CloudShareTokens.withToken(
            fullShares,
            ProfileShareScope.NO_LISTS,
            rotate = false,
            now = mintedAt,
        )

        val fresh = CloudShareTokens.infos(bothShares, now = expiresAt.minusSeconds(1))
        assertThat(fresh.map { it.scope })
            .containsExactlyElementsIn(listOf(ProfileShareScope.FULL, ProfileShareScope.NO_LISTS))
        assertThat(fresh.single { it.scope == ProfileShareScope.FULL }.createdAtMillis)
            .isEqualTo(mintedAt.toEpochMilli())
        assertThat(fresh.single { it.scope == ProfileShareScope.FULL }.expiresAtMillis)
            .isEqualTo(expiresAt.toEpochMilli())
        assertThat(CloudShareTokens.infos(bothShares, now = expiresAt.plusSeconds(1))).isEmpty()
    }

    @Test
    fun `list tokens key on the stable list id so rename or duplicate names never alias`() {
        val (sharedListToken, shares) = CloudShareTokens.withListToken(
            JsonObject(emptyMap()),
            "أفضل الحلقات",
            listId = "app-7",
            rotate = false,
            now = mintedAt,
        )
        assertThat(CloudShareTokens.listIdOf(shares, sharedListToken, mintedAt)).isEqualTo("app-7")

        // Same display name, another list: a fresh token, both live.
        val (otherToken, both) = CloudShareTokens.withListToken(
            shares,
            "أفضل الحلقات",
            listId = "app-8",
            rotate = false,
            now = mintedAt,
        )
        assertThat(otherToken).isNotEqualTo(sharedListToken)
        assertThat(CloudShareTokens.listIdOf(both, sharedListToken, mintedAt)).isEqualTo("app-7")
        assertThat(CloudShareTokens.listIdOf(both, otherToken, mintedAt)).isEqualTo("app-8")

        // Reusing the renamed list by id keeps its token; revoking the id leaves the duplicate alone.
        val (reused, _) = CloudShareTokens.withListToken(
            both,
            "اسم جديد",
            listId = "app-7",
            rotate = false,
            now = mintedAt,
        )
        assertThat(reused).isEqualTo(sharedListToken)
        assertThat(CloudShareTokens.withoutList(both, "اسم جديد", "app-7").keys)
            .containsExactly(otherToken)
    }

    @Test
    fun `a list token is minted once, reused, rotated alone, and dies at expiry`() {
        val (token, shares) = CloudShareTokens.withListToken(
            JsonObject(emptyMap()),
            "أفضل الحلقات",
            rotate = false,
            now = mintedAt,
        )
        assertThat(CloudShareTokens.listNameOf(shares, token, mintedAt)).isEqualTo("أفضل الحلقات")
        assertThat(CloudShareTokens.noListsOf(shares, token, mintedAt)).isNull()

        val (reused, _) = CloudShareTokens.withListToken(shares, "أفضل الحلقات", rotate = false, now = mintedAt)
        assertThat(reused).isEqualTo(token)

        val (profileToken, withProfile) = CloudShareTokens.withToken(
            shares,
            ProfileShareScope.FULL,
            rotate = false,
            now = mintedAt,
        )
        assertThat(CloudShareTokens.listNameOf(withProfile, profileToken, mintedAt)).isNull()

        val (rotated, rotatedShares) = CloudShareTokens.withListToken(
            withProfile,
            "أفضل الحلقات",
            rotate = true,
            now = mintedAt,
        )
        assertThat(rotated).isNotEqualTo(token)
        assertThat(rotatedShares.keys).containsExactly(rotated, profileToken)
        assertThat(CloudShareTokens.withoutList(rotatedShares, "أفضل الحلقات").keys)
            .containsExactly(profileToken)
        assertThat(CloudShareTokens.listNameOf(rotatedShares, rotated, expiresAt)).isNull()
    }
}
