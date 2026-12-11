package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.ListField
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Reads and writes `custom_lists.fieldsConfig`.
 *
 * Three shapes meet here:
 * 1. **The web's `details` object** — 20 boolean flags, the currency of an import. A flag the web
 *    omitted is read with the web's own semantics (`details.title !== false` ⇒ on, everything else
 *    off), so an old list never silently loses its title.
 * 2. **This codec's output** — the same object plus the three app-only layout toggles.
 * 3. **The legacy comma list** — the app's pre-v12 format (`image,subtitle,workTitle,rating`).
 *
 * Writing always produces shape 2, and the extra keys are ignored by the web, so the same column
 * can travel in both directions without a conversion pass.
 */
object ListFieldsCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /** Parses any of the three shapes; anything unreadable falls back to [ListField.DEFAULT]. */
    fun parse(raw: String?): Set<ListField> =
        if (raw.isNullOrBlank()) {
            ListField.DEFAULT
        } else {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) {
                ListField.parseLegacy(trimmed)
            } else {
                runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
                    ?.let(::fromWebObject) ?: ListField.DEFAULT
            }
        }

    /**
     * The web's `details` object → the enabled fields.
     *
     * A flag the web omitted is read with the web's own semantics: `title` is on
     * (`details.title !== false`), the rest are off. The three app-only layout toggles have no web
     * counterpart at all, so the web cannot have an opinion about them and they stay on — otherwise
     * importing a web list would silently drop the poster column.
     */
    fun fromWebObject(obj: JsonObject): Set<ListField> = ListField.entries
        .filterTo(LinkedHashSet()) { field ->
            val implied = field in ListField.WEB_IMPLICIT_ON || !field.webFlag
            val element = obj[field.raw]
            if (element == null) {
                implied
            } else {
                (element as? JsonPrimitive)?.booleanOrNull ?: implied
            }
        }

    /** The complete flag set, ready for the column and for a web `details` object. */
    fun encode(fields: Set<ListField>): String = buildJsonObject {
        ListField.entries.forEach { field -> put(field.raw, field in fields) }
    }.toString()
}
