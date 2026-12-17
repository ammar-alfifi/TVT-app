package com.alfifi.tvtracker.core.sync

import com.alfifi.tvtracker.core.domain.model.CloudFailure
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ProfileShareScope
import com.alfifi.tvtracker.core.domain.model.ProfileTokenInfo
import com.alfifi.tvtracker.core.domain.model.SHARE_LINK_TTL_DAYS
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Duration
import java.time.Instant

/**
 * The `_shareTokens` map inside the account document: one token per profile scope, each saying
 * whether the lists stay hidden. Pure map work, kept apart from the upload pipeline so the
 * token rules (scope matching, rotation, revocation) read in one place.
 */
@Suppress("TooManyFunctions") // one token map: profile scopes and list tokens share the rules
internal object CloudShareTokens {

    /** The web's share-token map, keyed by the token the public link carries. */
    const val SHARES_KEY = "_shareTokens"

    private const val SHARE_TYPE_PROFILE = "profile"

    /** A token revealing one named list only — the list share link's grant. */
    private const val SHARE_TYPE_LIST = "list"

    /**
     * How long a minted profile share token stays live, in days. Profile links are handed to
     * friends or followers and may sit in bios or group chats through a season; 90 days keeps
     * them useful while bounding a leaked link's life to one quarter, and the existing rotate
     * UI is one tap when a link lapses. A token is live only with a parseable `expiresAt`
     * strictly after `now` — tokens minted before this bound existed carry no `expiresAt`
     * and are therefore expired, however recent their `createdAt`.
     */
    const val TOKEN_TTL_DAYS: Long = SHARE_LINK_TTL_DAYS

    /** One live public share token and the scope it grants, for building encrypted snapshots. */
    data class ShareGrant(
        val token: String,
        val kind: Kind,
        val noLists: Boolean = false,
        val listName: String? = null,
        val listId: String? = null,
        val expiresAt: String,
    ) {
        enum class Kind { PROFILE, LIST }
    }

    /** The live tokens in [document], read from its (encrypted-at-rest) `_shareTokens` map. */
    fun liveGrants(document: String, now: Instant = Instant.now()): List<ShareGrant> {
        val shares = sharesOf(document) ?: return emptyList()
        return shares.mapNotNull { (token, entry) ->
            val objectEntry = entry as? JsonObject ?: return@mapNotNull null
            if (!isLive(objectEntry, now)) return@mapNotNull null
            val expiresAt = (objectEntry["expiresAt"] as? JsonPrimitive)?.content
                ?: return@mapNotNull null
            when ((objectEntry["type"] as? JsonPrimitive)?.content) {
                SHARE_TYPE_PROFILE -> ShareGrant(
                    token = token,
                    kind = ShareGrant.Kind.PROFILE,
                    noLists = nolistsOf(objectEntry),
                    expiresAt = expiresAt,
                )

                SHARE_TYPE_LIST -> {
                    val name = (objectEntry["listName"] as? JsonPrimitive)?.content
                        ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    ShareGrant(
                        token = token,
                        kind = ShareGrant.Kind.LIST,
                        listName = name,
                        listId = (objectEntry["listId"] as? JsonPrimitive)?.content
                            ?.takeIf { it.isNotBlank() },
                        expiresAt = expiresAt,
                    )
                }

                else -> null
            }
        }
    }

    /** Reads the token map out of a fetched document, or the typed failure behind the fetch. */
    fun sharesOf(fetched: CloudResult<String>): CloudResult<JsonObject> {
        val document = (fetched as? CloudResult.Success)?.value ?: return fetched.asFailure()
        return sharesOf(document)?.let { CloudResult.Success(it) }
            ?: CloudResult.Failure(CloudFailure.CORRUPT_PAYLOAD)
    }

    /**
     * The token for [scope] and the map to store: the existing live token kept as-is, or — when
     * there is none live, it has expired, or [rotate] is set — a fresh token replacing every
     * entry for that scope. Other scopes' entries are left untouched even if expired; they die
     * at fetch time.
     */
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

    /** The map with every token for [scope] removed; other scopes and list tokens untouched. */
    fun withoutScope(shares: JsonObject, scope: ProfileShareScope): JsonObject =
        JsonObject(shares.filterValues { entry -> !isTokenFor(entry, scope) })

    /**
     * Whether the live profile token [token] hides the lists, or `null` when the map holds no
     * such live profile token (missing, wrong type, legacy without `expiresAt`, unparsable
     * expiry, or expired) — the recipient-side check a shared link lives or dies by.
     */
    fun noListsOf(shares: JsonObject, token: String, now: Instant = Instant.now()): Boolean? {
        val entry = shares[token] as? JsonObject
        val type = (entry?.get("type") as? JsonPrimitive)?.content
        return if (entry == null || type != SHARE_TYPE_PROFILE || !isLive(entry, now)) {
            null
        } else {
            nolistsOf(entry)
        }
    }

    /**
     * The token (+updated map) for one owner's list: the list's live token kept as-is, or a
     * fresh one replacing every entry for that list when there is none live or [rotate] is set.
     * Profile tokens and other lists' tokens stay untouched.
     */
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

    /** The map with every token for the list [listId] (or [listName] when it has none) removed. */
    fun withoutList(shares: JsonObject, listName: String, listId: String? = null): JsonObject =
        JsonObject(shares.filterValues { entry -> !isListTokenFor(entry, listName, listId) })

    /**
     * The list a live list token [token] reveals, or `null` when it is no such live token —
     * the recipient-side check a list link lives or dies by, mirroring [noListsOf].
     */
    fun listNameOf(shares: JsonObject, token: String, now: Instant = Instant.now()): String? {
        val entry = liveListEntry(shares, token, now) ?: return null
        return (entry["listName"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
    }

    /** The stable list identity carried by a live list token, when the token recorded one. */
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

    /** The live profile tokens, for the share sheet's status line; expired ones are excluded. */
    fun infos(shares: JsonObject, now: Instant = Instant.now()): List<ProfileTokenInfo> =
        shares.values.mapNotNull { entry -> infoOf(entry, now) }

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

    /** True only with a parseable `expiresAt` strictly after [now]; legacy tokens have none. */
    private fun isLive(entry: JsonElement, now: Instant): Boolean {
        val raw = ((entry as? JsonObject)?.get("expiresAt") as? JsonPrimitive)?.content
        val parsed = raw?.let { value -> runCatching { Instant.parse(value) }.getOrNull() }
        return parsed?.isAfter(now) == true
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

    /**
     * True when [entry] is a list token for this list. The stable [listId] wins when both sides
     * carry one — a renamed list or another list with the same display name never aliases the
     * token — with the name as the fallback for older tokens that recorded only a name.
     */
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
