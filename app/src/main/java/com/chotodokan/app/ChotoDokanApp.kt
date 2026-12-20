package com.chotodokan.app

import android.app.Application

class ChotoDokanApp : Application() {

    /** App-wide dependencies (ADR-03, manual DI). */
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // WorkManager keeps the plan across phone restarts; this puts it back if it was lost.
        if (container.autoBackupStore.read().enabled) container.autoBackupScheduler.ensureScheduled()
    }
}
