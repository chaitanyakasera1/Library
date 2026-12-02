package com.cny.library.data.auth

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class User(val name: String, val email: String)

/**
 * Auth contract the UI depends on. When the backend is ready, add a
 * `RemoteAuthRepository` implementing this and wire it in [com.cny.library.AppContainer].
 */
interface AuthRepository {
    val currentUser: StateFlow<User?>
    suspend fun login(email: String, password: String): Result<User>
    suspend fun signup(name: String, email: String, password: String): Result<User>
    suspend fun logout()
}

/**
 * Placeholder auth: accepts any credentials and keeps the session in SharedPreferences
 * so the user stays logged in across app restarts.
 */
class LocalAuthRepository(context: Context) : AuthRepository {

    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    private val _currentUser = MutableStateFlow(readSession())
    override val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    override suspend fun login(email: String, password: String): Result<User> {
        // TODO: replace with backend call
        val trimmed = email.trim()
        val knownName = prefs.getString(KEY_NAME, null)
            ?.takeIf { prefs.getString(KEY_EMAIL, null).equals(trimmed, ignoreCase = true) }
        return Result.success(startSession(User(knownName ?: nameFromEmail(trimmed), trimmed)))
    }

    override suspend fun signup(name: String, email: String, password: String): Result<User> {
        // TODO: replace with backend call
        val trimmed = email.trim()
        val user = User(name.trim().ifBlank { nameFromEmail(trimmed) }, trimmed)
        return Result.success(startSession(user))
    }

    override suspend fun logout() {
        prefs.edit { putBoolean(KEY_LOGGED_IN, false) }
        _currentUser.value = null
    }

    private fun startSession(user: User): User {
        prefs.edit {
            putBoolean(KEY_LOGGED_IN, true)
            putString(KEY_NAME, user.name)
            putString(KEY_EMAIL, user.email)
        }
        _currentUser.value = user
        return user
    }

    private fun readSession(): User? {
        if (!prefs.getBoolean(KEY_LOGGED_IN, false)) return null
        return User(
            name = prefs.getString(KEY_NAME, null).orEmpty().ifBlank { "Reader" },
            email = prefs.getString(KEY_EMAIL, null).orEmpty(),
        )
    }

    private fun nameFromEmail(email: String) =
        email.substringBefore('@').replaceFirstChar { it.uppercase() }.ifBlank { "Reader" }

    private companion object {
        const val KEY_LOGGED_IN = "logged_in"
        const val KEY_NAME = "name"
        const val KEY_EMAIL = "email"
    }
}
