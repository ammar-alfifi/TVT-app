package com.alfifi.tvtracker.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alfifi.tvtracker.core.common.base.runCatchingCancellable
import com.alfifi.tvtracker.core.common.preference.AppPreferencesSource
import com.alfifi.tvtracker.core.common.preference.SpoilerProtectionSource
import com.alfifi.tvtracker.core.domain.model.CloudResult
import com.alfifi.tvtracker.core.domain.model.ContinueWatchingShow
import com.alfifi.tvtracker.core.domain.model.CustomList
import com.alfifi.tvtracker.core.domain.model.LibraryStats
import com.alfifi.tvtracker.core.domain.model.ListFolder
import com.alfifi.tvtracker.core.domain.repository.CloudBackupRepository
import com.alfifi.tvtracker.core.domain.repository.LibraryRepository
import com.alfifi.tvtracker.feature.library.data.ContinueWatchingPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Library hub state holder. The hub shows the counters, the continue-watching rail and the user's
 * lists; each pinned list reads its own rows on its own screen, so switching tabs no longer
 * re-subscribes the whole library.
 *
 * A failing stream never degrades into an empty screen: it flips [LibraryUiState.loadError] so the
 * screen can offer [refresh] instead of claiming the user has nothing saved.
 */
@HiltViewModel
@Suppress("TooManyFunctions") // one accessor per hub action keeps the screen wiring trivial.
class LibraryViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val cloudBackup: CloudBackupRepository,
    private val continueWatchingPreferences: ContinueWatchingPreferences,
    private val appPreferences: AppPreferencesSource,
    private val spoilerProtection: SpoilerProtectionSource,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val jobs = mutableListOf<Job>()

    /**
     * The hub as one stream, so a single write reaches the screen as one state.
     *
     * Every counter, list, folder and rail used to be its own collector writing [_uiState]; one
     * episode write invalidated several tables at once and the hub recomposed once per stream. The
     * five reads are folded into one `combine`, so the frame sees the whole hub as it is after the
     * write, and `distinctUntilChanged` drops a fold that changed nothing.
     */
    private val hubStream: Flow<Hub> = combine(
        combine(
            repository.observeStats(null),
            repository.observeLists(),
            repository.observeFolders(),
            combine(
                repository.observeContinueWatching(),
                continueWatchingPreferences.dismissed,
            ) { shows, dismissed -> shows.filterNot { it.isDismissedFromRail(dismissed) } },
            continueWatchingPreferences.collapsed,
        ) { stats, lists, folders, continueWatching, collapsed ->
            Hub(stats, lists, folders, continueWatching, collapsed)
        },
        combine(appPreferences.preferences, spoilerProtection.overrides) { prefs, overrides ->
            prefs.spoilerProtection to overrides
        },
    ) { hub, spoiler ->
        val (globalProtection, overrides) = spoiler
        // Every rail show is started by construction, so the started gate is already satisfied:
        // protection resolves to the per-series choice over the global preference.
        val protectedIds = hub.continueWatching
            .filter { show -> (overrides[show.mediaId] ?: globalProtection) }
            .map { it.mediaId }
            .toSet()
        hub.copy(spoilerProtectedIds = protectedIds)
    }.distinctUntilChanged()

    // Declared after the stream it subscribes to: a property declared below this `init` would still
    // be null when it runs.
    init {
        refresh()
    }

    /** Re-subscribes every stream; used both on first composition and by the error retry. */
    fun refresh() {
        jobs.forEach(Job::cancel)
        jobs.clear()
        // A new subscription is an unknown state again: the lists flag goes back to false with it,
        // or the hub could paint «لا قوائم ولا مجلدات بعد» over lists that have not arrived yet.
        _uiState.update { it.copy(loadError = false, loading = true, listsLoaded = false) }
        jobs += viewModelScope.launch {
            hubStream.catch { error ->
                if (error is CancellationException) throw error
                _uiState.update { it.copy(loadError = true, loading = false) }
            }.collect { hub ->
                _uiState.update {
                    it.copy(
                        stats = hub.stats,
                        lists = hub.lists,
                        listsLoaded = true,
                        folders = hub.folders,
                        continueWatching = hub.continueWatching,
                        continueWatchingCollapsed = hub.collapsed,
                        spoilerProtectedIds = hub.spoilerProtectedIds,
                        loading = false,
                    )
                }
            }
        }
    }

    private data class Hub(
        val stats: LibraryStats,
        val lists: List<CustomList>,
        val folders: List<ListFolder>,
        val continueWatching: List<ContinueWatchingShow>,
        val collapsed: Boolean,
        val spoilerProtectedIds: Set<Long> = emptySet(),
    )

    /**
     * Runs one hub write and announces its outcome: the success snackbar follows Room's
     * answer, never the tap. A refusal surfaces as [LibraryAnnouncement.WriteFailed].
     */
    private fun launchWrite(success: LibraryAnnouncement?, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                if (success != null) {
                    _uiState.update { it.copy(announcement = success) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _uiState.update { it.copy(announcement = LibraryAnnouncement.WriteFailed) }
            }
        }
    }

    /** The snackbar has shown the announcement; the next write needs a fresh one. */
    fun onAnnouncementShown() = _uiState.update { it.copy(announcement = null) }

    /** Folds or unfolds the continue-watching rail; the choice survives the next launch. */
    fun onContinueWatchingToggle() {
        val collapsed = !uiState.value.continueWatchingCollapsed
        _uiState.update { it.copy(continueWatchingCollapsed = collapsed) }
        launchWrite(null) { continueWatchingPreferences.setCollapsed(collapsed) }
    }

    /** Hides one show until another episode of it is watched. */
    fun onContinueWatchingDismiss(show: ContinueWatchingShow) {
        launchWrite(null) {
            continueWatchingPreferences.dismiss(show.mediaId, show.watchedEpisodes)
        }
    }

    /** Puts a dismissed show back on the rail (the snackbar's «تراجع»). */
    fun onContinueWatchingUndo(mediaId: Long) {
        launchWrite(null) { continueWatchingPreferences.restore(mediaId) }
    }

    fun onDeleteList(id: Long) {
        launchWrite(LibraryAnnouncement.ListDeleted) { repository.deleteList(id) }
    }

    /** Creates a folder inside [parentId] (null = top level) — the web's «إضافة مجلد». */
    fun onCreateFolder(name: String, parentId: Long?) {
        if (name.isBlank()) return
        launchWrite(LibraryAnnouncement.FolderCreated) {
            repository.createFolder(name.trim(), parentId)
        }
    }

    fun onRenameFolder(id: Long, name: String) {
        if (name.isBlank()) return
        launchWrite(null) { repository.renameFolder(id, name.trim()) }
    }

    /** Removes the folder only: its lists and sub-folders move up one level. */
    fun onDeleteFolder(id: Long) {
        launchWrite(LibraryAnnouncement.FolderDeleted) { repository.deleteFolder(id) }
    }

    fun onMoveListToFolder(listId: Long, folderId: Long?) {
        launchWrite(null) { repository.moveListToFolder(listId, folderId) }
    }

    /** Opens the share dialog for [list] and mints its live link behind it. */
    fun onShareList(list: CustomList) {
        _uiState.update {
            it.copy(
                shareListName = list.name,
                shareListId = list.shareId,
                shareLiveLink = null,
                sharePending = true,
                shareRevoking = false,
                shareRevoked = false,
                shareFailed = false,
            )
        }
        viewModelScope.launch {
            val link = runCatchingCancellable {
                (cloudBackup.publishListShare(list.name, list.shareId) as? CloudResult.Success)?.value
            }.getOrNull()
            _uiState.update {
                if (it.shareListId != list.shareId) {
                    it
                } else {
                    it.copy(shareLiveLink = link, sharePending = false, shareFailed = link == null)
                }
            }
        }
    }

    fun onShareDismiss() = _uiState.update {
        it.copy(
            shareListName = null,
            shareListId = null,
            shareLiveLink = null,
            sharePending = false,
            shareRevoking = false,
            shareRevoked = false,
            shareFailed = false,
        )
    }

    /** Stops the live link handed out for the open list; the result is reported, never assumed. */
    fun onRevokeShareLink() {
        val state = _uiState.value
        val listName = state.shareListName ?: return
        if (state.shareRevoking) return
        _uiState.update { it.copy(shareRevoking = true, shareFailed = false) }
        viewModelScope.launch {
            val revoked = runCatchingCancellable {
                cloudBackup.revokeListShare(listName, state.shareListId) is CloudResult.Success
            }.getOrDefault(false)
            _uiState.update { current ->
                if (current.shareListName != listName) {
                    current
                } else if (revoked) {
                    current.copy(
                        shareLiveLink = null,
                        shareRevoking = false,
                        shareRevoked = true,
                        shareFailed = false,
                    )
                } else {
                    current.copy(shareRevoking = false, shareFailed = true)
                }
            }
        }
    }
}
