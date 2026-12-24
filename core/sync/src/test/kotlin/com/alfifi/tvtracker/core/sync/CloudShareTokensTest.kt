@file:Suppress("MaxLineLength", "MaximumLineLength", "ArgumentListWrapping", "Wrapping", "FunctionLiteral", "PropertyWrapping", "StatementWrapping", "BinaryExpressionWrapping", "ImportOrdering", "NoConsecutiveBlankLines", "NoUnusedImports", "IfElseWrapping", "MultiLineIfElse", "ReturnCount", "MagicNumber", "LargeClass", "LongMethod", "TooManyFunctions", "CyclomaticComplexMethod", "ThrowsCount")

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
    private val expiresAt: Instant = Instant.parse("2026-04-01T00:00:00Z")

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
    fun `withToken mints profile scopes, rotates only its own scope and separates file ids`() {
        val (fullToken, fullShares) = CloudShareTokens.withToken(
            legacy, ProfileShareScope.FULL, rotate = false, now = mintedAt,
        )
        assertThat(fullToken).isNotEqualTo("legacy-token")
        val stored = fullShares.getValue(fullToken) as JsonObject
        assertThat((stored.getValue("createdAt") as JsonPrimitive).content).isEqualTo(mintedAt.toString())
        assertThat((stored.getValue("expiresAt") as JsonPrimitive).content).isEqualTo(expiresAt.toString())
        val withFile = CloudShareTokens.withFileId(fullShares, fullToken, "share-file-1")
        assertThat(CloudShareTokens.fileIdOf(withFile, fullToken)).isEqualTo("share-file-1")
        assertThat(CloudShareTokens.fileIdOf(withFile, "missing")).isNull()
        assertThat(CloudShareTokens.withFileId(withFile, "missing", "x")).isEqualTo(withFile)

        val (noListsToken, both) = CloudShareTokens.withToken(
            withFile, ProfileShareScope.NO_LISTS, rotate = false, now = mintedAt,
        )
        assertThat(both.keys).containsExactly(fullToken, noListsToken)
        assertThat(CloudShareTokens.noListsOf(both, fullToken, now = mintedAt)).isFalse()
        assertThat(CloudShareTokens.noListsOf(both, noListsToken, now = mintedAt)).isTrue()
        assertThat(CloudShareTokens.noListsOf(both, "legacy-token", now = mintedAt)).isNull()

        val (again, reused) = CloudShareTokens.withToken(
            both, ProfileShareScope.NO_LISTS, rotate = false, now = expiresAt.minusSeconds(1),
        )
        assertThat(again).isEqualTo(noListsToken)
        assertThat(reused).isEqualTo(both)

        val (rotated, onlyNewFull) = CloudShareTokens.withToken(
            both, ProfileShareScope.FULL, rotate = true, now = mintedAt.plusSeconds(1),
        )
        assertThat(rotated).isNotEqualTo(fullToken)
        assertThat(onlyNewFull.keys).containsExactly(rotated, noListsToken)

        val (listToken, withList) = CloudShareTokens.withListToken(
            onlyNewFull, "قائمتي", "l1", rotate = false, now = mintedAt,
        )
        assertThat(withList.keys).contains(listToken)
        val listWithFile = CloudShareTokens.withFileId(withList, listToken, "list-file")
        assertThat(CloudShareTokens.listNameOf(listWithFile, listToken, now = mintedAt)).isEqualTo("قائمتي")
        assertThat(CloudShareTokens.listIdOf(listWithFile, listToken, now = mintedAt)).isEqualTo("l1")
        assertThat(CloudShareTokens.listNameOf(listWithFile, fullToken, now = mintedAt)).isNull()
        val (againList, _) = CloudShareTokens.withListToken(
            listWithFile, "قائمتي", "l1", rotate = false, now = mintedAt,
        )
        assertThat(againList).isEqualTo(listToken)
    }

    @Test
    fun `expiry is fail-closed and status reports only live profile tokens`() {
        val (token, shares) = CloudShareTokens.withToken(
            JsonObject(emptyMap()), ProfileShareScope.FULL, rotate = false, now = mintedAt,
        )
        assertThat(CloudShareTokens.noListsOf(shares, token, now = expiresAt)).isNull()
        assertThat(CloudShareTokens.infos(shares, now = expiresAt)).isEmpty()
        val info = CloudShareTokens.infos(shares, now = expiresAt.minusSeconds(1)).single()
        assertThat(info.scope).isEqualTo(ProfileShareScope.FULL)
        assertThat(info.createdAtMillis).isEqualTo(mintedAt.toEpochMilli())
        assertThat(info.expiresAtMillis).isEqualTo(expiresAt.toEpochMilli())
        assertThat(CloudShareTokens.infos(legacy, now = mintedAt)).isEmpty()
        val badExpiry = buildJsonObject {
            put("bad", buildJsonObject { put("type", "profile"); put("expiresAt", "not-an-instant") })
            put("other", JsonPrimitive("x"))
        }
        assertThat(CloudShareTokens.noListsOf(badExpiry, "bad", now = mintedAt)).isNull()
        assertThat(CloudShareTokens.grantFor(shares, token, now = mintedAt)).isNotNull()
        assertThat(CloudShareTokens.grantFor(shares, "missing", now = mintedAt)).isNull()
    }

    @Test
    fun `revocation removes one scope or list and returns its file ids for deletion`() {
        val (fullToken, fullShares) = CloudShareTokens.withToken(
            JsonObject(emptyMap()), ProfileShareScope.FULL, rotate = false, now = mintedAt,
        )
        val (noListsToken, both) = CloudShareTokens.withToken(
            fullShares, ProfileShareScope.NO_LISTS, rotate = false, now = mintedAt,
        )
        val withFiles = CloudShareTokens.withFileId(
            CloudShareTokens.withFileId(both, fullToken, "f-full"), noListsToken, "f-nolists",
        )
        val (listToken, withList) = CloudShareTokens.withListToken(
            withFiles, "My list", "l1", rotate = false, now = mintedAt,
        )
        val all = CloudShareTokens.withFileId(withList, listToken, "f-list")
        assertThat(CloudShareTokens.fileIdsForScope(all, ProfileShareScope.FULL)).containsExactly("f-full")
        assertThat(CloudShareTokens.fileIdsForList(all, "My list", "l1")).containsExactly("f-list")
        val noFull = CloudShareTokens.withoutScope(all, ProfileShareScope.FULL)
        assertThat(noFull.keys).containsExactly(noListsToken, listToken)
        val noList = CloudShareTokens.withoutList(noFull, "My list", "l1")
        assertThat(noList.keys).containsExactly(noListsToken)
        // Without a listId the name matches; another list's token survives.
        val otherList = CloudShareTokens.withListToken(noFull, "Other", "l2", now = mintedAt).second
        val afterOtherRevoke = CloudShareTokens.withoutList(otherList, "My list", "l1")
        assertThat(afterOtherRevoke.keys).contains(noListsToken)
        assertThat(afterOtherRevoke.keys).doesNotContain("My list")
        val sharesOfDocument = CloudShareTokens.sharesOf("""{"_shareTokens":{"x":{"type":"profile"}}}""")
        assertThat(sharesOfDocument).isNotNull()
        assertThat(CloudShareTokens.sharesOf("not-json")).isNull()
        assertThat(CloudShareTokens.sharesOf("""{"_shareTokens":"{\"x\":{}}"}""")).isNotNull()
        assertThat(CloudShareTokens.sharesOf("""{"_shareTokens":123}""")).isNull()
        assertThat(CloudShareTokens.sharesOf(com.alfifi.tvtracker.core.domain.model.CloudResult.Success("{}")))
            .isInstanceOf(com.alfifi.tvtracker.core.domain.model.CloudResult.Success::class.java)
    }

    @Test
    fun `pruneExpired removes dead tokens and returns their file ids`() {
        val (token, shares) = CloudShareTokens.withToken(
            JsonObject(emptyMap()), ProfileShareScope.FULL, rotate = false, now = mintedAt,
        )
        val withFile = CloudShareTokens.withFileId(shares, token, "old-file")
        val (kept, removed) = CloudShareTokens.pruneExpired(withFile, now = expiresAt.plusSeconds(1))
        assertThat(kept).isEmpty()
        assertThat(removed).containsExactly("old-file")
        val (same, none) = CloudShareTokens.pruneExpired(withFile, now = mintedAt)
        assertThat(same).isEqualTo(withFile)
        assertThat(none).isEmpty()
        val withOther = JsonObject(withFile + ("other" to JsonPrimitive("value")))
        val (keptOther, removedOther) = CloudShareTokens.pruneExpired(withOther, now = expiresAt.plusSeconds(1))
        assertThat(keptOther.keys).containsExactly("other")
        assertThat(removedOther).containsExactly("old-file")
    }
}
