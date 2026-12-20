package com.chotodokan.app.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the step-by-step tips are on, and which screens' tips have been shown (A20).
 * [GuideStore] in the app, a fake in screen tests.
 */
interface GuidePreferences {
    /** On until the owner turns the tips off (on সেটিংস or on a tip). */
    val enabled: StateFlow<Boolean>

    /** Turning the tips on again also shows every screen's tips again, once. */
    fun setEnabled(on: Boolean)

    fun isSeen(screen: String): Boolean

    /** A screen's tips were shown to the end, or closed; they are not shown there again. */
    fun markSeen(screen: String)
}

/**
 * The tips' settings, in their own SharedPreferences file (ADR-13). They belong to this phone,
 * so a backup does not carry them. Written with `apply()`: losing a change in a crash only
 * shows a tip once more.
 */
class GuideStore(context: Context) : GuidePreferences {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    override val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    override fun setEnabled(on: Boolean) {
        prefs.edit().apply {
            putBoolean(KEY_ENABLED, on)
            if (on) remove(KEY_SEEN)
        }.apply()
        _enabled.value = on
    }

    override fun isSeen(screen: String): Boolean = screen in seen()

    override fun markSeen(screen: String) {
        prefs.edit().putStringSet(KEY_SEEN, seen() + screen).apply()
    }

    private fun seen(): Set<String> = prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty().toSet()

    private companion object {
        const val PREFS_NAME = "choto_dokan_guide"
        const val KEY_ENABLED = "guide_enabled"
        const val KEY_SEEN = "guide_seen_screens"
    }
}
