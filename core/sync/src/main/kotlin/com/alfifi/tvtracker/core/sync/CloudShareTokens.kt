package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * The `_shareTokens` map inside the account document: one token per profile scope, each saying
 * whether the lists stay hidden. Pure map work, kept apart from the upload pipeline so the
 * token rules (scope matching, rotation, revocation) read in one place.
 */
internal object CloudShareTokens {

    /** The web's share-token map, keyed by the token the public link carries. */
    const val SHARES_KEY = "_shareTokens"

    private const val SHARE_TYPE_PROFILE = "profile"

    /** Reads the token map out of a fetched document, or the typed failure behind the fetch. */
    fun sharesOf(fetched: CloudResult<String>): CloudResult<JsonObject> {
        val document = (fetched as? CloudResult.Success)?.value ?: return fetched.asFailure()
        return sharesOf(document)?.let { CloudResult.Success(it) }
            ?: CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
    }

    /**
     * The token for [scope] and the map to store: the existing token kept as-is, or — when there
     * is none or [rotate] is set — a fresh token replacing only that scope's entry.
     */
    fun withToken(
        shares: JsonObject,
        scope: ProfileShareScope,
        rotate: Boolean,
    ): Pair<String, JsonObject> {
        val existing = shares.entries.firstOrNull { (_, entry) -> isTokenFor(entry, scope) }?.key
        if (!rotate && existing != null) return existing to shares
        val token = java.util.UUID.randomUUID().toString()
        val kept = shares.filterKeys { key -> key == token || !isTokenFor(shares.getValue(key), scope) }
        return token to JsonObject(kept + (token to newToken(scope)))
    }

    /** The map with every token for [scope] removed; other scopes and list tokens untouched. */
    fun withoutScope(shares: JsonObject, scope: ProfileShareScope): JsonObject =
        JsonObject(shares.filterValues { entry -> !isTokenFor(entry, scope) })

    /**
     * Whether the profile token [token] hides the lists, or `null` when the map holds no such
     * profile token — the recipient-side check a shared link lives or dies by.
     */
    fun noListsOf(shares: JsonObject, token: String): Boolean? {
        val entry = shares[token] as? JsonObject
        val type = (entry?.get("type") as? JsonPrimitive)?.content
        return if (entry == null || type != SHARE_TYPE_PROFILE) null else nolistsOf(entry)
    }

    /** The live profile tokens, for the share sheet's status line. */
    fun infos(shares: JsonObject): List<ProfileTokenInfo> =
        shares.values.mapNotNull { entry -> infoOf(entry) }

    /** The document's `_shareTokens`; the web stores it as an object, older copies as a string. */
    private fun sharesOf(document: String): JsonObject? {
        val root = runCatching { telegramJson.parseToJsonElement(document) as? JsonObject }.getOrNull()
            ?: return null
        return when (val raw = root[SHARES_KEY]) {
            null -> JsonObject(emptyMap())
            is JsonObject -> raw
            is JsonPrimitive -> if (raw.isString) {
                runCatching { telegramJson.parseToJsonElement(raw.content) as? JsonObject }.getOrNull()
            } else {
                null
            }
            else -> null
        }
    }

    /**
     * True when [entry] is a profile token for [scope]. A token written before scopes existed
     * carries no `nolists` flag and belongs to the full form, which is what it always revealed.
     */
    private fun isTokenFor(entry: JsonElement, scope: ProfileShareScope): Boolean {
        val token = entry as? JsonObject ?: return false
        val type = (token["type"] as? JsonPrimitive)?.content == SHARE_TYPE_PROFILE
        return type && nolistsOf(token) == scope.nolists
    }

    private fun nolistsOf(token: JsonObject): Boolean =
        (token["nolists"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false

    private fun infoOf(entry: JsonElement): ProfileTokenInfo? {
        val token = entry as? JsonObject
        val type = (token?.get("type") as? JsonPrimitive)?.content
        return if (token == null || type != SHARE_TYPE_PROFILE) {
            null
        } else {
            val scope = if (nolistsOf(token)) ProfileShareScope.NO_LISTS else ProfileShareScope.FULL
            val createdAt = (token["createdAt"] as? JsonPrimitive)
                ?.content
                ?.let { raw -> runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0L) }
                ?: 0L
            ProfileTokenInfo(scope = scope, createdAtMillis = createdAt)
        }
    }

    private fun newToken(scope: ProfileShareScope): JsonObject = buildJsonObject {
        put("type", SHARE_TYPE_PROFILE)
        put("nolists", scope.nolists)
        put("createdAt", Instant.now().toString())
    }
}
