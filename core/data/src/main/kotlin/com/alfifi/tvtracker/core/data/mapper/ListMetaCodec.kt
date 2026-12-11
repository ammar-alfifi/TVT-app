package com.alfifi.tvtracker.core.data.mapper

import com.alfifi.tvtracker.core.domain.model.ListMeta
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Reads and writes `custom_list_items.metaJson`.
 *
 * The web resolves a card's rating, year, genres, runtime, network and counts from TMDB and OMDb
 * every time it draws the grid, so it never stored them. The app captures the same values once
 * during enrichment and keeps them here, which is what lets an offline list draw the web's card.
 *
 * Short keys keep the column small — a list of a thousand items pays for this on every read.
 * Unreadable JSON degrades to `null`, never to a crash: a card without chips is better than a list
 * that will not open.
 *
 * The column carries three states, and the difference between the first two is what lets a list
 * that predates this column be repaired instead of ignored:
 * - `NULL` — never resolved since the column existed, so enrichment still has to visit the row;
 * - [NONE] — resolved, and the item genuinely has nothing to keep (a person, a bare work), so the
 *   row must not be visited again;
 * - JSON — resolved with values.
 */
object ListMetaCodec {

    /**
     * Written for a row that was resolved but has no metadata of its own. Enrichment looks for
     * `metaJson IS NULL`, so this marker is what stops a person from being re-fetched on every
     * open.
     */
    const val NONE = ""

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = false
    }

    /** True when there is nothing worth storing — the check [encode] and its callers share. */
    fun isAbsent(meta: ListMeta?): Boolean = meta == null || meta.isEmpty

    /** The stored form; [NONE] for an empty meta so the column never holds `{}`. */
    fun encode(meta: ListMeta?): String {
        val present = meta?.takeUnless { it.isEmpty } ?: return NONE
        return json.encodeToString(
            ListMetaDto(
                rating = present.rating,
                votes = present.votes,
                year = present.year,
                runtime = present.runtimeMinutes,
                network = present.network,
                episodes = present.episodeCount,
                seasons = present.seasonCount,
                genres = present.genres.takeIf { it.isNotEmpty() },
                genreIds = present.genreIds.takeIf { it.isNotEmpty() },
                overview = present.overview,
                still = present.stillPath,
                adult = present.isAdult.takeIf { it },
                age = present.ageRating,
                origin = present.originCountries.takeIf { it.isNotEmpty() },
                lang = present.originalLanguage,
            ),
        )
    }

    /** The stored form back to the domain model; null when absent or unreadable. */
    fun decode(raw: String?): ListMeta? =
        if (raw.isNullOrBlank()) {
            null
        } else {
            runCatching { json.decodeFromString<ListMetaDto>(raw) }.getOrNull()?.let { dto ->
                ListMeta(
                    rating = dto.rating,
                    votes = dto.votes,
                    year = dto.year,
                    runtimeMinutes = dto.runtime,
                    network = dto.network,
                    episodeCount = dto.episodes,
                    seasonCount = dto.seasons,
                    genres = dto.genres.orEmpty(),
                    genreIds = dto.genreIds.orEmpty(),
                    overview = dto.overview,
                    stillPath = dto.still,
                    isAdult = dto.adult == true,
                    ageRating = dto.age,
                    originCountries = dto.origin.orEmpty(),
                    originalLanguage = dto.lang,
                )
            }
        }
}

@Serializable
private data class ListMetaDto(
    val rating: Double? = null,
    val votes: Int? = null,
    val year: Int? = null,
    val runtime: Int? = null,
    val network: String? = null,
    val episodes: Int? = null,
    val seasons: Int? = null,
    val genres: List<String>? = null,
    val genreIds: List<Int>? = null,
    val overview: String? = null,
    val still: String? = null,
    val adult: Boolean? = null,
    val age: String? = null,
    /** Added with the anime classification: raw origin countries, so a list row can classify offline. */
    val origin: List<String>? = null,
    val lang: String? = null,
)
