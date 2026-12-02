package com.cny.library.ui.auth

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType

@Composable
fun SignupScreen(
    viewModel: AuthViewModel,
    onSignedUp: () -> Unit,
    onLoginClick: () -> Unit,
) {
    var name by rememberSaveable { mutableStringState() }
    var email by rememberSaveable { mutableStringState() }
    var password by rememberSaveable { mutableStringState() }
    var confirm by rememberSaveable { mutableStringState() }
    val focusManager = LocalFocusManager.current
    val mismatch = confirm.isNotEmpty() && confirm != password
    val submit = {
        focusManager.clearFocus()
        if (!mismatch) viewModel.signup(name, email, password, onSignedUp)
    }

    AuthScaffold(title = "Create account", subtitle = "Start building your personal library") {
        AuthTextField(name, { name = it }, "Name")
        AuthTextField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
        PasswordField(password, { password = it }, imeAction = ImeAction.Next)
        PasswordField(confirm, { confirm = it }, label = "Confirm password", onImeAction = submit)
        if (mismatch) Text("Passwords don't match", color = MaterialTheme.colorScheme.error)
        viewModel.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        PrimaryButton("Sign up", loading = viewModel.isLoading, onClick = submit)
        TextButton(onClick = onLoginClick) { Text("Already have an account? Log in") }
        DemoModeNote()
    }
}
