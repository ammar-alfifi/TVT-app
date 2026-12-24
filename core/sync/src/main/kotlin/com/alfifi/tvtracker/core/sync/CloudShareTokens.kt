package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.SHARE_LINK_TTL_DAYS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.Instant

/**
 * The `_shareTokens` map inside the encrypted backup payload: one token per profile scope or
 * list, each pointing at its own encrypted share file in `TVT Shares`. Pure map work, kept apart
 * from the upload pipeline so scope matching, rotation, revocation and expiry read in one place.
 */
@Suppress("TooManyFunctions") // one token map: profile scopes and list tokens share the rules
internal object CloudShareTokens {

    const val SHARES_KEY = "_shareTokens"

    private const val SHARE_TYPE_PROFILE = "profile"
    private const val SHARE_TYPE_LIST = "list"
    private const val FILE_ID = "fileId"

    const val TOKEN_TTL_DAYS: Long = SHARE_LINK_TTL_DAYS

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    data class ShareGrant(
        val token: String,
        val kind: Kind,
        val noLists: Boolean = false,
        val listName: String? = null,
        val listId: String? = null,
        val expiresAt: String,
        val fileId: String? = null,
    ) {
        enum class Kind { PROFILE, LIST }
    }

    fun liveGrants(document: String, now: Instant = Instant.now()): List<ShareGrant> =
        liveGrants(sharesOf(document) ?: JsonObject(emptyMap()), now)

    private fun liveGrants(shares: JsonObject, now: Instant): List<ShareGrant> =
        shares.mapNotNull { (token, entry) -> grantOf(token, entry, now) }

    fun sharesOf(fetched: CloudResult<String>): CloudResult<JsonObject> {
        val document = (fetched as? CloudResult.Success)?.value ?: return fetched.asFailure()
        return sharesOf(document)?.let { CloudResult.Success(it) }
            ?: CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
    }

    /** The token for [scope] and the map to store; rotates only that scope, leaving others intact. */
    fun withToken(
        shares: JsonObject,
        scope: ProfileShareScope,
        rotate: Boolean,
        now: Instant = Instant.now(),
    ): Pair<String, JsonObject> {
        val existing = shares.entries.firstOrNull { (_, entry) ->
            isTokenFor(entry, scope) && isLive(entry, now)
        }?.key
        if (!rotate && existing != null) return existing to shares
        val token = java.util.UUID.randomUUID().toString()
        val kept = shares.filterKeys { key -> key == token || !isTokenFor(shares.getValue(key), scope) }
        return token to JsonObject(kept + (token to newToken(scope, now)))
    }

    fun withoutScope(shares: JsonObject, scope: ProfileShareScope): JsonObject =
        JsonObject(shares.filterValues { entry -> !isTokenFor(entry, scope) })

    fun noListsOf(shares: JsonObject, token: String, now: Instant = Instant.now()): Boolean? {
        val entry = shares[token] as? JsonObject
        val type = (entry?.get("type") as? JsonPrimitive)?.content
        return if (entry == null || type != SHARE_TYPE_PROFILE || !isLive(entry, now)) {
            null
        } else {
            nolistsOf(entry)
        }
    }

    fun withListToken(
        shares: JsonObject,
        listName: String,
        listId: String? = null,
        rotate: Boolean = false,
        now: Instant = Instant.now(),
    ): Pair<String, JsonObject> {
        val existing = shares.entries.firstOrNull { (_, entry) ->
            isListTokenFor(entry, listName, listId) && isLive(entry, now)
        }?.key
        if (!rotate && existing != null) return existing to shares
        val token = java.util.UUID.randomUUID().toString()
        val kept = shares.filterKeys { key ->
            key == token || !isListTokenFor(shares.getValue(key), listName, listId)
        }
        return token to JsonObject(kept + (token to newListToken(listName, listId, now)))
    }

    fun withoutList(shares: JsonObject, listName: String, listId: String? = null): JsonObject =
        JsonObject(shares.filterValues { entry -> !isListTokenFor(entry, listName, listId) })

    fun listNameOf(shares: JsonObject, token: String, now: Instant = Instant.now()): String? {
        val entry = liveListEntry(shares, token, now) ?: return null
        return (entry["listName"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
    }

    fun listIdOf(shares: JsonObject, token: String, now: Instant = Instant.now()): String? =
        liveListEntry(shares, token, now)
            ?.get("listId")
            ?.let { it as? JsonPrimitive }
            ?.content
            ?.takeIf { it.isNotBlank() }

    private fun liveListEntry(shares: JsonObject, token: String, now: Instant): JsonObject? {
        val entry = shares[token] as? JsonObject ?: return null
        val type = (entry["type"] as? JsonPrimitive)?.content
        return entry.takeIf { type == SHARE_TYPE_LIST && isLive(entry, now) }
    }

    fun infos(shares: JsonObject, now: Instant = Instant.now()): List<ProfileTokenInfo> =
        shares.values.mapNotNull { entry -> infoOf(entry, now) }

    fun sharesOf(document: String): JsonObject? {
        val root = runCatching { json.parseToJsonElement(document) as? JsonObject }.getOrNull()
            ?: return null
        return when (val raw = root[SHARES_KEY]) {
            null -> JsonObject(emptyMap())
            is JsonObject -> raw
            is JsonPrimitive -> if (raw.isString) {
                runCatching { json.parseToJsonElement(raw.content) as? JsonObject }.getOrNull()
            } else {
                null
            }
            else -> null
        }
    }

    /** The live grant behind [token], for sealing its public share file. */
    fun grantFor(shares: JsonObject, token: String, now: Instant = Instant.now()): ShareGrant? =
        shares[token]?.let { entry -> grantOf(token, entry, now) }

    fun fileIdOf(shares: JsonObject, token: String): String? =
        ((shares[token] as? JsonObject)?.get(FILE_ID) as? JsonPrimitive)
            ?.content?.takeIf { it.isNotBlank() }

    /** Stores the Drive file id on the token's entry. */
    fun withFileId(shares: JsonObject, token: String, fileId: String): JsonObject {
        val entry = shares[token] as? JsonObject ?: return shares
        return JsonObject(shares + (token to JsonObject(entry + (FILE_ID to JsonPrimitive(fileId)))))
    }

    /** File ids of the entries [withoutScope] removes, so revocation can delete their share files. */
    fun fileIdsForScope(shares: JsonObject, scope: ProfileShareScope): List<String> =
        shares.entries.filter { (_, entry) -> isTokenFor(entry, scope) }
            .mapNotNull { (_, entry) -> fileIdOfEntry(entry) }

    /** File ids of the entries [withoutList] removes. */
    fun fileIdsForList(shares: JsonObject, listName: String, listId: String? = null): List<String> =
        shares.entries.filter { (_, entry) -> isListTokenFor(entry, listName, listId) }
            .mapNotNull { (_, entry) -> fileIdOfEntry(entry) }

    /** Drops expired tokens and returns the removed share file ids for best-effort cleanup. */
    fun pruneExpired(shares: JsonObject, now: Instant = Instant.now()): Pair<JsonObject, List<String>> {
        val expired = shares.entries.filter { (_, entry) ->
            isShareEntry(entry) && !isLive(entry, now)
        }
        if (expired.isEmpty()) return shares to emptyList()
        val kept = shares.filterKeys { key -> expired.none { it.key == key } }
        return JsonObject(kept) to expired.mapNotNull { (_, entry) -> fileIdOfEntry(entry) }
    }

    @Suppress("ReturnCount")
    private fun grantOf(token: String, entry: JsonElement, now: Instant): ShareGrant? {
        val objectEntry = entry as? JsonObject ?: return null
        if (!isLive(objectEntry, now)) return null
        val expiresAt = (objectEntry["expiresAt"] as? JsonPrimitive)?.content ?: return null
        return when ((objectEntry["type"] as? JsonPrimitive)?.content) {
            SHARE_TYPE_PROFILE -> ShareGrant(
                token = token,
                kind = ShareGrant.Kind.PROFILE,
                noLists = nolistsOf(objectEntry),
                expiresAt = expiresAt,
                fileId = fileIdOfEntry(objectEntry),
            )
            SHARE_TYPE_LIST -> {
                val name = (objectEntry["listName"] as? JsonPrimitive)?.content
                    ?.takeIf { it.isNotBlank() } ?: return null
                ShareGrant(
                    token = token,
                    kind = ShareGrant.Kind.LIST,
                    listName = name,
                    listId = (objectEntry["listId"] as? JsonPrimitive)?.content
                        ?.takeIf { it.isNotBlank() },
                    expiresAt = expiresAt,
                    fileId = fileIdOfEntry(objectEntry),
                )
            }
            else -> null
        }
    }

    private fun fileIdOfEntry(entry: JsonElement): String? =
        ((entry as? JsonObject)?.get(FILE_ID) as? JsonPrimitive)
            ?.content?.takeIf { it.isNotBlank() }

    private fun isTokenFor(entry: JsonElement, scope: ProfileShareScope): Boolean {
        val token = entry as? JsonObject ?: return false
        val type = (token["type"] as? JsonPrimitive)?.content == SHARE_TYPE_PROFILE
        return type && nolistsOf(token) == scope.nolists
    }

    private fun nolistsOf(token: JsonObject): Boolean =
        (token["nolists"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false

    private fun isLive(entry: JsonElement, now: Instant): Boolean {
        val raw = ((entry as? JsonObject)?.get("expiresAt") as? JsonPrimitive)?.content
        val parsed = raw?.let { value -> runCatching { Instant.parse(value) }.getOrNull() }
        return parsed?.isAfter(now) == true
    }

    private fun isShareEntry(entry: JsonElement): Boolean {
        val type = ((entry as? JsonObject)?.get("type") as? JsonPrimitive)?.content
        return type == SHARE_TYPE_PROFILE || type == SHARE_TYPE_LIST
    }

    private fun infoOf(entry: JsonElement, now: Instant): ProfileTokenInfo? {
        val token = entry as? JsonObject
        val type = (token?.get("type") as? JsonPrimitive)?.content
        return if (token == null || type != SHARE_TYPE_PROFILE || !isLive(token, now)) {
            null
        } else {
            val scope = if (nolistsOf(token)) ProfileShareScope.NO_LISTS else ProfileShareScope.FULL
            val createdAt = (token["createdAt"] as? JsonPrimitive)
                ?.content
                ?.let { raw -> runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0L) }
                ?: 0L
            val expiresAt = (token["expiresAt"] as? JsonPrimitive)
                ?.content
                ?.let { raw -> runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0L) }
                ?: 0L
            ProfileTokenInfo(scope = scope, createdAtMillis = createdAt, expiresAtMillis = expiresAt)
        }
    }

    private fun isListTokenFor(entry: JsonElement, listName: String, listId: String?): Boolean {
        val token = entry as? JsonObject ?: return false
        val type = (token["type"] as? JsonPrimitive)?.content == SHARE_TYPE_LIST
        val storedName = (token["listName"] as? JsonPrimitive)?.content
        val storedId = (token["listId"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        return type &&
            (if (listId != null && storedId != null) storedId == listId else storedName == listName)
    }

    private fun newListToken(listName: String, listId: String?, now: Instant): JsonObject = buildJsonObject {
        put("type", SHARE_TYPE_LIST)
        put("listName", listName)
        if (listId != null) put("listId", listId)
        put("createdAt", now.toString())
        put("expiresAt", now.plus(Duration.ofDays(TOKEN_TTL_DAYS)).toString())
    }

    private fun newToken(scope: ProfileShareScope, now: Instant): JsonObject = buildJsonObject {
        put("type", SHARE_TYPE_PROFILE)
        put("nolists", scope.nolists)
        put("createdAt", now.toString())
        put("expiresAt", now.plus(Duration.ofDays(TOKEN_TTL_DAYS)).toString())
    }
}
