package com.cny.library.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.cny.library.ui.shelf.ShelfScreen
import com.cny.library.ui.shelf.ShelfViewModel

object Routes {
    const val LOGIN = "login"
    const val SIGNUP = "signup"
    const val SHELF = "shelf"
    const val BOOK_ID = "bookId"
    const val READER = "reader/{$BOOK_ID}"
    fun reader(bookId: String) = "reader/$bookId"
}

@Composable
fun LibraryNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val startDestination = remember {
        if (container.authRepository.currentUser.value != null) Routes.SHELF else Routes.LOGIN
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
            ShelfScreen(
                viewModel = viewModel {
                    ShelfViewModel(container.shelfRepository, container.authRepository)
                },
                onOpenBook = { book -> navController.navigate(Routes.reader(book.id)) },
                onLoggedOut = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(navController.graph.id) { inclusive = true }
                    }
                },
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
