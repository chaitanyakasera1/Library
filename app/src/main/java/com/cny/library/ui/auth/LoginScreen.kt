package com.cny.library.ui.auth

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType

@Composable
fun LoginScreen(
    viewModel: AuthViewModel,
    onLoggedIn: () -> Unit,
    onSignupClick: () -> Unit,
) {
    var email by rememberSaveable { mutableStringState() }
    var password by rememberSaveable { mutableStringState() }
    val focusManager = LocalFocusManager.current
    val submit = {
        focusManager.clearFocus()
        viewModel.login(email, password, onLoggedIn)
    }

    AuthScaffold(title = "Welcome back", subtitle = "Log in to open your shelf") {
        AuthTextField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
        PasswordField(password, { password = it }, onImeAction = submit)
        viewModel.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PrimaryButton("Log in", loading = viewModel.isLoading, onClick = submit)
        TextButton(onClick = onSignupClick) { Text("New here? Create an account") }
        DemoModeNote()
    }
}

internal fun mutableStringState() = androidx.compose.runtime.mutableStateOf("")
