package com.alfifi.tvtracker.core.data.webimport

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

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
     * Merges [extra] into [payload] and re-encodes it.
     *
     * Used by the upload path: the export repository knows the rows, this adds back everything that
     * only exists in the cloud document (settings, badges, `_profile`, keys a newer web added).
     * Returns null when [payload] is not a readable backup.
     */
    fun merge(payload: String, extra: Map<String, JsonElement>): String? {
        val backup = WebBackupReader.readBackupObject(payload) ?: return null
        // Nothing the web refuses to upload may leave the device either: a restored document that
        // still carried `telegram_sync_code` or a cached detail would otherwise be forwarded.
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
     * The web's two upload gates (`js/database.js:660-690`), applied to a finished payload: at least
     * [WebPayloadRules.MIN_PAYLOAD_LENGTH] characters and something beyond preferences.
     */
    fun isUploadable(payload: String): Boolean {
        if (payload.length < WebPayloadRules.MIN_PAYLOAD_LENGTH) return false
        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
        return root != null && WebPayloadRules.hasRestorableData(root.keys)
    }

    /** The `_profile` value the web appends to every backup. */
    fun profile(
        username: String,
        passwordHash: String,
        profileImage: String?,
        updatedAt: String,
    ): JsonObject = buildJsonObject {
        put("username", username)
        put("passwordHash", passwordHash)
        put("profileImage", profileImage.orEmpty())
        put("updatedAt", updatedAt)
    }
}
