package com.ammar.tvtracker.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {
    val authState: StateFlow<AuthState> = authRepository.authState

    fun login(username: String, password: String) {
        viewModelScope.launch { authRepository.login(username, password) }
    }

    fun register(username: String, password: String) {
        viewModelScope.launch { authRepository.register(username, password) }
    }
}
