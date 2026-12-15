package com.alfifi.tvtracker.feature.profile

import androidx.paging.PagingData
import com.alfifi.tvtracker.core.domain.model.BrowseFilters
import com.alfifi.tvtracker.core.domain.model.Genre
import com.alfifi.tvtracker.core.domain.model.MediaKind
import com.alfifi.tvtracker.core.domain.model.MediaSummary
import com.alfifi.tvtracker.core.domain.model.PersonDetail
import com.alfifi.tvtracker.core.domain.model.PersonSummary
import com.alfifi.tvtracker.core.domain.model.SearchResult
import com.alfifi.tvtracker.core.domain.model.WatchProvider
import com.alfifi.tvtracker.core.domain.repository.BrowseRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** People by id; everything the public profile never calls stays inert. */
internal class FakeBrowseRepository : BrowseRepository {

    val peopleById = mutableMapOf<Long, PersonSummary>()

    fun put(personId: Long, name: String, profilePath: String?) {
        peopleById[personId] = PersonSummary(
            id = personId,
            name = name,
            profilePath = profilePath,
            knownForDepartment = null,
        )
    }

    override fun browsePaging(filters: BrowseFilters): Flow<PagingData<MediaSummary>> =
        flowOf(PagingData.empty())

    override suspend fun refresh(filters: BrowseFilters) = Unit

    override suspend fun genres(kind: MediaKind): List<Genre> = emptyList()

    override suspend fun watchProviders(kind: MediaKind, region: String): List<WatchProvider> =
        emptyList()

    override suspend fun search(query: String): List<SearchResult> = emptyList()

    override suspend fun personDetail(personId: Long): PersonDetail =
        PersonDetail(
            person = peopleById[personId]
                ?: PersonSummary(
                    id = personId,
                    name = "Person $personId",
                    profilePath = null,
                    knownForDepartment = null,
                ),
            biography = null,
            birthday = null,
            placeOfBirth = null,
            credits = emptyList(),
        )
}
