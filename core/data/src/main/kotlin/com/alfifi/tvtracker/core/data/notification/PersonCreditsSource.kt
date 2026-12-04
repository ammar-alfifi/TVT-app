package com.alfifi.tvtracker.core.data.notification

import com.alfifi.tvtracker.core.domain.notification.PersonCredit
import com.alfifi.tvtracker.core.network.api.TmdbApi
import javax.inject.Inject
import javax.inject.Singleton

/** Credits source for the people detector; the network DTO never reaches detection rules. */
interface PersonCreditsSource {
    suspend fun credits(personId: Long): List<PersonCredit>
}

@Singleton
class TmdbPersonCreditsSource @Inject constructor(
    private val api: TmdbApi,
) : PersonCreditsSource {
    override suspend fun credits(personId: Long): List<PersonCredit> {
        val credits = api.person(personId).combinedCredits ?: return emptyList()
        return (credits.cast + credits.crew)
            .distinctBy { it.id }
            .mapNotNull { media ->
                val title = media.title ?: media.name ?: return@mapNotNull null
                PersonCredit(
                    id = media.id,
                    title = title,
                    mediaType = media.mediaType?.takeIf { it == MOVIE || it == TV } ?: TV,
                    artPath = media.posterPath,
                    releaseDate = media.releaseDate ?: media.firstAirDate,
                )
            }
    }

    private companion object {
        const val MOVIE = "movie"
        const val TV = "tv"
    }
}
