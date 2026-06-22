package com.ammar.tvtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.ammar.tvtracker.auth.AuthRepository
import com.ammar.tvtracker.core.datastore.AppSettings
import com.ammar.tvtracker.core.datastore.UserPreferences
import com.ammar.tvtracker.core.ui.theme.TVTrackerTheme
import com.ammar.tvtracker.navigation.AppScaffold
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var userPreferences: UserPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by userPreferences.settings.collectAsState(initial = AppSettings())
            TVTrackerTheme(darkTheme = settings.isDarkMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    var isLoggedIn by remember { mutableStateOf(false) }
                    var isChecking by remember { mutableStateOf(true) }

                    LaunchedEffect(Unit) {
                        authRepository.checkSession()
                    }

                    val authState by authRepository.authState.collectAsState()

                    LaunchedEffect(authState.isLoggedIn) {
                        isLoggedIn = authState.isLoggedIn
                        isChecking = false
                    }

                    if (!isChecking) {
                        AppScaffold(isLoggedIn = isLoggedIn)
                    }
                }
            }
        }
    }
}
