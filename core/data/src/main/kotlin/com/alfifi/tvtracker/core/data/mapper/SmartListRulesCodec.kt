package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.SmartListRules
import com.alfifi.tvtracker.core.domain.model.SmartListStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The wire shape of a smart list's rules inside `custom_lists.rulesJson`.
 *
 * The rules are stored as JSON rather than columns because they are one value the user sets as a
 * whole, and because a future rule (a genre, a director) must not need a schema migration.
 * Unknown keys are ignored on read, so a newer build's extra rule degrades to the fields this one
 * understands instead of failing the list.
 */
@Serializable
internal data class SmartListRulesDto(
    val mediaType: String? = null,
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val minImdbRating: Double? = null,
    val minUserRating: Double? = null,
    /** `SmartListStatus.name`; an unknown name falls back to [SmartListStatus.ANY]. */
    val status: String = SmartListStatus.ANY.name,
)

object SmartListRulesCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    /** Null rules stay null: a plain list keeps no JSON at all. */
    fun encode(rules: SmartListRules?): String? {
        if (rules == null) return null
        return json.encodeToString(
            SmartListRulesDto(
                mediaType = rules.mediaType,
                yearFrom = rules.yearFrom,
                yearTo = rules.yearTo,
                minImdbRating = rules.minImdbRating,
                minUserRating = rules.minUserRating,
                status = rules.status.name,
            ),
        )
    }

    /**
     * Unreadable JSON degrades to a plain list instead of throwing: a corrupted row must not make
     * «مكتبتي» unopenable.
     */
    fun decode(raw: String?): SmartListRules? {
        val dto = raw?.takeIf { it.isNotBlank() }
            ?.let { runCatching { json.decodeFromString<SmartListRulesDto>(it) }.getOrNull() }
            ?: return null
        return SmartListRules(
            mediaType = dto.mediaType?.takeIf { it.isNotBlank() },
            yearFrom = dto.yearFrom,
            yearTo = dto.yearTo,
            minImdbRating = dto.minImdbRating,
            minUserRating = dto.minUserRating,
            status = SmartListStatus.entries.firstOrNull { it.name == dto.status }
                ?: SmartListStatus.ANY,
        )
    }
}
