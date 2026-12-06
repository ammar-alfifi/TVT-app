package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.SMART_LIST_SCHEMA_VERSION
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListPersonalStatus
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The versioned storage shape. This is the only place that knows a field's JSON name. */
@Serializable
private data class SmartConditionDto(
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val minImdbRating: Double? = null,
    val minMyRating: Double? = null,
    val personalStatus: String = SmartListPersonalStatus.ANY.raw,
    /** Added in schema v2; a v1 payload has no such key and reads as "any genre". */
    val genreId: Int? = null,
    val maxMyRating: Double? = null,
    val unratedOnly: Boolean = false,
    val reviewedOnly: Boolean = false,
    val watchedWithinDays: Int? = null,
    val addedWithinDays: Int? = null,
)

@Serializable
private data class SmartDefinitionDto(
    val schemaVersion: Int = SMART_LIST_SCHEMA_VERSION,
    val scope: String = SmartListScope.WORKS.raw,
    val conditions: SmartConditionDto = SmartConditionDto(),
)

/** Converts between the domain definition and its versioned payload at the storage boundary. */
object SmartListDefinitionCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(definition: SmartListDefinition): String = json.encodeToString(
        SmartDefinitionDto(
            schemaVersion = definition.schemaVersion,
            scope = definition.scope.raw,
            conditions = SmartConditionDto(
                yearFrom = definition.conditions.yearFrom,
                yearTo = definition.conditions.yearTo,
                minImdbRating = definition.conditions.minImdbRating,
                minMyRating = definition.conditions.minMyRating,
                personalStatus = definition.conditions.personalStatus.raw,
                genreId = definition.conditions.genreId,
                maxMyRating = definition.conditions.maxMyRating,
                unratedOnly = definition.conditions.unratedOnly,
                reviewedOnly = definition.conditions.reviewedOnly,
                watchedWithinDays = definition.conditions.watchedWithinDays,
                addedWithinDays = definition.conditions.addedWithinDays,
            ),
        ),
    )

    /**
     * Null means the payload is unreadable, from an unsupported version or illegal.
     *
     * A **v1** payload is upgraded on read (D9): the fields it has are kept, the genre it never knew
     * is `null`, and the result is a v2 definition giving exactly the same results it gave before.
     * A version above [SMART_LIST_SCHEMA_VERSION] is still refused — that is what keeps
     * «تحتاج إصلاح» honest for a payload written by a newer build.
     */
    @Suppress("ReturnCount")
    fun decode(raw: String?): SmartListDefinition? {
        if (raw.isNullOrBlank()) return null
        val dto = runCatching { json.decodeFromString<SmartDefinitionDto>(raw) }.getOrNull()
            ?: return null
        if (dto.schemaVersion !in 1..SMART_LIST_SCHEMA_VERSION) return null
        val scope = SmartListScope.fromRaw(dto.scope) ?: return null
        val status = SmartListPersonalStatus.fromRaw(dto.conditions.personalStatus) ?: return null
        val value = SmartListDefinition(
            // Stored as the current version: the upgrade happens here, once, and never at write.
            schemaVersion = SMART_LIST_SCHEMA_VERSION,
            scope = scope,
            conditions = SmartListConditions(
                yearFrom = dto.conditions.yearFrom,
                yearTo = dto.conditions.yearTo,
                minImdbRating = dto.conditions.minImdbRating,
                minMyRating = dto.conditions.minMyRating,
                personalStatus = status,
                genreId = dto.conditions.genreId,
                maxMyRating = dto.conditions.maxMyRating,
                unratedOnly = dto.conditions.unratedOnly,
                reviewedOnly = dto.conditions.reviewedOnly,
                watchedWithinDays = dto.conditions.watchedWithinDays,
                addedWithinDays = dto.conditions.addedWithinDays,
            ),
        )
        return value.takeIf { it.isValid }
    }

    /**
     * The schema version a payload declares, readable even when the build cannot understand it —
     * a repaired row must record which version it failed on, not pretend to be the current one.
     */
    fun versionOf(raw: String?): Int {
        if (raw.isNullOrBlank()) return SMART_LIST_SCHEMA_VERSION
        val dto = runCatching { json.decodeFromString<SmartDefinitionDto>(raw) }.getOrNull()
        return dto?.schemaVersion ?: SMART_LIST_SCHEMA_VERSION
    }

    /** Prefill of an editor for a definition that needs repair: keep what the payload got right. */
    @Suppress("ReturnCount")
    fun decodePartially(raw: String?): SmartListDefinition? {
        if (raw.isNullOrBlank()) return null
        val dto = runCatching { json.decodeFromString<SmartDefinitionDto>(raw) }.getOrNull()
            ?: return null
        return SmartListDefinition(
            schemaVersion = SMART_LIST_SCHEMA_VERSION,
            scope = SmartListScope.fromRaw(dto.scope) ?: SmartListScope.WORKS,
            conditions = SmartListConditions(
                yearFrom = dto.conditions.yearFrom?.takeIf { it > 0 },
                yearTo = dto.conditions.yearTo?.takeIf { it > 0 },
                minImdbRating = dto.conditions.minImdbRating?.takeIf { it.isFinite() },
                minMyRating = dto.conditions.minMyRating?.takeIf { it.isFinite() },
                personalStatus = SmartListPersonalStatus.fromRaw(dto.conditions.personalStatus)
                    ?: SmartListPersonalStatus.ANY,
                genreId = dto.conditions.genreId?.takeIf { it > 0 },
                maxMyRating = dto.conditions.maxMyRating?.takeIf { it.isFinite() },
                unratedOnly = dto.conditions.unratedOnly,
                reviewedOnly = dto.conditions.reviewedOnly,
                watchedWithinDays = dto.conditions.watchedWithinDays?.takeIf { it > 0 },
                addedWithinDays = dto.conditions.addedWithinDays?.takeIf { it > 0 },
            ),
        )
    }
}
