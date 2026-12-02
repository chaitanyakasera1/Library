package com.cny.library

import android.app.Application
import android.content.Context
import com.cny.library.data.auth.AuthRepository
import com.cny.library.data.auth.LocalAuthRepository
import com.cny.library.data.settings.ReaderPreferences
import com.cny.library.data.shelf.ShelfRepository

class LibraryApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Simple manual DI. Swap [authRepository] for a backend-backed implementation later. */
class AppContainer(context: Context) {
    val authRepository: AuthRepository = LocalAuthRepository(context)
    val shelfRepository = ShelfRepository(context)
    val readerPreferences = ReaderPreferences(context)
}
