package com.chotodokan.app

import android.app.Application

class ChotoDokanApp : Application() {

    /** App-wide dependencies (ADR-03, manual DI). */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
