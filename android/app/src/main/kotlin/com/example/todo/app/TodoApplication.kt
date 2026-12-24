package com.example.todo.app

import android.app.Application

/** Holds the one [AppContainer] of the process. */
class TodoApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
