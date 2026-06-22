package com.ammar.tvtracker.listdetail

import com.ammar.tvtracker.core.database.entity.ItemKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ListItemData(
    val key: ItemKey,
    val title: String,
    val posterPath: String? = null,
    val overview: String? = null,
    val voteAverage: Double? = null,
    val voteCount: Int? = null,
    val year: String? = null,
    val mediaType: String = "tv",
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val genres: List<String> = emptyList(),
    val runtime: Int? = null,
    val episodeRuntime: Int? = null,
    val networkName: String? = null,
    val networkLogo: String? = null,
    val episodeCount: Int? = null,
    val seasonCount: Int? = null,
    val stillPath: String? = null,
    val seriesName: String? = null,
    val secondaryPosterPath: String? = null,
    val characterName: String? = null,
    val workName: String? = null,
    val workMediaType: String? = null,
    val actorName: String? = null,
) {
    val posterUrl: String?
        get() = posterPath?.let {
            if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/w342$it"
        }
    val stillUrl: String?
        get() = stillPath?.let {
            if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/w500$it"
        }
    val secondaryPosterUrl: String?
        get() = secondaryPosterPath?.let {
            if (it.startsWith("http")) it else "https://image.tmdb.org/t/p/w342$it"
        }
}

data class SearchResultItem(
    val id: Int,
    val title: String,
    val posterPath: String? = null,
    val year: String? = null,
    val mediaType: String = "tv",
)

data class DetailsConfig(
    val title: Boolean = true,
    val summary: Boolean = false,
    val rating: Boolean = true,
    val audience: Boolean = false,
    val duration: Boolean = true,
    val personalRating: Boolean = true,
    val date: Boolean = true,
    val genres: Boolean = false,
    val network: Boolean = true,
    val seasonNumber: Boolean = false,
    val episodeNumber: Boolean = false,
    val showSeriesName: Boolean = true,
    val episodeCount: Boolean = false,
    val seasonCount: Boolean = false,
    val order: Boolean = false,
    val characterName: Boolean = true,
    val characterWorkName: Boolean = true,
    val actorName: Boolean = true,
    val still: Boolean = false,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(raw: String): DetailsConfig {
            return try {
                val obj = json.parseToJsonElement(raw).jsonObject
                fun bool(key: String, default: Boolean) = try { obj[key]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: default } catch (_: Exception) { default }
                DetailsConfig(
                    title = bool("title", true),
                    summary = bool("summary", false),
                    rating = bool("rating", true),
                    audience = bool("audience", false),
                    duration = bool("duration", true),
                    personalRating = bool("personalRating", true),
                    date = bool("date", true),
                    genres = bool("genres", false),
                    network = bool("network", true),
                    seasonNumber = bool("seasonNumber", false),
                    episodeNumber = bool("episodeNumber", false),
                    showSeriesName = bool("showSeriesName", true),
                    episodeCount = bool("episodeCount", false),
                    seasonCount = bool("seasonCount", false),
                    order = bool("order", false),
                    characterName = bool("characterName", true),
                    characterWorkName = bool("characterWorkName", true),
                    actorName = bool("actorName", true),
                    still = bool("still", false),
                )
            } catch (_: Exception) { DetailsConfig() }
        }
    }
}
