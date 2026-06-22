package com.ammar.tvtracker.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ammar.tvtracker.core.datastore.AppSettings
import com.ammar.tvtracker.core.datastore.UserPreferences
import com.ammar.tvtracker.sync.BackupRepository
import com.ammar.tvtracker.sync.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SettingsEvent {
    data object ExportSuccess : SettingsEvent
    data class ExportFailed(val error: String) : SettingsEvent
    data object ImportSuccess : SettingsEvent
    data class ImportFailed(val error: String) : SettingsEvent
    data object ClearCacheSuccess : SettingsEvent
    data class ClearCacheFailed(val error: String) : SettingsEvent
    data object SyncBackupSuccess : SettingsEvent
    data class SyncBackupFailed(val error: String) : SettingsEvent
    data object SyncRestoreSuccess : SettingsEvent
    data class SyncRestoreFailed(val error: String) : SettingsEvent
    data class SyncRegisterSuccess(val username: String) : SettingsEvent
    data class SyncRegisterFailed(val error: String) : SettingsEvent
    data class SyncLoginSuccess(val username: String) : SettingsEvent
    data object SyncLoginWrongPassword : SettingsEvent
    data class SyncLoginFailed(val error: String) : SettingsEvent
    data object SyncLogoutSuccess : SettingsEvent
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userPreferences: UserPreferences,
    private val backupRepository: BackupRepository,
    private val syncRepository: SyncRepository,
) : ViewModel() {
    val settings: StateFlow<AppSettings> = userPreferences.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _events = MutableSharedFlow<SettingsEvent>()
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { userPreferences.setDarkMode(enabled) }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferences.setAnimationsEnabled(enabled) }
    }

    fun setPosterLanguage(lang: String) {
        viewModelScope.launch { userPreferences.setPosterLanguage(lang) }
    }

    fun setTitleLanguage(lang: String) {
        viewModelScope.launch { userPreferences.setTitleLanguage(lang) }
    }

    fun setRatingScale(scale: Int) {
        viewModelScope.launch { userPreferences.setRatingScale(scale) }
    }

    fun exportData(uri: Uri) {
        viewModelScope.launch {
            val success = backupRepository.exportData(uri)
            _events.emit(if (success) SettingsEvent.ExportSuccess else SettingsEvent.ExportFailed("فشل تصدير البيانات"))
        }
    }

    fun importData(uri: Uri) {
        viewModelScope.launch {
            val success = backupRepository.importData(uri)
            _events.emit(if (success) SettingsEvent.ImportSuccess else SettingsEvent.ImportFailed("فشل استيراد البيانات"))
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val success = backupRepository.clearCache()
            _events.emit(if (success) SettingsEvent.ClearCacheSuccess else SettingsEvent.ClearCacheFailed("فشل مسح البيانات المؤقتة"))
        }
    }

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncUsername = MutableStateFlow(syncRepository.getUsername())
    val syncUsername: StateFlow<String?> = _syncUsername.asStateFlow()

    private val _isSyncAuthenticated = MutableStateFlow(syncRepository.isAuthenticated())
    val isSyncAuthenticated: StateFlow<Boolean> = _isSyncAuthenticated.asStateFlow()

    fun setSyncUsername(username: String) {
        viewModelScope.launch {
            syncRepository.saveUsername(username)
            _syncUsername.value = username
        }
    }

    fun syncBackup() {
        viewModelScope.launch {
            _isSyncing.value = true
            val success = syncRepository.backup(false)
            _isSyncing.value = false
            _events.emit(if (success) SettingsEvent.SyncBackupSuccess else SettingsEvent.SyncBackupFailed("فشل رفع البيانات"))
        }
    }

    fun syncRestore() {
        viewModelScope.launch {
            _isSyncing.value = true
            val success = syncRepository.restore()
            _isSyncing.value = false
            if (success) {
                _events.emit(SettingsEvent.SyncRestoreSuccess)
            } else {
                _events.emit(SettingsEvent.SyncRestoreFailed("فشل جلب البيانات"))
            }
        }
    }

    fun syncRestoreWithCode(syncCode: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            syncRepository.saveSyncCode(syncCode)
            _isSyncAuthenticated.value = true
            val success = syncRepository.restore()
            _isSyncing.value = false
            if (success) {
                syncRepository.schedulePeriodicBackup()
                _events.emit(SettingsEvent.SyncRestoreSuccess)
            } else {
                syncRepository.clearSyncCode()
                _isSyncAuthenticated.value = false
                _events.emit(SettingsEvent.SyncRestoreFailed("فشل جلب البيانات"))
            }
        }
    }

    fun syncRegister(username: String, password: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            val success = syncRepository.register(username, password)
            _isSyncing.value = false
            if (success) {
                _isSyncAuthenticated.value = true
                _syncUsername.value = username
                syncRepository.schedulePeriodicBackup()
                _events.emit(SettingsEvent.SyncRegisterSuccess(username))
            } else {
                _events.emit(SettingsEvent.SyncRegisterFailed("فشل إنشاء الحساب"))
            }
        }
    }

    fun syncLogin(username: String, password: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            val syncCode = syncRepository.lookupSyncCode(username)
            if (syncCode == null) {
                _isSyncing.value = false
                _events.emit(SettingsEvent.SyncLoginFailed("لم يتم العثور على حساب بهذا الاسم في السحابة"))
                return@launch
            }
            syncRepository.saveUsername(username)
            syncRepository.saveSyncCode(syncCode)
            _isSyncAuthenticated.value = true
            _syncUsername.value = username
            val success = syncRepository.restore(password)
            _isSyncing.value = false
            if (success) {
                syncRepository.schedulePeriodicBackup()
                _events.emit(SettingsEvent.SyncLoginSuccess(username))
            } else {
                syncRepository.clearSyncCode()
                _isSyncAuthenticated.value = false
                _events.emit(SettingsEvent.SyncLoginWrongPassword)
            }
        }
    }

    fun syncLogout() {
        syncRepository.cancelPeriodicBackup()
        syncRepository.clearSyncCode()
        _isSyncAuthenticated.value = false
        _syncUsername.value = null
        viewModelScope.launch { _events.emit(SettingsEvent.SyncLogoutSuccess) }
    }
}
