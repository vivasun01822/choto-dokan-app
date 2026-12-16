package com.chotodokan.app.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Small key-value settings backed by SharedPreferences (ADR-13).
 * Milestone 1 stores only the login session flag; shop details follow in later milestones.
 */
class SettingsStore(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isLoggedIn(): Boolean = prefs.getBoolean(KEY_LOGGED_IN, false)

    /**
     * Saves the session flag synchronously on [ioDispatcher] so it survives an immediate
     * app kill. Returns false if the value could not be written to disk.
     */
    suspend fun setLoggedIn(loggedIn: Boolean): Boolean = withContext(ioDispatcher) {
        prefs.edit().putBoolean(KEY_LOGGED_IN, loggedIn).commit()
    }

    companion object {
        private const val PREFS_NAME = "choto_dokan_settings"
        private const val KEY_LOGGED_IN = "is_logged_in"
    }
}
