package com.cny.library.ui.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cny.library.data.auth.AuthRepository
import kotlinx.coroutines.launch

class AuthViewModel(private val auth: AuthRepository) : ViewModel() {

    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun login(email: String, password: String, onSuccess: () -> Unit) = run(onSuccess) {
        auth.login(email, password)
    }

    fun signup(name: String, email: String, password: String, onSuccess: () -> Unit) = run(onSuccess) {
        auth.signup(name, email, password)
    }

    private fun run(onSuccess: () -> Unit, block: suspend () -> Result<*>) {
        if (isLoading) return
        viewModelScope.launch {
            isLoading = true
            error = null
            block()
                .onSuccess { onSuccess() }
                .onFailure { error = it.message ?: "Something went wrong" }
            isLoading = false
        }
    }
}
