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
            ),
        ),
    )

    /** Null means the payload is unreadable, from an unsupported version or illegal. */
    @Suppress("ReturnCount")
    fun decode(raw: String?): SmartListDefinition? {
        if (raw.isNullOrBlank()) return null
        val dto = runCatching { json.decodeFromString<SmartDefinitionDto>(raw) }.getOrNull()
            ?: return null
        val scope = SmartListScope.fromRaw(dto.scope) ?: return null
        val status = SmartListPersonalStatus.fromRaw(dto.conditions.personalStatus) ?: return null
        val value = SmartListDefinition(
            schemaVersion = dto.schemaVersion,
            scope = scope,
            conditions = SmartListConditions(
                yearFrom = dto.conditions.yearFrom,
                yearTo = dto.conditions.yearTo,
                minImdbRating = dto.conditions.minImdbRating,
                minMyRating = dto.conditions.minMyRating,
                personalStatus = status,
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
            ),
        )
    }
}
