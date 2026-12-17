package com.chotodokan.app.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Small key-value settings backed by SharedPreferences (ADR-13).
 * Milestone 1 stores the login session flag. Milestone 6 reads the shop's name, address and phone
 * for the invoice PDF header; the screen that edits them comes with the settings in Milestone 11.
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

    /** Shop details for the invoice PDF header. Blank values are returned as null. */
    fun shopInfo(): ShopInfo = ShopInfo(
        name = prefs.getString(KEY_SHOP_NAME, null)?.trim()?.takeIf { it.isNotEmpty() },
        address = prefs.getString(KEY_SHOP_ADDRESS, null)?.trim()?.takeIf { it.isNotEmpty() },
        phone = prefs.getString(KEY_SHOP_PHONE, null)?.trim()?.takeIf { it.isNotEmpty() },
    )

    /** Saves the shop details. Returns false if they could not be written to disk. */
    suspend fun setShopInfo(info: ShopInfo): Boolean = withContext(ioDispatcher) {
        prefs.edit()
            .putString(KEY_SHOP_NAME, info.name)
            .putString(KEY_SHOP_ADDRESS, info.address)
            .putString(KEY_SHOP_PHONE, info.phone)
            .commit()
    }

    companion object {
        private const val PREFS_NAME = "choto_dokan_settings"
        private const val KEY_LOGGED_IN = "is_logged_in"
        private const val KEY_SHOP_NAME = "shop_name"
        private const val KEY_SHOP_ADDRESS = "shop_address"
        private const val KEY_SHOP_PHONE = "shop_phone"
    }
}

/** The shop's own details, printed at the top of the invoice PDF. Phone is stored as typed (ASCII digits). */
data class ShopInfo(
    val name: String? = null,
    val address: String? = null,
    val phone: String? = null,
)
