package com.ammar.tvtracker.auth

import com.ammar.tvtracker.core.database.AppDatabase
import com.ammar.tvtracker.core.database.dao.UserDao
import com.ammar.tvtracker.core.database.entity.UserEntity
import com.ammar.tvtracker.core.util.TVTrackerLogger
import com.ammar.tvtracker.sync.SyncRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class AuthState(
    val isLoggedIn: Boolean = false,
    val username: String = "",
    val isLoading: Boolean = false,
    val error: String? = null,
)

@Singleton
class AuthRepository @Inject constructor(
    private val userDao: UserDao,
    private val db: AppDatabase,
    private val syncRepository: SyncRepository,
) {
    private val _authState = MutableStateFlow(AuthState())
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    suspend fun checkSession() {
        val user = userDao.get()
        if (user != null && user.username.isNotBlank()) {
            _authState.value = AuthState(isLoggedIn = true, username = user.username)
            TVTrackerLogger.i("Session restored for: ${user.username}")
        }
    }

    suspend fun login(username: String, password: String): Boolean {
        _authState.value = _authState.value.copy(isLoading = true, error = null)
        try {
            val existingUser = userDao.get()
            val passwordHash = hashPassword(password)

            if (existingUser == null) {
                var syncCode = syncRepository.getSyncCode()
                if (syncCode != null && username.equals(syncRepository.getUsername(), ignoreCase = true)) {
                    syncRepository.saveUsername(username)
                    val restored = syncRepository.restore(password)
                    if (restored) {
                        _authState.value = AuthState(isLoggedIn = true, username = username)
                        TVTrackerLogger.i("Cloud login restored (local sync code): $username")
                        return true
                    }
                }
                syncCode = syncRepository.lookupSyncCode(username)
                if (syncCode != null) {
                    syncRepository.saveSyncCode(syncCode)
                    syncRepository.saveUsername(username)
                    val restored = syncRepository.restore(password)
                    if (restored) {
                        _authState.value = AuthState(isLoggedIn = true, username = username)
                        TVTrackerLogger.i("Cloud login restored (index): $username")
                        return true
                    }
                    _authState.value = _authState.value.copy(
                        isLoading = false,
                        error = "كلمة المرور غير صحيحة",
                    )
                    return false
                }
                _authState.value = _authState.value.copy(
                    isLoading = false,
                    error = "لا يوجد حساب. يرجى إنشاء حساب جديد.",
                )
                return false
            }

            if (existingUser.passwordHash != passwordHash) {
                _authState.value = _authState.value.copy(
                    isLoading = false,
                    error = "كلمة المرور غير صحيحة",
                )
                return false
            }

            _authState.value = AuthState(isLoggedIn = true, username = username)
            TVTrackerLogger.i("User logged in: $username")
            return true
        } catch (e: Exception) {
            TVTrackerLogger.e("Login failed", e)
            _authState.value = _authState.value.copy(
                isLoading = false,
                error = "فشل تسجيل الدخول: ${e.message}",
            )
            return false
        }
    }

    suspend fun register(username: String, password: String): Boolean {
        _authState.value = _authState.value.copy(isLoading = true, error = null)

        if (password.length < 6) {
            _authState.value = _authState.value.copy(
                isLoading = false,
                error = "كلمة المرور يجب أن تكون 6 أحرف على الأقل",
            )
            return false
        }

        try {
            val existing = userDao.get()
            if (existing != null && existing.username.isNotBlank()) {
                _authState.value = _authState.value.copy(
                    isLoading = false,
                    error = "يوجد حساب مسجل بالفعل. سجل دخول بدلاً من ذلك.",
                )
                return false
            }

            val passwordHash = hashPassword(password)
            val user = UserEntity(
                username = username,
                passwordHash = passwordHash,
                createdAt = System.currentTimeMillis(),
            )
            userDao.insert(user)
            syncRepository.saveUsername(username)

            val registered = syncRepository.register(username, password)
            if (!registered) {
                TVTrackerLogger.w("Cloud registration failed, local data saved")
            }

            _authState.value = AuthState(isLoggedIn = true, username = username)
            TVTrackerLogger.i("User registered: $username")

            return true
        } catch (e: Exception) {
            TVTrackerLogger.e("Registration failed", e)
            _authState.value = _authState.value.copy(
                isLoading = false,
                error = "فشل إنشاء الحساب: ${e.message}",
            )
            return false
        }
    }

    suspend fun logout() {
        withContext(Dispatchers.IO) { db.clearAllTables() }
        _authState.value = AuthState()
        TVTrackerLogger.i("User logged out, all data cleared")
    }

    private fun hashPassword(password: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(password.toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }
}
