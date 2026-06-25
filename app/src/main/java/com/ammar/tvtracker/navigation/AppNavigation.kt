package com.ammar.tvtracker.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors

data class BottomNavItem(
    val label: String,
    val icon: ImageVector,
    val route: String,
)

val bottomNavItems = listOf(
    BottomNavItem("\u062A\u0635\u0641\u062D", Icons.Default.Home, Routes.BROWSE),
    BottomNavItem("\u0628\u062D\u062B", Icons.Default.Search, Routes.SEARCH),
    BottomNavItem("\u0627\u0644\u0645\u0644\u0641 \u0627\u0644\u0634\u062E\u0635\u064A", Icons.Default.Person, Routes.PROFILE),
)

@Composable
fun AppScaffold(
    isLoggedIn: Boolean,
    navController: NavHostController = rememberNavController(),
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in listOf(Routes.BROWSE, Routes.SEARCH, Routes.PROFILE)

    Scaffold(
        bottomBar = {
            AnimatedVisibility(visible = showBottomBar) {
                NavigationBar(
                    containerColor = CinematiqueColors.CosmicBlack,
                    tonalElevation = 0.dp,
                ) {
                    bottomNavItems.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route,
                            onClick = {
                                if (currentRoute != item.route) {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.startDestinationId)
                                        launchSingleTop = true
                                    }
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = CinematiqueColors.ActiveAccent,
                                selectedTextColor = CinematiqueColors.ActiveAccent,
                                indicatorColor = CinematiqueColors.ActiveAccent.copy(alpha = 0.05f),
                                unselectedIconColor = CinematiqueColors.SlateSilver,
                                unselectedTextColor = CinematiqueColors.SlateSilver,
                            ),
                        )
                    }
                }
            }
        },
        containerColor = CinematiqueColors.CosmicBlack,
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .background(CinematiqueColors.CosmicBlack),
        ) {
            NavGraph(
                navController = navController,
                isLoggedIn = isLoggedIn,
            )
        }
    }
}
