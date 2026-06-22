package com.ammar.tvtracker.core.database.entity

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class ItemDetails(
    val overview: String? = null,
    val voteAverage: Double? = null,
    val voteCount: Int? = null,
    val releaseDate: String? = null,
    val genreNames: List<String> = emptyList(),
    val networkName: String? = null,
    val runtime: Int? = null,
    val seriesName: String? = null,
    val adult: Boolean = false,
    val imdbId: String? = null,
    val imdbRating: String? = null,
    val imdbVotes: String? = null,
    val audience: String? = null,
    val episodeCount: Int? = null,
    val seasonCount: Int? = null,
    val characterName: String? = null,
    val characterWorkName: String? = null,
    val actorName: String? = null,
    val stillPath: String? = null,
) {
    fun toJson(): String = Json.encodeToString(this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun fromJson(jsonString: String?): ItemDetails {
            if (jsonString.isNullOrBlank()) return ItemDetails()
            return try {
                json.decodeFromString(jsonString)
            } catch (e: Exception) {
                ItemDetails()
            }
        }
    }
}
