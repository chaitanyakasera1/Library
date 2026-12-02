package com.cny.library.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cny.library.AppContainer
import com.cny.library.ui.auth.AuthViewModel
import com.cny.library.ui.auth.LoginScreen
import com.cny.library.ui.auth.SignupScreen
import com.cny.library.ui.reader.ReaderScreen
import com.cny.library.ui.reader.ReaderViewModel
import com.cny.library.ui.settings.SettingsScreen
import com.cny.library.ui.shelf.ShelfScreen
import com.cny.library.ui.shelf.ShelfViewModel
import kotlinx.coroutines.flow.StateFlow

object Routes {
    const val LOGIN = "login"
    const val SIGNUP = "signup"
    const val SHELF = "shelf"
    const val SETTINGS = "settings"
    const val BOOK_ID = "bookId"
    const val READER = "reader/{$BOOK_ID}"
    fun reader(bookId: String) = "reader/$bookId"
}

/**
 * @param incomingPdfs PDFs shared to / opened with the app from elsewhere. They're imported once
 *   the user is on the shelf (i.e. after logging in, if needed), then [onIncomingPdfsHandled] runs.
 */
@Composable
fun LibraryNavHost(
    container: AppContainer,
    incomingPdfs: StateFlow<List<Uri>>,
    onIncomingPdfsHandled: () -> Unit,
) {
    val navController = rememberNavController()
    val startDestination = remember {
        if (container.authRepository.currentUser.value != null) Routes.SHELF else Routes.LOGIN
    }
    val pendingPdfs by incomingPdfs.collectAsStateWithLifecycle()
    val user by container.authRepository.currentUser.collectAsStateWithLifecycle()

    // A PDF shared while the app is already open somewhere else (e.g. in the reader):
    // go back to the shelf so it gets imported there.
    LaunchedEffect(pendingPdfs, user) {
        if (pendingPdfs.isNotEmpty() && user != null &&
            navController.currentDestination?.route != Routes.SHELF
        ) {
            if (!navController.popBackStack(Routes.SHELF, inclusive = false)) {
                navController.goToShelf()
            }
        }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Routes.LOGIN) {
            LoginScreen(
                viewModel = viewModel { AuthViewModel(container.authRepository) },
                onLoggedIn = { navController.goToShelf() },
                onSignupClick = { navController.navigate(Routes.SIGNUP) { launchSingleTop = true } },
            )
        }
        composable(Routes.SIGNUP) {
            SignupScreen(
                viewModel = viewModel { AuthViewModel(container.authRepository) },
                onSignedUp = { navController.goToShelf() },
                onLoginClick = {
                    if (!navController.popBackStack(Routes.LOGIN, inclusive = false)) {
                        navController.navigate(Routes.LOGIN) {
                            popUpTo(Routes.SIGNUP) { inclusive = true }
                        }
                    }
                },
            )
        }
        composable(Routes.SHELF) {
            val shelfViewModel = viewModel {
                ShelfViewModel(container.shelfRepository, container.authRepository)
            }
            LaunchedEffect(pendingPdfs) {
                if (pendingPdfs.isNotEmpty()) {
                    shelfViewModel.addPdfs(pendingPdfs, openIfSingle = true)
                    onIncomingPdfsHandled()
                }
            }
            LaunchedEffect(shelfViewModel) {
                shelfViewModel.openBook.collect { book ->
                    navController.navigate(Routes.reader(book.id)) { launchSingleTop = true }
                }
            }
            ShelfScreen(
                viewModel = shelfViewModel,
                onOpenBook = { book -> navController.navigate(Routes.reader(book.id)) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                onLoggedOut = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                preferences = container.readerPreferences,
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            route = Routes.READER,
            arguments = listOf(navArgument(Routes.BOOK_ID) { type = NavType.StringType }),
        ) {
            ReaderScreen(
                viewModel = viewModel {
                    ReaderViewModel(
                        createSavedStateHandle(),
                        container.shelfRepository,
                        container.readerPreferences,
                    )
                },
                onBack = { navController.popBackStack() },
            )
        }
    }
}

private fun NavHostController.goToShelf() {
    navigate(Routes.SHELF) {
        popUpTo(graph.id) { inclusive = true }
    }
}
