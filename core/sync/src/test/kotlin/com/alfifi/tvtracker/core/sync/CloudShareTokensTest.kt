package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Test

class CloudShareTokensTest {

    /** A token written before scopes existed: no `nolists` flag, so it is the full form. */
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
    fun `a legacy token without nolists belongs to the full scope and is reused`() {
        val (token, shares) = CloudShareTokens.withToken(legacy, ProfileShareScope.FULL, rotate = false)

        assertThat(token).isEqualTo("legacy-token")
        assertThat(shares).isEqualTo(legacy)
    }

    @Test
    fun `the no-lists scope mints its own token and keeps the legacy one live`() {
        val (token, shares) = CloudShareTokens.withToken(legacy, ProfileShareScope.NO_LISTS, rotate = false)

        assertThat(token).isNotEqualTo("legacy-token")
        assertThat(shares.keys).containsExactly("legacy-token", token)
    }

    @Test
    fun `rotating the full scope retires the legacy token only`() {
        val (token, shares) = CloudShareTokens.withToken(legacy, ProfileShareScope.FULL, rotate = true)

        assertThat(token).isNotEqualTo("legacy-token")
        assertThat(shares.keys).containsExactly(token)
        val stored = shares.getValue(token) as JsonObject
        assertThat((stored.getValue("type") as JsonPrimitive).content).isEqualTo("profile")
        assertThat((stored.getValue("nolists") as JsonPrimitive).content).isEqualTo("false")
        assertThat(stored.getValue("createdAt")).isNotNull()
    }

    @Test
    fun `revoking the full scope removes a legacy token, revoking no-lists leaves it`() {
        assertThat(CloudShareTokens.withoutScope(legacy, ProfileShareScope.FULL)).isEmpty()
        assertThat(CloudShareTokens.withoutScope(legacy, ProfileShareScope.NO_LISTS)).isEqualTo(legacy)
    }

    @Test
    fun `status reads the legacy token as a dated full-scope link`() {
        val infos = CloudShareTokens.infos(legacy)

        assertThat(infos.map { it.scope }).containsExactly(ProfileShareScope.FULL)
        assertThat(infos.single().createdAtMillis).isGreaterThan(0L)
    }
}
