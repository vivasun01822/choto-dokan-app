package com.chotodokan.app

import android.app.Application

/** `open` so the JVM tests can use a subclass that starts with the tips off (TestChotoDokanApp). */
open class ChotoDokanApp : Application() {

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
