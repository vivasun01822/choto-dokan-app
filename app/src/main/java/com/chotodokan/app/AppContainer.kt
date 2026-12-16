package com.chotodokan.app

import android.content.Context
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.domain.auth.AuthValidator

/**
 * Holds the app's long-lived objects. Created once in [ChotoDokanApp].
 * Database and repositories are added here from Milestone 2 on.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }

    val authValidator: AuthValidator by lazy { AuthValidator() }
}
