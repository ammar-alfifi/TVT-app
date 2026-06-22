package com.ammar.tvtracker.auth

import androidx.compose.runtime.*
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val authState by viewModel.authState.collectAsState()
    var isLogin by remember { mutableStateOf(true) }

    LaunchedEffect(authState.isLoggedIn) {
        if (authState.isLoggedIn) onAuthSuccess()
    }

    if (isLogin) {
        LoginScreen(
            onLogin = { username, password ->
                viewModel.login(username, password)
            },
            onSwitchToRegister = { isLogin = false },
            isLoading = authState.isLoading,
            error = authState.error,
        )
    } else {
        RegisterScreen(
            onRegister = { username, password ->
                viewModel.register(username, password)
            },
            onSwitchToLogin = { isLogin = true },
            isLoading = authState.isLoading,
            error = authState.error,
        )
    }
}
