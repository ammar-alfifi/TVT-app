package com.ammar.tvtracker.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.ammar.tvtracker.auth.AuthScreen
import com.ammar.tvtracker.browse.BrowseScreen
import com.ammar.tvtracker.details.DetailsScreen
import com.ammar.tvtracker.listdetail.ListDetailScreen
import com.ammar.tvtracker.notifications.NotificationsScreen
import com.ammar.tvtracker.profile.ProfileScreen
import com.ammar.tvtracker.search.SearchScreen
import com.ammar.tvtracker.settings.SettingsScreen

object PersonSearchData {
    var personId: Int? = null
    var personName: String = ""

    fun consume(): Pair<Int?, String> {
        val id = personId
        val name = personName
        personId = null
        personName = ""
        return Pair(id, name)
    }
}

object Routes {
    const val AUTH = "auth"
    const val BROWSE = "browse"
    const val SEARCH = "search"
    const val DETAILS = "details/{mediaType}/{mediaId}"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val NOTIFICATIONS = "notifications"
    const val LIST_DETAIL = "list/{listId}"

    fun details(mediaType: String, mediaId: Int) = "details/$mediaType/$mediaId"
    fun listDetail(listId: String) = "list/$listId"
}

@Composable
fun NavGraph(
    navController: NavHostController,
    isLoggedIn: Boolean,
) {
    NavHost(
        navController = navController,
        startDestination = if (isLoggedIn) Routes.BROWSE else Routes.AUTH,
    ) {
        composable(Routes.AUTH) {
            AuthScreen(
                onAuthSuccess = {
                    navController.navigate(Routes.BROWSE) {
                        popUpTo(Routes.AUTH) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.BROWSE) {
            BrowseScreen(
                onMediaClick = { item ->
                    navController.navigate(
                        Routes.details(item.mediaType.name.lowercase(), item.id)
                    )
                },
            )
        }
        composable(Routes.SEARCH) {
            SearchScreen(
                onMediaClick = { item ->
                    navController.navigate(
                        Routes.details(item.mediaType.name.lowercase(), item.id)
                    )
                },
            )
        }
        composable(
            route = Routes.DETAILS,
            arguments = listOf(
                navArgument("mediaType") { type = NavType.StringType },
                navArgument("mediaId") { type = NavType.IntType },
            ),
        ) { backStackEntry ->
            val mediaType = backStackEntry.arguments?.getString("mediaType") ?: "movie"
            val mediaId = backStackEntry.arguments?.getInt("mediaId") ?: 0
            DetailsScreen(
                mediaType = mediaType,
                mediaId = mediaId,
                onBack = { navController.popBackStack() },
                onMediaClick = { item ->
                    navController.navigate(Routes.details(item.mediaType.name.lowercase(), item.id))
                },
                onPersonSearchClick = { personId, personName ->
                    PersonSearchData.personId = personId
                    PersonSearchData.personName = personName
                    navController.navigate(Routes.SEARCH)
                },
            )
        }
        composable(Routes.PROFILE) {
            ProfileScreen(
                onMediaClick = { mediaType, mediaId ->
                    navController.navigate(Routes.details(mediaType, mediaId))
                },
                onSettingsClick = { navController.navigate(Routes.SETTINGS) },
                onNotificationsClick = { navController.navigate(Routes.NOTIFICATIONS) },
                onListClick = { listId ->
                    navController.navigate(Routes.listDetail(listId))
                },
            )
        }
        composable(
            route = Routes.LIST_DETAIL,
            arguments = listOf(navArgument("listId") { type = NavType.StringType }),
        ) { backStackEntry ->
            val listId = backStackEntry.arguments?.getString("listId") ?: return@composable
            ListDetailScreen(
                listId = listId,
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.NOTIFICATIONS) {
            NotificationsScreen(
                onBack = { navController.popBackStack() },
            )
        }
    }
}
