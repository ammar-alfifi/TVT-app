package com.ammar.tvtracker.core.database.entity

import kotlinx.serialization.Serializable

@Serializable
data class ItemKey(
    val type: String,
    val mediaId: Int,
    val seasonNum: Int? = null,
    val episodeNum: Int? = null,
    val isMovieChar: Boolean = false,
    val personId: Int? = null,
) {
    fun encode(): String = when {
        type == "character" && personId != null && isMovieChar -> "character:$mediaId:$seasonNum:$personId:movie"
        type == "character" && personId != null -> "character:$mediaId:$seasonNum:$personId"
        type == "character" && isMovieChar -> "character:$mediaId:$seasonNum:movie"
        type == "character" -> "character:$mediaId:$seasonNum"
        type == "movie" -> "movie:$mediaId"
        seasonNum != null && episodeNum != null -> "tv:$mediaId:s$seasonNum:e$episodeNum"
        seasonNum != null -> "tv:$mediaId:s$seasonNum"
        else -> "tv:$mediaId"
    }

    companion object {
        fun decode(key: String): ItemKey? {
            val parts = key.split(":")
            return when {
                parts[0] == "character" && parts.size == 5 -> ItemKey("character", parts[1].toIntOrNull() ?: return null, seasonNum = parts[2].toIntOrNull(), personId = parts[3].toIntOrNull(), isMovieChar = true)
                parts[0] == "character" && parts.size == 4 -> {
                    if (parts[3] == "movie") ItemKey("character", parts[1].toIntOrNull() ?: return null, seasonNum = parts[2].toIntOrNull(), isMovieChar = true)
                    else ItemKey("character", parts[1].toIntOrNull() ?: return null, seasonNum = parts[2].toIntOrNull(), personId = parts[3].toIntOrNull())
                }
                parts[0] == "character" && parts.size == 3 -> ItemKey("character", parts[1].toIntOrNull() ?: return null, seasonNum = parts[2].toIntOrNull())
                parts[0] == "movie" -> ItemKey("movie", parts[1].toIntOrNull() ?: return null)
                parts[0] == "tv" && parts.size == 4 && parts[2].startsWith("s") && parts[3].startsWith("e") -> ItemKey("tv", parts[1].toIntOrNull() ?: return null, seasonNum = parts[2].drop(1).toIntOrNull(), episodeNum = parts[3].drop(1).toIntOrNull())
                parts[0] == "tv" && parts.size == 3 && parts[2].startsWith("s") -> ItemKey("tv", parts[1].toIntOrNull() ?: return null, seasonNum = parts[2].drop(1).toIntOrNull())
                parts.size == 2 -> ItemKey(parts[0], parts[1].toIntOrNull() ?: return null)
                parts.size == 1 -> ItemKey("tv", parts[0].toIntOrNull() ?: return null)
                else -> null
            }
        }
    }
}