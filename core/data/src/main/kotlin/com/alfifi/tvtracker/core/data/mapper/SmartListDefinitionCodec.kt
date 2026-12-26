package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.SMART_LIST_SCHEMA_VERSION
import com.alfifi.tvtracker.core.domain.model.SMART_LIST_SEASON_RANGE
import com.alfifi.tvtracker.core.domain.model.SmartListConditions
import com.alfifi.tvtracker.core.domain.model.SmartListDefinition
import com.alfifi.tvtracker.core.domain.model.SmartListScope
import com.alfifi.tvtracker.core.domain.model.SmartListWatchState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The versioned storage shape. This is the only place that knows a field's JSON name. */
@Serializable
private data class SmartConditionDto(
    val yearFrom: Int? = null,
    val yearTo: Int? = null,
    val minImdbRating: Double? = null,
    /** Added in schema v6: the inclusive IMDb ceiling and the Top-N result cap. */
    val maxImdbRating: Double? = null,
    val limit: Int? = null,
    val minMyRating: Double? = null,
    /** Legacy v1–v4 field; mapped into [watchState] / [inWatchlist] / [liked] when read. */
    val personalStatus: String? = null,
    /** Added in schema v2; a v1 payload has no such key and reads as "any genre". */
    val genreId: Int? = null,
    /** Added in schema v3: "any of" these genres. A v1/v2 payload only knows [genreId]. */
    val genreIds: List<Int>? = null,
    /** Added in schema v5: independent watch-progress, watchlist, like and review dimensions. */
    val watchState: String? = null,
    val inWatchlist: Boolean? = null,
    val liked: Boolean? = null,
    val reviewed: Boolean? = null,
    val maxMyRating: Double? = null,
    val unratedOnly: Boolean = false,
    /** Legacy v1–v4 field; true meant «لها مراجعة», false meant no rule. */
    val reviewedOnly: Boolean? = null,
    val watchedWithinDays: Int? = null,
    val addedWithinDays: Int? = null,
    /** Added in schema v3. */
    val ratedWithinDays: Int? = null,
    val inLibrary: Boolean? = null,
    val memberOfListId: Long? = null,
    val showId: Long? = null,
    /** Added in schema v5: one season's episodes, episode scope only. */
    val seasonNumber: Int? = null,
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
                maxImdbRating = definition.conditions.maxImdbRating,
                limit = definition.conditions.limit,
                minMyRating = definition.conditions.minMyRating,
                watchState = definition.conditions.watchState.raw,
                inWatchlist = definition.conditions.inWatchlist,
                liked = definition.conditions.liked,
                reviewed = definition.conditions.reviewed,
                genreIds = definition.conditions.genreIds.sorted().takeIf { it.isNotEmpty() },
                maxMyRating = definition.conditions.maxMyRating,
                unratedOnly = definition.conditions.unratedOnly,
                watchedWithinDays = definition.conditions.watchedWithinDays,
                addedWithinDays = definition.conditions.addedWithinDays,
                ratedWithinDays = definition.conditions.ratedWithinDays,
                inLibrary = definition.conditions.inLibrary,
                memberOfListId = definition.conditions.memberOfListId,
                showId = definition.conditions.showId,
                seasonNumber = definition.conditions.seasonNumber,
                animeOnly = definition.conditions.animeOnly,
            ),
        ),
    )

    /**
     * Null means the payload is unreadable, from an unsupported version or illegal.
     *
     * A **v1–v5** payload is upgraded on read (D9): the fields it has are kept, the rules it never
     * knew stay off, and the result is a current definition giving exactly the same rows it gave
     * before. v2's single `genreId` becomes a one-element [SmartListConditions.genreIds]; v1–v4's
     * single `personalStatus` becomes the matching watch state, watchlist or like dimension; v4's
     * `reviewedOnly` becomes [SmartListConditions.reviewed]. A version above
     * [SMART_LIST_SCHEMA_VERSION] is still refused — that is what keeps «تحتاج إصلاح» honest for a
     * payload written by a newer build.
     */
    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    fun decode(raw: String?): SmartListDefinition? {
        if (raw.isNullOrBlank()) return null
        val dto = runCatching { json.decodeFromString<SmartDefinitionDto>(raw) }.getOrNull()
            ?: return null
        if (dto.schemaVersion !in 1..SMART_LIST_SCHEMA_VERSION) return null
        val scope = SmartListScope.fromRaw(dto.scope) ?: return null
        val dimensions = dimensions(dto.conditions) ?: return null
        val value = SmartListDefinition(
            // Stored as the current version: the upgrade happens here, once, and never at write.
            schemaVersion = SMART_LIST_SCHEMA_VERSION,
            scope = scope,
            conditions = SmartListConditions(
                yearFrom = dto.conditions.yearFrom,
                yearTo = dto.conditions.yearTo,
                minImdbRating = dto.conditions.minImdbRating,
                maxImdbRating = dto.conditions.maxImdbRating,
                limit = dto.conditions.limit,
                minMyRating = dto.conditions.minMyRating,
                watchState = dimensions.watchState,
                inWatchlist = dimensions.inWatchlist,
                liked = dimensions.liked,
                reviewed = dimensions.reviewed,
                genreIds = genres(dto),
                maxMyRating = dto.conditions.maxMyRating,
                unratedOnly = dto.conditions.unratedOnly,
                watchedWithinDays = dto.conditions.watchedWithinDays,
                addedWithinDays = dto.conditions.addedWithinDays,
                ratedWithinDays = dto.conditions.ratedWithinDays,
                inLibrary = dto.conditions.inLibrary,
                memberOfListId = dto.conditions.memberOfListId,
                showId = dto.conditions.showId,
                seasonNumber = dto.conditions.seasonNumber,
                animeOnly = dto.conditions.animeOnly,
            ),
        )
        return value.takeIf { it.isValid }
    }

    /** The four personal dimensions, read from v5 fields or upgraded from the legacy enum/flag. */
    private data class Dimensions(
        val watchState: SmartListWatchState,
        val inWatchlist: Boolean?,
        val liked: Boolean?,
        val reviewed: Boolean?,
    )

    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    private fun dimensions(conditions: SmartConditionDto): Dimensions? {
        val legacy = conditions.personalStatus?.takeIf { it.isNotBlank() }
        val legacyWatchState = when (legacy) {
            null, SmartListWatchState.ANY.raw -> SmartListWatchState.ANY
            "watchlist", "liked" -> SmartListWatchState.ANY
            else -> SmartListWatchState.fromRaw(legacy) ?: return null
        }
        val watchState = conditions.watchState?.let { raw ->
            SmartListWatchState.fromRaw(raw) ?: return null
        } ?: legacyWatchState
        val inWatchlist = conditions.inWatchlist ?: when (legacy) {
            "watchlist" -> true
            else -> null
        }
        val liked = conditions.liked ?: when (legacy) {
            "liked" -> true
            else -> null
        }
        val reviewed = conditions.reviewed
            ?: if (conditions.reviewedOnly == true) true else null
        return Dimensions(watchState, inWatchlist, liked, reviewed)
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
        val dimensions = dimensions(dto.conditions) ?: Dimensions(
            SmartListWatchState.ANY,
            null,
            null,
            null,
        )
        return SmartListDefinition(
            schemaVersion = SMART_LIST_SCHEMA_VERSION,
            scope = SmartListScope.fromRaw(dto.scope) ?: SmartListScope.WORKS,
            conditions = SmartListConditions(
                yearFrom = dto.conditions.yearFrom?.takeIf { it > 0 },
                yearTo = dto.conditions.yearTo?.takeIf { it > 0 },
                minImdbRating = dto.conditions.minImdbRating?.takeIf { it.isFinite() },
                maxImdbRating = dto.conditions.maxImdbRating?.takeIf { it.isFinite() },
                limit = dto.conditions.limit?.takeIf { it > 0 },
                minMyRating = dto.conditions.minMyRating?.takeIf { it.isFinite() },
                watchState = dimensions.watchState,
                inWatchlist = dimensions.inWatchlist,
                liked = dimensions.liked,
                reviewed = dimensions.reviewed,
                genreIds = genres(dto),
                maxMyRating = dto.conditions.maxMyRating?.takeIf { it.isFinite() },
                unratedOnly = dto.conditions.unratedOnly,
                watchedWithinDays = dto.conditions.watchedWithinDays?.takeIf { it > 0 },
                addedWithinDays = dto.conditions.addedWithinDays?.takeIf { it > 0 },
                ratedWithinDays = dto.conditions.ratedWithinDays?.takeIf { it > 0 },
                inLibrary = dto.conditions.inLibrary,
                memberOfListId = dto.conditions.memberOfListId?.takeIf { it > 0 },
                showId = dto.conditions.showId?.takeIf { it > 0 },
                seasonNumber = dto.conditions.seasonNumber?.takeIf { it in SMART_LIST_SEASON_RANGE },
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
