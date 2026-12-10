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
    /** Added in schema v3: "any of" these genres. A v1/v2 payload only knows [genreId]. */
    val genreIds: List<Int>? = null,
    val maxMyRating: Double? = null,
    val unratedOnly: Boolean = false,
    val reviewedOnly: Boolean = false,
    val watchedWithinDays: Int? = null,
    val addedWithinDays: Int? = null,
    /** Added in schema v3. */
    val ratedWithinDays: Int? = null,
    val inLibrary: Boolean? = null,
    val memberOfListId: Long? = null,
    val showId: Long? = null,
    /** Added in schema v4 (ANIME_SUPPORT Card 7). */
    val animeOnly: Boolean = false,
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
                genreIds = definition.conditions.genreIds.sorted().takeIf { it.isNotEmpty() },
                maxMyRating = definition.conditions.maxMyRating,
                unratedOnly = definition.conditions.unratedOnly,
                reviewedOnly = definition.conditions.reviewedOnly,
                watchedWithinDays = definition.conditions.watchedWithinDays,
                addedWithinDays = definition.conditions.addedWithinDays,
                ratedWithinDays = definition.conditions.ratedWithinDays,
                inLibrary = definition.conditions.inLibrary,
                memberOfListId = definition.conditions.memberOfListId,
                showId = definition.conditions.showId,
                animeOnly = definition.conditions.animeOnly,
            ),
        ),
    )

    /**
     * Null means the payload is unreadable, from an unsupported version or illegal.
     *
     * A **v1** or **v2** payload is upgraded on read (D9): the fields it has are kept, the rules it
     * never knew stay off, and the result is a v3 definition giving exactly the same rows it gave
     * before. v2's single `genreId` becomes a one-element [SmartListConditions.genreIds].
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
                genreIds = genres(dto),
                maxMyRating = dto.conditions.maxMyRating,
                unratedOnly = dto.conditions.unratedOnly,
                reviewedOnly = dto.conditions.reviewedOnly,
                watchedWithinDays = dto.conditions.watchedWithinDays,
                addedWithinDays = dto.conditions.addedWithinDays,
                ratedWithinDays = dto.conditions.ratedWithinDays,
                inLibrary = dto.conditions.inLibrary,
                memberOfListId = dto.conditions.memberOfListId,
                showId = dto.conditions.showId,
                animeOnly = dto.conditions.animeOnly,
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

    /**
     * True when [raw] declares a schema newer than this build understands. Saving over such a
     * payload would re-encode only the understood fields and silently drop the rest, so the
     * write path refuses instead (the editor may still prefill from it via [decodePartially]).
     */
    fun isNewerThanCurrent(raw: String?): Boolean = versionOf(raw) > SMART_LIST_SCHEMA_VERSION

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
                genreIds = genres(dto),
                maxMyRating = dto.conditions.maxMyRating?.takeIf { it.isFinite() },
                unratedOnly = dto.conditions.unratedOnly,
                reviewedOnly = dto.conditions.reviewedOnly,
                watchedWithinDays = dto.conditions.watchedWithinDays?.takeIf { it > 0 },
                addedWithinDays = dto.conditions.addedWithinDays?.takeIf { it > 0 },
                ratedWithinDays = dto.conditions.ratedWithinDays?.takeIf { it > 0 },
                inLibrary = dto.conditions.inLibrary,
                memberOfListId = dto.conditions.memberOfListId?.takeIf { it > 0 },
                showId = dto.conditions.showId?.takeIf { it > 0 },
                animeOnly = dto.conditions.animeOnly,
            ),
        )
    }

    /**
     * The genre rule of a payload, whichever version wrote it: v3's list, else v2's single id.
     *
     * A v1 payload has neither and reads as "any genre". Non-positive ids are dropped: the decoder
     * upgrades rather than repairs, so a typo becomes "off" instead of an unreadable list.
     */
    private fun genres(dto: SmartDefinitionDto): Set<Int> {
        val listed = dto.conditions.genreIds?.filter { it > 0 }?.toSet()
        val single = dto.conditions.genreId?.takeIf { it > 0 }?.let(::setOf)
        return listed ?: single ?: emptySet()
    }
}
