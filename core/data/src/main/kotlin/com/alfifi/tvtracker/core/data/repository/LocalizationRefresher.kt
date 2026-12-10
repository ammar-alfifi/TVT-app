package com.alfifi.tvtracker.core.data.repository

import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.data.util.mapParallel
import com.alfifi.tvtracker.core.domain.repository.LibrarySnapshotStore
import com.alfifi.tvtracker.core.domain.repository.TitleLocalizationRepository
import com.alfifi.tvtracker.core.domain.repository.TitleSnapshotSource
import com.alfifi.tvtracker.core.network.TmdbLanguage
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Rewrites the library's stored titles and artwork in the language the user is reading now.
 *
 * Reading goes through the details cache, so the payload fetched here is exactly the one the
 * details screen would need — the refresh warms that cache instead of doubling the work. Failures
 * are per row: the row keeps its stored text and is retried on the next pass.
 */
@Singleton
class LocalizationRefresher @Inject constructor(
    private val store: LibrarySnapshotStore,
    private val snapshots: TitleSnapshotSource,
) : TitleLocalizationRepository {

    override suspend fun refreshLibrary(limit: Int): Int {
        val language = TmdbLanguage.title
        val stale = store.staleRows(language, limit.coerceAtLeast(1))
        val results = stale.mapParallel(REFRESH_CONCURRENCY) { row ->
            val snapshot = runCatchingCancellable {
                snapshots.snapshot(row.mediaType, row.mediaId)
            }.getOrNull() ?: return@mapParallel false
            val title = snapshot.title.takeIf { it.isNotBlank() && it != UNKNOWN_TITLE }
                ?: return@mapParallel false
            runCatchingCancellable {
                store.updateLocalized(
                    mediaId = row.mediaId,
                    mediaType = row.mediaType,
                    title = title,
                    posterPath = snapshot.posterPath,
                    backdropPath = snapshot.backdropPath,
                    language = language,
                    releaseDate = snapshot.releaseDate,
                    runtimeMinutes = snapshot.runtimeMinutes,
                    genreIds = snapshot.genreIds.takeIf { it.isNotEmpty() }?.joinToString(","),
                    originCountries = snapshot.originCountries.takeIf { it.isNotEmpty() }
                        ?.joinToString(","),
                    originalLanguage = snapshot.originalLanguage,
                )
            }.onFailure { Timber.w(it, "تعذّر تحديث لغة المكتبة للعنوان %s", row.mediaId) }
                .isSuccess
        }
        return results.count { it }
    }

    private companion object {
        /** The mapper's placeholder when TMDB has no name at all — never write it to a row. */
        const val UNKNOWN_TITLE = "—"

        /**
         * Rows fetched at once. One at a time took 53s to repair the 58 rows a restore leaves
         * unnamed on the emulator; the rows are independent, so they go out together.
         */
        const val REFRESH_CONCURRENCY = 6
    }
}
