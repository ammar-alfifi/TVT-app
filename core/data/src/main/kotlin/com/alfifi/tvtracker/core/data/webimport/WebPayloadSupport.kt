package com.alfifi.tvtracker.core.data.webimport

import com.alfifi.tvtracker.core.domain.model.ListField
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** The profile header values the app mirrors from a backup payload. */
data class CloudProfile(
    val imageUrl: String?,
    val displayName: String? = null,
)

/**
 * The public face of the payload codec, for the sync module.
 *
 * The reader/encoder stay internal because their models are an implementation detail; what the
 * transport needs is three questions: what does this payload carry that the app must keep verbatim,
 * how do I put those keys back on the next upload, and is this payload worth uploading at all.
 */
object WebPayloadSupport {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** Keys the app does not model, exactly as they arrived — empty when [payload] is unreadable. */
    fun rawOf(payload: String): Map<String, JsonElement> =
        WebBackupReader.readBackupObject(payload)?.raw.orEmpty()

    /**
     * The profile avatar the app mirrors from the web document. The account name is the session
     * username, and the cover is a web-only decoration; both stay out of this model.
     */
    fun cloudProfile(payload: String): CloudProfile? {
        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
        val profile = root?.get(WebPayloadRules.KEY_PROFILE) as? JsonObject
        fun text(element: JsonElement?): String? =
            (element as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
        val displayName = text(profile?.get("username"))
        val image = when {
            profile?.containsKey("profileImage") == true -> text(profile["profileImage"])
            root?.containsKey("cloud_profile_image") == true -> text(root["cloud_profile_image"])
            else -> null
        }
        return if (image == null && displayName == null) null else CloudProfile(image, displayName)
    }

    /** A valid empty document the sync layer can enrich with an account-only avatar. */
    fun emptyBackup(): String = WebBackupWriter.write(
        folders = emptyList(),
        lists = emptyList(),
        items = emptyList(),
    )

    /**
     * Merges [extra] into [payload] and re-encodes it.
     *
     * Used by the upload path: the export repository knows the rows, this adds back everything that
     * only exists in the cloud document (settings, badges, `_profile`, keys a newer web added).
     * Returns null when [payload] is not a readable backup.
     */
    fun merge(payload: String, extra: Map<String, JsonElement>): String? {
        val backup = WebBackupReader.readBackupObject(payload) ?: return null
        // Nothing the web refuses to upload may leave the device either: a restored document that
        // still carried a legacy sync code or a cached detail would otherwise be forwarded.
        val kept = backup.raw.filterKeys { key -> !WebPayloadRules.isExcluded(key) }
        val unmodelled = extra.filterKeys { key ->
            !WebPayloadRules.isModelled(key) && !WebPayloadRules.isExcluded(key)
        }
        // The scale is modelled, so a caller's value must replace it rather than travel as a raw
        // key the encoder would overwrite from `backup.ratingScale`.
        val scale = (extra[WebPayloadRules.KEY_INDEX_SCALE] as? JsonPrimitive)
            ?.content
            ?.toIntOrNull()
            ?: backup.ratingScale
        return WebBackupEncoder.encode(
            backup.copy(raw = kept + unmodelled, ratingScale = scale),
        )
    }

    /**
     * Carries the parts of [previous] that the app's database cannot represent.
     *
     * A web list's `details` object has flags the app has no column for (`poster`, `year`,
     * `subtitle`, future ones), and the web owns custom posters that the app never edits
     * (`moviePoster_*`, `seriesPoster_*`, secondary and shared-list posters). The web's
     * `notification_subscriptions` entries also carry scan progress (`last_known_*`,
     * `last_announced_*`) that the app does not persist. Without this step a restore followed by a
     * backup would silently clear them on the web.
     *
     * This only ever adds what the current payload omits: a list/field the user changed in the app
     * still wins, and a subscription the user removed is not resurrected. Returns [current] when
     * either side is unreadable.
     */
    @Suppress("ReturnCount") // each early return is an unreadable-input guard.
    fun carryOver(current: String, previous: String?): String? {
        if (previous.isNullOrBlank()) return current
        val currentRoot = runCatching { json.parseToJsonElement(current).jsonObject }.getOrNull()
            ?: return current
        val previousRoot = runCatching { json.parseToJsonElement(previous).jsonObject }.getOrNull()
            ?: return current
        val merged = currentRoot.toMutableMap()

        carryTabs(currentRoot, previousRoot)?.let { tabs -> merged[WebPayloadRules.KEY_TABS] = JsonPrimitive(tabs) }
        CARRY_POSTER_PREFIXES.forEach { prefix ->
            previousRoot.forEach { (key, value) ->
                if (key.startsWith(prefix) && key !in merged && !WebPayloadRules.isExcluded(key)) {
                    merged[key] = value
                }
            }
        }
        carrySubscriptions(currentRoot, previousRoot)?.let { subscriptions ->
            merged[WebPayloadRules.KEY_SUBSCRIPTIONS] = JsonPrimitive(subscriptions)
        }
        return JsonObject(merged).toString()
    }

    /** Merges the previous `customTabs` into the current one, keeping flags the app cannot edit. */
    @Suppress("ReturnCount") // one guard per unreadable input.
    private fun carryTabs(currentRoot: JsonObject, previousRoot: JsonObject): String? {
        val currentText = (currentRoot[WebPayloadRules.KEY_TABS] as? JsonPrimitive)?.content ?: return null
        val previousText = (previousRoot[WebPayloadRules.KEY_TABS] as? JsonPrimitive)?.content ?: return null
        val currentTabs = runCatching {
            json.parseToJsonElement(currentText).jsonArray.map { it.jsonObject }
        }.getOrNull() ?: return null
        val previousById = runCatching {
            json.parseToJsonElement(previousText).jsonArray.mapNotNull { element ->
                val tab = element.jsonObject
                (tab["id"] as? JsonPrimitive)?.content?.let { id -> id to tab }
            }.toMap()
        }.getOrNull() ?: return null

        val tabs = currentTabs.map { current ->
            val id = (current["id"] as? JsonPrimitive)?.content
            val previous = id?.let(previousById::get) ?: return@map current
            val merged = previous.toMutableMap()
            current.forEach { (key, value) -> if (key != "details") merged[key] = value }

            val previousDetails = previous["details"] as? JsonObject ?: JsonObject(emptyMap())
            val currentDetails = current["details"] as? JsonObject ?: JsonObject(emptyMap())
            val details = previousDetails
                .filterKeys { key -> key !in SUPPORTED_WEB_FLAGS }
                .toMutableMap()
            details.putAll(currentDetails)
            if (details.isNotEmpty()) merged["details"] = JsonObject(details)
            JsonObject(merged)
        }
        return JsonArray(tabs).toString()
    }

    /** Keeps the web's scan progress for subscriptions the app still has; never re-adds removed ones. */
    @Suppress("ReturnCount") // one guard per unreadable input.
    private fun carrySubscriptions(currentRoot: JsonObject, previousRoot: JsonObject): String? {
        val currentText = (currentRoot[WebPayloadRules.KEY_SUBSCRIPTIONS] as? JsonPrimitive)?.content
            ?: return null
        val previousText = (previousRoot[WebPayloadRules.KEY_SUBSCRIPTIONS] as? JsonPrimitive)?.content
            ?: return null
        val currentSubscriptions = runCatching {
            json.parseToJsonElement(currentText).jsonObject
        }.getOrNull() ?: return null
        val previousSubscriptions = runCatching {
            json.parseToJsonElement(previousText).jsonObject
        }.getOrNull() ?: return null

        val merged = LinkedHashMap<String, JsonElement>()
        currentSubscriptions.forEach { (key, element) ->
            val current = element as? JsonObject
            val previous = previousSubscriptions[key] as? JsonObject
            if (current == null || previous == null) {
                merged[key] = element
                return@forEach
            }
            val subscription = previous.toMutableMap()
            current.forEach { (field, value) -> subscription[field] = value }
            // The web's `id` is numeric; the app's writer emits a string. Keep the original shape
            // when the value is unchanged.
            val previousId = previous["id"] as? JsonPrimitive
            val currentId = current["id"] as? JsonPrimitive
            if (previousId != null && currentId != null && previousId.content == currentId.content) {
                subscription["id"] = previousId
            }
            merged[key] = JsonObject(subscription)
        }
        return JsonObject(merged).toString()
    }

    private val SUPPORTED_WEB_FLAGS: Set<String> =
        ListField.entries.filter { field -> field.webFlag }.map { field -> field.raw }.toSet()

    /** Posters the app never rewrites; its own list-item posters are deliberately not here. */
    private val CARRY_POSTER_PREFIXES: List<String> = listOf(
        "moviePoster_",
        "seriesPoster_",
        "characterPoster_",
        "listSecondaryPoster_",
        "customSecondaryPoster_",
        "listPoster_shared_",
    )

    /**
     * The web's two upload gates (`js/database.js:660-690`), applied to a finished payload: at least
     * [WebPayloadRules.MIN_PAYLOAD_LENGTH] characters and something beyond preferences.
     */
    fun isUploadable(payload: String): Boolean {
        if (payload.length < WebPayloadRules.MIN_PAYLOAD_LENGTH) return false
        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
        return root != null && WebPayloadRules.hasRestorableData(root.keys)
    }

    /**
     * The `_profile` value written inside the encrypted backup document. No password verifier is
     * stored: authentication is the authenticated encryption key derived from the password.
     */
    fun profile(
        username: String,
        profileImage: String?,
        updatedAt: String,
        includeProfileImage: Boolean = true,
        accountBinding: String? = null,
    ): JsonObject = buildJsonObject {
        put("username", username)
        if (includeProfileImage) put("profileImage", profileImage.orEmpty())
        put("updatedAt", updatedAt)
        if (!accountBinding.isNullOrBlank()) put("accountBinding", accountBinding)
    }
}
