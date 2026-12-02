package com.cny.library

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.cny.library.navigation.LibraryNavHost
import com.cny.library.ui.theme.LibraryTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as LibraryApp).container
        setContent {
            LibraryTheme {
                LibraryNavHost(container)
            }
        }
    }
}
